package harness.loop;

/** What one run produced: why it stopped, what it cost, and the model's last words. */
public record Result(StopReason stopReason, String detail, int turns, int tokensIn, int tokensOut,
                     int toolCalls, int toolErrors, int invalidCalls, long millis, String finalText) {

    public String summary() {
        return String.format("[stop: %s%s | %d turns | %,d tokens (%,d in, %,d out) | %d tool calls, %d errors (%d invalid) | %.1f s]",
                stopReason, detail.isEmpty() ? "" : " (" + detail + ")", turns, tokensIn + tokensOut,
                tokensIn, tokensOut, toolCalls, toolErrors, invalidCalls, millis / 1000.0);
    }
}
