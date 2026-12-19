package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConflictTest {

    @Test
    void eachRegionKeepsItsSidesAndTheLinesAroundIt() {
        String merged = String.join(
                "\n",
                "a",
                "b",
                "c",
                "d",
                "<<<<<<< ours",
                "mine",
                "||||||| base",
                "old",
                "=======",
                "theirs",
                ">>>>>>> theirs",
                "e",
                "<<<<<<< ours",
                "second",
                "||||||| base",
                "=======",
                ">>>>>>> theirs",
                "f",
                "");

        List<Conflict.Hunk> hunks = Conflict.hunks(merged);

        assertEquals(2, hunks.size());
        assertEquals(
                new Conflict.Hunk(
                        List.of("b", "c", "d"), List.of("mine"), List.of("old"), List.of("theirs"), List.of("e")),
                hunks.get(0));
        assertEquals(
                new Conflict.Hunk(List.of("e"), List.of("second"), List.of(), List.of(), List.of("f")), hunks.get(1));
    }

    @Test
    void aSeparatorInsideASideBeforeTheBaseIsTheSplit() {
        String merged = "<<<<<<< ours\nx\n||||||| base\ny\n=======\n=======\n>>>>>>> theirs\n";
        Conflict.Hunk hunk = Conflict.hunks(merged).getFirst();
        assertEquals(List.of("y"), hunk.base());
        assertEquals(List.of("======="), hunk.theirs());
    }

    @Test
    void aCleanMergeHasNoRegion() {
        assertEquals(List.of(), Conflict.hunks("a\n=======\nb\n"));
    }
}
