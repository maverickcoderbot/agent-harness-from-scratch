package harness.tools;

import java.util.List;

/** A small unified diff: one hunk around the lines that changed (enough for a single edit). */
final class Diff {
    static String of(String path, String before, String after) {
        List<String> a = before.lines().toList(), b = after.lines().toList();
        int start = 0;
        while (start < a.size() && start < b.size() && a.get(start).equals(b.get(start))) start++;
        int endA = a.size(), endB = b.size();
        while (endA > start && endB > start && a.get(endA - 1).equals(b.get(endB - 1))) { endA--; endB--; }
        int from = Math.max(0, start - 2), toA = Math.min(a.size(), endA + 2), toB = Math.min(b.size(), endB + 2);
        StringBuilder d = new StringBuilder("--- a/" + path + "\n+++ b/" + path + "\n");
        d.append(String.format("@@ -%d,%d +%d,%d @@%n", from + 1, toA - from, from + 1, toB - from));
        for (int i = from; i < start; i++) d.append(' ').append(a.get(i)).append('\n');
        for (int i = start; i < endA; i++) d.append('-').append(a.get(i)).append('\n');
        for (int i = start; i < endB; i++) d.append('+').append(b.get(i)).append('\n');
        for (int i = endA; i < toA; i++) d.append(' ').append(a.get(i)).append('\n');
        return d.toString();
    }
}
