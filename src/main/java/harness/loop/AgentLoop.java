package harness.loop;

import harness.model.Message;
import harness.model.ModelClient;
import harness.model.ModelException;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.perm.Permissions;
import harness.tools.ToolRegistry;
import harness.tools.ToolResult;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The loop, done right: explicit stop reasons, turn + token limits, Ctrl-C, tool errors as results. */
public class AgentLoop {
    static final String SYSTEM = """
            You are a coding assistant working in the current project directory. \
            Use the tools to list, read, and edit files and run commands to complete \
            the user's task. Make the smallest change that works. When the task is \
            done and tests pass, stop and say what you did.""";

    private final ModelClient model;
    private final ToolRegistry tools;
    private final Limits limits;
    private final StreamListener stream;
    private final Consumer<String> log;
    private Permissions permissions;                  // null = no gate (--no-permissions)
    private volatile boolean cancelled;
    private volatile Thread runner;

    public AgentLoop(ModelClient model, ToolRegistry tools, Limits limits, StreamListener stream, Consumer<String> log) {
        this.model = model;
        this.tools = tools;
        this.limits = limits;
        this.stream = stream;
        this.log = log;
    }

    public AgentLoop withPermissions(Permissions p) {
        this.permissions = p;
        return this;
    }

    /** Called from the Ctrl-C handler: stop at the next safe point. */
    public void cancel() {
        cancelled = true;
        Thread t = runner;
        if (t != null) t.interrupt();
    }

    public Result run(String task) {
        runner = Thread.currentThread();
        long start = System.currentTimeMillis();
        List<Message> messages = new ArrayList<>(List.of(Message.system(SYSTEM), Message.user(task)));
        int turns = 0, in = 0, out = 0, calls = 0, errors = 0, invalid = 0, blocked = 0;
        String last = "";
        StopReason stop;
        String detail = "";
        while (true) {
            if (cancelled) { stop = StopReason.CANCELLED; break; }
            if (turns >= limits.maxTurns()) { stop = StopReason.MAX_TURNS; detail = limits.maxTurns() + " turns"; break; }
            if (in + out >= limits.maxTokens()) { stop = StopReason.BUDGET; detail = String.format("%,d token limit", limits.maxTokens()); break; }
            Reply reply;
            try {
                reply = model.chat(messages, tools.specs(), stream);
            } catch (ModelException e) {
                if (e.kind() == ModelException.Kind.CANCELLED || cancelled) { stop = StopReason.CANCELLED; break; }
                stop = StopReason.ERROR;
                detail = e.toString();
                break;
            }
            turns++;
            in += reply.usage().inputTokens();
            out += reply.usage().outputTokens();
            last = reply.text();
            log.accept(String.format("[turn %d: %,d in, %,d out, model stop: %s | total %,d tokens]",
                    turns, reply.usage().inputTokens(), reply.usage().outputTokens(), reply.stopReason(), in + out));
            messages.add(Message.assistant(reply.text(), reply.toolCalls()));
            if (!reply.wantsTools()) { stop = StopReason.DONE; if (last.isBlank()) detail = "empty answer"; break; }
            for (ToolCall call : reply.toolCalls()) {
                calls++;
                String refusal = permissions == null ? null : permissions.refusal(call);
                if (refusal != null) {
                    blocked++;
                    log.accept("  -> " + call.name() + " " + call.args() + "  => " + refusal);
                    messages.add(Message.toolResult(call, refusal));
                    continue;
                }
                ToolResult result = tools.call(call);
                if (result.error()) errors++;
                if (result.invalid()) invalid++;
                log.accept("  -> " + call.name() + " " + call.args() + "  => " + preview(result.text()));
                if (!result.error() && call.name().equals("edit_file")) {   // show every change as a diff
                    result.text().lines().skip(1).forEach(l -> log.accept("     " + l));
                }
                messages.add(Message.toolResult(call, result.text()));
            }
        }
        runner = null;
        Thread.interrupted();                       // clear a late Ctrl-C interrupt
        return new Result(stop, detail, turns, in, out, calls, errors, invalid, blocked, System.currentTimeMillis() - start, last);
    }

    static String preview(String result) {
        String first = result.lines().findFirst().orElse("");
        int lines = (int) result.lines().count();
        String p = first.length() > 60 ? first.substring(0, 60) + "..." : first;
        return lines > 1 ? p + " (+" + (lines - 1) + " lines)" : p;
    }
}
