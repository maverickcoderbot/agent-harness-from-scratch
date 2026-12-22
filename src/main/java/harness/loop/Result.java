package harness.loop;

/** What one run produced: why it stopped, what it cost, and the model's last words. */
public record Result(StopReason stopReason, String detail, int turns, int tokensIn, int tokensOut,
                     int toolCalls, int toolErrors, int invalidCalls, int blocked, int compactions, long millis, String finalText) {

    public String summary() {
        return String.format("[stop: %s%s | %d turns | %,d tokens (%,d in, %,d out) | %d tool calls, %d errors (%d invalid)%s%s | %.1f s]",
                stopReason, detail.isEmpty() ? "" : " (" + detail + ")", turns, tokensIn + tokensOut,
                tokensIn, tokensOut, toolCalls, toolErrors, invalidCalls, blocked > 0 ? ", " + blocked + " blocked" : "",
                compactions > 0 ? " | " + compactions + " compaction" + (compactions > 1 ? "s" : "") : "", millis / 1000.0);
    }
}
