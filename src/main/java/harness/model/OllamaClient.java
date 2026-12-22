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

/** Ollama's native API: POST /api/chat, one JSON object per line while it streams. */
public class OllamaClient implements ModelClient {
    private final URI url;
    private final String model;
    private final int numCtx;
    private final Duration timeout;
    private final Integer seed;
    private Boolean think;                            // null = the model's default (qwen3: thinks)

    public OllamaClient(URI url, String model, int numCtx, Duration timeout) {
        this(url, model, numCtx, timeout, null);
    }

    public OllamaClient(URI url, String model, int numCtx, Duration timeout, Integer seed) {
        this.seed = seed;
        this.url = url;
        this.model = model;
        this.numCtx = numCtx;
        this.timeout = timeout;
    }

    /** A copy that asks for no thinking output (used for summaries: faster, and thinking can't fill the window). */
    public OllamaClient withoutThinking() {
        OllamaClient c = new OllamaClient(url, model, numCtx, timeout, seed);
        c.think = false;
        return c;
    }

    @Override
    public Reply chat(List<Message> messages, List<ToolSpec> tools, StreamListener listener) throws ModelException {
        String request = body(messages, tools).toString();
        Http.dump(request);
        try (Stream<String> stream = Http.postLines(url.resolve("/api/chat"), request, timeout)) {
            return read(stream.iterator(), listener);
        } catch (ModelException e) {
            if (e.kind() == ModelException.Kind.BAD_REQUEST && e.getMessage().contains("context")) {
                throw new ModelException(ModelException.Kind.CONTEXT_FULL, e.getMessage());
            }
            throw e;
        }
    }

    private Reply read(Iterator<String> lines, StreamListener listener) throws ModelException {
        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        for (String line = Http.next(lines); line != null; line = Http.next(lines)) {
            if (line.isBlank()) continue;
            JsonNode event = Json.parse(line);
            if (event.has("error")) throw new ModelException(ModelException.Kind.SERVER, event.path("error").asText());
            JsonNode msg = event.path("message");
            listener.onThinking(msg.path("thinking").asText(""));
            String piece = msg.path("content").asText("");
            text.append(piece);
            listener.onText(piece);
            for (JsonNode tc : msg.path("tool_calls")) {
                JsonNode fn = tc.path("function");
                calls.add(new ToolCall("call_" + calls.size(), fn.path("name").asText(), fn.path("arguments")));
            }
            if (event.path("done").asBoolean()) {
                Usage usage = new Usage(event.path("prompt_eval_count").asInt(), event.path("eval_count").asInt());
                String reason = event.path("done_reason").asText();
                String stop = !calls.isEmpty() ? "tool_use" : reason.equals("stop") ? "end" : reason;
                return new Reply(text.toString(), calls, usage, stop);
            }
        }
        throw new ModelException(ModelException.Kind.CONNECTION,
                "reply ended without done:true after " + text.length() + " characters");
    }

    ObjectNode body(List<Message> messages, List<ToolSpec> tools) {
        ObjectNode body = Json.object().put("model", model).put("stream", true);
        if (think != null) body.put("think", think);
        body.put("truncate", false).put("shift", false);   // too long: fail loudly, don't drop the start of the conversation
        ObjectNode options = body.putObject("options");
        if (numCtx > 0) options.put("num_ctx", numCtx);           // 0 = don't send it: the server's default
        if (seed != null) options.put("seed", seed);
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
