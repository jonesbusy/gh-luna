package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Blame;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitBlameTest {

    private static final String A = "a".repeat(40);
    private static final String B = "b".repeat(40);
    private static final String NONE = "0".repeat(40);

    @Test
    void aCommitSeenOnceKeepsItsDetailsForItsLaterLinesAndRunsAreJoined() {
        Blame blame = GitBlame.parse(List.of(
                A + " 1 1 2",
                "author Alice",
                "author-time 1700000000",
                "summary first",
                "filename README.md",
                "\tone",
                A + " 2 2",
                "\ttwo",
                B + " 1 3 1",
                "author Bob",
                "author-time 1710000000",
                "summary second",
                "filename README.md",
                "\tthree",
                A + " 3 4 1",
                "filename README.md",
                "\tfour",
                NONE + " 5 5 1",
                "author Not Committed Yet",
                "summary Version of README.md from README.md",
                "\tfive"));

        assertEquals(4, blame.ranges().size());
        Blame.Range first = blame.at(2).orElseThrow();
        assertEquals(1, first.start());
        assertEquals(2, first.end());
        assertEquals("Alice", first.commit().author());
        assertEquals(Instant.ofEpochSecond(1700000000), first.commit().authoredAt());
        assertEquals("second", blame.at(3).orElseThrow().commit().headline());
        assertEquals("first", blame.at(4).orElseThrow().commit().headline());
        assertTrue(blame.at(4).orElseThrow().committed());
        assertFalse(blame.at(5).orElseThrow().committed());
        assertTrue(blame.at(6).isEmpty());
    }
}
