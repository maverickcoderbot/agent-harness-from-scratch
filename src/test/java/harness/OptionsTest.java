package harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OptionsTest {
    @Test
    void harnessJsonGivesDefaultsAndFlagsWin(@TempDir Path dir) throws Exception {
        Path cfg = dir.resolve("harness.json");
        Files.writeString(cfg, "{\"model\":{\"num_ctx\":8192},\"limits\":{\"max_turns\":12,\"max_tokens\":5000}}");
        Main.Options o = Main.Options.parse(new String[] {"run", "--config", cfg.toString(), "--max-turns", "7", "task"});
        assertEquals(8192, o.numCtx);              // from the file
        assertEquals(5000, o.maxTokens);           // from the file
        assertEquals(7, o.maxTurns);               // the flag wins
        assertEquals("task", o.prompt);
    }

    @Test
    void bareTurnsEveryComponentOff() {
        Main.Options o = Main.Options.parseOnly(new String[] {"run", "--bare", "x"});
        assertTrue(o.noPermissions && o.noHooks && o.noCompaction && o.noSession && o.noMemory && o.noSubagents && o.noAgentMd);
    }
}
