package harness.loop;

/** Why the loop ended. Exactly one of these, always. */
public enum StopReason { DONE, MAX_TURNS, BUDGET, ERROR, CANCELLED }
