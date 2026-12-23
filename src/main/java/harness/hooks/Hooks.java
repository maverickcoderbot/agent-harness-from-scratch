package harness.hooks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Shell commands from harness.json that run at three points: pre_tool, post_tool, stop.
 * The event goes in as JSON on stdin. Exit 0 = fine, exit 2 = block (stderr is the reason the model gets),
 * any other exit code = the hook itself failed: logged, nothing blocked.
 */
public final class Hooks {
    public record Hook(Pattern match, String command) {}

    /** blocked = some hook exited 2; reason = its stderr. */
    public record Outcome(boolean blocked, String reason) {
        static final Outcome OK = new Outcome(false, "");
    }

    static final int TIMEOUT_SEC = 120, MAX_REASON = 2_000;
    private final Map<String, List<Hook>> hooks;
    private final Path harnessDir;
    private final Consumer<String> log;

    public Hooks(Map<String, List<Hook>> hooks, Path harnessDir, Consumer<String> log) {
        this.hooks = hooks;
        this.harnessDir = harnessDir;
        this.log = log;
    }

    /** {"pre_tool": [{"match": "edit_file|write_file", "command": "..."}], "post_tool": [...], "stop": [...]} */
    public static Hooks from(JsonNode config, Path harnessDir, Consumer<String> log) {
        Map<String, List<Hook>> m = new java.util.HashMap<>();
        for (String event : List.of("pre_tool", "post_tool", "stop")) {
            List<Hook> list = new ArrayList<>();
            for (JsonNode h : config.path(event)) {
                list.add(new Hook(Pattern.compile(h.path("match").asText(".*")), h.path("command").asText()));
            }
            m.put(event, list);
        }
        return new Hooks(m, harnessDir, log);
    }

    public boolean has(String event) { return !hooks.getOrDefault(event, List.of()).isEmpty(); }

    /** Would any hook run for this event and tool? (stop: toolName null = all of them) */
    public boolean matches(String event, String toolName) {
        return hooks.getOrDefault(event, List.of()).stream().anyMatch(h -> toolName == null || h.match().matcher(toolName).matches());
    }

    /** Runs every hook for this event whose match fits the tool name (stop: all). The first exit 2 wins. */
    public Outcome run(String event, String toolName, ObjectNode input, Path cwd) {
        input.put("event", event).put("cwd", cwd.toAbsolutePath().normalize().toString());
        for (Hook h : hooks.getOrDefault(event, List.of())) {
            if (toolName != null && !h.match().matcher(toolName).matches()) continue;
            Outcome o = runOne(event, h, input.toString(), cwd);
            if (o.blocked()) return o;
        }
        return Outcome.OK;
    }

    private Outcome runOne(String event, Hook h, String stdin, Path cwd) {
        String name = h.command().replaceAll(".*/", "").replace("\"", "");
        try {
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", h.command()).directory(cwd.toAbsolutePath().toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.environment().put("HARNESS_DIR", harnessDir.toAbsolutePath().toString());
            Process p = pb.start();
            try (var in = p.getOutputStream()) {
                in.write(stdin.getBytes(StandardCharsets.UTF_8));
            } catch (java.io.IOException ignored) { }                // the hook didn't read its stdin: fine
            java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
            Thread reader = Thread.ofVirtual().start(() -> {
                try { p.getErrorStream().transferTo(err); } catch (java.io.IOException ignored) { }
            });
            boolean done = p.waitFor(TIMEOUT_SEC, TimeUnit.SECONDS);
            reader.join(2000);
            if (!done) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                log.accept("  [hook " + event + " " + name + ": timed out, ignored]");
                return Outcome.OK;
            }
            String reason = err.toString(StandardCharsets.UTF_8).strip();
            if (reason.length() > MAX_REASON) reason = "..." + reason.substring(reason.length() - MAX_REASON);
            int code = p.exitValue();
            if (code == 2) {
                log.accept("  [hook " + event + " " + name + ": exit 2 -> " + firstLine(reason) + "]");
                return new Outcome(true, reason);
            }
            if (code != 0) log.accept("  [hook " + event + " " + name + ": failed (exit " + code + "), ignored]");
            else log.accept("  [hook " + event + " " + name + ": ok]");
            return Outcome.OK;
        } catch (Exception e) {
            log.accept("  [hook " + event + " " + name + ": could not run (" + e.getMessage() + "), ignored]");
            return Outcome.OK;
        }
    }

    static String firstLine(String s) {
        String f = s.lines().findFirst().orElse("");
        return f.length() > 90 ? f.substring(0, 90) + "..." : f;
    }
}
