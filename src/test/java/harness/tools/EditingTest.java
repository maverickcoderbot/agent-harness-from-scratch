package harness.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import harness.model.Json;
import harness.model.ToolCall;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Part 4: line numbers, read-before-edit, diffs, write_file for new files only. */
class EditingTest {
    @TempDir Path dir;
    ToolRegistry tools;

    String call(String name, String args) {
        if (tools == null) tools = ToolRegistry.standard(dir);   // @TempDir is set after field initialisers
        return tools.call(new ToolCall("c1", name, Json.parse(args))).text();
    }

    @Test
    void readShowsLineNumbersAndRanges() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "one\ntwo\nthree\n");
        assertEquals("     1\tone\n     2\ttwo\n     3\tthree\n", call("read_file", "{\"path\":\"a.txt\"}"));
        assertEquals("     2\ttwo\n(lines 2-2 of 3; use offset and limit to read more)\n",
                call("read_file", "{\"path\":\"a.txt\",\"offset\":2,\"limit\":1}"));
    }

    @Test
    void editWithoutReadingIsRefused() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "x = 1;\n");
        assertEquals("ERROR: IllegalStateException: you have not read a.txt yet. Read it with read_file first, then edit.",
                call("edit_file", "{\"path\":\"a.txt\",\"old\":\"x = 1;\",\"new\":\"x = 2;\"}"));
        assertEquals("x = 1;\n", Files.readString(dir.resolve("a.txt")));
    }

    @Test
    void editAfterTheFileChangedIsRefused() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "x = 1;\n");
        call("read_file", "{\"path\":\"a.txt\"}");
        Files.writeString(dir.resolve("a.txt"), "x = 1;\ny = 2;\n");
        assertTrue(call("edit_file", "{\"path\":\"a.txt\",\"old\":\"x = 1;\",\"new\":\"x = 2;\"}")
                .contains("a.txt changed since you last read it. Read it again, then edit."));
    }

    @Test
    void editReturnsADiff() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "a\nb\nc\nd\ne\n");
        call("read_file", "{\"path\":\"a.txt\"}");
        assertEquals("ok: edited a.txt\n--- a/a.txt\n+++ b/a.txt\n@@ -1,5 +1,5 @@\n a\n b\n-c\n+C\n d\n e\n",
                call("edit_file", "{\"path\":\"a.txt\",\"old\":\"c\\n\",\"new\":\"C\\n\"}"));
        assertEquals("a\nb\nC\nd\ne\n", Files.readString(dir.resolve("a.txt")));
    }

    @Test
    void replaceAllChangesEveryOccurrenceOnlyWhenAsked() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "q = x;\nfoo\nq = x;\n");
        call("read_file", "{\"path\":\"a.txt\"}");
        String r = call("edit_file", "{\"path\":\"a.txt\",\"old\":\"q = x;\",\"new\":\"q = y;\",\"replace_all\":true}");
        assertTrue(r.startsWith("ok: edited a.txt (2 places)\n"), r);
        assertEquals("q = y;\nfoo\nq = y;\n", Files.readString(dir.resolve("a.txt")));
    }

    @Test
    void diffShowsSeparateHunksForChangesFarApart() {
        String before = "a\nb\nc\nd\ne\nf\ng\nh\ni\nj\n", after = "A\nb\nc\nd\ne\nf\ng\nh\ni\nJ\n";
        assertEquals("--- a/x\n+++ b/x\n@@ -1,3 +1,3 @@\n-a\n+A\n b\n c\n@@ -8,3 +8,3 @@\n h\n i\n-j\n+J\n",
                Diff.of("x", before, after));
    }

    @Test
    void lineNumbersInOldGetAHint() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "x = 1;\n");
        call("read_file", "{\"path\":\"a.txt\"}");
        assertTrue(call("edit_file", "{\"path\":\"a.txt\",\"old\":\"     1\\tx = 1;\",\"new\":\"x = 2;\"}")
                .endsWith("Leave out the line numbers that read_file adds."));
    }

    @Test
    void writeFileOnlyCreatesNewFiles() throws Exception {
        Files.writeString(dir.resolve("a.txt"), "keep me\n");
        assertEquals("ERROR: IllegalStateException: a.txt already exists. write_file only creates new files; "
                + "use edit_file to change it.", call("write_file", "{\"path\":\"a.txt\",\"content\":\"gone\"}"));
        assertEquals("ok: created b/new.txt (2 lines)", call("write_file", "{\"path\":\"b/new.txt\",\"content\":\"1\\n2\\n\"}"));
    }
}
