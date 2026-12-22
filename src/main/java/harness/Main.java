package harness;

import harness.loop.AgentLoop;
import harness.model.ClaudeClient;
import harness.tools.BasicTools;
import harness.model.Json;
import harness.model.Message;
import harness.model.ModelClient;
import harness.model.ModelException;
import harness.model.OllamaClient;
import harness.model.Reply;
import harness.model.RetryingClient;
import harness.model.StreamListener;
import harness.model.ToolCall;
import harness.model.ToolSpec;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** harness chat [--backend ollama|claude] [--retries N] [--tool-demo] "prompt" */
public class Main {
    public static void main(String[] args) {
        Options o = Options.parse(args);
        if (o.command.equals("run")) {
            try {
                new AgentLoop(o.model(), new BasicTools(), new Printer()).run(o.prompt);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return;
        }
        if (!o.command.equals("chat")) {
            System.err.println("usage: harness chat|run [options] \"prompt\"");
            System.exit(2);
        }
        try {
            ModelClient model = o.model();
            List<ToolSpec> tools = o.toolDemo ? List.of(readFileSpec()) : List.of();
            long start = System.nanoTime();
            Reply reply = model.chat(List.of(Message.user(o.prompt)), tools, new Printer());
            for (ToolCall call : reply.toolCalls()) {
                System.out.println("tool_call: " + call.name() + " " + call.args());
            }
            System.out.printf("%n[%d tokens in, %d out, %.1f s, stop: %s]%n", reply.usage().inputTokens(),
                    reply.usage().outputTokens(), (System.nanoTime() - start) / 1e9, reply.stopReason());
        } catch (ModelException e) {
            System.err.println("\nmodel error: " + e);
            System.exit(1);
        }
    }

    /** Streams the answer to the terminal; thinking is shown once as a grey marker. */
    static class Printer implements StreamListener {
        boolean thinking;

        public void onThinking(String piece) {
            if (!piece.isEmpty() && !thinking) {
                System.out.println("\033[2m(thinking...)\033[0m");
                thinking = true;
            }
        }

        public void onText(String piece) {
            System.out.print(piece);
            System.out.flush();
        }
    }

    static ToolSpec readFileSpec() {
        return new ToolSpec("read_file", "Read a text file and return its contents.", Json.parse("""
                {"type": "object",
                 "properties": {"path": {"type": "string", "description": "file path, relative to the project"}},
                 "required": ["path"]}"""));
    }

    /** Command-line flags. */
    static class Options {
        String command, prompt, backend = "ollama", modelName, url;
        int retries = 4, numCtx = 16384, timeoutSec = 120;
        boolean toolDemo;

        static Options parse(String[] args) {
            Options o = new Options();
            List<String> rest = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--backend" -> o.backend = args[++i];
                    case "--model" -> o.modelName = args[++i];
                    case "--url" -> o.url = args[++i];
                    case "--retries" -> o.retries = Integer.parseInt(args[++i]);
                    case "--num-ctx" -> o.numCtx = Integer.parseInt(args[++i]);
                    case "--timeout" -> o.timeoutSec = Integer.parseInt(args[++i]);
                    case "--tool-demo" -> o.toolDemo = true;
                    default -> rest.add(args[i]);
                }
            }
            o.command = rest.isEmpty() ? "" : rest.get(0);
            o.prompt = rest.size() > 1 ? rest.get(1) : "";
            return o;
        }

        ModelClient model() {
            Duration timeout = Duration.ofSeconds(timeoutSec);
            ModelClient base;
            if (backend.equals("claude")) {
                String u = url != null ? url : "https://api.anthropic.com";
                if (!u.startsWith("http://127.0.0.1") && System.getenv("HARNESS_ALLOW_CLAUDE") == null) {
                    throw new IllegalStateException("Claude backend: set HARNESS_ALLOW_CLAUDE=1 to call the real API");
                }
                base = new ClaudeClient(URI.create(u), System.getenv("ANTHROPIC_API_KEY"),
                        modelName != null ? modelName : "claude-sonnet-5", 8192, timeout);
            } else {
                String u = url != null ? url : "http://" + System.getenv().getOrDefault("OLLAMA_HOST", "127.0.0.1:11434");
                base = new OllamaClient(URI.create(u), modelName != null ? modelName : "qwen3:14b", numCtx, timeout);
            }
            return new RetryingClient(base, retries, Duration.ofSeconds(1), msg -> System.err.println("\n" + msg));
        }
    }
}
