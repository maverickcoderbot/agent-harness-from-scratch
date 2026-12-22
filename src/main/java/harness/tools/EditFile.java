package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

public class EditFile implements Tool {
    public String name() { return "edit_file"; }

    public String description() {
        return "Change a file by replacing one exact piece of text with new text. `old` must be copied exactly from the file "
                + "(same spaces and line breaks) and must appear exactly once; if it appears more than once, include more "
                + "surrounding lines. Returns ok, or an error that says what went wrong.";
    }

    public JsonNode schema() {
        return Schema.object()
                .string("path", "File path relative to the project root.")
                .string("old", "The exact text to replace, copied from the file.")
                .string("new", "The text to put in its place.")
                .required("path", "old", "new");
    }

    public String run(JsonNode args, Path root) throws Exception {
        Path p = root.resolve(args.get("path").asText());
        String text = Files.readString(p);
        String oldS = args.get("old").asText(), newS = args.get("new").asText();
        int count = text.split(Pattern.quote(oldS), -1).length - 1;
        if (count == 0) throw new IllegalArgumentException("`old` was not found in " + args.get("path").asText()
                + ". Read the file and copy the text exactly.");
        if (count > 1) throw new IllegalArgumentException("`old` appears " + count + " times in " + args.get("path").asText()
                + ". Include more surrounding lines so it appears exactly once.");
        Files.writeString(p, text.replace(oldS, newS));
        return "ok: edited " + args.get("path").asText();
    }
}
