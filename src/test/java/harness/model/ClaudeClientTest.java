package harness.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** ClaudeClient against a stub on 127.0.0.1 replaying recorded streams. The real API is never called. */
class ClaudeClientTest {
    static String sse(String name) throws Exception {
        return Files.readString(Path.of("src/test/resources/anthropic", name));
    }

    static ClaudeClient client(StubServer stub) {
        return new ClaudeClient(stub.uri(), "test-key", "claude-test", 1024, Duration.ofSeconds(5));
    }

    static final ToolSpec WEATHER = new ToolSpec("get_weather", "Get the weather",
            Json.parse("{\"type\":\"object\",\"properties\":{\"location\":{\"type\":\"string\"}}}"));

    @Test
    void streamsTextAndReadsUsage() throws Exception {
        try (StubServer stub = new StubServer().reply(200, sse("text-hello.sse"), Map.of())) {
            List<String> pieces = new ArrayList<>();
            Reply r = client(stub).chat(List.of(Message.user("Hello")), List.of(), pieces::add);
            assertEquals(List.of("Hello", "!"), pieces);
            assertEquals(new Usage(25, 15), r.usage());
            assertEquals("end", r.stopReason());
        }
    }

    @Test
    void assemblesToolCallFromJsonPieces() throws Exception {
        try (StubServer stub = new StubServer().reply(200, sse("tool-use-weather.sse"), Map.of())) {
            Reply r = client(stub).chat(List.of(Message.user("Weather in SF?")), List.of(WEATHER), StreamListener.NONE);
            assertEquals("tool_use", r.stopReason());
            ToolCall call = r.toolCalls().get(0);
            assertEquals("toolu_01T1x1fJ34qAmk2tNTrN7Up6", call.id());
            assertEquals("get_weather", call.name());
            assertEquals("San Francisco, CA", call.args().path("location").asText());
            assertEquals(new Usage(472, 89), r.usage());
        }
    }

    @Test
    void sendsTheRightRequest() throws Exception {
        try (StubServer stub = new StubServer().reply(200, sse("text-hello.sse"), Map.of())) {
            ToolCall call = new ToolCall("toolu_1", "get_weather", Json.parse("{\"location\":\"Paris\"}"));
            client(stub).chat(List.of(Message.system("Be brief."), Message.user("Weather?"),
                    Message.assistant("", List.of(call)), Message.toolResult(call, "22 C")),
                    List.of(WEATHER), StreamListener.NONE);
            StubServer.Seen seen = stub.requests.get(0);
            assertEquals("/v1/messages", seen.path());
            assertEquals(List.of("test-key"), seen.headers().get("X-api-key"));
            assertEquals(List.of(ClaudeClient.API_VERSION), seen.headers().get("Anthropic-version"));
            JsonNode body = Json.parse(seen.body());
            assertEquals("Be brief.", body.path("system").asText());      // system is top-level, not a message
            assertEquals(3, body.path("messages").size());
            JsonNode result = body.path("messages").get(2).path("content").get(0);
            assertEquals("tool_result", result.path("type").asText());
            assertEquals("toolu_1", result.path("tool_use_id").asText());
            assertFalse(body.path("tools").get(0).path("input_schema").isMissingNode());
        }
    }

    @Test
    void overloadedIsRetryableAndRetryAfterIsHonoured() throws Exception {
        String err = "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}";
        try (StubServer stub = new StubServer()
                .reply(529, err, Map.of("retry-after", "1"))
                .reply(200, sse("text-hello.sse"), Map.of())) {
            List<String> log = new ArrayList<>();
            ModelClient retrying = new RetryingClient(client(stub), 3, Duration.ofMillis(10), log::add);
            Reply r = retrying.chat(List.of(Message.user("Hello")), List.of(), StreamListener.NONE);
            assertEquals("end", r.stopReason());
            assertEquals(1, log.size());
            assertEquals("[OVERLOADED: HTTP 529: " + err + " -> retry 1/3 in 1 s]", log.get(0));
        }
    }

    @Test
    void badKeyIsNotRetried() throws Exception {
        String err = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}";
        try (StubServer stub = new StubServer().reply(401, err, Map.of())) {
            ModelClient retrying = new RetryingClient(client(stub), 3, Duration.ofMillis(10), s -> {});
            ModelException e = assertThrows(ModelException.class,
                    () -> retrying.chat(List.of(Message.user("Hi")), List.of(), StreamListener.NONE));
            assertEquals(ModelException.Kind.AUTH, e.kind());
            assertEquals(1, stub.requests.size());
        }
    }
}
