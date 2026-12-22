package harness.loop;

/** How far the loop may go: model calls (turns) and total tokens (in + out, summed over all calls). */
public record Limits(int maxTurns, int maxTokens) {}
