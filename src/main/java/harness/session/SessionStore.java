package harness.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.model.Json;
import harness.model.Message;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** One JSONL file per session: a header line, then one line per message, appended the moment it exists. */
public final class SessionStore {
    private final Path dir;

    public SessionStore(Path dir) { this.dir = dir; }

    public record Session(String id, String cwd, String task, List<Message> messages) {}

    /** Starts a new session file and returns a writer for it. */
    public Writer create(String task, Path cwd) {
        String id = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Writer w = new Writer(dir.resolve(id + ".jsonl"), id);
        w.write(Json.object().put("type", "session").put("id", id)
                .put("cwd", cwd.toAbsolutePath().normalize().toString()).put("task", task));
        return w;
    }

    /** Continues an existing session file. */
    public Writer append(String id) { return new Writer(dir.resolve(id + ".jsonl"), id); }

    /** Rebuilds the conversation: every message line in order; a "compacted" line replaces everything before it. */
    public Session load(String id) throws IOException {
        Path file = dir.resolve(id + ".jsonl");
        if (!Files.exists(file)) throw new IOException("no session " + id + " (looked in " + file + ")");
        String cwd = "", task = "";
        List<Message> messages = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            JsonNode e = Json.parse(line);
            switch (e.path("type").asText()) {
                case "session" -> { cwd = e.path("cwd").asText(); task = e.path("task").asText(); }
                case "message" -> messages.add(Codec.message(e.path("message")));
                case "compacted" -> {
                    messages.clear();
                    e.path("messages").forEach(m -> messages.add(Codec.message(m)));
                }
                default -> { }                        // "stop", "resume": for people reading the file
            }
        }
        return new Session(id, cwd, task, messages);
    }

    /** Newest first: id, number of lines, task. */
    public List<String> list() throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(f -> f.toString().endsWith(".jsonl")).sorted((a, b) -> b.compareTo(a)).map(f -> {
                try {
                    List<String> lines = Files.readAllLines(f);
                    String task = Json.parse(lines.get(0)).path("task").asText();
                    String id = f.getFileName().toString().replace(".jsonl", "");
                    return String.format("%s  %3d lines  %s", id, lines.size(), task.length() > 60 ? task.substring(0, 60) + "..." : task);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).toList();
        }
    }

    /** Appends lines to one session file. Each line is written (and the file closed) before we go on. */
    public static final class Writer {
        private final Path file;
        public final String id;

        Writer(Path file, String id) {
            this.file = file;
            this.id = id;
        }

        public Path file() { return file; }

        public void message(Message m) { write(Json.object().put("type", "message").set("message", Codec.json(m))); }

        public void compacted(List<Message> messages) {
            ObjectNode e = Json.object().put("type", "compacted");
            messages.forEach(m -> e.withArray("messages").add(Codec.json(m)));
            write(e);
        }

        public void event(String type, String detail) { write(Json.object().put("type", type).put("detail", detail)); }

        void write(ObjectNode e) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, e.toString() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ex) {
                throw new UncheckedIOException("cannot write session file " + file, ex);
            }
        }
    }
}
