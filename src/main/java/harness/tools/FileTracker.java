package harness.tools;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Remembers what the model has seen of each file, so edits can require "read it first". */
public class FileTracker {
    private final Map<Path, String> seen = new HashMap<>();

    void saw(Path file, String content) { seen.put(file.toAbsolutePath().normalize(), content); }

    /** null if fine; otherwise why the model must read the file (again) before changing it. */
    String problem(Path file, String current, String shown) {
        String last = seen.get(file.toAbsolutePath().normalize());
        if (last == null) return "you have not read " + shown + " yet. Read it with read_file first, then edit.";
        if (!last.equals(current)) return shown + " changed since you last read it. Read it again, then edit.";
        return null;
    }
}
