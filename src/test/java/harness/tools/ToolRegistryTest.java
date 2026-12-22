package harness.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import harness.model.ToolCall;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ToolRegistryTest {
    @TempDir Path dir;

    ToolResult call(String name, String args) {
        return ToolRegistry.standard(dir).call(new ToolCall("c1", name, Json.parse(args)));
    }

    @Test
    void unknownToolListsTheRealOnes() {
        ToolResult r = call("open_file", "{\"path\":\"a.txt\"}");
        assertTrue(r.invalid());
        assertEquals("ERROR (invalid call): there is no tool called 'open_file'. "
                + "Available tools: list_files, read_file, write_file, run_bash.", r.text());
    }

    @Test
    void wrongArgumentNameIsCaughtBeforeRunning() {
        ToolResult r = call("read_file", "{\"file\":\"a.txt\"}");
        assertTrue(r.invalid());
        assertTrue(r.text().startsWith("ERROR (invalid call): read_file: missing required argument 'path'; "
                + "unknown argument 'file'."), r.text());
    }

    @Test
    void wrongTypeIsCaught() {
        ToolResult r = call("read_file", "{\"path\":42}");
        assertTrue(r.text().contains("argument 'path' must be a string"), r.text());
    }

    @Test
    void missingFileIsAnErrorNotAnInvalidCall() {
        ToolResult r = call("read_file", "{\"path\":\"nope.txt\"}");
        assertTrue(r.error());
        assertFalse(r.invalid());
    }

    @Test
    void editMustMatchExactlyOnce() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "x = 1;\nx = 1;\n");
        ToolResult r = new ToolRegistry(dir, new EditFile()).call(new ToolCall("c1", "edit_file",
                Json.parse("{\"path\":\"a.txt\",\"old\":\"x = 1;\",\"new\":\"x = 2;\"}")));
        assertEquals("ERROR: IllegalArgumentException: `old` appears 2 times in a.txt. "
                + "Include more surrounding lines so it appears exactly once.", r.text());
    }

    @Test
    void vagueKeepsTheSchemaButDropsTheWords() {
        var vague = ToolRegistry.standard(dir).vague().specs().get(1);
        assertEquals("Read a file.", vague.description());
        assertTrue(vague.inputSchema().path("properties").path("path").path("description").isMissingNode());
        assertEquals("path", vague.inputSchema().path("required").get(0).asText());
    }
}
