package harness.loop;

import harness.model.Message;
import harness.model.ModelClient;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.tools.BasicTools;
import java.util.ArrayList;
import java.util.List;

/** Video 1's loop: ask the model, run the tools it wants, feed results back, repeat. */
public class AgentLoop {
    static final String SYSTEM = """
            You are a coding assistant working in the current project directory. \
            Use the tools to list, read, and edit files and run commands to complete \
            the user's task. Make the smallest change that works. When the task is \
            done and tests pass, stop and say what you did.""";

    private final ModelClient model;
    private final BasicTools tools;
    private final StreamListener out;

    public AgentLoop(ModelClient model, BasicTools tools, StreamListener out) {
        this.model = model;
        this.tools = tools;
        this.out = out;
    }

    public void run(String task) throws Exception {
        List<Message> messages = new ArrayList<>(List.of(Message.system(SYSTEM), Message.user(task)));
        for (int turn = 1; turn <= 25; turn++) {
            Reply reply = model.chat(messages, tools.specs(), out);
            messages.add(Message.assistant(reply.text(), reply.toolCalls()));
            if (!reply.wantsTools()) return;                       // no tool calls -> done
            for (ToolCall call : reply.toolCalls()) {
                System.out.println("  -> " + call.name() + " " + call.args());
                messages.add(Message.toolResult(call, runSafely(call)));
            }
        }
        System.out.println("Stopped: hit max iterations.");
    }

    /** A failing tool must not kill the agent: the error goes back to the model as the tool's result. */
    String runSafely(ToolCall call) {
        try {
            return tools.run(call);
        } catch (Exception e) {
            return "ERROR: " + e;
        }
    }
}
