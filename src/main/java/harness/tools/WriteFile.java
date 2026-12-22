package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import harness.sandbox.Workspace;
import java.nio.file.Path;

/** Creates NEW files only. Changing an existing file goes through edit_file. */
public class WriteFile implements Tool {
    private final FileTracker tracker;

    public WriteFile(FileTracker tracker) { this.tracker = tracker; }

    public String name() { return "write_file"; }

    public String description() {
        return "Create a new file with the given contents. Fails if the file already exists: "
                + "to change an existing file, use edit_file.";
    }

    public JsonNode schema() {
        return Schema.object()
                .string("path", "Path of the new file, relative to the project root.")
                .string("content", "The complete contents of the new file.")
                .required("path", "content");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        String shown = args.get("path").asText();
        Path p = ws.resolve(shown);
        if (Files.exists(p)) throw new IllegalStateException(shown + " already exists. write_file only creates new "
                + "files; use edit_file to change it.");
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        String content = args.get("content").asText();
        Files.writeString(p, content);
        tracker.saw(p, content);
        return "ok: created " + shown + " (" + content.lines().count() + " lines)";
    }
}
