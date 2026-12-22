package harness.sandbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** The path jail: every path the model gives a file tool must stay inside the project folder. */
public final class Workspace {
    private final Path root, realRoot;

    public Workspace(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        this.realRoot = this.root.toRealPath();
    }

    public Path root() { return root; }

    /** Resolves a path from the model, or throws if it leads outside the project (by "..", absolute path or symlink). */
    public Path resolve(String given) throws IOException {
        Path p = root.resolve(given).normalize();
        if (!p.startsWith(root)) throw new SecurityException(given + " is outside the project folder. "
                + "Only files inside the project can be read or changed.");
        Path existing = p;                                     // the deepest part of the path that exists
        while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) existing = existing.getParent();
        if (!existing.toRealPath().startsWith(realRoot)) throw new SecurityException(given
                + " leads outside the project folder through a symbolic link. Only files inside the project are allowed.");
        return p;
    }
}
