package harness.model;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/** Wraps any ModelClient: on a retryable error, wait (1 s, 2 s, 4 s, ...) and try again. */
public class RetryingClient implements ModelClient {
    private final ModelClient inner;
    private final int maxRetries;
    private final Duration firstWait;
    private final Consumer<String> log;

    public RetryingClient(ModelClient inner, int maxRetries, Duration firstWait, Consumer<String> log) {
        this.inner = inner;
        this.maxRetries = maxRetries;
        this.firstWait = firstWait;
        this.log = log;
    }

    @Override
    public Reply chat(List<Message> messages, List<ToolSpec> tools, StreamListener listener) throws ModelException {
        for (int attempt = 1; ; attempt++) {
            try {
                return inner.chat(messages, tools, listener);
            } catch (ModelException e) {
                if (!e.retryable() || attempt > maxRetries) throw e;
                if (Thread.currentThread().isInterrupted()) {
                    throw new ModelException(ModelException.Kind.CANCELLED, "cancelled");
                }
                Duration wait = e.retryAfter() != null ? e.retryAfter() : firstWait.multipliedBy(1L << (attempt - 1));
                log.accept("[" + e + " -> retry " + attempt + "/" + maxRetries + " in " + wait.toSeconds() + " s]");
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new ModelException(ModelException.Kind.CANCELLED, "cancelled while waiting to retry");
                }
            }
        }
    }
}
