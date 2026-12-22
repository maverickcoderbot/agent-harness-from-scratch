package harness.context;

/**
 * How full the context window is. The backend tells us the real size of the last prompt (input tokens);
 * for what we added since (the reply, tool results) we only have characters, so we estimate.
 */
public record TokenBudget(int window, double compactAt) {
    static final int CHARS_PER_TOKEN = 3;                   // rough and on the safe side for code

    public static int estimate(String text) { return text.length() / CHARS_PER_TOKEN; }

    /** The next prompt = the last one (measured) + everything appended to the conversation since (estimated). */
    public int nextPrompt(int lastInputTokens, int charsAddedSince) {
        return lastInputTokens + charsAddedSince / CHARS_PER_TOKEN;
    }

    public boolean nearLimit(int nextPromptTokens) { return nextPromptTokens >= window * compactAt; }

    public String gauge(int tokens) {
        return String.format("context %,d / %,d (%d%%)", tokens, window, Math.round(100.0 * tokens / window));
    }
}
