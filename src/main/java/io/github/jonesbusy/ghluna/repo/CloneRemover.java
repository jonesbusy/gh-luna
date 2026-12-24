package io.github.jonesbusy.ghluna.repo;

import io.github.jonesbusy.ghluna.repo.CloneFinder.RemoteReader;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Deletes a local clone from the disk: the one place gh-luna removes files. Nothing outside the clone's folder is ever
 * touched: a link inside it is removed as a link, never followed, and every path is checked against the folder before
 * it goes.
 */
public final class CloneRemover {

    private final RemoteReader remotes;

    public CloneRemover(RemoteReader remotes) {
        this.remotes = remotes;
    }

    /**
     * Deletes {@code clone}, a folder under {@code root} whose GitHub remotes name {@code repo}. Refused before anything
     * is deleted when the folder is a link, is not strictly inside {@code root}, is the home folder, holds the folder
     * gh-luna runs in, is not the main clone of a repository (a worktree or a submodule), is not the top of its own
     * repository to git, does not name {@code repo}, or names a GitHub repository {@code gone} does not hold: a fork's
     * clone is kept while its parent exists.
     *
     * @param gone the repositories GitHub just answered "not found" for
     */
    public void remove(Path clone, Path root, RepoRef repo, Set<RepoRef> gone) throws IOException {
        Path folder = check(clone, root, repo, gone);
        Files.walkFileTree(folder, new Remover(folder));
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Some files of " + folder + " could not be deleted");
        }
    }

    /**
     * Every GitHub repository the remotes of {@code clone} name, once {@code goneOnGitHub} confirmed each one gone (a
     * fork and its parent alike). Refused when the remotes do not name {@code repo}, or when one answer is not a clear
     * "not found": a failed or unclear lookup is no proof that a repository is gone.
     */
    public Set<RepoRef> confirmGone(Path clone, RepoRef repo, Predicate<RepoRef> goneOnGitHub) throws IOException {
        List<RepoRef> named = GitHubRemotes.repos(remotes.read(clone));
        if (!named.contains(repo)) {
            throw new IOException(clone + " is not a clone of " + repo.fullName() + " any more");
        }
        for (RepoRef other : named) {
            if (!goneOnGitHub.test(other)) {
                throw new IOException("GitHub did not confirm that " + other.fullName() + " is gone");
            }
        }
        return Set.copyOf(named);
    }

    /** The clone's real folder, once every check passed. */
    Path check(Path clone, Path root, RepoRef repo, Set<RepoRef> gone) throws IOException {
        Path absolute = clone.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(absolute)) {
            throw new IOException(absolute + " is a link: gh-luna deletes real folders only");
        }
        if (!Files.isDirectory(absolute, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(absolute + " is not a folder");
        }
        Path folder = absolute.toRealPath();
        Path base = root.toAbsolutePath().normalize().toRealPath();
        if (!folder.startsWith(base) || folder.equals(base)) {
            throw new IOException(folder + " is not inside " + base + ": nothing was deleted");
        }
        if (folder.getParent() == null || folder.equals(home())) {
            throw new IOException(folder + " is not a clone folder: nothing was deleted");
        }
        if (workingFolder().startsWith(folder)) {
            throw new IOException("gh-luna runs in " + folder + ": nothing was deleted");
        }
        // A .git file marks a worktree or a submodule: deleting it would leave its main repository pointing nowhere
        if (!Files.isDirectory(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(folder + " is not the main clone of a repository: nothing was deleted");
        }
        List<RepoRef> named = GitHubRemotes.repos(remotes.read(folder));
        if (!named.contains(repo)) {
            throw new IOException(folder + " is not a clone of " + repo.fullName() + " any more: nothing was deleted");
        }
        for (RepoRef other : named) {
            if (!gone.contains(other)) {
                throw new IOException(folder + " is also a clone of " + other.fullName()
                        + ", which GitHub did not confirm gone: nothing was deleted");
            }
        }
        return folder;
    }

    private static Path workingFolder() {
        try {
            return Path.of("").toAbsolutePath().toRealPath();
        } catch (IOException | RuntimeException e) {
            return Path.of("").toAbsolutePath();
        }
    }

    private static Path home() {
        try {
            return Path.of(System.getProperty("user.home")).toRealPath();
        } catch (IOException | RuntimeException e) {
            return Path.of(System.getProperty("user.home")).toAbsolutePath();
        }
    }

    /** Walks without following links, and deletes a folder only once it is empty. */
    private static final class Remover extends SimpleFileVisitor<Path> {

        private final Path folder;

        Remover(Path folder) {
            this.folder = folder;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
            inside(dir);
            // A Windows junction reads as a plain folder: its real path gives it away, and only the link goes
            if (!dir.toRealPath().equals(dir)) {
                delete(dir);
                return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            inside(file);
            delete(file);
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
            if (failure != null) {
                throw failure;
            }
            inside(dir);
            delete(dir);
            return FileVisitResult.CONTINUE;
        }

        private void inside(Path path) throws IOException {
            if (!path.normalize().startsWith(folder)) {
                throw new IOException(path + " is outside " + folder + ": deleting stopped");
            }
        }

        /** Git marks its objects read-only, which Windows refuses to delete until the mark is lifted. */
        private static void delete(Path path) throws IOException {
            try {
                Files.delete(path);
            } catch (AccessDeniedException denied) {
                DosFileAttributeView dos =
                        Files.getFileAttributeView(path, DosFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                if (dos == null || Files.isSymbolicLink(path)) {
                    throw denied;
                }
                dos.setReadOnly(false);
                Files.delete(path);
            }
        }
    }
}
