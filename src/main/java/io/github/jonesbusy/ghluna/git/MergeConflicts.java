package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

/**
 * The files of a pull request that conflict with its base branch, found as git would merge them: each file both sides
 * changed since their merge base is merged line by line. GitHub reports that a pull request conflicts, not where.
 */
public final class MergeConflicts {

    /** The most files changed on both sides that are merged: each one reads three versions of the file. */
    public static final int FILE_LIMIT = 30;

    /** At most this many versions are read at once: each may be a request to GitHub. */
    private static final int READS = 30;

    /** Reads one version of a file. */
    @FunctionalInterface
    public interface Versions {

        /** The text of {@code path} at commit {@code sha}, empty when the file is not there. */
        Optional<String> read(String path, String sha) throws IOException;
    }

    /**
     * The conflicts found, in the order of the pull request's files.
     *
     * @param unchecked files changed on both sides past {@link #FILE_LIMIT}, not merged
     */
    public record Report(List<Conflict> conflicts, int unchecked) {

        public Report {
            conflicts = List.copyOf(conflicts);
        }
    }

    private MergeConflicts() {}

    /**
     * @param ours the head commit of the pull request
     * @param theirs the tip of its base branch
     * @param oursChanges the files the pull request changes since the merge base
     * @param theirsChanges the files the base branch changes since the merge base
     */
    public static Report find(
            Git git,
            Versions versions,
            String mergeBase,
            String ours,
            String theirs,
            List<FileDiff> oursChanges,
            List<FileDiff> theirsChanges)
            throws IOException {
        Set<String> changedThere = theirsChanges.stream().map(FileDiff::path).collect(Collectors.toSet());
        List<FileDiff> both = oursChanges.stream()
                .filter(file -> changedThere.contains(file.path()))
                .toList();
        List<FileDiff> checked = both.subList(0, Math.min(both.size(), FILE_LIMIT));
        Semaphore slots = new Semaphore(READS);
        try (ExecutorService readers = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<Conflict>>> answers = new ArrayList<>();
            for (FileDiff file : checked) {
                String path = file.path();
                // The three versions of a file are read side by side, as the files are
                Future<Optional<String>> base = readers.submit(() -> read(versions, path, mergeBase, slots));
                Future<Optional<String>> mine = readers.submit(() -> read(versions, path, ours, slots));
                Future<Optional<String>> other = readers.submit(() -> read(versions, path, theirs, slots));
                answers.add(readers.submit(() -> conflict(git, path, base.get(), mine.get(), other.get())));
            }
            List<Conflict> conflicts = new ArrayList<>();
            for (Future<Optional<Conflict>> answer : answers) {
                answer.get().ifPresent(conflicts::add);
            }
            return new Report(conflicts, both.size() - checked.size());
        } catch (ExecutionException failure) {
            // The reason of a version that could not be read, under the one of the file that waited for it
            Throwable cause = failure.getCause();
            while (cause instanceof ExecutionException nested) {
                cause = nested.getCause();
            }
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException(cause.getMessage(), cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while merging the files", interrupted);
        }
    }

    private static Optional<String> read(Versions versions, String path, String commit, Semaphore slots)
            throws IOException, InterruptedException {
        slots.acquire();
        try {
            return versions.read(path, commit);
        } finally {
            slots.release();
        }
    }

    /** How one file changed on both sides merges: empty when it merges cleanly. */
    static Optional<Conflict> conflict(
            Git git, String path, Optional<String> base, Optional<String> mine, Optional<String> other)
            throws IOException {
        if (mine.equals(other)) {
            return Optional.empty();
        }
        if (mine.isEmpty()) {
            return Optional.of(new Conflict(path, Conflict.Kind.DELETED_BY_OURS, List.of()));
        }
        if (other.isEmpty()) {
            return Optional.of(new Conflict(path, Conflict.Kind.DELETED_BY_THEIRS, List.of()));
        }
        if (binary(mine.get())
                || binary(other.get())
                || base.filter(MergeConflicts::binary).isPresent()) {
            return Optional.of(new Conflict(path, Conflict.Kind.BINARY, List.of()));
        }
        List<Conflict.Hunk> hunks = git.merge(mine.get(), base.orElse(""), other.get());
        return hunks.isEmpty() ? Optional.empty() : Optional.of(new Conflict(path, Conflict.Kind.CONTENT, hunks));
    }

    /** Git takes a file with a NUL byte for binary, and merges none of it. */
    private static boolean binary(String text) {
        return Objects.requireNonNull(text).indexOf('\0') >= 0;
    }
}
