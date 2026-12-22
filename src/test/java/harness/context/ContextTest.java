package harness.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import harness.model.Message;
import harness.model.Reply;
import harness.model.ToolCall;
import harness.model.Usage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContextTest {
    static List<Message> conversation(int rounds) {
        List<Message> m = new ArrayList<>(List.of(Message.system("sys"), Message.user("fix the bug")));
        for (int i = 0; i < rounds; i++) {
            ToolCall c = new ToolCall("c" + i, "read_file", Json.parse("{\"path\":\"F" + i + ".java\"}"));
            m.add(Message.assistant("", List.of(c)));
            m.add(Message.toolResult(c, "x".repeat(5000)));
        }
        return m;
    }

    @Test
    void compactionKeepsSystemTaskAndTheLastMessages() throws Exception {
        List<String> asked = new ArrayList<>();
        Compactor c = new Compactor((msgs, tools, l) -> {
            asked.add(msgs.get(1).text());
            return new Reply("- read F0..F3", List.of(), new Usage(900, 40), "end");
        }, 4);
        Compactor.Outcome o = c.compact(conversation(5));       // 2 + 10 messages
        assertEquals("sys", o.messages().get(0).text());
        assertTrue(o.messages().get(1).text().startsWith("fix the bug"));
        assertTrue(o.messages().get(1).text().contains("- read F0..F3"));
        assertEquals("assistant", o.messages().get(2).role());     // kept part starts with a tool call, not a lone result
        assertEquals(6, o.messages().size());                       // system, task+summary, 2 calls + 2 results
        assertEquals(6, o.summarized());
        assertTrue(asked.get(0).contains("[... cut]"));            // long results are cut in the summary request
    }

    @Test
    void nothingToCompactInAShortConversation() throws Exception {
        Compactor c = new Compactor((m, t, l) -> { throw new AssertionError("no call"); }, 6);
        assertNull(c.compact(conversation(2)));
    }

    @Test
    void budgetEstimatesTheNextPrompt() {
        TokenBudget b = new TokenBudget(8192, 0.75);
        assertEquals(1000 + 3000, b.nextPrompt(1000, 9000));
        assertTrue(b.nearLimit(6144));
        assertEquals("context 4,096 / 8,192 (50%)", b.gauge(4096));
    }

    @Test
    void promptBuilderAddsAgentMdAndEnvironment(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("AGENT.md"), "Run the tests with: mvn -q test");
        String s = new PromptBuilder(dir).with("# Memory\n- note").build();
        assertTrue(s.contains("# Project notes (AGENT.md)\nRun the tests with: mvn -q test"));
        assertTrue(s.contains("- project folder: " + dir.getFileName()));
        assertTrue(s.endsWith("# Memory\n- note"));
    }
}
