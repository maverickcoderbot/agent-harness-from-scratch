package harness.perm;

import harness.model.ToolCall;

/** The gate in front of every tool call: rules first, then the person if the rules say "ask". */
public final class Permissions {
    private final PermissionPolicy policy;
    private final Approver approver;

    public Permissions(PermissionPolicy policy, Approver approver) {
        this.policy = policy;
        this.approver = approver;
    }

    /** null = go ahead. Otherwise the text the model gets back instead of a result. */
    public String refusal(ToolCall call) {
        PermissionPolicy.Verdict v = policy.check(call);
        return switch (v.decision()) {
            case ALLOW -> null;
            case DENY -> "ERROR: blocked by a deny rule (" + v.rule() + "). This is not allowed in this project; "
                    + "do not try to get around it. Continue without it or tell the user.";
            case ASK -> switch (approver.ask(call, v.rule())) {
                case YES -> null;
                case ALWAYS -> { policy.allowForSession(call); yield null; }
                case NO -> "ERROR: the user said no to this call. Do not run it another way; "
                        + "continue without it or tell the user.";
            };
        };
    }
}
