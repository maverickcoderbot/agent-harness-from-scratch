package harness;

import harness.agents.SubAgentTool;
import harness.context.Compactor;
import harness.context.PromptBuilder;
import harness.context.TokenBudget;
import harness.loop.AgentLoop;
import harness.loop.Limits;
import harness.loop.Result;
import harness.loop.StopReason;
import sun.misc.Signal;
import harness.model.ClaudeClient;
import harness.hooks.Hooks;
import harness.perm.Approver;
import harness.session.MemoryTool;
import harness.session.Resume;
import harness.session.SessionStore;
import harness.trace.TraceReport;
import harness.trace.Tracer;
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
        switch (o.command) {
            case "run", "resume" -> System.exit(agent(o));
            case "remember" -> {                                   // the person writes memory, not the model
                try {
                    System.out.println(new MemoryTool().run(Json.object().put("note", o.prompt), new Workspace(Path.of(""))));
                    System.exit(0);
                } catch (Exception e) {
                    System.err.println("not saved: " + e.getMessage());
                    System.exit(1);
                }
            }
            case "stats", "replay" -> {                            // read a trace back
                try {
                    Path f = o.traceFile(o.prompt);
                    System.out.print(o.command.equals("stats") ? TraceReport.stats(f) : TraceReport.replay(f));
                    System.exit(0);
                } catch (IOException e) {
                    System.err.println("cannot read trace: " + e.getMessage());
                    System.exit(1);
                }
            }
            case "sessions" -> {
                try {
                    o.sessions().list().forEach(System.out::println);
                } catch (IOException e) {
                    System.err.println(e.getMessage());
                }
                System.exit(0);
            }
            default -> { }
        }
        if (!o.command.equals("chat")) {
            System.err.println("usage: harness run [options] \"task\" | resume ID [\"message\"] | sessions | remember \"note\" | stats TRACE | replay TRACE | chat \"prompt\"");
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

    /** run: a new session. resume: load one, repair it, go on. Returns the exit code. */
    static int agent(Options o) {
        Printer printer = new Printer();
        Path here = Path.of("");
        ToolRegistry tools = o.tools();
        TokenBudget budget = o.window() > 0 ? new TokenBudget(o.window(), o.compactAt) : null;
        Tracer trace = o.noTrace ? Tracer.NONE : Tracer.to(o.traceFile(null));
        SubAgentTool sub = o.noSubagents ? null : new SubAgentTool(n -> new AgentLoop(o.model(),
                ToolRegistry.readOnly(o.workspace()), new Limits(o.subTurns, o.subTokens), StreamListener.NONE,
                line -> printer.log("   | " + line)).withSystem(SubAgentTool.SYSTEM).withContext(budget, o.compactor(budget))
                .withTracer(trace.child("sub-" + n)), printer::log);
        if (sub != null) tools.with(sub);
        AgentLoop loop = new AgentLoop(o.model(), tools, new Limits(o.maxTurns, o.maxTokens), printer,
                line -> printer.log(line));
        loop.withTracer(trace);
        if (trace.file() != null) printer.log("[trace -> " + tilde(trace.file()) + "]");
        if (!o.noPermissions) loop.withPermissions(new Permissions(o.policy(), new Approver(o.unattended)));
        if (!o.noHooks) loop.withHooks(Hooks.from(o.config().path("hooks"), Options.installDir(), line -> printer.log(line)));
        String memory = o.noMemory ? "" : MemoryTool.block(here);
        PromptBuilder prompt = new PromptBuilder(here).with(memory);
        String system = (o.noAgentMd ? prompt.withoutProjectNotes() : prompt).build();
        loop.withSystem(system);
        if (!memory.isEmpty()) {
            printer.log(String.format("[memory: %d lines, %,d characters from %s]", memory.lines().count() - 1,
                    memory.length(), MemoryTool.FILE));
        }
        loop.withContext(budget, o.compactor(budget));
        printer.log(String.format("[system prompt: %,d characters | num_ctx %s | compaction %s]", system.length(),
                o.numCtx > 0 ? String.format("%,d", o.numCtx) : "not sent (server default)",
                o.noCompaction || budget == null ? "off" : "at " + Math.round(o.compactAt * 100) + "%, keep last " + o.keepLast));
        Signal.handle(new Signal("INT"), sig -> {
            if (printer.ctrlC++ > 0) System.exit(130);           // second Ctrl-C: quit now
            System.err.println("\n[Ctrl-C: stopping after the current step. Press again to quit now.]");
            loop.cancel();
        });
        SessionStore store = o.sessions();
        Result result;
        if (o.command.equals("run")) {
            if (!o.noSession) {
                SessionStore.Writer w = store.create(o.prompt, here);
                printer.log("[session " + w.id + " -> " + tilde(w.file()) + "]");
                loop.withSession(w);
            }
            trace.start(o.prompt, o.settings());
            result = loop.run(o.prompt);
        } else {
            SessionStore.Session s;
            try {
                s = store.load(o.prompt);
            } catch (IOException e) {
                System.err.println(e.getMessage());
                return 2;
            }
            if (!s.cwd().equals(here.toAbsolutePath().normalize().toString())) {
                System.err.println("session " + s.id() + " was started in " + tilde(Path.of(s.cwd())) + ": cd there first");
                return 2;
            }
            if (Resume.finished(s.messages()) && o.message == null) {
                System.err.println("session " + s.id() + " already ended with an answer. Add a message: harness resume " + s.id() + " \"...\"");
                return 2;
            }
            int loaded = s.messages().size();
            List<Message> added = Resume.repair(s.messages(), system, o.message);
            SessionStore.Writer w = store.append(s.id());
            w.event("resume", loaded + " messages loaded");
            added.forEach(w::message);
            long notRun = added.stream().filter(m -> m.role().equals("tool")).count();
            printer.log(String.format("[resumed session %s: %d messages loaded%s]", s.id(), loaded,
                    notRun > 0 ? ", " + notRun + " unfinished tool call(s) marked as not run" : ""));
            result = loop.withSession(w).resume(s.messages());
        }
        System.out.println("\n" + result.summary());
        if (sub != null && !sub.runs().isEmpty()) {
            System.out.printf("[sub-agents: %d run(s), %d turns, %,d tokens | parent + sub-agents: %,d tokens]%n",
                    sub.runs().size(), sub.runs().stream().mapToInt(Result::turns).sum(), sub.tokens(),
                    result.tokensIn() + result.tokensOut() + sub.tokens());
        }
        return result.stopReason() == StopReason.DONE ? 0 : 1;
    }

    /** Paths on screen: the home folder as ~. */
    static String tilde(Path p) {
        String home = System.getProperty("user.home");
        String s = p.toAbsolutePath().normalize().toString();
        return s.startsWith(home) ? "~" + s.substring(home.length()) : s;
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
        boolean toolDemo, noPermissions, noCompaction, noSession, noMemory, noHooks, noSubagents, noTrace, noAgentMd, unattended;
        String trace;
        int subTurns = 15, subTokens = 100_000;
        String message;
        double compactAt = 0.75;
        int keepLast = 6, window = -1;
        String config;
        String descriptions = "precise";
        Integer seed;

        /** Defaults from harness.json first, then the command line (a later flag wins). */
        static Options parse(String[] args) {
            Options first = parseOnly(args);
            List<String> all = new ArrayList<>();
            if (List.of("run", "resume").contains(first.command)) all.addAll(first.configDefaults());
            all.addAll(List.of(args));
            return parseOnly(all.toArray(String[]::new));
        }

        /** "model", "limits", "compaction", "subagents" blocks of harness.json as flags. Missing = built-in default. */
        List<String> configDefaults() {
            com.fasterxml.jackson.databind.JsonNode c = config();
            List<String> f = new ArrayList<>();
            String[][] map = {{"model", "name", "--model"}, {"model", "num_ctx", "--num-ctx"}, {"model", "backend", "--backend"},
                    {"limits", "max_turns", "--max-turns"}, {"limits", "max_tokens", "--max-tokens"},
                    {"limits", "cmd_timeout_seconds", "--cmd-timeout"}, {"compaction", "at", "--compact-at"},
                    {"compaction", "keep_last", "--keep-last"}, {"subagents", "max_turns", "--sub-max-turns"},
                    {"subagents", "max_tokens", "--sub-max-tokens"}};
            for (String[] m : map) {
                com.fasterxml.jackson.databind.JsonNode v = c.path(m[0]).path(m[1]);
                if (!v.isMissingNode()) { f.add(m[2]); f.add(v.asText()); }
            }
            return f;
        }

        static Options parseOnly(String[] args) {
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
                    case "--no-session" -> o.noSession = true;
                    case "--no-memory" -> o.noMemory = true;
                    case "--no-hooks" -> o.noHooks = true;
                    case "--no-subagents" -> o.noSubagents = true;
                    case "--no-trace" -> o.noTrace = true;
                    case "--no-agent-md" -> o.noAgentMd = true;
                    case "--unattended" -> o.unattended = true;
                    case "--bare" -> {                     // Part 12 ablation: the loop + tools, every other component off
                        o.noPermissions = o.noHooks = o.noCompaction = o.noSession = o.noMemory = o.noSubagents = o.noAgentMd = true;
                    }
                    case "--trace" -> o.trace = args[++i];
                    case "--sub-max-turns" -> o.subTurns = Integer.parseInt(args[++i]);
                    case "--sub-max-tokens" -> o.subTokens = Integer.parseInt(args[++i]);
                    default -> rest.add(args[i]);
                }
            }
            o.command = rest.isEmpty() ? "" : rest.get(0);
            o.prompt = rest.size() > 1 ? rest.get(1) : "";            // run: the task; resume: the session id
            o.message = rest.size() > 2 ? rest.get(2) : null;         // resume: an optional new message
            return o;
        }

        /** Rules from harness.json: --config FILE, else the one next to the harness (outside the agent's folder). */
        PermissionPolicy policy() { return PermissionPolicy.from(config().path("permissions")); }

        /** harness.json: --config FILE, else the one next to the harness (outside the agent's folder). */
        com.fasterxml.jackson.databind.JsonNode config() {
            Path file = config != null ? Path.of(config) : installDir().resolve("harness.json");
            try {
                return Json.parse(java.nio.file.Files.readString(file));
            } catch (IOException e) {
                throw new IllegalStateException("cannot read " + file + ": " + e.getMessage());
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

        /** --trace FILE, else $HARNESS_HOME/traces/<start time>.jsonl. Reading (stats/replay): a path or a trace id. */
        Path traceFile(String given) {
            Path dir = Path.of(System.getenv().getOrDefault("HARNESS_HOME", System.getProperty("user.home") + "/.harness"), "traces");
            if (given != null && !given.isEmpty()) return java.nio.file.Files.exists(Path.of(given)) ? Path.of(given) : dir.resolve(given + ".jsonl");
            if (trace != null) return Path.of(trace);
            return dir.resolve(java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".jsonl");
        }

        /** What this run was started with, for the trace header. */
        String settings() {
            return String.format("model %s | num_ctx %d | max %d turns, %,d tokens | permissions %s | hooks %s | compaction %s | "
                    + "sub-agents %s | memory %s | AGENT.md %s", modelName != null ? modelName : "qwen3:14b", numCtx, maxTurns, maxTokens,
                    !noPermissions, !noHooks, !noCompaction, !noSubagents, !noMemory, !noAgentMd);
        }

        /** Session files: $HARNESS_HOME/sessions, default ~/.harness/sessions (outside the project). */
        SessionStore sessions() {
            String home = System.getenv().getOrDefault("HARNESS_HOME", System.getProperty("user.home") + "/.harness");
            return new SessionStore(Path.of(home, "sessions"));
        }

        /** The folder you start the harness in: every tool path stays inside it. */
        Workspace workspace() {
            try {
                return new Workspace(Path.of(""));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        Compactor compactor(TokenBudget budget) {
            return noCompaction || budget == null ? null : new Compactor(summarizer(), keepLast);
        }

        ToolRegistry tools() {
            Workspace ws = workspace();
            ProcessRunner runner = new ProcessRunner(Duration.ofSeconds(cmdTimeout), 60, 60);
            ToolRegistry r = ToolRegistry.standard(ws, runner);
            if (descriptions.equals("vague")) r = r.vague();
            return noMemory ? r : r.with(new MemoryTool());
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
