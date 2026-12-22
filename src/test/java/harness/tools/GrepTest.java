package harness.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;

import harness.model.Json;
import harness.sandbox.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GrepTest {
    @Test
    void findsLinesWithPathAndLineNumber(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("src"));
        Files.writeString(dir.resolve("src/A.java"), "class A {\n  int lateFee;\n}\n");
        Files.createDirectories(dir.resolve("target"));
        Files.writeString(dir.resolve("target/A.java"), "int lateFee;\n");      // skipped
        Workspace ws = new Workspace(dir);
        assertEquals("src/A.java:2: int lateFee;", new Grep().run(Json.parse("{\"pattern\":\"lateFee\"}"), ws));
        assertEquals("no matches for nope", new Grep().run(Json.parse("{\"pattern\":\"nope\"}"), ws));
    }
}
