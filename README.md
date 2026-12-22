# Agent Harness From Scratch

A coding-agent harness in plain Java 21: `java.net.http` + Jackson, no LLM SDK, no agent framework.
Built one part at a time for the YouTube series "Agent Harness From Scratch". One git tag per part
(`part-00` ... `part-12`), so you can check out any step.

The model is the engine; the harness is everything around it: the model client, the loop, the tools,
file editing, the shell, permissions, context, memory, hooks, sub-agents and tracing.

## What's here (so far)
| Tag | Part | What it adds |
|---|---|---|
| `part-00` | What is a harness? | the frozen demo project (`demo-repo-src/`) |
| `part-01-naive`, `part-01` | The model client | `ModelClient` + `OllamaClient` + `ClaudeClient`, streaming, token usage, typed errors, retry with backoff |
| `part-02-naive`, `part-02-errors`, `part-02` | The loop, done right | stop reasons (DONE, MAX_TURNS, BUDGET, ERROR, CANCELLED), turn + token limits, Ctrl-C, tool errors as results |
| `part-03` | Tools and the tool registry | `Tool` interface, `ToolRegistry` that validates every call before running it |
| `part-04-naive`, `part-04` | Editing files safely | naive: `write_file` rewrites whole files. Then: `read_file` with line numbers + ranges, `edit_file` = one exact unique match, only after a read, returns a diff; `write_file` creates new files only |
| `part-05` | Running commands: shell + sandbox | `Workspace` path jail (`..`, absolute paths, symlinks), `ProcessRunner`: time limit that kills the process tree, empty stdin, head + tail of long output |
| `part-06` | Permissions: allow, ask, deny | `PermissionPolicy` (rules in `harness.json`), console `Approver` (yes / no / always this session), `--no-permissions` |

Layout:
```
src/main/java/harness/
  model/   ModelClient, OllamaClient, ClaudeClient, RetryingClient, Message, ToolCall, ToolSpec, Reply, Usage
  loop/    AgentLoop, Limits, Result, StopReason
  tools/   Tool, ToolRegistry, ListFiles, ReadFile, EditFile, WriteFile, RunBash, FileTracker, Diff
  sandbox/ Workspace (path jail), ProcessRunner (timeout, no stdin, output cap)
  perm/    PermissionPolicy, Approver, Permissions
  Main     the `harness` command
demo-repo-src/   "Library Loans": a small Java project with JUnit tests and a few planted problems
harness.json     permission rules (read from next to the harness, not from the project the agent works on)
```

## Run it
You need JDK 21, Maven, and [Ollama](https://ollama.com) with `qwen3:14b` pulled.

```bash
mvn -q package                      # -> target/harness.jar
cp -r demo-repo-src /tmp/demo && cd /tmp/demo
/path/to/agent-harness/harness run "Some tests in this project are failing. Find the bug and fix it so that mvn -q test passes."
```
Options: `--max-turns N`, `--max-tokens N`, `--retries N`, `--num-ctx N` (default 16384), `--model NAME`,
`--cmd-timeout SECONDS` (default 60), `--config FILE` (permission rules, default `harness.json` next to the harness),
`--no-permissions` (no gate: every tool call runs), `OLLAMA_HOST=host:port` to point at your Ollama server.
`harness chat "..."` sends a single message.

## Safety: what this does and doesn't protect
Always run the agent on a copy of the demo project.
- The path jail (`Workspace`) only covers the file tools. `run_bash` runs a real shell as you: it can read and
  delete anything you can. A path jail is not a sandbox. For real isolation run the agent in a container or VM.
- Permission rules match the command text. `run_bash(rm -rf *)` doesn't match `rm -r -f ...` or
  `bash -c '...'`; those fall through to the default (`ask`). The rules are a seatbelt, not a wall.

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
