package harness;

import harness.context.Compactor;
import harness.context.PromptBuilder;
import harness.context.TokenBudget;
import harness.loop.AgentLoop;
import harness.loop.Limits;
import harness.loop.Result;
import harness.loop.StopReason;
import sun.misc.Signal;
import harness.model.ClaudeClient;
import harness.perm.Approver;
import harness.perm.PermissionPolicy;
import harness.perm.Permissions;
import harness.sandbox.ProcessRunner;
import harness.sandbox.Workspace;
import harness.tools.ToolRegistry;
import java.io.IOException;
import java.nio.file.Path;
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

/** harness chat|run [--backend ollama|claude] [--retries N] [--max-turns N] [--max-tokens N] "prompt" */
public class Main {
    public static void main(String[] args) {
        Options o = Options.parse(args);
        if (o.command.equals("run")) {
            Printer printer = new Printer();
            AgentLoop loop = new AgentLoop(o.model(), o.tools(), new Limits(o.maxTurns, o.maxTokens), printer,
                    line -> printer.log(line));
            if (!o.noPermissions) loop.withPermissions(new Permissions(o.policy(), new Approver()));
            String system = new PromptBuilder(Path.of("")).build();
            loop.withSystem(system);
            TokenBudget budget = o.window() > 0 ? new TokenBudget(o.window(), o.compactAt) : null;
            loop.withContext(budget, o.noCompaction || budget == null ? null : new Compactor(o.summarizer(), o.keepLast));
            printer.log(String.format("[system prompt: %,d characters | num_ctx %s | compaction %s]", system.length(),
                    o.numCtx > 0 ? String.format("%,d", o.numCtx) : "not sent (server default)",
                    o.noCompaction || budget == null ? "off" : "at " + Math.round(o.compactAt * 100) + "%, keep last " + o.keepLast));
            Signal.handle(new Signal("INT"), sig -> {
                if (printer.ctrlC++ > 0) System.exit(130);           // second Ctrl-C: quit now
                System.err.println("\n[Ctrl-C: stopping after the current step. Press again to quit now.]");
                loop.cancel();
            });
            Result result = loop.run(o.prompt);
            System.out.println("\n" + result.summary());
            System.exit(result.stopReason() == StopReason.DONE ? 0 : 1);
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

    /** Streams the answer to the terminal; thinking is shown once per turn as a grey marker. */
    static class Printer implements StreamListener {
        boolean thinking;
        boolean midLine;
        int ctrlC;

        /** Loop status lines, in grey. */
        void log(String line) {
            if (midLine) System.out.println();
            System.out.println("\033[2m" + line + "\033[0m");
            midLine = false;
            thinking = false;
        }

        public void onThinking(String piece) {
            if (!piece.isEmpty() && !thinking) {
                System.out.println("\033[2m(thinking...)\033[0m");
                thinking = true;
            }
        }

        public void onText(String piece) {
            if (!piece.isEmpty()) midLine = !piece.endsWith("\n");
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
        int retries = 4, numCtx = 16384, timeoutSec = 120, maxTurns = 25, maxTokens = 100_000, cmdTimeout = 60;
        boolean toolDemo, noPermissions, noCompaction;
        double compactAt = 0.75;
        int keepLast = 6, window = -1;
        String config;
        String descriptions = "precise";
        Integer seed;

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
                    case "--descriptions" -> o.descriptions = args[++i];
                    case "--seed" -> o.seed = Integer.parseInt(args[++i]);
                    case "--max-turns" -> o.maxTurns = Integer.parseInt(args[++i]);
                    case "--max-tokens" -> o.maxTokens = Integer.parseInt(args[++i]);
                    case "--no-permissions" -> o.noPermissions = true;
                    case "--config" -> o.config = args[++i];
                    case "--cmd-timeout" -> o.cmdTimeout = Integer.parseInt(args[++i]);
                    case "--no-compaction" -> o.noCompaction = true;
                    case "--compact-at" -> o.compactAt = Double.parseDouble(args[++i]);
                    case "--keep-last" -> o.keepLast = Integer.parseInt(args[++i]);
                    case "--window" -> o.window = Integer.parseInt(args[++i]);
                    default -> rest.add(args[i]);
                }
            }
            o.command = rest.isEmpty() ? "" : rest.get(0);
            o.prompt = rest.size() > 1 ? rest.get(1) : "";
            return o;
        }

        /** Rules from harness.json: --config FILE, else the one next to the harness (outside the agent's folder). */
        PermissionPolicy policy() {
            Path file = config != null ? Path.of(config) : installDir().resolve("harness.json");
            try {
                return PermissionPolicy.from(Json.parse(java.nio.file.Files.readString(file)).path("permissions"));
            } catch (IOException e) {
                throw new IllegalStateException("cannot read permission rules from " + file + ": " + e.getMessage());
            }
        }

        static Path installDir() {
            try {
                Path jar = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                return jar.getParent().getParent();               // target/harness.jar -> the repo folder
            } catch (Exception e) {
                return Path.of("");
            }
        }

        ToolRegistry tools() {
            Workspace ws;
            try {
                ws = new Workspace(Path.of(""));               // the folder you start the harness in
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            ProcessRunner runner = new ProcessRunner(Duration.ofSeconds(cmdTimeout), 60, 60);
            ToolRegistry r = ToolRegistry.standard(ws, runner);
            return descriptions.equals("vague") ? r.vague() : r;
        }

        /** The context window the budget works with: --window, else num_ctx (0 = unknown: no gauge, no compaction). */
        int window() { return window >= 0 ? window : numCtx; }

        ModelClient model() { return retrying(base(false)); }

        /** The model that writes compaction summaries: the same one, without thinking. */
        ModelClient summarizer() { return retrying(base(true)); }

        ModelClient retrying(ModelClient base) {
            return new RetryingClient(base, retries, Duration.ofSeconds(1), msg -> System.err.println("\n" + msg));
        }

        ModelClient base(boolean noThinking) {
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
                OllamaClient c = new OllamaClient(URI.create(u), modelName != null ? modelName : "qwen3:14b", numCtx, timeout, seed);
                base = noThinking ? c.withoutThinking() : c;
            }
            return base;
        }
    }
}
