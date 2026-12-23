package harness.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.loop.AgentLoop;
import harness.loop.Limits;
import harness.model.Json;
import harness.model.ModelClient;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.model.Usage;
import harness.sandbox.Workspace;
import harness.tools.ToolRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TracerTest {
    @Test
    void oneEventPerModelCallAndToolCall(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("a.txt"), "hello\n");
        Path file = dir.resolve("trace.jsonl");
        int[] n = {0};
        ModelClient model = (m, t, l) -> n[0]++ == 0
                ? new Reply("", List.of(new ToolCall("c1", "read_file", Json.parse("{\"path\":\"a.txt\"}"))), new Usage(1000, 50), "tool_use")
                : new Reply("done", List.of(), new Usage(1100, 20), "end");
        Tracer trace = Tracer.to(file);
        trace.start("task", "test");
        new AgentLoop(model, ToolRegistry.readOnly(new Workspace(dir)), new Limits(5, 100_000), StreamListener.NONE, s -> {})
                .withTracer(trace).run("task");
        List<String> types = TraceReport.read(file).stream().map(e -> e.path("type").asText()).toList();
        assertEquals(List.of("start", "model", "tool", "model", "end"), types);
        assertEquals(1000, TraceReport.read(file).get(1).path("in").asInt());
        assertEquals("read_file", TraceReport.read(file).get(2).path("tool").asText());
        String stats = TraceReport.stats(file);
        assertTrue(stats.contains("read_file"), stats);
        assertTrue(stats.contains("2,100"), stats);                 // tokens in over both calls
        assertTrue(TraceReport.replay(file).contains("answer (end)"));
    }

    @Test
    void childEventsGoToTheSameFileWithTheirOwnLabel(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("t.jsonl");
        Tracer main = Tracer.to(file);
        main.child("sub-1").model(1, 10, 1, 5, "end", 0);
        main.model(1, 20, 2, 5, "end", 0);
        assertEquals("sub-1", TraceReport.read(file).get(0).path("agent").asText());
        assertEquals("main", TraceReport.read(file).get(1).path("agent").asText());
    }
}
