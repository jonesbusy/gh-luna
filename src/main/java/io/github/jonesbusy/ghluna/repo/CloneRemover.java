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
import java.util.Optional;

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
     * Deletes {@code clone}, a folder under {@code root} whose GitHub remote names {@code repo}. Refused before anything
     * is deleted when the folder is a link, is not strictly inside {@code root}, is the home folder, is not the main
     * clone of a repository (a worktree or a submodule), is not the top of its own repository to git, or names another
     * repository.
     */
    public void remove(Path clone, Path root, RepoRef repo) throws IOException {
        Path folder = check(clone, root, repo);
        Files.walkFileTree(folder, new Remover(folder));
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Some files of " + folder + " could not be deleted");
        }
    }

    /** The clone's real folder, once every check passed. */
    Path check(Path clone, Path root, RepoRef repo) throws IOException {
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
        // A .git file marks a worktree or a submodule: deleting it would leave its main repository pointing nowhere
        if (!Files.isDirectory(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(folder + " is not the main clone of a repository: nothing was deleted");
        }
        Optional<RepoRef> found = GitHubRemotes.choose(remotes.read(folder)).map(GitHubRemotes.Match::repo);
        if (!found.map(repo::equals).orElse(false)) {
            throw new IOException(folder + " is not a clone of " + repo.fullName() + " any more: nothing was deleted");
        }
        return folder;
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
