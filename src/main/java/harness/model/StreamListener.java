package harness.model;

/** Receives the answer while it is being written. */
public interface StreamListener {
    void onText(String piece);

    default void onThinking(String piece) {}

    StreamListener NONE = piece -> {};
}
