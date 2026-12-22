package harness.tools;

import harness.sandbox.ProcessRunner;
import harness.sandbox.Workspace;
import java.nio.file.Path;
import java.time.Duration;

/** Test helper: the standard tools on a temp folder, with a short command timeout. */
final class Tools {
    static ToolRegistry standard(Path dir) {
        try {
            return ToolRegistry.standard(new Workspace(dir), new ProcessRunner(Duration.ofSeconds(3), 5, 5));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
