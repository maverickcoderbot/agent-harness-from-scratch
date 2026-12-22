package harness.tools;

import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.model.Json;

/** Small builder for tool argument schemas. */
public final class Schema {
    private final ObjectNode schema = Json.object().put("type", "object");
    private final ObjectNode props = schema.putObject("properties");

    public static Schema object() { return new Schema(); }

    public Schema string(String name, String description) {
        props.putObject(name).put("type", "string").put("description", description);
        return this;
    }

    public Schema integer(String name, String description) {
        props.putObject(name).put("type", "integer").put("description", description);
        return this;
    }

    public Schema bool(String name, String description) {
        props.putObject(name).put("type", "boolean").put("description", description);
        return this;
    }

    public ObjectNode required(String... names) {
        var req = schema.putArray("required");
        for (String n : names) req.add(n);
        return schema;
    }
}
