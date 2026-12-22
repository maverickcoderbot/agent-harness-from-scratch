package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import harness.model.Json;
import harness.model.ToolCall;
import harness.model.ToolSpec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Video 1's four tools, ported as-is. (Part 3 replaces this with Tool + ToolRegistry.) */
public class BasicTools {
    public List<ToolSpec> specs() {
        return List.of(
                spec("list_files", "List all files under a directory (recursive).", "dir"),
                spec("read_file", "Read and return the full contents of a file.", "path"),
                spec("edit_file", "Replace an exact substring in a file. `old` must match exactly once.", "path", "old", "new"),
                spec("run_bash", "Run a shell command (e.g. the tests) and return its output.", "cmd"));
    }

    public String run(ToolCall call) throws Exception {
        JsonNode a = call.args();
        switch (call.name()) {
            case "list_files" -> {
                try (Stream<Path> w = Files.walk(Path.of(a.get("dir").asText()))) {
                    return w.filter(Files::isRegularFile).map(Path::toString).collect(Collectors.joining("\n"));
                }
            }
            case "read_file" -> {
                return Files.readString(Path.of(a.get("path").asText()));
            }
            case "edit_file" -> {
                Path p = Path.of(a.get("path").asText());
                String text = Files.readString(p);
                String oldS = a.get("old").asText(), newS = a.get("new").asText();
                int count = text.split(Pattern.quote(oldS), -1).length - 1;
                if (count != 1) return "ERROR: `old` must match exactly once in " + p + " (found " + count + ").";
                Files.writeString(p, text.replace(oldS, newS));
                return "ok: file edited";
            }
            case "run_bash" -> {
                Process pr = new ProcessBuilder("bash", "-c", a.get("cmd").asText()).redirectErrorStream(true).start();
                String out = new String(pr.getInputStream().readAllBytes());
                pr.waitFor();
                return out.isBlank() ? "(no output)" : out.substring(0, Math.min(out.length(), 5000));
            }
            default -> {
                return "ERROR: unknown tool " + call.name();
            }
        }
    }

    static ToolSpec spec(String name, String description, String... params) {
        var schema = Json.object().put("type", "object");
        var props = schema.putObject("properties");
        for (String p : params) props.putObject(p).put("type", "string");
        var req = schema.putArray("required");
        for (String p : params) req.add(p);
        return new ToolSpec(name, description, schema);
    }
}
