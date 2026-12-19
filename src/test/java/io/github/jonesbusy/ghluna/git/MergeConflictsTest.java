package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Merges with the real git, from versions held in memory as GitHub would give them. */
class MergeConflictsTest {

    private static final String BASE = "base";
    private static final String OURS = "head";
    private static final String THEIRS = "tip";

    private final Git git = new Git("git", Map.of("GIT_CONFIG_NOSYSTEM", "1", "GIT_CONFIG_GLOBAL", "/dev/null"));
    private final Map<String, String> files = new HashMap<>();

    private void put(String path, String sha, String text) {
        files.put(path + "@" + sha, text);
    }

    private Optional<String> read(String path, String sha) {
        return Optional.ofNullable(files.get(path + "@" + sha));
    }

    private static FileDiff changed(String path) {
        return new FileDiff(path, "", "modified", 1, 1, Optional.empty());
    }

    private MergeConflicts.Report find(List<String> ours, List<String> theirs) throws IOException {
        return MergeConflicts.find(
                git,
                this::read,
                BASE,
                OURS,
                THEIRS,
                ours.stream().map(MergeConflictsTest::changed).toList(),
                theirs.stream().map(MergeConflictsTest::changed).toList());
    }

    @Test
    void theSameLinesChangedOnBothSidesConflict() throws IOException {
        put("App.java", BASE, "one\ntwo\nthree\n");
        put("App.java", OURS, "one\nmine\nthree\n");
        put("App.java", THEIRS, "one\ntheirs\nthree\n");

        MergeConflicts.Report report = find(List.of("App.java"), List.of("App.java"));

        Conflict conflict = report.conflicts().getFirst();
        assertEquals(Conflict.Kind.CONTENT, conflict.kind());
        Conflict.Hunk hunk = conflict.hunks().getFirst();
        assertEquals(List.of("one"), hunk.before());
        assertEquals(List.of("mine"), hunk.ours());
        assertEquals(List.of("two"), hunk.base());
        assertEquals(List.of("theirs"), hunk.theirs());
        assertEquals(List.of("three"), hunk.after());
    }

    @Test
    void changesFarApartMergeCleanly() throws IOException {
        put("a", BASE, "1\n2\n3\n4\n5\n6\n");
        put("a", OURS, "one\n2\n3\n4\n5\n6\n");
        put("a", THEIRS, "1\n2\n3\n4\n5\nsix\n");

        assertTrue(find(List.of("a"), List.of("a")).conflicts().isEmpty());
    }

    @Test
    void aFileChangedOnOneSideOnlyIsNotRead() throws IOException {
        assertTrue(find(List.of("only-here"), List.of("only-there")).conflicts().isEmpty());
    }

    @Test
    void aDeletionAgainstAChangeConflicts() throws IOException {
        put("gone", BASE, "x\n");
        put("gone", THEIRS, "y\n");
        put("kept", BASE, "x\n");
        put("kept", OURS, "y\n");

        List<Conflict> conflicts =
                find(List.of("gone", "kept"), List.of("gone", "kept")).conflicts();

        assertEquals(Conflict.Kind.DELETED_BY_OURS, conflicts.get(0).kind());
        assertEquals(Conflict.Kind.DELETED_BY_THEIRS, conflicts.get(1).kind());
    }

    @Test
    void aBinaryFileChangedDifferentlyConflictsWithoutRegions() throws IOException {
        put("logo.png", BASE, "\0a");
        put("logo.png", OURS, "\0b");
        put("logo.png", THEIRS, "\0c");

        Conflict conflict =
                find(List.of("logo.png"), List.of("logo.png")).conflicts().getFirst();

        assertEquals(Conflict.Kind.BINARY, conflict.kind());
        assertTrue(conflict.hunks().isEmpty());
    }

    @Test
    void theSameChangeOnBothSidesIsNoConflict() throws IOException {
        put("same", BASE, "x\n");
        put("same", OURS, "y\n");
        put("same", THEIRS, "y\n");

        assertTrue(find(List.of("same"), List.of("same")).conflicts().isEmpty());
    }

    @Test
    void filesPastTheLimitAreCountedNotRead() throws IOException {
        List<String> paths = new ArrayList<>();
        for (int index = 0; index < MergeConflicts.FILE_LIMIT + 2; index++) {
            paths.add("f" + index);
        }

        assertEquals(2, find(paths, paths).unchecked());
    }
}
