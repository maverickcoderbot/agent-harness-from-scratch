package harness.sandbox;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs one shell command: no stdin, a time limit, and only the head and tail of long output. */
public final class ProcessRunner {
    private final Duration timeout;
    private final int head, tail;
    static final int MAX_LINE = 300;

    public ProcessRunner(Duration timeout, int head, int tail) {
        this.timeout = timeout;
        this.head = head;
        this.tail = tail;
    }

    public String run(String cmd, Path dir) throws Exception {
        Process p = new ProcessBuilder("bash", "-c", cmd).directory(dir.toFile()).redirectErrorStream(true)
                .redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")))   // nothing to wait for on stdin
                .start();
        Collector out = new Collector();
        Thread reader = Thread.ofVirtual().start(() -> out.readAll(p));
        boolean finished;
        try {
            finished = p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {                     // Ctrl-C: stop the command too
            killTree(p);
            throw e;
        }
        if (!finished) killTree(p);
        reader.join(2000);
        String end = finished ? (p.exitValue() == 0 ? "" : "[exit code " + p.exitValue() + "]")
                : "[timed out after " + timeout.toSeconds() + " s: the command and its child processes were killed]";
        return out.render(end);
    }

    static void killTree(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    /** Keeps the first `head` lines, the last `tail` lines, and counts the rest. */
    private final class Collector {
        final List<String> first = new ArrayList<>();
        final ArrayDeque<String> last = new ArrayDeque<>();
        long total;

        void readAll(Process p) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String line; (line = r.readLine()) != null; ) {
                    if (line.length() > MAX_LINE) line = line.substring(0, MAX_LINE) + " [line cut]";
                    synchronized (this) {
                        total++;
                        if (first.size() < head) first.add(line);
                        else { last.add(line); if (last.size() > tail) last.removeFirst(); }
                    }
                }
            } catch (Exception ignored) { }                     // pipe closed when the process is killed
        }

        synchronized String render(String end) {
            StringBuilder s = new StringBuilder();
            first.forEach(l -> s.append(l).append('\n'));
            long cut = total - first.size() - last.size();
            if (cut > 0) s.append(String.format("... [%,d lines cut: showing the first %d and the last %d of %,d lines] ...%n",
                    cut, first.size(), last.size(), total));
            last.forEach(l -> s.append(l).append('\n'));
            if (total == 0) s.append("(no output)\n");
            return (s + end).strip();
        }
    }
}
