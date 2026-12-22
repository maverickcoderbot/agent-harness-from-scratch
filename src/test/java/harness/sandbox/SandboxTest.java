package harness.sandbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Part 5: the path jail and the process runner. */
class SandboxTest {
    @TempDir Path tmp;

    Workspace project() throws Exception {
        Files.createDirectories(tmp.resolve("project/src"));
        Files.writeString(tmp.resolve("secret.txt"), "not yours");
        return new Workspace(tmp.resolve("project"));
    }

    @Test
    void pathsInsideTheProjectAreFine() throws Exception {
        Workspace ws = project();
        assertEquals(ws.root().resolve("src/A.java"), ws.resolve("src/../src/A.java"));
    }

    @Test
    void dotDotAndAbsolutePathsAreRefused() throws Exception {
        Workspace ws = project();
        var e = assertThrows(SecurityException.class, () -> ws.resolve("../secret.txt"));
        assertEquals("../secret.txt is outside the project folder. Only files inside the project can be read or changed.",
                e.getMessage());
        assertThrows(SecurityException.class, () -> ws.resolve(tmp.resolve("secret.txt").toString()));
    }

    @Test
    void symlinksThatLeadOutAreRefused() throws Exception {
        Workspace ws = project();
        Files.createSymbolicLink(ws.root().resolve("src/link"), tmp);
        var e = assertThrows(SecurityException.class, () -> ws.resolve("src/link/secret.txt"));
        assertTrue(e.getMessage().contains("through a symbolic link"), e.getMessage());
    }

    @Test
    void longOutputKeepsHeadAndTail() throws Exception {
        String out = new ProcessRunner(Duration.ofSeconds(10), 2, 2).run("seq 1 1000", tmp);
        assertEquals("1\n2\n... [996 lines cut: showing the first 2 and the last 2 of 1,000 lines] ...\n999\n1000", out);
    }

    @Test
    void hangingCommandsAreKilled() throws Exception {
        long t = System.nanoTime();
        String out = new ProcessRunner(Duration.ofSeconds(1), 5, 5).run("echo start; sleep 30", tmp);
        assertTrue((System.nanoTime() - t) / 1e9 < 5);
        assertEquals("start\n[timed out after 1 s: the command and its child processes were killed]", out);
    }

    @Test
    void stdinIsEmptySoPromptsDoNotHang() throws Exception {
        String out = new ProcessRunner(Duration.ofSeconds(5), 5, 5)
                .run("read -r -p 'Overwrite? ' a; echo \"answer=[$a]\"", tmp);
        assertEquals("answer=[]", out);   // read got end-of-input at once
    }
}
