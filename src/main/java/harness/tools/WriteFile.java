package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;

/** Part 4 BREAK: the "rewrite the whole file" approach. Overwrites anything. */
public class WriteFile implements Tool {
    public String name() { return "write_file"; }

    public String description() {
        return "Write a file: replaces its whole contents with `content` (creates it if it does not exist). "
                + "To change a file, read it, then write back the complete new contents.";
    }

    public JsonNode schema() {
        return Schema.object()
                .string("path", "File path relative to the project root.")
                .string("content", "The complete new contents of the file.")
                .required("path", "content");
    }

    public String run(JsonNode args, Path root) throws Exception {
        Path p = root.resolve(args.get("path").asText());
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        Files.writeString(p, args.get("content").asText());
        return "ok: wrote " + args.get("path").asText();
    }
}
