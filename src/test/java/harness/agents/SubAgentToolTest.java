package harness.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.loop.AgentLoop;
import harness.loop.Limits;
import harness.loop.Result;
import harness.model.Json;
import harness.model.Message;
import harness.model.ModelClient;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.model.Usage;
import harness.sandbox.Workspace;
import harness.tools.ToolRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The task tool against scripted fake models: the child reads, the parent only sees the summary. */
class SubAgentToolTest {
    static Reply call(String name, String args) {
        return new Reply("", List.of(new ToolCall("c1", name, Json.parse(args))), new Usage(100, 10), "tool_use");
    }

    @Test
    void parentSeesOnlyTheChildsAnswer(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("Fees.java"), "class Fees { int lateFee() { return 25; } }\n".repeat(50));
        Workspace ws = new Workspace(dir);
        List<List<String>> childTools = new ArrayList<>();
        ModelClient child = (m, t, l) -> {
            childTools.add(t.stream().map(s -> s.name()).toList());
            return m.size() == 2 ? call("read_file", "{\"path\":\"Fees.java\"}")
                    : new Reply("late fees: Fees.lateFee, line 1", List.of(), new Usage(3000, 20), "end");
        };
        SubAgentTool task = new SubAgentTool(() -> new AgentLoop(child, ToolRegistry.readOnly(ws), new Limits(5, 100_000),
                StreamListener.NONE, s -> {}).withSystem(SubAgentTool.SYSTEM), s -> {});
        List<Message> parentSaw = new ArrayList<>();
        ModelClient parent = (m, t, l) -> {
            if (m.size() == 2) return call("task", "{\"description\":\"find fees\",\"prompt\":\"where are late fees?\"}");
            parentSaw.addAll(m);
            return new Reply("FeeCalculator", List.of(), new Usage(200, 5), "end");
        };
        ToolRegistry tools = ToolRegistry.readOnly(ws).with(task);
        Result r = new AgentLoop(parent, tools, new Limits(5, 100_000), StreamListener.NONE, s -> {}).run("q");
        assertEquals("FeeCalculator", r.finalText());
        assertEquals(4, parentSaw.size());                               // system, task, task call, its result
        assertEquals("late fees: Fees.lateFee, line 1", parentSaw.get(3).text());
        assertFalse(parentSaw.stream().anyMatch(msg -> msg.text().contains("class Fees")));   // the file stayed in the child
        assertEquals(List.of("list_files", "grep", "read_file"), childTools.get(0));        // read-only, no task tool
        assertEquals(1, task.runs().size());
        assertEquals(3130, task.tokens());                               // 100+10 + 3000+20: counted apart from the parent
    }

    @Test
    void aChildThatFailsSaysSo(@TempDir Path dir) throws Exception {
        Workspace ws = new Workspace(dir);
        ModelClient looping = (m, t, l) -> call("list_files", "{\"dir\":\".\"}");
        SubAgentTool task = new SubAgentTool(() -> new AgentLoop(looping, ToolRegistry.readOnly(ws), new Limits(2, 100_000),
                StreamListener.NONE, s -> {}), s -> {});
        String out = task.run(Json.parse("{\"description\":\"x\",\"prompt\":\"y\"}"), ws);
        assertTrue(out.startsWith("The helper stopped before it finished (MAX_TURNS"), out);
    }
}
