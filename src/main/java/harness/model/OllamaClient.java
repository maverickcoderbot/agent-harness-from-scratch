package harness.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Ollama's native API: POST /api/chat, one JSON object per line while it streams. */
public class OllamaClient implements ModelClient {
    private final HttpClient http = HttpClient.newHttpClient();
    private final URI url;
    private final String model;
    private final int numCtx;

    public OllamaClient(URI url, String model, int numCtx) {
        this.url = url;
        this.model = model;
        this.numCtx = numCtx;
    }

    @Override
    public Reply chat(List<Message> messages, List<ToolSpec> tools, StreamListener listener) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(url.resolve("/api/chat"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(messages, tools).toString()))
                .build();
        HttpResponse<Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());

        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        JsonNode last = null;
        for (String line : (Iterable<String>) response.body()::iterator) {
            JsonNode event = Json.parse(line);
            JsonNode msg = event.path("message");
            listener.onThinking(msg.path("thinking").asText(""));
            String piece = msg.path("content").asText("");
            text.append(piece);
            listener.onText(piece);
            for (JsonNode tc : msg.path("tool_calls")) {
                JsonNode fn = tc.path("function");
                calls.add(new ToolCall("call_" + calls.size(), fn.path("name").asText(), fn.path("arguments")));
            }
            last = event;
        }
        Usage usage = new Usage(last.path("prompt_eval_count").asInt(), last.path("eval_count").asInt());
        String stop = calls.isEmpty() ? last.path("done_reason").asText() : "tool_use";
        return new Reply(text.toString(), calls, usage, stop);
    }

    ObjectNode body(List<Message> messages, List<ToolSpec> tools) {
        ObjectNode body = Json.object().put("model", model).put("stream", true);
        body.putObject("options").put("num_ctx", numCtx);
        ArrayNode msgs = body.putArray("messages");
        for (Message m : messages) {
            ObjectNode o = msgs.addObject().put("role", m.role()).put("content", m.text());
            if (m.toolName() != null) o.put("tool_name", m.toolName());
            if (!m.toolCalls().isEmpty()) {
                ArrayNode tcs = o.putArray("tool_calls");
                for (ToolCall c : m.toolCalls()) {
                    tcs.addObject().putObject("function").put("name", c.name()).set("arguments", c.args());
                }
            }
        }
        ArrayNode ts = body.putArray("tools");
        for (ToolSpec t : tools) {
            ObjectNode fn = ts.addObject().put("type", "function").putObject("function");
            fn.put("name", t.name()).put("description", t.description()).set("parameters", t.inputSchema());
        }
        return body;
    }
}
