package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import harness.sandbox.ProcessRunner;
import harness.sandbox.Workspace;

public class RunBash implements Tool {
    private final ProcessRunner runner;

    public RunBash(ProcessRunner runner) { this.runner = runner; }

    public String name() { return "run_bash"; }

    public String description() {
        return "Run a shell command in the project root and return its output (stdout and stderr; long output is cut "
                + "in the middle). Commands get no input and are killed after a time limit. "
                + "Use it to run the tests: mvn -q test (no output means all tests passed).";
    }

    public JsonNode schema() {
        return Schema.object().string("cmd", "The command line to run, e.g. \"mvn -q test\".").required("cmd");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        return runner.run(args.get("cmd").asText(), ws.root());
    }
}
