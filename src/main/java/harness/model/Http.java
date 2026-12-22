package harness.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Iterator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The plumbing both backends share: POST JSON, read the answer line by line, turn failures into ModelException. */
final class Http {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    private Http() {}

    /** POSTs and returns the response lines (close the stream to hang up). Non-2xx statuses become typed errors. */
    static Stream<String> postLines(URI uri, String json, Duration timeout, String... headers) throws ModelException {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        for (int i = 0; i < headers.length; i += 2) b.header(headers[i], headers[i + 1]);
        HttpResponse<Stream<String>> resp;
        try {
            resp = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofLines());
        } catch (HttpTimeoutException e) {
            throw new ModelException(ModelException.Kind.TIMEOUT, "no response within " + timeout.toSeconds() + " s");
        } catch (ConnectException e) {
            throw new ModelException(ModelException.Kind.CONNECTION, "cannot connect to " + uri.getAuthority());
        } catch (IOException e) {
            throw new ModelException(ModelException.Kind.CONNECTION, "connection to " + uri.getAuthority() + " failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException(ModelException.Kind.CANCELLED, "cancelled");
        }
        int status = resp.statusCode();
        if (status / 100 != 2) {
            String body = resp.body().collect(Collectors.joining("\n"));
            Duration retryAfter = resp.headers().firstValue("retry-after")
                    .map(s -> Duration.ofSeconds(Long.parseLong(s.trim()))).orElse(null);
            throw new ModelException(ModelException.kindOf(status), "HTTP " + status + ": " + body, retryAfter);
        }
        return resp.body();
    }

    private static int dumped;

    /** HARNESS_DUMP=folder: save every request body as request-N.json, to see exactly what is sent. */
    static void dump(String json) {
        String dir = System.getenv("HARNESS_DUMP");
        if (dir == null) return;
        try {
            java.nio.file.Path d = java.nio.file.Files.createDirectories(java.nio.file.Path.of(dir));
            java.nio.file.Files.writeString(d.resolve(String.format("request-%02d.json", ++dumped)), json);
        } catch (IOException e) {
            System.err.println("HARNESS_DUMP: " + e.getMessage());
        }
    }

    /** Next line, or null at the end; a dropped connection becomes a CONNECTION error, Ctrl-C a CANCELLED one. */
    static String next(Iterator<String> lines) throws ModelException {
        if (Thread.interrupted()) throw new ModelException(ModelException.Kind.CANCELLED, "cancelled");
        try {
            return lines.hasNext() ? lines.next() : null;
        } catch (UncheckedIOException e) {
            if (Thread.currentThread().isInterrupted() || String.valueOf(e.getMessage()).contains("nterrupt")) {
                throw new ModelException(ModelException.Kind.CANCELLED, "cancelled");
            }
            throw new ModelException(ModelException.Kind.CONNECTION, "connection lost in the middle of the reply");
        }
    }
}
