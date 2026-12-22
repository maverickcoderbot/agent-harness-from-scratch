package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import harness.sandbox.Workspace;
import java.nio.file.Path;
import java.util.List;

public class ReadFile implements Tool {
    static final int MAX_LINES = 400;
    private final FileTracker tracker;

    public ReadFile(FileTracker tracker) { this.tracker = tracker; }

    public String name() { return "read_file"; }

    public String description() {
        return "Read a text file. Each line starts with its line number and a tab (the number is not part of the file). "
                + "Read a file before you edit it. Long files: use offset and limit to read a range of lines.";
    }

    public JsonNode schema() {
        return Schema.object().string("path", "File path relative to the project root, "
                        + "e.g. \"src/main/java/library/Loan.java\".")
                .integer("offset", "Optional: first line to read (1 = first line).")
                .integer("limit", "Optional: how many lines to read (default: up to " + MAX_LINES + ").")
                .required("path");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        Path p = ws.resolve(args.get("path").asText());
        String text = Files.readString(p);
        tracker.saw(p, text);
        List<String> lines = text.lines().toList();
        int from = Math.max(1, args.path("offset").asInt(1));
        int to = Math.min(lines.size(), from - 1 + args.path("limit").asInt(MAX_LINES));
        StringBuilder out = new StringBuilder();
        for (int i = from; i <= to; i++) out.append(String.format("%6d\t%s%n", i, lines.get(i - 1)));
        if (from > 1 || to < lines.size()) {
            out.append(String.format("(lines %d-%d of %d; use offset and limit to read more)%n", from, to, lines.size()));
        }
        return out.toString();
    }
}
