package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.model.ToolCall;
import harness.model.ToolSpec;
import harness.sandbox.ProcessRunner;
import harness.sandbox.Workspace;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All tools in one place: tells the model about them, checks every call, runs it, never throws. */
public class ToolRegistry {
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final Workspace root;

    public ToolRegistry(Workspace root, Tool... list) {
        this.root = root;
        for (Tool t : list) tools.put(t.name(), t);
    }

    public static ToolRegistry standard(Workspace root, ProcessRunner runner) {
        FileTracker seen = new FileTracker();          // shared: edit_file checks what read_file showed
        return new ToolRegistry(root, new ListFiles(), new Grep(), new ReadFile(seen), new EditFile(seen),
                new WriteFile(seen), new RunBash(runner));
    }

    /** Look, don't touch (Part 10: the helper agent's tools). */
    public static ToolRegistry readOnly(Workspace root) {
        return new ToolRegistry(root, new ListFiles(), new Grep(), new ReadFile(new FileTracker()));
    }

    /** Adds one more tool (Part 8: remember). */
    public ToolRegistry with(Tool t) {
        tools.put(t.name(), t);
        return this;
    }

    public List<ToolSpec> specs() {
        return tools.values().stream().map(t -> new ToolSpec(t.name(), t.description(), t.schema())).toList();
    }

    public ToolResult call(ToolCall call) {
        Tool tool = tools.get(call.name());
        if (tool == null) {
            return ToolResult.invalid("there is no tool called '" + call.name() + "'. Available tools: "
                    + String.join(", ", tools.keySet()) + ".");
        }
        List<String> problems = validate(call.args(), tool.schema());
        if (!problems.isEmpty()) {
            return ToolResult.invalid(tool.name() + ": " + String.join("; ", problems)
                    + ". Expected arguments: " + tool.schema().path("properties").toString());
        }
        try {
            return ToolResult.ok(tool.run(call.args(), root));
        } catch (SecurityException e) {
            return ToolResult.failed("blocked: " + e.getMessage());
        } catch (NoSuchFileException e) {
            return ToolResult.failed("no such file or directory: " + e.getMessage()
                    + ". Use list_files to see which files exist.");
        } catch (Exception e) {
            return ToolResult.failed(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** Checks the arguments against the schema: an object, required ones present, no unknown ones, right types. */
    static List<String> validate(JsonNode args, JsonNode schema) {
        List<String> problems = new ArrayList<>();
        if (args == null || !args.isObject()) {
            problems.add("arguments must be a JSON object, got: " + args);
            return problems;
        }
        JsonNode props = schema.path("properties");
        for (JsonNode req : schema.path("required")) {
            JsonNode v = args.get(req.asText());
            if (v == null || v.isNull()) problems.add("missing required argument '" + req.asText() + "'");
        }
        for (Iterator<String> it = args.fieldNames(); it.hasNext(); ) {
            String name = it.next();
            JsonNode prop = props.get(name);
            if (prop == null) {
                problems.add("unknown argument '" + name + "'");
            } else if (!hasType(args.get(name), prop.path("type").asText())) {
                problems.add("argument '" + name + "' must be a " + prop.path("type").asText());
            }
        }
        return problems;
    }

    static boolean hasType(JsonNode v, String type) {
        return switch (type) {
            case "string" -> v.isTextual();
            case "integer" -> v.isIntegralNumber();
            case "number" -> v.isNumber();
            case "boolean" -> v.isBoolean();
            case "array" -> v.isArray();
            case "object" -> v.isObject();
            default -> true;
        };
    }

    /** For the Part 3 experiment: the same tools, but one-line descriptions and no argument descriptions. */
    public ToolRegistry vague() {
        ToolRegistry r = new ToolRegistry(root);
        Map<String, String> oneLiners = Map.of("list_files", "List files.", "read_file", "Read a file.",
                "edit_file", "Edit a file.", "write_file", "Write a file.", "run_bash", "Run a command.", "grep", "Search files.");
        for (Tool t : tools.values()) r.tools.put(t.name(), new Vague(t, oneLiners.getOrDefault(t.name(), t.name())));
        return r;
    }

    private record Vague(Tool inner, String description) implements Tool {
        public String name() { return inner.name(); }

        public JsonNode schema() {
            ObjectNode s = inner.schema().deepCopy();
            s.path("properties").forEach(p -> ((ObjectNode) p).remove("description"));
            return s;
        }

        public String run(JsonNode args, Workspace ws) throws Exception { return inner.run(args, ws); }
    }
}
