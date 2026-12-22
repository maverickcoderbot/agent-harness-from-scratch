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

Layout:
```
src/main/java/harness/
  model/   ModelClient, OllamaClient, ClaudeClient, RetryingClient, Message, ToolCall, ToolSpec, Reply, Usage
  loop/    AgentLoop, Limits, Result, StopReason
  tools/   Tool, ToolRegistry, ListFiles, ReadFile, EditFile, RunBash
  Main     the `harness` command
demo-repo-src/   "Library Loans": a small Java project with JUnit tests and a few planted problems
```

## Run it
You need JDK 21, Maven, and [Ollama](https://ollama.com) with `qwen3:14b` pulled.

```bash
mvn -q package                      # -> target/harness.jar
cp -r demo-repo-src /tmp/demo && cd /tmp/demo
/path/to/agent-harness/harness run "Some tests in this project are failing. Find the bug and fix it so that mvn -q test passes."
```
Options: `--max-turns N`, `--max-tokens N`, `--retries N`, `--num-ctx N` (default 16384), `--model NAME`,
`OLLAMA_HOST=host:port` to point at your Ollama server. `harness chat "..."` sends a single message.

Always run the agent on a copy of the demo project: it edits files and runs shell commands
(there is no sandbox or permission check yet; those come in Parts 5 and 6).

## Claude
`ClaudeClient` speaks the Anthropic Messages API (streaming). In this repo it is tested only against a local stub
server (`src/test/...`, recorded example streams from Anthropic's docs). The `--backend claude` flag refuses any
address other than 127.0.0.1 unless you set `HARNESS_ALLOW_CLAUDE=1` (and `ANTHROPIC_API_KEY`).

## License
MIT, see `LICENSE`.
