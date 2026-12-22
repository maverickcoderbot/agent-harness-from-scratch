package harness.session;

import harness.model.Message;
import harness.model.ToolCall;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Makes a loaded conversation safe to continue. Returns the messages it added (so they go into the file too). */
public final class Resume {
    static final String NOT_RUN = "ERROR: no result. The harness stopped (crashed or was killed) while this call was "
            + "running, so it may or may not have happened. Check the current state before you run it again.";

    private Resume() {}

    public static List<Message> repair(List<Message> messages, String currentSystemPrompt, String newUserMessage) {
        messages.set(0, Message.system(currentSystemPrompt));     // AGENT.md or memory may have changed since
        List<Message> added = new ArrayList<>();
        for (ToolCall call : unanswered(messages)) added.add(Message.toolResult(call, NOT_RUN));
        if (newUserMessage != null && !newUserMessage.isBlank()) added.add(Message.user(newUserMessage));
        messages.addAll(added);
        return added;
    }

    /** Tool calls in the last assistant message that have no result after them. */
    static List<ToolCall> unanswered(List<Message> messages) {
        int last = -1;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).role().equals("assistant")) { last = i; break; }
        }
        if (last < 0) return List.of();
        Set<String> answered = new HashSet<>();
        for (Message m : messages.subList(last + 1, messages.size())) {
            if (m.toolCallId() != null) answered.add(m.toolCallId());
        }
        return messages.get(last).toolCalls().stream().filter(c -> !answered.contains(c.id())).toList();
    }

    /** Did the conversation end with a final answer (nothing left to do without a new message)? */
    public static boolean finished(List<Message> messages) {
        Message m = messages.get(messages.size() - 1);
        return m.role().equals("assistant") && m.toolCalls().isEmpty();
    }
}
