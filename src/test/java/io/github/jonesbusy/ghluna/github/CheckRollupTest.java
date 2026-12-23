package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CheckRollupTest {

    @Test
    void githubsStatesBecomeThreeMarks() {
        assertEquals(CheckRollup.State.SUCCESS, CheckRollup.State.of("SUCCESS"));
        assertEquals(CheckRollup.State.FAILURE, CheckRollup.State.of("FAILURE"));
        assertEquals(CheckRollup.State.FAILURE, CheckRollup.State.of("ERROR"));
        assertEquals(CheckRollup.State.PENDING, CheckRollup.State.of("PENDING"));
        assertEquals(CheckRollup.State.PENDING, CheckRollup.State.of("EXPECTED"));
        assertEquals(CheckRollup.State.PENDING, CheckRollup.State.of(null));
    }

    @Test
    void checksReadOneByOneCountAsTheListsCountThem() {
        CheckRollup rollup = CheckRollup.of(List.of(
                new Check("build", Check.Outcome.PASSING),
                new Check("docs", Check.Outcome.NEUTRAL),
                new Check("deploy", Check.Outcome.PENDING)));

        assertEquals(new CheckRollup(CheckRollup.State.PENDING, 2, 3), rollup, "a skipped check passed");
        assertEquals("2/3", rollup.count());
        assertEquals(
                CheckRollup.State.FAILURE,
                CheckRollup.of(List.of(new Check("a", Check.Outcome.PENDING), new Check("b", Check.Outcome.FAILING)))
                        .state(),
                "a failure outweighs a check still running");
        assertEquals(
                new CheckRollup(CheckRollup.State.SUCCESS, 1, 1),
                CheckRollup.of(List.of(new Check("a", Check.Outcome.PASSING))));
    }

    @Test
    void aCommitWithNoCheckShowsNothing() {
        assertFalse(CheckRollup.NONE.any());
        assertFalse(CheckRollup.of(List.of()).any());
        assertTrue(new CheckRollup(CheckRollup.State.FAILURE, 0, 1).any());
    }

    @Test
    void morePassedThanChecksIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new CheckRollup(CheckRollup.State.SUCCESS, 2, 1));
    }
}
