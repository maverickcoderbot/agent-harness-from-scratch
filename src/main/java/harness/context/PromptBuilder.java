package harness.context;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** The system prompt = fixed instructions + the project's AGENT.md + a few facts about the environment. */
public final class PromptBuilder {
    static final String BASE = """
            You are a coding assistant working in the current project directory. \
            Use the tools to list, read, and edit files and run commands to complete \
            the user's task. Make the smallest change that works. When the task is \
            done and tests pass, stop and say what you did.""";
    static final int MAX_NOTES_CHARS = 4_000;               // a context file that grows forever costs every turn

    private final Path root;
    private String extra = "";
    private boolean notes = true;

    public PromptBuilder(Path root) { this.root = root; }

    /** Another block to append (Part 8: the memory file). */
    public PromptBuilder with(String block) {
        extra += block.isBlank() ? "" : "\n\n" + block;
        return this;
    }

    /** Part 12 ablation: the fixed instructions only, no AGENT.md and no environment block. */
    public PromptBuilder withoutProjectNotes() {
        notes = false;
        return this;
    }

    public String build() {
        StringBuilder s = new StringBuilder(BASE);
        if (!notes) return s.append(extra).toString();
        String notes = read(root.resolve("AGENT.md"));
        if (!notes.isBlank()) s.append("\n\n# Project notes (AGENT.md)\n").append(notes.strip());
        s.append("\n\n# Environment\n")
                .append("- project folder: ").append(root.toAbsolutePath().normalize().getFileName()).append('\n')
                .append("- OS: ").append(System.getProperty("os.name")).append('\n')
                .append("- date: ").append(LocalDate.now());
        return s.append(extra).toString();
    }

    static String read(Path file) {
        try {
            String t = Files.readString(file);
            return t.length() > MAX_NOTES_CHARS ? t.substring(0, MAX_NOTES_CHARS) + "\n[AGENT.md cut here]" : t;
        } catch (IOException e) {
            return "";
        }
    }
}
