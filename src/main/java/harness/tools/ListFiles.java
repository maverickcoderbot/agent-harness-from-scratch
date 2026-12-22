package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import harness.sandbox.Workspace;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ListFiles implements Tool {
    public String name() { return "list_files"; }

    public String description() {
        return "List the files in a directory of the project, recursively (skips .git and target). "
                + "Use it first to find out which files exist. Returns one path per line, relative to the project root.";
    }

    public JsonNode schema() {
        return Schema.object().string("dir", "Directory relative to the project root, e.g. \".\" for everything "
                + "or \"src/test/java\".").required("dir");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        Path dir = ws.resolve(args.get("dir").asText()), root = ws.root();
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile)
                    .map(root::relativize).map(Path::toString)
                    .filter(p -> !p.startsWith(".git/") && !p.startsWith("target/"))
                    .sorted().collect(Collectors.joining("\n"));
        }
    }
}
