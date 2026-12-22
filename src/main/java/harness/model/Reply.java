package harness.model;

import java.util.List;

/** One answer from the model. stopReason: "end", "tool_use", "length" (out of tokens) or the backend's raw value. */
public record Reply(String text, List<ToolCall> toolCalls, Usage usage, String stopReason) {
    public boolean wantsTools() {
        return !toolCalls.isEmpty();
    }
}
