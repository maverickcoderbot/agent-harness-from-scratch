package harness.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import harness.model.Json;
import harness.model.Message;
import harness.model.ToolCall;
import java.util.ArrayList;
import java.util.List;

/** Message <-> one JSON object, the same fields as the record. */
final class Codec {
    private Codec() {}

    static ObjectNode json(Message m) {
        ObjectNode o = Json.object().put("role", m.role()).put("text", m.text());
        for (ToolCall c : m.toolCalls()) {
            o.withArray("tool_calls").addObject().put("id", c.id()).put("name", c.name()).set("args", c.args());
        }
        if (m.toolCallId() != null) o.put("tool_call_id", m.toolCallId()).put("tool_name", m.toolName());
        return o;
    }

    static Message message(JsonNode o) {
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode c : o.path("tool_calls")) {
            calls.add(new ToolCall(c.path("id").asText(), c.path("name").asText(), c.path("args")));
        }
        String id = o.hasNonNull("tool_call_id") ? o.path("tool_call_id").asText() : null;
        String name = o.hasNonNull("tool_name") ? o.path("tool_name").asText() : null;
        return new Message(o.path("role").asText(), o.path("text").asText(), calls, id, name);
    }
}
