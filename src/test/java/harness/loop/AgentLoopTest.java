package harness.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import harness.model.ModelClient;
import harness.model.ModelException;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.model.Usage;
import harness.sandbox.ProcessRunner;
import harness.sandbox.Workspace;
import harness.tools.ToolRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The loop against a scripted fake model: no GPU, no network. */
class AgentLoopTest {
    static Reply toolReply(String name, String argsJson) {
        return new Reply("", List.of(new ToolCall("c1", name, Json.parse(argsJson))), new Usage(1000, 50), "tool_use");
    }

    static Result run(ModelClient model, Limits limits) {
        ToolRegistry tools;
        try {
            tools = ToolRegistry.standard(new Workspace(Path.of("")), new ProcessRunner(Duration.ofSeconds(5), 5, 5));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return new AgentLoop(model, tools, limits, StreamListener.NONE, s -> {}).run("task");
    }

    @Test
    void doneWhenTheModelAnswersWithoutTools() {
        Result r = run((m, t, l) -> new Reply("all good", List.of(), new Usage(100, 10), "end"), new Limits(5, 10_000));
        assertEquals(StopReason.DONE, r.stopReason());
        assertEquals("all good", r.finalText());
    }

    @Test
    void stopsAtMaxTurns() {
        Result r = run((m, t, l) -> toolReply("list_files", "{\"dir\":\".\"}"), new Limits(3, 1_000_000));
        assertEquals(StopReason.MAX_TURNS, r.stopReason());
        assertEquals(3, r.turns());
    }

    @Test
    void stopsAtTokenBudget() {
        Result r = run((m, t, l) -> toolReply("list_files", "{\"dir\":\".\"}"), new Limits(100, 2_500));
        assertEquals(StopReason.BUDGET, r.stopReason());
        assertEquals(3, r.turns());                     // 1,050 tokens per turn: 3 turns = 3,150 >= 2,500
    }

    @Test
    void toolErrorGoesBackToTheModel() {
        List<String> seen = new ArrayList<>();
        Result r = run((m, t, l) -> {
            if (m.size() == 2) return toolReply("read_file", "{\"path\":\"no/such/file.txt\"}");
            seen.add(m.get(m.size() - 1).text());
            return new Reply("recovered", List.of(), new Usage(10, 1), "end");
        }, new Limits(5, 10_000));
        assertEquals(StopReason.DONE, r.stopReason());
        assertEquals(1, r.toolErrors());
        assertTrue(seen.get(0).startsWith("ERROR: no such file or directory"));
    }

    @Test
    void modelFailureIsAnErrorStop() {
        Result r = run((m, t, l) -> { throw new ModelException(ModelException.Kind.CONNECTION, "down"); },
                new Limits(5, 10_000));
        assertEquals(StopReason.ERROR, r.stopReason());
        assertEquals("CONNECTION: down", r.detail());
    }
}
