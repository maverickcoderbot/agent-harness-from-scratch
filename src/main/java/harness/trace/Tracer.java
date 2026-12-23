package harness.trace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.model.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** One JSONL line per event: every model call and tool call, with tokens, milliseconds and sizes. */
public class Tracer {
    public static final Tracer NONE = new Tracer(null, "main", 0);

    private final Path file;                  // null = tracing off
    private final String agent;               // "main", "sub-1", ...
    private final long t0;                    // shared by parent and children: one clock per run

    Tracer(Path file, String agent, long t0) {
        this.file = file;
        this.agent = agent;
        this.t0 = t0;
    }

    public static Tracer to(Path file) { return new Tracer(file, "main", System.currentTimeMillis()); }

    /** The same file, events labelled with another agent (a sub-agent). */
    public Tracer child(String name) { return new Tracer(file, name, t0); }

    public Path file() { return file; }

    public void start(String task, String settings) { write(event("start").put("task", task).put("settings", settings)); }

    public void model(int turn, int in, int out, long ms, String stop, int toolCalls) {
        write(event("model").put("turn", turn).put("in", in).put("out", out).put("ms", ms)
                .put("stop", stop).put("tool_calls", toolCalls));
    }

    public void tool(int turn, String name, JsonNode args, long ms, int resultChars, String status) {
        write(event("tool").put("turn", turn).put("tool", name).put("ms", ms).put("result_chars", resultChars)
                .put("status", status).set("args", args));
    }

    public void hook(int turn, String hookEvent, String tool, long ms, boolean blocked) {
        write(event("hook").put("turn", turn).put("hook", hookEvent).put("tool", tool).put("ms", ms).put("blocked", blocked));
    }

    public void compaction(int summarized, int in, int out, long ms) {
        write(event("compaction").put("summarized", summarized).put("in", in).put("out", out).put("ms", ms));
    }

    public void end(String stop, int turns, int in, int out, long ms) {
        write(event("end").put("stop", stop).put("turns", turns).put("in", in).put("out", out).put("ms", ms));
    }

    private ObjectNode event(String type) {
        return Json.object().put("t", System.currentTimeMillis() - t0).put("type", type).put("agent", agent);
    }

    private synchronized void write(ObjectNode e) {
        if (file == null) return;
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, e.toString() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            throw new UncheckedIOException("cannot write trace " + file, ex);
        }
    }
}
