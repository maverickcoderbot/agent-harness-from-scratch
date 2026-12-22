package harness.model;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

/** A fake model server on 127.0.0.1: replays canned responses in order and records every request. */
class StubServer implements AutoCloseable {
    record Canned(int status, String body, Map<String, String> headers) {}
    record Seen(String path, Map<String, List<String>> headers, String body) {}

    final Deque<Canned> responses = new ConcurrentLinkedDeque<>();
    final List<Seen> requests = new ArrayList<>();
    private final HttpServer server;

    StubServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            requests.add(new Seen(ex.getRequestURI().getPath(), Map.copyOf(ex.getRequestHeaders()),
                    new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Canned c = responses.poll();
            byte[] bytes = c.body().getBytes(StandardCharsets.UTF_8);
            c.headers().forEach((k, v) -> ex.getResponseHeaders().add(k, v));
            ex.sendResponseHeaders(c.status(), bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        });
        server.start();
    }

    StubServer reply(int status, String body, Map<String, String> headers) {
        responses.add(new Canned(status, body, headers));
        return this;
    }

    URI uri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
