package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import harness.sandbox.Workspace;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Searches file contents (read-only). Part 10: the helper agent needs to look without changing anything. */
public class Grep implements Tool {
    static final int MAX_MATCHES = 100;

    public String name() { return "grep"; }

    public String description() {
        return "Search the project's text files for a Java regular expression (skips .git and target). "
                + "Returns matching lines as path:line: text, at most " + MAX_MATCHES + ". "
                + "Use it to find where something is defined or used before reading whole files.";
    }

    public JsonNode schema() {
        return Schema.object().string("pattern", "Regular expression, e.g. \"lateFee\" or \"class \\\\w+Service\".")
                .string("dir", "Optional: directory to search, relative to the project root (default \".\").")
                .required("pattern");
    }

    public String run(JsonNode args, Workspace ws) throws Exception {
        Pattern p = Pattern.compile(args.get("pattern").asText());
        Path root = ws.root(), dir = ws.resolve(args.path("dir").asText("."));
        List<String> hits = new ArrayList<>();
        int total = 0;
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : files.filter(Files::isRegularFile).sorted().toList()) {
                String rel = root.relativize(f).toString();
                if (rel.startsWith(".git/") || rel.startsWith("target/")) continue;
                List<String> lines;
                try {
                    lines = Files.readAllLines(f);
                } catch (MalformedInputException e) {
                    continue;                                   // not a text file
                }
                for (int i = 0; i < lines.size(); i++) {
                    if (!p.matcher(lines.get(i)).find()) continue;
                    if (++total <= MAX_MATCHES) hits.add(rel + ":" + (i + 1) + ": " + lines.get(i).strip());
                }
            }
        }
        if (total == 0) return "no matches for " + p.pattern();
        return String.join("\n", hits) + (total > MAX_MATCHES ? "\n[" + (total - MAX_MATCHES) + " more matches not shown]" : "");
    }
}
