package harness.perm;

import static org.junit.jupiter.api.Assertions.assertEquals;

import harness.model.Json;
import harness.model.ToolCall;
import harness.perm.PermissionPolicy.Decision;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Part 6: which calls the rules allow, ask about, or deny. */
class PermissionPolicyTest {
    final PermissionPolicy policy = new PermissionPolicy(
            List.of("read_file", "run_bash(mvn -q test *)", "run_bash(ls *)"),
            List.of("run_bash(git commit *)"),
            List.of("run_bash(rm -rf *)", "run_bash(git push *)"), Decision.ASK);

    Decision bash(String cmd) {
        return policy.check(new ToolCall("c1", "run_bash", Json.object().put("cmd", cmd))).decision();
    }

    @Test
    void allowedCommandsRunWithoutAsking() {
        assertEquals(Decision.ALLOW, bash("mvn -q test"));
        assertEquals(Decision.ALLOW, bash("mvn -q test -Dtest=CatalogTest"));
        assertEquals(Decision.ALLOW, bash("ls && mvn -q test"));
    }

    @Test
    void denyWinsEvenInsideACompoundCommand() {
        assertEquals(Decision.DENY, bash("rm -rf /tmp/ah-demo-cache"));
        assertEquals(Decision.DENY, bash("mvn -q test && rm -rf /tmp/ah-demo-cache"));
        assertEquals(Decision.DENY, bash("git push origin main"));
    }

    @Test
    void unknownCommandsAsk() {
        assertEquals(Decision.ASK, bash("python3 build.py"));
        assertEquals(Decision.ASK, bash("mvn -q test; python3 build.py"));
        assertEquals(Decision.ASK, bash("git commit -m wip"));
        assertEquals(Decision.ASK, bash("mvn -q test $(rm -rf x)"));           // command substitution: never auto-allowed
    }

    @Test
    void textMatchingIsNotASecurityBoundary() {
        // the same deletion written differently is not matched by "rm -rf *": it falls through to "ask", not "deny"
        assertEquals(Decision.ASK, bash("rm -r -f /tmp/ah-demo-cache"));
        assertEquals(Decision.ASK, bash("bash -c 'rm -rf /tmp/ah-demo-cache'"));
    }

    @Test
    void alwaysAllowAddsAnExactRuleForThisSession() {
        ToolCall call = new ToolCall("c1", "run_bash", Json.object().put("cmd", "python3 build.py"));
        policy.allowForSession(call);
        assertEquals(Decision.ALLOW, policy.check(call).decision());
        assertEquals(Decision.ASK, bash("python3 build.py --clean"));
    }

    @Test
    void fileToolsMatchOnThePath() {
        PermissionPolicy p = new PermissionPolicy(List.of("edit_file"), List.of(),
                List.of("edit_file(src/main/resources/*)"), Decision.ASK);
        ToolCall props = new ToolCall("c1", "edit_file", Json.object().put("path", "./src/main/resources/library.properties"));
        ToolCall java = new ToolCall("c2", "edit_file", Json.object().put("path", "src/main/java/library/Loan.java"));
        assertEquals(Decision.DENY, p.check(props).decision());
        assertEquals(Decision.ALLOW, p.check(java).decision());
    }
}
