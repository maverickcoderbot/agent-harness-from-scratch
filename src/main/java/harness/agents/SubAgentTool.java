package harness.agents;

import com.fasterxml.jackson.databind.JsonNode;
import harness.loop.AgentLoop;
import harness.loop.Result;
import harness.loop.StopReason;
import harness.sandbox.Workspace;
import harness.tools.Schema;
import harness.tools.Tool;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/** The `task` tool: a child AgentLoop with a fresh context and read-only tools. Only its final answer comes back. */
public class SubAgentTool implements Tool {
    public static final String SYSTEM = """
            You are a research helper for a coding agent. Answer the question by looking at the project's files \
            with list_files, grep and read_file. You cannot change anything. When you know the answer, reply with \
            a short summary (at most 200 words): the files, methods and line numbers that matter and what each \
            one does. Do not paste whole files.""";

    private final IntFunction<AgentLoop> newChild;     // a fresh loop each time (n = 1, 2, ...): own messages, tools, limits
    private final Consumer<String> log;
    private final List<Result> runs = new ArrayList<>();

    public SubAgentTool(IntFunction<AgentLoop> newChild, Consumer<String> log) {
        this.newChild = newChild;
        this.log = log;
    }

    public String name() { return "task"; }

    public String description() {
        return "Hand a research question to a helper agent that starts with an empty context. It can list, search "
                + "and read files (not change them) and returns only a short summary. Use it for questions that need "
                + "many files read, e.g. \"where is X handled?\", so those files don't fill up your own context. "
                + "The helper sees nothing of your conversation: put everything it needs in the prompt.";
    }

    public JsonNode schema() {
        return Schema.object().string("description", "A short title for the job, 3 to 6 words.")
                .string("prompt", "The full question for the helper.").required("description", "prompt");
    }

    public String run(JsonNode args, Workspace ws) {
        int n = runs.size() + 1;
        log.accept("[sub-agent " + n + ": " + args.get("description").asText() + "]");
        Result r = newChild.apply(n).run(args.get("prompt").asText());
        runs.add(r);
        log.accept("[sub-agent " + n + " " + r.summary().substring(1));
        log.accept("[sub-agent " + n + " answer, " + r.finalText().length() + " characters, goes back to the parent]");
        if (r.stopReason() == StopReason.DONE && !r.finalText().isBlank()) return r.finalText();
        return "The helper stopped before it finished (" + r.stopReason() + (r.detail().isEmpty() ? "" : ": " + r.detail())
                + "). Its last words:\n" + r.finalText();
    }

    /** Every child run so far (for the token totals). */
    public List<Result> runs() { return runs; }

    public int tokens() { return runs.stream().mapToInt(r -> r.tokensIn() + r.tokensOut()).sum(); }
}
