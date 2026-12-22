package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import harness.sandbox.Workspace;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class EditFile implements Tool {
    private final FileTracker tracker;

    public EditFile(FileTracker tracker) { this.tracker = tracker; }

    public String name() { return "edit_file"; }

    public String description() {
        return "Change a file by replacing one exact piece of text with new text. Read the file first. `old` must be copied "
                + "exactly from the file (same spaces, without the line numbers) and must appear exactly once; if it appears "
                + "more than once, include more surrounding lines, or set replace_all to true to change every occurrence. "
                + "Returns a diff of the change, or an error.";
    }

    public JsonNode schema() {
        return Schema.object()
                .string("path", "File path relative to the project root.")
                .string("old", "The exact text to replace, copied from the file.")
                .string("new", "The text to put in its place.")
                .bool("replace_all", "Optional: true = replace every occurrence of `old` (default false: exactly one).")
                .required("path", "old", "new");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        String shown = args.get("path").asText();
        Path p = ws.resolve(shown);
        String text = Files.readString(p);
        String problem = tracker.problem(p, text, shown);
        if (problem != null) throw new IllegalStateException(problem);
        String oldS = args.get("old").asText(), newS = args.get("new").asText();
        List<Integer> at = matches(text, oldS);
        if (at.isEmpty()) {
            String hint = oldS.matches("(?s)\\s*\\d+\\t.*") ? " Leave out the line numbers that read_file adds." : "";
            throw new IllegalArgumentException("`old` was not found in " + shown + ". Copy the text exactly from read_file." + hint);
        }
        boolean all = args.path("replace_all").asBoolean(false);
        if (at.size() > 1 && !all) throw new IllegalArgumentException("`old` appears " + at.size() + " times in " + shown
                + " (lines " + String.join(", ", at.stream().map(String::valueOf).toList())
                + "). Include more surrounding lines so it appears exactly once, or set replace_all to true to change all "
                + at.size() + ".");
        int i = text.indexOf(oldS);
        String after = all ? text.replace(oldS, newS) : text.substring(0, i) + newS + text.substring(i + oldS.length());
        Files.writeString(p, after);
        tracker.saw(p, after);
        String count = at.size() > 1 ? " (" + at.size() + " places)" : "";
        return "ok: edited " + shown + count + "\n" + Diff.of(shown, text, after);
    }

    /** Line numbers where `old` starts, one per match. */
    static List<Integer> matches(String text, String old) {
        List<Integer> lines = new ArrayList<>();
        if (old.isEmpty()) return lines;
        for (int i = text.indexOf(old); i >= 0; i = text.indexOf(old, i + 1)) {
            lines.add((int) text.substring(0, i).lines().count() + (i == 0 || text.charAt(i - 1) == '\n' ? 1 : 0));
        }
        return lines;
    }
}
