package harness.model;

/** Tokens the backend reports: what we sent (input) and what it wrote (output). */
public record Usage(int inputTokens, int outputTokens) {}
