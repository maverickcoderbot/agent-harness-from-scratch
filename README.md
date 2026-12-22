# Agent Harness From Scratch

A coding-agent harness in plain Java 21: java.net.http + Jackson, no LLM SDK, no agent framework.
One git tag per video part (part-00 ... part-12).

- `demo-repo-src/` : the frozen demo project the agent works on (library loans, JUnit tests).
  Every run copies it to a fresh folder in /tmp first.
- `src/main/java/harness/` : the harness, built up part by part.

Build: `mvn -q package` -> `target/harness.jar`. Run: `./harness run "task"` from inside the project the agent should work on.
