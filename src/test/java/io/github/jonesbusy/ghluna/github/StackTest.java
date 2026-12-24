package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StackTest {

    private static Stack.Pull pull(int number, WorkItem.State state) {
        return new Stack.Pull(
                number,
                "Change " + number,
                "octocat",
                "feat/" + number,
                "sha" + number,
                "",
                "sha" + (number - 1),
                state,
                false);
    }

    /** Bottom first: #11 merged, #12 and #13 open, #14 a draft on top. */
    private static final Stack STACK = new Stack(
            7,
            "main",
            true,
            List.of(
                    pull(11, WorkItem.State.MERGED),
                    pull(12, WorkItem.State.OPEN),
                    pull(13, WorkItem.State.OPEN),
                    pull(14, WorkItem.State.OPEN)));

    private static List<Integer> numbers(List<Stack.Pull> pulls) {
        return pulls.stream().map(Stack.Pull::number).toList();
    }

    @Test
    void thePositionCountsFromTheBottom() {
        assertEquals(Optional.of(new StackPlace(7, 1, 4, "main")), STACK.place(11));
        assertEquals(Optional.of(new StackPlace(7, 4, 4, "main")), STACK.place(14));
        assertTrue(STACK.place(11).orElseThrow().bottom());
        assertTrue(STACK.place(14).orElseThrow().top());
        assertEquals(Optional.empty(), STACK.place(99));
    }

    @Test
    void theTopComesFirstWhenDrawn() {
        assertEquals(List.of(14, 13, 12, 11), numbers(STACK.topFirst()));
        assertEquals(Optional.of(14), STACK.top().map(Stack.Pull::number));
    }

    @Test
    void belowIsTowardTheBaseAndAboveAwayFromIt() {
        assertEquals(Optional.of(12), STACK.below(13).map(Stack.Pull::number));
        assertEquals(Optional.of(14), STACK.above(13).map(Stack.Pull::number));
        assertEquals(Optional.empty(), STACK.below(11));
        assertEquals(Optional.empty(), STACK.above(14));
        assertEquals(Optional.empty(), STACK.above(99));
    }

    @Test
    void aMergeTakesAlongEveryUnmergedPullRequestBelow() {
        assertEquals(List.of(12, 13), numbers(STACK.mergedWith(13)));
        assertEquals(List.of(12), numbers(STACK.mergedWith(12)));
        assertEquals(List.of(), numbers(STACK.mergedWith(99)));
    }

    @Test
    void aStackIsCompleteOnceEveryPullRequestIsMerged() {
        assertEquals(1, STACK.merged());
        assertFalse(STACK.complete());
        Stack merged =
                new Stack(7, "main", false, List.of(pull(11, WorkItem.State.MERGED), pull(12, WorkItem.State.MERGED)));
        assertTrue(merged.complete());
        assertFalse(new Stack(7, "main", true, List.of()).complete());
    }

    @Test
    void aPullRequestUpdatedOnAnOlderHeadBelowNeedsARebase() {
        assertEquals(List.of(), STACK.needsRebase());
        Stack.Pull moved = new Stack.Pull(
                13, "Change", "octocat", "feat/13", "sha13", "feat/12", "old", WorkItem.State.OPEN, false);
        Stack behind = new Stack(
                7, "main", true, List.of(pull(11, WorkItem.State.MERGED), pull(12, WorkItem.State.OPEN), moved));

        assertEquals(List.of(13), numbers(behind.needsRebase()));
    }

    @Test
    void aPlaceOutsideItsStackIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new StackPlace(7, 0, 3, "main"));
        assertThrows(IllegalArgumentException.class, () -> new StackPlace(7, 4, 3, "main"));
        assertThrows(IllegalArgumentException.class, () -> new StackPlace(0, 1, 3, "main"));
    }
}
