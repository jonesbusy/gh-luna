package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GitStatusTest {

    @Test
    void readsBranchUpstreamAheadBehindAndChanges() {
        GitStatus status = GitStatus.parse(List.of(
                "# branch.oid 1f2e3d",
                "# branch.head main",
                "# branch.upstream origin/main",
                "# branch.ab +2 -1",
                "1 .M N... 100644 100644 100644 abc abc src/Main.java",
                "? notes.txt"));
        assertEquals("main", status.branch());
        assertEquals(Optional.of("origin/main"), status.upstream());
        assertEquals(2, status.ahead());
        assertEquals(1, status.behind());
        assertEquals(1, status.changed());
        assertEquals(1, status.untracked());
        assertFalse(status.clean());
        assertFalse(status.detached());
    }

    @Test
    void aCleanBranchWithNoUpstreamHasNothingToCount() {
        GitStatus status = GitStatus.parse(List.of("# branch.oid 1f2e3d", "# branch.head feat/x"));
        assertTrue(status.clean());
        assertEquals(Optional.empty(), status.upstream());
        assertEquals(0, status.ahead());
        assertEquals(0, status.behind());
    }

    @Test
    void aDetachedHeadIsSaidSo() {
        GitStatus status = GitStatus.parse(List.of("# branch.oid 1f2e3d", "# branch.head (detached)"));
        assertTrue(status.detached());
    }

    @Test
    void eachChangedFileKeepsItsChange() {
        GitStatus status = GitStatus.parse(List.of(
                "# branch.head main",
                "1 .M N... 100644 100644 100644 abc abc src/Main.java",
                "1 A. N... 000000 100644 100644 000 abc src/New File.java",
                "1 AM N... 000000 100644 100644 000 abc docs/draft.md",
                "1 .D N... 100644 100644 000000 abc abc old.txt",
                "1 D. N... 100644 000000 000000 abc 000 gone.txt",
                "2 R. N... 100644 100644 100644 abc abc R100 src/Renamed.java\tsrc/Before.java",
                "u UU N... 100644 100644 100644 100644 a b c conflict.txt",
                "? notes/todo.txt"));
        assertEquals(
                Map.of(
                        "src/Main.java", FileChange.MODIFIED,
                        "src/New File.java", FileChange.ADDED,
                        "docs/draft.md", FileChange.ADDED,
                        "old.txt", FileChange.DELETED,
                        "gone.txt", FileChange.DELETED,
                        "src/Renamed.java", FileChange.RENAMED,
                        "conflict.txt", FileChange.CONFLICTED,
                        "notes/todo.txt", FileChange.UNTRACKED),
                status.files());
        assertEquals(List.of("gone.txt", "old.txt"), status.deleted());
        assertEquals(7, status.changed());
        assertEquals(1, status.untracked());
    }

    @Test
    void aFolderHasChangesWhenAFileUnderItHasOne() {
        GitStatus status = GitStatus.parse(List.of("1 .M N... 100644 100644 100644 abc abc src/main/App.java"));
        assertTrue(status.changedUnder("src"));
        assertTrue(status.changedUnder("src/main"));
        assertFalse(status.changedUnder("sr"));
        assertFalse(status.changedUnder("src/main/App.java"));
        assertEquals(Optional.of(FileChange.MODIFIED), status.change("src/main/App.java"));
        assertEquals(Optional.empty(), status.change("src"));
    }

    @Test
    void aRenameKeepsThePathItHad() {
        GitStatus status =
                GitStatus.parse(List.of("2 R. N... 100644 100644 100644 abc abc R100 src/New.java\tsrc/Old.java"));
        assertEquals(Map.of("src/New.java", "src/Old.java"), status.origins());
    }

    @Test
    void recordsKeepPathsAsTheyAreAndReadARenamesFormerPathFromTheNextRecord() {
        GitStatus status = GitStatus.parseRecords(List.of(
                "# branch.head main",
                "2 R. N... 100644 100644 100644 abc abc R100 new\tname",
                "old\"name",
                "? line\nbreak",
                "1 .M N... 100644 100644 100644 abc abc back\\slash"));
        assertEquals(Map.of("new\tname", "old\"name"), status.origins());
        assertEquals(FileChange.UNTRACKED, status.change("line\nbreak").orElseThrow());
        assertEquals(FileChange.MODIFIED, status.change("back\\slash").orElseThrow());
        assertEquals(2, status.changed());
        assertEquals(1, status.untracked());
    }

    @Test
    void anUpstreamDeletedOnTheRemoteCountsAsNone() {
        // Git still names it, but gives no "# branch.ab" line
        GitStatus status = GitStatus.parse(
                List.of("# branch.oid 1f2e3d", "# branch.head feat/x", "# branch.upstream origin/feat/x"));
        assertEquals(Optional.empty(), status.upstream());
    }
}
