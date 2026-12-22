package harness.hooks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HooksTest {
    static Hooks hooks(String json, List<String> log) {
        return Hooks.from(Json.parse(json), Path.of("").toAbsolutePath(), log::add);
    }

    @Test
    void exitTwoBlocksWithStderrAsTheReason(@TempDir Path dir) {
        List<String> log = new ArrayList<>();
        Hooks h = hooks("{\"pre_tool\":[{\"match\":\"edit_file\",\"command\":\"grep -q secret && { echo no secrets >&2; exit 2; }; exit 0\"}]}", log);
        Hooks.Outcome o = h.run("pre_tool", "edit_file", Json.object().put("path", "secret.txt"), dir);
        assertTrue(o.blocked());
        assertEquals("no secrets", o.reason());
        assertFalse(h.run("pre_tool", "edit_file", Json.object().put("path", "a.txt"), dir).blocked());
        assertFalse(h.run("pre_tool", "read_file", Json.object().put("path", "secret.txt"), dir).blocked());  // no match
    }

    @Test
    void otherExitCodesAreLoggedNotBlocking(@TempDir Path dir) {
        List<String> log = new ArrayList<>();
        Hooks h = hooks("{\"stop\":[{\"command\":\"echo broken >&2; exit 1\"}]}", log);
        assertFalse(h.run("stop", null, Json.object(), dir).blocked());
        assertTrue(log.get(0).contains("failed (exit 1), ignored"));
    }

    @Test
    void theEventArrivesAsJsonOnStdin(@TempDir Path dir) {
        Hooks h = hooks("{\"stop\":[{\"command\":\"cat >&2; exit 2\"}]}", new ArrayList<>());
        String reason = h.run("stop", null, Json.object().put("last_message", "done!"), dir).reason();
        assertEquals("done!", Json.parse(reason).path("last_message").asText());
        assertEquals("stop", Json.parse(reason).path("event").asText());
    }

    @Test
    void runsInTheCurrentFolderGivenAsAnEmptyPath() {           // Path.of("") is what the loop passes
        Hooks h = hooks("{\"stop\":[{\"command\":\"echo ran >&2; exit 2\"}]}", new ArrayList<>());
        assertEquals("ran", h.run("stop", null, Json.object(), Path.of("")).reason());
    }

    @Test
    void protectConfigScriptBlocksOnlyThePropertiesFile(@TempDir Path dir) {
        Hooks h = hooks("{\"pre_tool\":[{\"match\":\"edit_file|write_file\",\"command\":\"\\\"$HARNESS_DIR/hooks/protect-config.sh\\\"\"}]}", new ArrayList<>());
        assertTrue(h.run("pre_tool", "edit_file", Json.object().put("path", "src/main/resources/library.properties"), dir).blocked());
        assertFalse(h.run("pre_tool", "edit_file", Json.object().put("path", "src/main/java/library/LoanService.java"), dir).blocked());
    }
}
