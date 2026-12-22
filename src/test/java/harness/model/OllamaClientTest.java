package harness.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OllamaClientTest {
    static final String TOOL_STREAM = """
            {"model":"qwen3:14b","message":{"role":"assistant","content":"","tool_calls":[{"function":{"name":"read_file","arguments":{"path":"pom.xml"}}}]},"done":false}
            {"model":"qwen3:14b","message":{"role":"assistant","content":""},"done":true,"done_reason":"stop","prompt_eval_count":120,"eval_count":30}
            """;

    @Test
    void readsToolCallsAndUsage() throws Exception {
        try (StubServer stub = new StubServer().reply(200, TOOL_STREAM, Map.of())) {
            OllamaClient c = new OllamaClient(stub.uri(), "qwen3:14b", 8192, Duration.ofSeconds(5));
            Reply r = c.chat(List.of(Message.user("read pom.xml")), List.of(), StreamListener.NONE);
            assertEquals("tool_use", r.stopReason());
            assertEquals("pom.xml", r.toolCalls().get(0).args().path("path").asText());
            assertEquals(new Usage(120, 30), r.usage());
            JsonNode sent = Json.parse(stub.requests.get(0).body());
            assertEquals(8192, sent.path("options").path("num_ctx").asInt());
        }
    }

    @Test
    void tooLongFailsLoudly() throws Exception {
        String err = "{\"error\":\"request (7408 tokens) exceeds the available context size (4096 tokens), try increasing it\"}";
        try (StubServer stub = new StubServer().reply(400, err, Map.of())) {
            OllamaClient c = new OllamaClient(stub.uri(), "qwen3:14b", 4096, Duration.ofSeconds(5));
            ModelException e = assertThrows(ModelException.class,
                    () -> c.chat(List.of(Message.user("x")), List.of(), StreamListener.NONE));
            assertEquals(ModelException.Kind.CONTEXT_FULL, e.kind());
            JsonNode sent = Json.parse(stub.requests.get(0).body());
            assertEquals(false, sent.path("truncate").asBoolean(true));     // don't drop old messages silently
            assertEquals(false, sent.path("shift").asBoolean(true));        // don't drop old tokens while writing
        }
    }

    @Test
    void streamThatStopsEarlyIsAConnectionError() throws Exception {
        String cut = TOOL_STREAM.lines().findFirst().orElseThrow() + "\n";
        try (StubServer stub = new StubServer().reply(200, cut, Map.of())) {
            OllamaClient c = new OllamaClient(stub.uri(), "qwen3:14b", 8192, Duration.ofSeconds(5));
            ModelException e = assertThrows(ModelException.class,
                    () -> c.chat(List.of(Message.user("x")), List.of(), StreamListener.NONE));
            assertEquals(ModelException.Kind.CONNECTION, e.kind());
        }
    }

    @Test
    void nobodyListeningIsAConnectionError() {
        OllamaClient c = new OllamaClient(URI.create("http://127.0.0.1:9"), "qwen3:14b", 8192, Duration.ofSeconds(5));
        ModelException e = assertThrows(ModelException.class,
                () -> c.chat(List.of(Message.user("x")), List.of(), StreamListener.NONE));
        assertEquals(ModelException.Kind.CONNECTION, e.kind());
    }
}
