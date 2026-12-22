package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;

public class RunBash implements Tool {
    public String name() { return "run_bash"; }

    public String description() {
        return "Run a shell command in the project root and return its output (stdout and stderr, first 5000 characters). "
                + "Use it to run the tests: mvn -q test (no output means all tests passed).";
    }

    public JsonNode schema() {
        return Schema.object().string("cmd", "The command line to run, e.g. \"mvn -q test\".").required("cmd");
    }

    public String run(JsonNode args, Path root) throws Exception {
        Process pr = new ProcessBuilder("bash", "-c", args.get("cmd").asText())
                .directory(root.toFile()).redirectErrorStream(true).start();
        String out = new String(pr.getInputStream().readAllBytes());
        int code = pr.waitFor();
        String shown = out.isBlank() ? "(no output)" : out.substring(0, Math.min(out.length(), 5000));
        return code == 0 ? shown : shown + "\n[exit code " + code + "]";
    }
}
