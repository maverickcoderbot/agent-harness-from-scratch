package harness.perm;

import harness.model.ToolCall;
import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Asks the person at the terminal. Shows the exact command or path. */
public class Approver {
    public enum Answer { YES, NO, ALWAYS }

    private final BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    private final boolean unattended;                       // Part 12: nobody at the terminal (ablation runs)

    public Approver() { this(false); }

    public Approver(boolean unattended) { this.unattended = unattended; }

    public Answer ask(ToolCall call, String why) {
        String what = call.name().equals("run_bash") ? call.args().path("cmd").asText() : call.args().toString();
        System.out.println("\n\033[1;33m? " + call.name() + " wants to run:\033[0m " + what);
        if (unattended) {
            System.out.println("  (" + why + ")  unattended: no");
            return Answer.NO;
        }
        System.out.print("  (" + why + ")  Allow? [y]es / [n]o / [a]lways this session: ");
        System.out.flush();
        try {
            String line = in.readLine();
            if (line == null) return Answer.NO;                     // no one at the terminal: no
            return switch (line.strip().toLowerCase()) {
                case "y", "yes" -> Answer.YES;
                case "a", "always" -> Answer.ALWAYS;
                default -> Answer.NO;
            };
        } catch (Exception e) {
            return Answer.NO;
        }
    }
}
