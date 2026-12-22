package harness;

import harness.model.Json;
import harness.model.ModelClient;
import harness.model.OllamaClient;
import harness.model.Reply;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.model.ToolSpec;
import harness.model.Message;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** harness chat [--tool-demo] "prompt" : one message to the model, answer streamed to the terminal. */
public class Main {
    public static void main(String[] args) throws Exception {
        List<String> rest = new ArrayList<>(List.of(args));
        String command = rest.remove(0);
        boolean toolDemo = rest.remove("--tool-demo");
        if (!command.equals("chat")) throw new IllegalArgumentException("usage: harness chat [--tool-demo] \"prompt\"");

        String host = System.getenv().getOrDefault("OLLAMA_HOST", "127.0.0.1:11434");
        ModelClient model = new OllamaClient(URI.create("http://" + host), "qwen3:14b", 16384);

        List<ToolSpec> tools = toolDemo ? List.of(readFileSpec()) : List.of();
        long start = System.nanoTime();
        Reply reply = model.chat(List.of(Message.user(rest.get(0))), tools, new StreamListener() {
            boolean thinking;
            public void onThinking(String piece) {
                if (!piece.isEmpty() && !thinking) { System.out.print("\033[2m(thinking...)\033[0m\n"); thinking = true; }
            }
            public void onText(String piece) { System.out.print(piece); System.out.flush(); }
        });
        for (ToolCall call : reply.toolCalls()) {
            System.out.println("tool_call: " + call.name() + " " + call.args());
        }
        System.out.printf("%n[%d tokens in, %d out, %.1f s, stop: %s]%n", reply.usage().inputTokens(),
                reply.usage().outputTokens(), (System.nanoTime() - start) / 1e9, reply.stopReason());
    }

    static ToolSpec readFileSpec() {
        return new ToolSpec("read_file", "Read a text file and return its contents.", Json.parse("""
                {"type": "object",
                 "properties": {"path": {"type": "string", "description": "file path, relative to the project"}},
                 "required": ["path"]}"""));
    }
}
