package harness.session;

import com.fasterxml.jackson.databind.JsonNode;
import harness.sandbox.Workspace;
import harness.tools.Schema;
import harness.tools.Tool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** remember(note): one line in .harness/memory.md. The file goes into the system prompt of every later session. */
public class MemoryTool implements Tool {
    public static final String FILE = ".harness/memory.md";
    static final int MAX_LINES = 20, MAX_LINE_CHARS = 200;    // every line costs tokens on every turn, forever

    public String name() { return "remember"; }

    public String description() {
        return "Save one short fact for FUTURE sessions on this project (they start with an empty conversation). "
                + "Good: how to run or build things, a command that hangs, a rule the user gave you. "
                + "Not for progress on the current task. One line, under " + MAX_LINE_CHARS + " characters.";
    }

    public JsonNode schema() {
        return Schema.object().string("note", "The fact, one line, e.g. \"Run the tests with: mvn -q test\".").required("note");
    }

    public String run(JsonNode args, Workspace ws) throws IOException {
        String note = args.get("note").asText().strip().replace('\n', ' ');
        if (note.length() > MAX_LINE_CHARS) {
            throw new IllegalArgumentException("note is " + note.length() + " characters; keep it under " + MAX_LINE_CHARS + ". Nothing saved.");
        }
        Path file = ws.root().resolve(FILE);
        int lines = Files.exists(file) ? Files.readAllLines(file).size() : 0;
        if (lines >= MAX_LINES) {
            throw new IllegalStateException("memory is full (" + lines + " lines). Nothing saved. Tell the user.");
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, "- " + note + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        return "saved to " + FILE + " (" + (lines + 1) + " of " + MAX_LINES + " lines)";
    }

    /** The block for the system prompt, or "" if there is no memory yet. */
    public static String block(Path root) {
        try {
            String text = Files.readString(root.resolve(FILE)).strip();
            return text.isEmpty() ? "" : "# Memory (notes saved in earlier sessions with remember)\n" + text;
        } catch (IOException e) {
            return "";
        }
    }
}
