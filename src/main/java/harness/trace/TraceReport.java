package harness.trace;

import com.fasterxml.jackson.databind.JsonNode;
import harness.model.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** `harness stats FILE` and `harness replay FILE`: read a trace back. */
public final class TraceReport {
    private TraceReport() {}

    static List<JsonNode> read(Path file) throws IOException {
        List<JsonNode> events = new ArrayList<>();
        for (String line : Files.readAllLines(file)) if (!line.isBlank()) events.add(Json.parse(line));
        return events;
    }

    /** One line per event, in order: when, who, what, how long, how big. */
    public static String replay(Path file) throws IOException {
        StringBuilder s = new StringBuilder();
        for (JsonNode e : read(file)) s.append(String.format("%7.1f s  %-6s %s%n", e.path("t").asLong() / 1000.0,
                e.path("agent").asText(), describe(e)));
        return s.toString();
    }

    static String describe(JsonNode e) {
        return switch (e.path("type").asText()) {
            case "start" -> "start: " + e.path("task").asText() + "  (" + e.path("settings").asText() + ")";
            case "model" -> String.format("model  turn %-3d %,7d in %,6d out %7.1f s  %s", e.path("turn").asInt(),
                    e.path("in").asInt(), e.path("out").asInt(), e.path("ms").asLong() / 1000.0,
                    e.path("tool_calls").asInt() > 0 ? "-> " + e.path("tool_calls").asInt() + " tool call(s)" : "answer (" + e.path("stop").asText() + ")");
            case "tool" -> String.format("tool   %-10s %7.1f s  %,7d chars  %s  %s", e.path("tool").asText(),
                    e.path("ms").asLong() / 1000.0, e.path("result_chars").asInt(), e.path("status").asText(), cut(e.path("args").toString(), 70));
            case "hook" -> String.format("hook   %-10s %7.1f s  %s%s", e.path("hook").asText(), e.path("ms").asLong() / 1000.0,
                    e.path("blocked").asBoolean() ? "exit 2" : "ok", e.path("tool").isTextual() ? "  (after " + e.path("tool").asText() + ")" : "");
            case "compaction" -> String.format("compaction: %d messages summarized, %,d in %,d out %.1f s",
                    e.path("summarized").asInt(), e.path("in").asInt(), e.path("out").asInt(), e.path("ms").asLong() / 1000.0);
            case "end" -> String.format("end: %s | %d turns | %,d tokens | %.1f s", e.path("stop").asText(), e.path("turns").asInt(),
                    e.path("in").asInt() + e.path("out").asInt(), e.path("ms").asLong() / 1000.0);
            default -> e.toString();
        };
    }

    /** Totals: where the time and the tokens went. */
    public static String stats(Path file) throws IOException {
        List<JsonNode> events = read(file);
        StringBuilder s = new StringBuilder();
        long total = events.stream().filter(e -> e.path("type").asText().equals("end") && e.path("agent").asText().equals("main"))
                .mapToLong(e -> e.path("ms").asLong()).findFirst().orElse(events.isEmpty() ? 0 : events.get(events.size() - 1).path("t").asLong());
        s.append(String.format("run: %.1f s%n", total / 1000.0));
        Map<String, long[]> agents = new LinkedHashMap<>();         // agent -> turns, in, out, model ms
        Map<String, long[]> tools = new LinkedHashMap<>();          // name -> calls, not ok, ms, max ms, chars
        long[] mainTime = new long[4];                               // model, tools, hooks, compaction (main agent only)
        for (JsonNode e : events) {
            boolean main = e.path("agent").asText().equals("main");
            long ms = e.path("ms").asLong();
            switch (e.path("type").asText()) {
                case "model" -> {
                    long[] a = agents.computeIfAbsent(e.path("agent").asText(), k -> new long[4]);
                    a[0]++; a[1] += e.path("in").asInt(); a[2] += e.path("out").asInt(); a[3] += ms;
                    if (main) mainTime[0] += ms;
                }
                case "tool", "hook" -> {
                    String key = e.path("type").asText().equals("tool") ? e.path("tool").asText() : "hook " + e.path("hook").asText();
                    long[] t = tools.computeIfAbsent(key, k -> new long[5]);
                    t[0]++; t[2] += ms; t[3] = Math.max(t[3], ms); t[4] += e.path("result_chars").asInt();
                    if (!e.path("status").asText("ok").equals("ok") || e.path("blocked").asBoolean()) t[1]++;
                    if (main) mainTime[e.path("type").asText().equals("tool") ? 1 : 2] += ms;
                }
                case "compaction" -> { if (main) mainTime[3] += ms; }
                default -> { }
            }
        }
        s.append(String.format("main agent time: model %s | tools %s | hooks %s | compaction %s | harness itself %s%n",
                pct(mainTime[0], total), pct(mainTime[1], total), pct(mainTime[2], total), pct(mainTime[3], total),
                pct(total - mainTime[0] - mainTime[1] - mainTime[2] - mainTime[3], total)));
        s.append(String.format("%nper agent:  %-7s %5s %10s %9s %10s%n", "agent", "turns", "tokens in", "out", "model s"));
        agents.forEach((k, a) -> s.append(String.format("            %-7s %5d %,10d %,9d %10.1f%n", k, a[0], a[1], a[2], a[3] / 1000.0)));
        s.append(String.format("%nper tool:   %-16s %5s %7s %9s %8s %12s%n", "tool", "calls", "not ok", "total s", "max s", "result chars"));
        tools.forEach((k, t) -> s.append(String.format("            %-16s %5d %7d %9.1f %8.1f %,12d%n", k, t[0], t[1], t[2] / 1000.0, t[3] / 1000.0, t[4])));
        s.append("            (task = a whole sub-agent run: its model calls are inside this time)\n");
        s.append("\nslowest steps:\n");
        events.stream().filter(e -> e.has("ms") && !e.path("type").asText().equals("end"))
                .sorted(Comparator.comparingLong((JsonNode e) -> e.path("ms").asLong()).reversed()).limit(5)
                .forEach(e -> s.append(String.format("  %-6s %s%n", e.path("agent").asText(), describe(e))));
        s.append("\nmost tokens in one model call:\n");
        events.stream().filter(e -> e.path("type").asText().equals("model"))
                .sorted(Comparator.comparingInt((JsonNode e) -> e.path("in").asInt() + e.path("out").asInt()).reversed()).limit(3)
                .forEach(e -> s.append(String.format("  %-6s %s%n", e.path("agent").asText(), describe(e))));
        return s.toString();
    }

    static String pct(long ms, long total) {
        return String.format("%.1f s (%d%%)", ms / 1000.0, total == 0 ? 0 : Math.round(100.0 * ms / total));
    }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) + "..." : s; }
}
