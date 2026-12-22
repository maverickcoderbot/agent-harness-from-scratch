package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;

public class ReadFile implements Tool {
    public String name() { return "read_file"; }

    public String description() {
        return "Read a text file and return its full contents. Read a file before you edit it, so you know its exact text. "
                + "The path is relative to the project root, exactly as list_files prints it.";
    }

    public JsonNode schema() {
        return Schema.object().string("path", "File path relative to the project root, "
                + "e.g. \"src/main/java/library/Loan.java\".").required("path");
    }

    public String run(JsonNode args, Path root) throws Exception {
        return Files.readString(root.resolve(args.get("path").asText()));
    }
}
