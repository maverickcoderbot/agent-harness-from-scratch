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
import harness.session.SessionStore;
import harness.tools.ToolRegistry;
import harness.tools.ToolResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The loop: stop reasons, limits, Ctrl-C, tool errors as results, permissions, and a context window that can't overflow silently. */
public class AgentLoop {
    private final ModelClient model;
    private final ToolRegistry tools;
    private final Limits limits;
    private final StreamListener stream;
    private final Consumer<String> log;
    private Permissions permissions;                  // null = no gate (--no-permissions)
    private String system = new PromptBuilder(Path.of("")).build();
    private TokenBudget budget;                       // null = no gauge (window unknown)
    private Compactor compactor;                      // null = never compact (--no-compaction)
    private SessionStore.Writer session;              // null = nothing saved (--no-session)
    private volatile boolean cancelled;
    private volatile Thread runner;

    // one run's state
    private List<Message> messages;
    private int turns, in, out, calls, errors, invalid, blocked, compactions;
    private int lastIn, added, estimateBefore;       // added = characters appended since the last model call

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

    public AgentLoop withSession(SessionStore.Writer session) {
        this.session = session;
        return this;
    }

    /** Called from the Ctrl-C handler: stop at the next safe point. */
    public void cancel() {
        cancelled = true;
        Thread t = runner;
        if (t != null) t.interrupt();
    }

    public Result run(String task) {
        messages = new ArrayList<>();
        add(Message.system(system));
        add(Message.user(task));
        return loop();
    }

    /** Continues a loaded conversation (already repaired by Resume). */
    public Result resume(List<Message> history) {
        messages = new ArrayList<>(history);
        return loop();
    }

    private void add(Message m) {
        messages.add(m);
        if (session != null) session.message(m);     // on disk before we go on: a crash loses nothing before this line
    }

    Result loop() {
        runner = Thread.currentThread();
        long t0 = System.currentTimeMillis();
        String last = "";
        StopReason stop;
        String detail = "";
        while (true) {
            if (cancelled) { stop = StopReason.CANCELLED; break; }
            if (turns >= limits.maxTurns()) { stop = StopReason.MAX_TURNS; detail = limits.maxTurns() + " turns"; break; }
            if (in + out >= limits.maxTokens()) { stop = StopReason.BUDGET; detail = String.format("%,d token limit", limits.maxTokens()); break; }
            if (budget != null && lastIn > 0 && budget.nearLimit(budget.nextPrompt(lastIn, added))) {
                compact(String.format("next prompt ~%,d tokens (estimate) >= %d%% of %,d", budget.nextPrompt(lastIn, added),
                        Math.round(budget.compactAt() * 100), budget.window()));
            }
            Reply reply;
            try {
                reply = model.chat(messages, tools.specs(), stream);
            } catch (ModelException e) {
                if (e.kind() == ModelException.Kind.CANCELLED || cancelled) { stop = StopReason.CANCELLED; break; }
                if (e.kind() == ModelException.Kind.CONTEXT_FULL && compact("the server refused: " + e.getMessage())) continue;
                stop = StopReason.ERROR;
                detail = e.toString();
                break;
            }
            turns++;
            in += reply.usage().inputTokens();
            out += reply.usage().outputTokens();
            last = reply.text();
            checkWindow(reply);
            if (reply.stopReason().equals("length") && !reply.wantsTools()) {   // cut off: the window is full
                if (compact("the reply was cut off at the end of the window")) continue;
                stop = StopReason.ERROR;
                detail = "reply cut off: the context window is full";
                break;
            }
            added = reply.text().length() + reply.toolCalls().toString().length();
            add(Message.assistant(reply.text(), reply.toolCalls()));
            if (!reply.wantsTools()) { stop = StopReason.DONE; if (last.isBlank()) detail = "empty answer"; break; }
            for (ToolCall call : reply.toolCalls()) runTool(call);
        }
        runner = null;
        Thread.interrupted();                       // clear a late Ctrl-C interrupt
        Result r = new Result(stop, detail, turns, in, out, calls, errors, invalid, blocked,
                compactions, System.currentTimeMillis() - t0, last);
        if (session != null) session.event("stop", r.summary());
        return r;
    }

    private void runTool(ToolCall call) {
        calls++;
        String refusal = permissions == null ? null : permissions.refusal(call);
        if (refusal != null) {
            blocked++;
            log.accept("  -> " + call.name() + " " + call.args() + "  => " + refusal);
            addResult(call, refusal);
            return;
        }
        ToolResult result = tools.call(call);
        if (result.error()) errors++;
        if (result.invalid()) invalid++;
        log.accept("  -> " + call.name() + " " + call.args() + "  => " + preview(result.text()));
        if (!result.error() && call.name().equals("edit_file")) {   // show every change as a diff
            result.text().lines().skip(1).forEach(l -> log.accept("     " + l));
        }
        addResult(call, result.text());
    }

    private void addResult(ToolCall call, String text) {
        add(Message.toolResult(call, text));
        added += text.length();
    }

    /** Logs the turn with the context gauge, and says so when the window was too small. */
    private void checkWindow(Reply reply) {
        int prompt = reply.usage().inputTokens(), written = reply.usage().outputTokens();
        log.accept(String.format("[turn %d: %,d in, %,d out, model stop: %s%s | total %,d tokens]", turns, prompt, written,
                reply.stopReason(), budget == null ? "" : " | " + budget.gauge(prompt), in + out));
        if (estimateBefore > 0) {
            log.accept(String.format("[after compaction: prompt ~%,d -> %,d tokens]", estimateBefore, prompt));
            estimateBefore = 0;
        } else if (prompt < lastIn) {                    // the conversation only grows: a smaller prompt means it was cut
            log.accept(String.format("[WARNING: the model saw %,d tokens, fewer than last turn (%,d), but the "
                    + "conversation only grew. The server cut the start of it.]", prompt, lastIn));
        }
        if (budget != null && prompt + written > budget.window()) {
            log.accept(String.format("[WARNING: prompt + reply = %,d tokens, more than the %,d-token window. The server "
                    + "dropped the oldest part while the model was writing (thinking counts too).]", prompt + written, budget.window()));
        }
        lastIn = prompt;
    }

    /** Summarize old turns. false = nothing left to summarize (or the summary call failed). */
    private boolean compact(String why) {
        if (compactor == null) return false;
        int before = budget != null ? budget.nextPrompt(lastIn, added) : 0;
        try {
            Compactor.Outcome c = compactor.compact(messages);
            if (c == null) {
                log.accept("[cannot compact: only the last messages are left, and they don't fit (" + why + ")]");
                return false;
            }
            messages = new ArrayList<>(c.messages());
            if (session != null) session.compacted(messages);
            compactions++;
            in += c.inputTokens();
            out += c.outputTokens();
            estimateBefore = Math.max(before, 1);
            log.accept(String.format("[compacting: %s. %d old messages -> a %,d-character summary (%.1f s); kept the last %d]",
                    why, c.summarized(), c.summary().length(), c.millis() / 1000.0, messages.size() - 2));
            return true;
        } catch (ModelException e) {
            log.accept("[compaction failed: " + e + "]");
            return false;
        }
    }

    static String preview(String result) {
        String first = result.lines().findFirst().orElse("");
        int lines = (int) result.lines().count();
        String p = first.length() > 60 ? first.substring(0, 60) + "..." : first;
        return lines > 1 ? p + " (+" + (lines - 1) + " lines)" : p;
    }
}
