package harness.loop;

import harness.context.Compactor;
import harness.context.PromptBuilder;
import harness.context.TokenBudget;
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
    private final ModelClient model;
    private final ToolRegistry tools;
    private final Limits limits;
    private final StreamListener stream;
    private final Consumer<String> log;
    private Permissions permissions;                  // null = no gate (--no-permissions)
    private String system = new PromptBuilder(java.nio.file.Path.of("")).build();
    private TokenBudget budget;                       // null = no gauge (window unknown)
    private Compactor compactor;                      // null = never compact (--no-compaction)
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

    public AgentLoop withSystem(String systemPrompt) {
        this.system = systemPrompt;
        return this;
    }

    public AgentLoop withContext(TokenBudget budget, Compactor compactor) {
        this.budget = budget;
        this.compactor = compactor;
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
        List<Message> messages = new ArrayList<>(List.of(Message.system(system), Message.user(task)));
        int turns = 0, in = 0, out = 0, calls = 0, errors = 0, invalid = 0, blocked = 0, compactions = 0;
        int lastIn = 0, added = 0, estimateBefore = 0;  // added = characters appended since the last model call
        String last = "";
        StopReason stop;
        String detail = "";
        while (true) {
            if (cancelled) { stop = StopReason.CANCELLED; break; }
            if (turns >= limits.maxTurns()) { stop = StopReason.MAX_TURNS; detail = limits.maxTurns() + " turns"; break; }
            if (in + out >= limits.maxTokens()) { stop = StopReason.BUDGET; detail = String.format("%,d token limit", limits.maxTokens()); break; }
            Reply reply;
            try {
                if (compactor != null && budget != null && lastIn > 0 && budget.nearLimit(budget.nextPrompt(lastIn, added))) {
                    estimateBefore = budget.nextPrompt(lastIn, added);
                    Compactor.Outcome c = compactor.compact(messages);
                    if (c != null) {
                        messages = new ArrayList<>(c.messages());
                        compactions++;
                        in += c.inputTokens();
                        out += c.outputTokens();
                        log.accept(String.format("[compacting: next prompt ~%,d tokens (estimate) >= %d%% of %,d. "
                                + "%d old messages -> a %,d-character summary (%.1f s); kept the last %d messages]",
                                estimateBefore, Math.round(budget.compactAt() * 100), budget.window(), c.summarized(),
                                c.summary().length(), c.millis() / 1000.0, messages.size() - 2));
                    }
                }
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
            int prompt = reply.usage().inputTokens();
            log.accept(String.format("[turn %d: %,d in, %,d out, model stop: %s%s | total %,d tokens]",
                    turns, prompt, reply.usage().outputTokens(), reply.stopReason(),
                    budget == null ? "" : " | " + budget.gauge(prompt), in + out));
            if (estimateBefore > 0) {
                log.accept(String.format("[after compaction: prompt ~%,d -> %,d tokens]", estimateBefore, prompt));
                estimateBefore = 0;
            } else if (prompt < lastIn) {                // the conversation only grows: a smaller prompt means it was cut
                log.accept(String.format("[WARNING: the model saw %,d tokens, fewer than last turn (%,d), but the "
                        + "conversation only grew. The server cut the start of it: system prompt and task first.]", prompt, lastIn));
            }
            if (budget != null && prompt + reply.usage().outputTokens() > budget.window()) {
                log.accept(String.format("[WARNING: prompt + reply = %,d tokens, more than the %,d-token window. The server "
                        + "dropped the oldest part while the model was writing (thinking counts too).]",
                        prompt + reply.usage().outputTokens(), budget.window()));
            }
            lastIn = prompt;
            added = reply.text().length() + reply.toolCalls().toString().length();
            messages.add(Message.assistant(reply.text(), reply.toolCalls()));
            if (!reply.wantsTools()) { stop = StopReason.DONE; if (last.isBlank()) detail = "empty answer"; break; }
            for (ToolCall call : reply.toolCalls()) {
                calls++;
                String refusal = permissions == null ? null : permissions.refusal(call);
                if (refusal != null) {
                    blocked++;
                    log.accept("  -> " + call.name() + " " + call.args() + "  => " + refusal);
                    messages.add(Message.toolResult(call, refusal));
                    added += refusal.length();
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
                added += result.text().length();
            }
        }
        runner = null;
        Thread.interrupted();                       // clear a late Ctrl-C interrupt
        return new Result(stop, detail, turns, in, out, calls, errors, invalid, blocked,
                compactions, System.currentTimeMillis() - start, last);
    }

    static String preview(String result) {
        String first = result.lines().findFirst().orElse("");
        int lines = (int) result.lines().count();
        String p = first.length() > 60 ? first.substring(0, 60) + "..." : first;
        return lines > 1 ? p + " (+" + (lines - 1) + " lines)" : p;
    }
}
