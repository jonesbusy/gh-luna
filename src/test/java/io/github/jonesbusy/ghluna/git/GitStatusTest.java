package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
}
