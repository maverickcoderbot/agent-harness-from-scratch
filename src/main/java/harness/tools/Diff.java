package harness.tools;

import java.util.ArrayList;
import java.util.List;

/** A small unified diff (longest common subsequence of lines, 2 lines of context per hunk). */
final class Diff {
    static String of(String path, String before, String after) {
        List<String> a = before.lines().toList(), b = after.lines().toList();
        int[][] lcs = new int[a.size() + 1][b.size() + 1];                     // lcs[i][j]: common lines of a[i..], b[j..]
        for (int i = a.size() - 1; i >= 0; i--)
            for (int j = b.size() - 1; j >= 0; j--)
                lcs[i][j] = a.get(i).equals(b.get(j)) ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
        List<String> ops = new ArrayList<>();                                  // " x", "-x", "+x" in order
        int i = 0, j = 0;
        while (i < a.size() || j < b.size()) {
            if (i < a.size() && j < b.size() && a.get(i).equals(b.get(j))) { ops.add(" " + a.get(i++)); j++; }
            else if (i < a.size() && (j == b.size() || lcs[i + 1][j] >= lcs[i][j + 1])) ops.add("-" + a.get(i++));
            else ops.add("+" + b.get(j++));
        }
        StringBuilder d = new StringBuilder("--- a/" + path + "\n+++ b/" + path + "\n");
        int k = 0, lineA = 1, lineB = 1;
        while (k < ops.size()) {
            if (ops.get(k).charAt(0) == ' ') { k++; lineA++; lineB++; continue; }
            int start = Math.max(0, k - 2), end = k;                           // hunk: changes closer than 5 lines merge
            while (end < ops.size()) {
                int next = end;
                while (next < ops.size() && ops.get(next).charAt(0) == ' ') next++;
                if (next == ops.size() || next - end > 4) break;
                while (next < ops.size() && ops.get(next).charAt(0) != ' ') next++;
                end = next;
            }
            end = Math.min(ops.size(), end + 2);
            int ctxBefore = k - start, nA = 0, nB = 0;
            for (int x = start; x < end; x++) { char c = ops.get(x).charAt(0); if (c != '+') nA++; if (c != '-') nB++; }
            d.append(String.format("@@ -%d,%d +%d,%d @@%n", lineA - ctxBefore, nA, lineB - ctxBefore, nB));
            for (int x = start; x < end; x++) d.append(ops.get(x)).append('\n');
            for (int x = k; x < end; x++) { char c = ops.get(x).charAt(0); if (c != '+') lineA++; if (c != '-') lineB++; }
            k = end;
        }
        return d.toString();
    }
}
