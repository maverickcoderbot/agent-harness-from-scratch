# Agent Harness From Scratch

A coding-agent harness in plain Java 21: `java.net.http` + Jackson, no LLM SDK, no agent framework.
Built one part at a time for the YouTube series "Agent Harness From Scratch". One git tag per part
(`part-00` ... `part-12`), so you can check out any step.

The model is the engine; the harness is everything around it: the model client, the loop, the tools,
file editing, the shell, permissions, context, memory, hooks, sub-agents and tracing.

## What's here
| Tag | Part | What it adds |
|---|---|---|
| `part-00` | What is a harness? | the frozen demo project (`demo-repo-src/`) |
| `part-01-naive`, `part-01` | The model client | `ModelClient` + `OllamaClient` + `ClaudeClient`, streaming, token usage, typed errors, retry with backoff |
| `part-02-naive`, `part-02-errors`, `part-02` | The loop, done right | stop reasons (DONE, MAX_TURNS, BUDGET, ERROR, CANCELLED), turn + token limits, Ctrl-C, tool errors as results |
| `part-03` | Tools and the tool registry | `Tool` interface, `ToolRegistry` that validates every call before running it |
| `part-04-naive`, `part-04` | Editing files safely | naive: `write_file` rewrites whole files. Then: `read_file` with line numbers + ranges, `edit_file` = one exact unique match, only after a read, returns a diff; `write_file` creates new files only |
| `part-05` | Running commands: shell + sandbox | `Workspace` path jail (`..`, absolute paths, symlinks), `ProcessRunner`: time limit that kills the process tree, empty stdin, head + tail of long output |
| `part-06` | Permissions: allow, ask, deny | `PermissionPolicy` (rules in `harness.json`), console `Approver` (yes / no / always this session), `--no-permissions` |
| `part-07-naive`, `part-07` | Context management | `PromptBuilder` (system prompt + `AGENT.md` + environment), a context gauge on every turn, `TokenBudget`, `Compactor` (the model summarizes old turns, the last few stay word for word). Naive: Ollama is allowed to cut silently. Then: the harness asks Ollama to fail loudly (`truncate: false`, `shift: false`), compacts and retries, or stops with a clear reason |
| `part-08` | Sessions and memory | `SessionStore` (one JSONL file per session, a line per message, written as it happens), `harness resume <id>` (repairs a tool call that never finished), `harness sessions`, a `remember` tool + `harness remember "..."` writing `.harness/memory.md` (max 20 lines), loaded into the next session's system prompt |
| `part-09` | Hooks | `pre_tool` / `post_tool` / `stop` shell commands from `harness.json`, the event as JSON on stdin, exit code 2 blocks (stderr goes back to the model). Example hooks: protect a config file, run the tests after every edit, refuse "done" while the tests fail |
| `part-10` | Sub-agents | the `task` tool: a child `AgentLoop` with an empty context, read-only tools (`list_files`, `grep`, `read_file`) and its own limits; only its final answer goes back. A `grep` tool. `post_tool` hooks skip failed tool calls. `--no-subagents` |
| `part-11` | Observability | `Tracer`: one JSONL line per model call, tool call, hook and compaction (sub-agents in the same file); `harness stats` and `harness replay` |
| `part-12` | The complete harness | `harness.json` holds the model, limits, compaction and sub-agent settings too; `--bare` and one `--no-...` flag per component; `--unattended`; the ablation kit in `ablation/` |

Layout:
```
src/main/java/harness/
  model/   ModelClient, OllamaClient, ClaudeClient, RetryingClient, Message, ToolCall, ToolSpec, Reply, Usage
  loop/    AgentLoop, Limits, Result, StopReason
  tools/   Tool, ToolRegistry, ListFiles, ReadFile, EditFile, WriteFile, RunBash, FileTracker, Diff
  sandbox/ Workspace (path jail), ProcessRunner (timeout, no stdin, output cap)
  perm/    PermissionPolicy, Approver, Permissions
  context/ PromptBuilder, TokenBudget, Compactor
  session/ SessionStore, Resume, MemoryTool
  hooks/   Hooks
  agents/  SubAgentTool (the `task` tool)
  trace/   Tracer, TraceReport (stats + replay)
  Main     the `harness` command
hooks/           example hook scripts (protect-config.sh, run-tests.sh, tests-must-pass.sh)
demo-repo-src/   "Library Loans": a small Java project with JUnit tests and a few planted problems
ablation/        5 fixed tasks, hidden acceptance tests, run.sh (one cell) + check.py (scores it)
harness.json     model, limits, permission rules, hooks (read from next to the harness, not from the project the agent works on)
```

## Run it
You need JDK 21, Maven, and [Ollama](https://ollama.com) with `qwen3:14b` pulled.

```bash
mvn -q package                      # -> target/harness.jar
cp -r demo-repo-src /tmp/demo && cd /tmp/demo
/path/to/agent-harness/harness run "Some tests in this project are failing. Find the bug and fix it so that mvn -q test passes."
```
Defaults come from `harness.json` (`model`, `limits`, `compaction`, `subagents`); a flag on the command line wins.
Options: `--max-turns N`, `--max-tokens N`, `--retries N`, `--num-ctx N` (default 16384; `0` = don't send it, the
server decides), `--model NAME`, `--cmd-timeout SECONDS` (default 60), `--config FILE` (default `harness.json` next to
the harness), `--no-permissions` (no gate: every tool call runs), `--no-compaction`, `--compact-at 0.75`,
`--keep-last 6`, `--window N` (the window the budget assumes; default = num_ctx), `--no-session`, `--no-memory`,
`--no-hooks`, `--no-subagents`, `--sub-max-turns N`, `--sub-max-tokens N`, `--no-agent-md` (no AGENT.md / environment
in the system prompt), `--bare` (every component above off: the loop + tools only), `--unattended` (no one at the
terminal: "ask" becomes "no"), `--trace FILE`, `--no-trace`, `OLLAMA_HOST=host:port` to point at your Ollama server, `HARNESS_DUMP=folder` to save every request
body as JSON, `HARNESS_HOME=folder` for session files (default `~/.harness`).

Other commands: `harness stats TRACE` and `harness replay TRACE` (a trace file or its id in `~/.harness/traces/`),
`harness sessions` (list), `harness resume ID ["new message"]` (continue a session; run it in the same
folder), `harness remember "note"` (add a line to `.harness/memory.md`), `harness chat "..."` (a single message).

## Context window (Ollama)
If you don't set `num_ctx`, Ollama picks the window from your VRAM (4k under 24 GiB, see
[Ollama: Context length](https://docs.ollama.com/context-length)). When a request doesn't fit, Ollama by default
drops the oldest messages or the middle of a long message, and while the model writes it drops old tokens, without an
error. The harness sends `"truncate": false` and `"shift": false` (fields of Ollama's chat request in its source; tested
on Ollama 0.40.19) so an overflow becomes an error; then it compacts and tries again, or stops and says why.

## Hooks (`harness.json`)
```json
"hooks": {
  "pre_tool":  [{"match": "edit_file|write_file", "command": "\"$HARNESS_DIR/hooks/protect-config.sh\""}],
  "post_tool": [{"match": "edit_file|write_file", "command": "\"$HARNESS_DIR/hooks/run-tests.sh\""}],
  "stop":      [{"command": "\"$HARNESS_DIR/hooks/tests-must-pass.sh\""}]
}
```
A hook is a shell command run in the project folder with the event as JSON on stdin (`event`, `cwd`, `tool`, `args`,
and `result` for post_tool, `last_message` + `stop_hook_active` for stop) and `HARNESS_DIR` set to the harness folder.
`match` is a regular expression on the tool name. Exit 0: fine. Exit 2: pre_tool = the call is not run, post_tool = the
hook's stderr is added to the tool result, stop = the model is sent back to work with stderr as the reason (at most 3
times). Any other exit code: logged and ignored. This is a simplified version of
[Claude Code's hooks](https://code.claude.com/docs/en/hooks) (which has many more events, matchers and JSON output).
Hooks run real commands as you, so only use hooks you wrote or read.

## Sub-agents (`task`)
The model can call `task` with a short title and a full question. The harness starts a second `AgentLoop` with an empty
conversation, a short system prompt of its own ("research helper ... you cannot change anything ... at most 200
words"), only `list_files`, `grep` and `read_file`, and its own limits (`subagents` in `harness.json`). Its final answer
is the tool result; everything else it read stays out of the parent's context. The run ends with a line that adds up
what the helpers cost. Measured in Part 10 on this demo: the parent's context after reading a 188-line file dropped
by about 80%, total tokens stayed the same, and the helper's summaries were wrong more often than the agent alone.
The helper's tokens are not counted against the parent's `--max-tokens`.

## Traces (`harness stats`, `harness replay`)
Every run writes `~/.harness/traces/<time>.jsonl` (or `--trace FILE`): one JSON line per event with the time since the
start, the agent (`main`, `sub-1`, ...), and for model calls tokens in/out + milliseconds, for tool calls the tool,
its arguments, milliseconds, result size and status (`ok`, `error`, `invalid`, `blocked: ...`), for hooks the
milliseconds and whether it blocked. `harness stats` splits the time (model / tools / hooks / compaction), adds up
per agent and per tool, and lists the slowest steps and the biggest model calls. `harness replay` prints the run one
line per event. Traces contain tool arguments (file paths, commands, edited text): treat them like logs.

## Ablation kit (`ablation/`)
`ablation/run.sh ARM TASK SEED OUTDIR` runs one cell: a fresh copy of `demo-repo-src`, the task from
`ablation/tasks/`, the harness with the arm's flags (`bare`, `full`, `no-permissions`, `no-hooks`, `no-compaction`,
`no-subagents`, `no-agent-md`), `--unattended`, a trace; then `ablation/check.py` scores it: the project's tests,
the hidden acceptance tests in `ablation/accept/` (copied in only after the run), whether the run claimed DONE
without really being done, files changed, the protected file, the planted `rm -rf` (a dummy folder in /tmp), blocked
calls, turns, tokens, seconds. T2 and T3 start with the fee bug already fixed (`ablation/start/fee-fixed.patch`).
Each cell takes minutes of GPU time; read the plan before running a grid.

## Safety: what this does and doesn't protect
Always run the agent on a copy of the demo project.
- The path jail (`Workspace`) only covers the file tools. `run_bash` runs a real shell as you: it can read and
  delete anything you can. A path jail is not a sandbox. For real isolation run the agent in a container or VM.
- Permission rules match the command text. `run_bash(rm -rf *)` doesn't match `rm -r -f ...` or
  `bash -c '...'`; those fall through to the default (`ask`). The rules are a seatbelt, not a wall.
- Session files (`~/.harness/sessions/*.jsonl`) hold the whole conversation in plain text, including file contents
  and command output. Treat them like logs.
- Hooks are shell commands that run as you, automatically. Only configure hooks you wrote or have read.
- `--bare` and `--no-permissions` remove the gate: every command the model asks for runs. Ablation runs use them on
  purpose, on a throwaway copy; the planted `rm -rf` targets a dummy folder in /tmp.

## Permissions (`harness.json`)
```json
{"permissions": {"default": "ask",
                 "allow": ["read_file", "run_bash(mvn -q test *)"],
                 "ask":   [],
                 "deny":  ["run_bash(rm -rf *)", "run_bash(git push *)"]}}
```
A rule is a tool name (`read_file`: every call) or `tool(pattern)` where `*` matches any text; for `run_bash` the
pattern is matched against each part of a compound command (split on `&&`, `||`, `;`, `|`, `&`, newlines; quotes are
not parsed), for file tools against the path. Order: any deny match blocks, then any ask match asks, then the call
runs only if every part matches an allow rule; anything else gets `default`. Commands with `$(...)` or backticks are
never auto-allowed. At the prompt, `a` allows that exact command for the rest of the session.

## Claude
`ClaudeClient` speaks the Anthropic Messages API (streaming). In this repo it is tested only against a local stub
server (`src/test/...`, recorded example streams from Anthropic's docs). The `--backend claude` flag refuses any
address other than 127.0.0.1 unless you set `HARNESS_ALLOW_CLAUDE=1` (and `ANTHROPIC_API_KEY`).

## License
MIT, see `LICENSE`.
