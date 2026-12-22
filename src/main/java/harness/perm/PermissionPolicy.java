package harness.perm;

import com.fasterxml.jackson.databind.JsonNode;
import harness.model.ToolCall;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** allow / ask / deny rules like "read_file" or "run_bash(git push *)". Order: deny, then ask, then allow. */
public final class PermissionPolicy {
    public enum Decision { ALLOW, ASK, DENY }

    public record Verdict(Decision decision, String rule) {}

    private final List<String> allow, ask, deny;
    private final Decision otherwise;

    public PermissionPolicy(List<String> allow, List<String> ask, List<String> deny, Decision otherwise) {
        this.allow = new ArrayList<>(allow);
        this.ask = ask;
        this.deny = deny;
        this.otherwise = otherwise;
    }

    public static PermissionPolicy from(JsonNode perms) {
        return new PermissionPolicy(list(perms.path("allow")), list(perms.path("ask")), list(perms.path("deny")),
                Decision.valueOf(perms.path("default").asText("ask").toUpperCase()));
    }

    public Verdict check(ToolCall call) {
        List<String> parts = subjects(call);
        for (String rule : deny) if (parts.stream().anyMatch(s -> matches(rule, call.name(), s))) return new Verdict(Decision.DENY, rule);
        for (String rule : ask) if (parts.stream().anyMatch(s -> matches(rule, call.name(), s))) return new Verdict(Decision.ASK, rule);
        boolean allAllowed = !parts.isEmpty() && parts.stream().allMatch(s -> allow.stream().anyMatch(r -> matches(r, call.name(), s)));
        if (allAllowed && !hasSubstitution(call)) return new Verdict(Decision.ALLOW, "allow");
        return new Verdict(otherwise, "no rule allows it");
    }

    /** "Always allow" from the approval prompt: an exact rule for this session only. */
    public void allowForSession(ToolCall call) {
        subjects(call).forEach(s -> allow.add(call.name() + "(" + s.replace("*", "") + ")"));
    }

    /** What a rule is matched against: each part of a shell command, or the path of a file tool. */
    static List<String> subjects(ToolCall call) {
        JsonNode a = call.args();
        if (call.name().equals("run_bash")) {
            return List.of(a.path("cmd").asText().strip().split("\\s*(&&|\\|\\||;|\\||&|\\n)\\s*")).stream()
                    .filter(s -> !s.isBlank()).toList();
        }
        String p = a.path("path").asText(a.path("dir").asText(""));
        return List.of(p.startsWith("./") ? p.substring(2) : p);
    }

    static boolean hasSubstitution(ToolCall call) {
        String cmd = call.args().path("cmd").asText("");
        return cmd.contains("$(") || cmd.contains("`");
    }

    /** "tool" matches every call of that tool; "tool(pattern)" matches when the pattern fits (* = any text). */
    static boolean matches(String rule, String tool, String subject) {
        int open = rule.indexOf('(');
        if (open < 0) return rule.equals(tool);
        if (!rule.substring(0, open).equals(tool) || !rule.endsWith(")")) return false;
        String pattern = rule.substring(open + 1, rule.length() - 1);
        String regex = String.join(".*", List.of(pattern.split("\\*", -1)).stream().map(Pattern::quote).toList());
        if (pattern.endsWith(" *") && subject.equals(pattern.substring(0, pattern.length() - 2))) return true;
        return subject.matches("(?s)" + regex);
    }

    static List<String> list(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }
}
