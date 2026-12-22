package harness.model;

import java.util.List;

/** One message in the conversation. The same shape for every backend. */
public record Message(String role, String text, List<ToolCall> toolCalls,
                      String toolCallId, String toolName) {

    public static Message system(String text) { return new Message("system", text, List.of(), null, null); }
    public static Message user(String text) { return new Message("user", text, List.of(), null, null); }

    public static Message assistant(String text, List<ToolCall> calls) {
        return new Message("assistant", text, calls, null, null);
    }

    public static Message toolResult(ToolCall call, String result) {
        return new Message("tool", result, List.of(), call.id(), call.name());
    }
}
