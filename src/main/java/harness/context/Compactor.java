package harness.context;

import harness.model.Message;
import harness.model.ModelClient;
import harness.model.ModelException;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import java.util.ArrayList;
import java.util.List;

/** When the window is nearly full: the model summarizes the old turns, the last few stay word for word. */
public final class Compactor {
    static final String INSTRUCTIONS = """
            You summarize the earlier part of a coding session for the assistant who will continue it. \
            It will see only your summary and the last few messages. Keep: what the task is, which files \
            were read and the exact code lines that matter (with line numbers), every change made so far, \
            commands run and their results (failing test names and messages), and what is left to do. \
            Short bullet points, under 300 words.""";
    static final int MAX_RESULT_CHARS = 1_500;               // per tool result, in the text we ask it to summarize

    private final ModelClient model;
    private final int keepLast;

    public Compactor(ModelClient model, int keepLast) {
        this.model = model;
        this.keepLast = keepLast;
    }

    public record Outcome(List<Message> messages, int summarized, String summary, int inputTokens, int outputTokens, long millis) {}

    /** messages = [system, task, ...]. Returns null if there is nothing old enough to summarize. */
    public Outcome compact(List<Message> messages) throws ModelException {
        int cut = messages.size() - keepLast;
        while (cut > 2 && !messages.get(cut).role().equals("assistant")) cut--;   // keep tool calls with their results
        if (cut <= 2) return null;
        long start = System.currentTimeMillis();
        Message task = messages.get(1);
        String request = "The task:\n" + task.text() + "\n\nThe conversation so far:\n" + render(messages.subList(2, cut));
        Reply reply = model.chat(List.of(Message.system(INSTRUCTIONS), Message.user(request)), List.of(), StreamListener.NONE);
        String summary = reply.text().strip();
        List<Message> out = new ArrayList<>();
        out.add(messages.get(0));
        out.add(Message.user(task.text() + "\n\n[Summary of the earlier part of this session, written by the harness "
                + "to save space. The messages after it are complete.]\n" + summary));
        out.addAll(messages.subList(cut, messages.size()));
        return new Outcome(out, cut - 2, summary, reply.usage().inputTokens(),
                reply.usage().outputTokens(), System.currentTimeMillis() - start);
    }

    static String render(List<Message> old) {
        StringBuilder s = new StringBuilder();
        for (Message m : old) {
            switch (m.role()) {
                case "assistant" -> {
                    if (!m.text().isBlank()) s.append("ASSISTANT: ").append(m.text().strip()).append('\n');
                    for (ToolCall c : m.toolCalls()) s.append("TOOL CALL: ").append(c.name()).append(' ').append(c.args()).append('\n');
                }
                case "tool" -> s.append("RESULT (").append(m.toolName()).append("): ").append(cut(m.text())).append('\n');
                default -> s.append(m.role().toUpperCase()).append(": ").append(cut(m.text())).append('\n');
            }
        }
        return s.toString();
    }

    static String cut(String t) {
        return t.length() <= MAX_RESULT_CHARS ? t : t.substring(0, MAX_RESULT_CHARS) + " [... cut]";
    }
}
