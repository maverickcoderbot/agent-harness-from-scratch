package harness.loop;

import harness.context.Compactor;
import harness.context.PromptBuilder;
import harness.context.TokenBudget;
import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.hooks.Hooks;
import harness.model.Json;
import harness.model.Message;
import harness.model.ModelClient;
import harness.model.ModelException;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.perm.Permissions;
import harness.session.SessionStore;
import harness.trace.Tracer;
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
    private Hooks hooks;                              // null = no hooks (--no-hooks)
    private Tracer trace = Tracer.NONE;               // Part 11: one JSONL event per model call / tool call / hook
    static final int MAX_STOP_REFUSALS = 3;           // a stop hook that never passes must not loop forever
    private volatile boolean cancelled;
    private volatile Thread runner;

    // one run's state
    private List<Message> messages;
    private int turns, in, out, calls, errors, invalid, blocked, compactions;
    private int lastIn, added, estimateBefore, stopRefusals;       // added = characters appended since the last model call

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

    public AgentLoop withHooks(Hooks hooks) {
        this.hooks = hooks;
        return this;
    }

    public AgentLoop withTracer(Tracer trace) {
        this.trace = trace;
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
            long m0 = System.currentTimeMillis();
            try {
                reply = model.chat(messages, tools.specs(), stream);
            } catch (ModelException e) {
                trace.model(turns + 1, 0, 0, System.currentTimeMillis() - m0, "error: " + e.kind(), 0);
                if (e.kind() == ModelException.Kind.CANCELLED || cancelled) { stop = StopReason.CANCELLED; break; }
                if (e.kind() == ModelException.Kind.CONTEXT_FULL && compact("the server refused: " + e.getMessage())) continue;
                stop = StopReason.ERROR;
                detail = e.toString();
                break;
            }
            turns++;
            trace.model(turns, reply.usage().inputTokens(), reply.usage().outputTokens(), System.currentTimeMillis() - m0,
                    reply.stopReason(), reply.toolCalls().size());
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
            if (!reply.wantsTools()) {
                String refusal = stopRefusal(last);
                if (refusal != null) { add(Message.user(refusal)); continue; }
                stop = StopReason.DONE;
                if (last.isBlank()) detail = "empty answer";
                if (stopRefusals >= MAX_STOP_REFUSALS) detail = "the stop hook still says no after " + MAX_STOP_REFUSALS + " tries";
                break;
            }
            for (ToolCall call : reply.toolCalls()) runTool(call);
        }
        runner = null;
        Thread.interrupted();                       // clear a late Ctrl-C interrupt
        Result r = new Result(stop, detail, turns, in, out, calls, errors, invalid, blocked,
                compactions, System.currentTimeMillis() - t0, last);
        if (session != null) session.event("stop", r.summary());
        trace.end(stop.toString(), turns, in, out, r.millis());
        return r;
    }

    private void runTool(ToolCall call) {
        calls++;
        String refusal = permissions == null ? null : permissions.refusal(call);
        if (refusal != null) {
            blocked++;
            log.accept("  -> " + call.name() + " " + call.args() + "  => " + refusal);
            trace.tool(turns, call.name(), call.args(), 0, refusal.length(), "blocked: permissions");
            addResult(call, refusal);
            return;
        }
        Hooks.Outcome pre = hook("pre_tool", call, null);
        if (pre.blocked()) {
            blocked++;
            log.accept("  -> " + call.name() + " " + call.args() + "  => blocked by a pre_tool hook");
            trace.tool(turns, call.name(), call.args(), 0, pre.reason().length(), "blocked: pre_tool hook");
            addResult(call, "ERROR: blocked by a pre_tool hook: " + pre.reason());
            return;
        }
        long t0 = System.currentTimeMillis();
        ToolResult result = tools.call(call);
        trace.tool(turns, call.name(), call.args(), System.currentTimeMillis() - t0, result.text().length(),
                result.invalid() ? "invalid" : result.error() ? "error" : "ok");
        if (result.error()) errors++;
        if (result.invalid()) invalid++;
        log.accept("  -> " + call.name() + " " + call.args() + "  => " + preview(result.text()));
        if (!result.error() && call.name().equals("edit_file")) {   // show every change as a diff
            result.text().lines().skip(1).forEach(l -> log.accept("     " + l));
        }
        Hooks.Outcome post = result.error() ? new Hooks.Outcome(false, "") : hook("post_tool", call, result);  // a failed call changed nothing
        addResult(call, post.blocked() ? result.text() + "\n\n[post_tool hook] " + post.reason() : result.text());
    }

    private Hooks.Outcome hook(String event, ToolCall call, ToolResult result) {
        if (hooks == null || !hooks.matches(event, call.name())) return new Hooks.Outcome(false, "");
        ObjectNode in = Json.object().put("tool", call.name()).set("args", call.args());
        if (result != null) in.put("result", result.text()).put("error", result.error());
        long t0 = System.currentTimeMillis();
        Hooks.Outcome o = hooks.run(event, call.name(), in, Path.of(""));
        trace.hook(turns, event, call.name(), System.currentTimeMillis() - t0, o.blocked());
        return o;
    }

    /** The model wants to stop. null = let it; otherwise the message that sends it back to work. */
    private String stopRefusal(String lastMessage) {
        if (hooks == null || !hooks.has("stop") || stopRefusals >= MAX_STOP_REFUSALS) return null;
        ObjectNode in = Json.object().put("last_message", lastMessage).put("stop_hook_active", stopRefusals > 0);
        long t0 = System.currentTimeMillis();
        Hooks.Outcome o = hooks.run("stop", null, in, Path.of(""));
        trace.hook(turns, "stop", null, System.currentTimeMillis() - t0, o.blocked());
        if (!o.blocked()) return null;
        stopRefusals++;
        return "[stop hook] You are not done yet (" + stopRefusals + " of " + MAX_STOP_REFUSALS + "): " + o.reason();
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
            trace.compaction(c.summarized(), c.inputTokens(), c.outputTokens(), c.millis());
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
