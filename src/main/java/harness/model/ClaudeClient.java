package harness.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

/** Anthropic Messages API: POST /v1/messages with stream:true, answer as server-sent events. */
public class ClaudeClient implements ModelClient {
    static final String API_VERSION = "2026-10-21";

    private final URI url;
    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private final Duration timeout;

    public ClaudeClient(URI url, String apiKey, String model, int maxTokens, Duration timeout) {
        this.url = url;
        this.apiKey = apiKey;
        this.model = model;
        this.maxTokens = maxTokens;
        this.timeout = timeout;
    }

    @Override
    public Reply chat(List<Message> messages, List<ToolSpec> tools, StreamListener listener) throws ModelException {
        try (Stream<String> stream = Http.postLines(url.resolve("/v1/messages"), body(messages, tools).toString(),
                timeout, "x-api-key", apiKey, "anthropic-version", API_VERSION)) {
            return read(stream.iterator(), listener);
        }
    }

    private Reply read(Iterator<String> lines, StreamListener listener) throws ModelException {
        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        String toolId = null, toolName = null;
        StringBuilder toolJson = new StringBuilder();
        int in = 0, out = 0;
        String stop = null;
        for (String line = Http.next(lines); line != null; line = Http.next(lines)) {
            if (!line.startsWith("data:")) continue;          // skip "event: ..." and blank lines
            JsonNode ev = Json.parse(line.substring(5).trim());
            switch (ev.path("type").asText()) {
                case "message_start" -> in = ev.path("message").path("usage").path("input_tokens").asInt();
                case "content_block_start" -> {
                    JsonNode block = ev.path("content_block");
                    if (block.path("type").asText().equals("tool_use")) {
                        toolId = block.path("id").asText();
                        toolName = block.path("name").asText();
                        toolJson.setLength(0);
                    }
                }
                case "content_block_delta" -> {
                    JsonNode d = ev.path("delta");
                    switch (d.path("type").asText()) {
                        case "text_delta" -> { text.append(d.path("text").asText()); listener.onText(d.path("text").asText()); }
                        case "thinking_delta" -> listener.onThinking(d.path("thinking").asText());
                        case "input_json_delta" -> toolJson.append(d.path("partial_json").asText());
                        default -> { }
                    }
                }
                case "content_block_stop" -> {
                    if (toolId != null) {
                        JsonNode args = toolJson.isEmpty() ? Json.object() : Json.parse(toolJson.toString());
                        calls.add(new ToolCall(toolId, toolName, args));
                        toolId = null;
                    }
                }
                case "message_delta" -> {
                    stop = ev.path("delta").path("stop_reason").asText(stop);
                    out = ev.path("usage").path("output_tokens").asInt(out);
                }
                case "message_stop" -> {
                    String s = "end_turn".equals(stop) ? "end" : "max_tokens".equals(stop)
                            || "model_context_window_exceeded".equals(stop) ? "length" : stop;
                    return new Reply(text.toString(), calls, new Usage(in, out), s);
                }
                case "error" -> {
                    JsonNode err = ev.path("error");
                    ModelException.Kind kind = err.path("type").asText().equals("overloaded_error")
                            ? ModelException.Kind.OVERLOADED : ModelException.Kind.SERVER;
                    throw new ModelException(kind, err.path("message").asText());
                }
                default -> { }
            }
        }
        throw new ModelException(ModelException.Kind.CONNECTION, "stream ended without message_stop");
    }

    ObjectNode body(List<Message> messages, List<ToolSpec> tools) {
        ObjectNode body = Json.object().put("model", model).put("max_tokens", maxTokens).put("stream", true);
        ArrayNode msgs = body.putArray("messages");
        ArrayNode pendingResults = null;              // consecutive tool results go into ONE user message
        for (Message m : messages) {
            switch (m.role()) {
                case "system" -> body.put("system", m.text());
                case "tool" -> {
                    if (pendingResults == null) {
                        pendingResults = msgs.addObject().put("role", "user").putArray("content");
                    }
                    pendingResults.addObject().put("type", "tool_result")
                            .put("tool_use_id", m.toolCallId()).put("content", m.text());
                }
                default -> {
                    pendingResults = null;
                    ObjectNode o = msgs.addObject().put("role", m.role());
                    ArrayNode content = o.putArray("content");
                    if (!m.text().isEmpty()) content.addObject().put("type", "text").put("text", m.text());
                    for (ToolCall c : m.toolCalls()) {
                        content.addObject().put("type", "tool_use").put("id", c.id())
                                .put("name", c.name()).set("input", c.args());
                    }
                }
            }
        }
        if (!tools.isEmpty()) {
            ArrayNode ts = body.putArray("tools");
            for (ToolSpec t : tools) {
                ts.addObject().put("name", t.name()).put("description", t.description()).set("input_schema", t.inputSchema());
            }
        }
        return body;
    }
}
