package harness.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import harness.model.Message;
import harness.model.ToolCall;
import harness.sandbox.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionTest {
    static final ToolCall TEST = new ToolCall("call_0", "run_bash", Json.parse("{\"cmd\":\"mvn -q test\"}"));

    @Test
    void everyMessageIsOnDiskAndLoadsBack(@TempDir Path dir) throws Exception {
        SessionStore store = new SessionStore(dir);
        SessionStore.Writer w = store.create("fix it", dir);
        w.message(Message.system("sys"));
        w.message(Message.user("fix it"));
        w.message(Message.assistant("", List.of(TEST)));
        SessionStore.Session s = store.load(w.id);              // as if the process died right here
        assertEquals("fix it", s.task());
        assertEquals(3, s.messages().size());
        assertEquals("mvn -q test", s.messages().get(2).toolCalls().get(0).args().path("cmd").asText());
    }

    @Test
    void compactedLineReplacesWhatCameBefore(@TempDir Path dir) throws Exception {
        SessionStore store = new SessionStore(dir);
        SessionStore.Writer w = store.create("t", dir);
        for (int i = 0; i < 5; i++) w.message(Message.user("m" + i));
        w.compacted(List.of(Message.system("sys"), Message.user("t + summary")));
        w.message(Message.assistant("ok", List.of()));
        assertEquals(List.of("sys", "t + summary", "ok"), store.load(w.id).messages().stream().map(Message::text).toList());
    }

    @Test
    void resumeAnswersTheCallThatWasRunningWhenItDied() {
        List<Message> m = new java.util.ArrayList<>(List.of(Message.system("old"), Message.user("fix it"),
                Message.assistant("", List.of(TEST))));
        List<Message> added = Resume.repair(m, "new system prompt", null);
        assertEquals("new system prompt", m.get(0).text());
        assertEquals(1, added.size());
        assertEquals("call_0", added.get(0).toolCallId());
        assertTrue(added.get(0).text().startsWith("ERROR: no result."));
        assertFalse(Resume.finished(m));
    }

    @Test
    void memoryIsSmallAndGoesIntoThePrompt(@TempDir Path dir) throws Exception {
        Workspace ws = new Workspace(dir);
        MemoryTool mem = new MemoryTool();
        assertEquals("", MemoryTool.block(dir));
        mem.run(Json.parse("{\"note\":\"Run the tests with: mvn -q test\"}"), ws);
        assertEquals("# Memory (notes saved in earlier sessions with remember)\n- Run the tests with: mvn -q test", MemoryTool.block(dir));
        assertThrows(IllegalArgumentException.class, () -> mem.run(Json.parse("{\"note\":\"" + "x".repeat(201) + "\"}"), ws));
        for (int i = 1; i < 20; i++) mem.run(Json.parse("{\"note\":\"fact " + i + "\"}"), ws);
        assertThrows(IllegalStateException.class, () -> mem.run(Json.parse("{\"note\":\"one too many\"}"), ws));
        assertEquals(20, Files.readAllLines(dir.resolve(MemoryTool.FILE)).size());
    }
}
