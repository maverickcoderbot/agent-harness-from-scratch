package harness.model;

import java.time.Duration;

/** Every way a model call can fail, as one typed error. */
public class ModelException extends Exception {
    public enum Kind { CONNECTION, TIMEOUT, RATE_LIMIT, OVERLOADED, SERVER, BAD_REQUEST, AUTH, BAD_RESPONSE, CANCELLED, CONTEXT_FULL }

    private final Kind kind;
    private final Duration retryAfter;

    public ModelException(Kind kind, String message) {
        this(kind, message, null);
    }

    public ModelException(Kind kind, String message, Duration retryAfter) {
        super(message);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() { return kind; }
    public Duration retryAfter() { return retryAfter; }

    /** Worth trying again? Network trouble and busy servers: yes. A bad request or a bad key: no. */
    public boolean retryable() {
        return switch (kind) {
            case CONNECTION, TIMEOUT, RATE_LIMIT, OVERLOADED, SERVER -> true;
            default -> false;
        };
    }

    /** Maps an HTTP status to a kind (shared by both backends). */
    public static Kind kindOf(int status) {
        if (status == 401 || status == 403) return Kind.AUTH;
        if (status == 429) return Kind.RATE_LIMIT;
        if (status == 529 || status == 503) return Kind.OVERLOADED;
        if (status >= 500) return Kind.SERVER;
        return Kind.BAD_REQUEST;
    }

    @Override
    public String toString() {
        return kind + ": " + getMessage();
    }
}
