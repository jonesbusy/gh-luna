package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.jonesbusy.ghluna.github.Commit;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The lanes of the commit graph, drawn as text: one commit per row, {@code "sha: parent parent"}. */
class CommitGraphTest {

    static Commit commit(String text) {
        String[] parts = text.split(":", -1);
        List<String> parents = Arrays.stream(parts[1].trim().split(" "))
                .filter(parent -> !parent.isEmpty())
                .toList();
        return new Commit(parts[0], "Change " + parts[0], "alice", TestClock.NOW).withParents(parents);
    }

    static List<Commit> commits(String... rows) {
        return Arrays.stream(rows).map(CommitGraphTest::commit).toList();
    }

    private static String drawn(CommitGraph graph) {
        return graph.rows().stream()
                .map(row -> row.cells().stream()
                        .map(cell -> String.valueOf(cell.symbol()))
                        .collect(Collectors.joining())
                        .stripTrailing())
                .collect(Collectors.joining("\n"));
    }

    private static void assertDrawn(String expected, String... rows) {
        assertEquals(expected.stripTrailing(), drawn(CommitGraph.of(commits(rows))));
    }

    @Test
    void aLinearHistoryIsOneLane() {
        assertDrawn("""
                ●
                ●
                ●
                """, "c: b", "b: a", "a:");
    }

    @Test
    void aMergeOpensALaneThatEndsWhereItsBranchStarted() {
        assertDrawn("""
                ○─╮
                │ ●
                ● │
                ●─╯
                """, "m: b x", "x: a", "b: a", "a:");
    }

    @Test
    void anOctopusMergeOpensALanePerParent() {
        assertDrawn("""
                ○─┬─╮
                ● │ │
                │ ● │
                │ │ ●
                ●─┴─╯
                """, "m: b c d", "b: a", "c: a", "d: a", "a:");
    }

    @Test
    void aLinkCrossesTheLanesBetween() {
        assertDrawn("""
                ○─╮
                ○─┼─╮
                │ ● │
                │ │ ●
                ● │ │
                ●─┴─╯
                """, "m: n x", "n: b y", "x: a", "y: a", "b: a", "a:");
    }

    @Test
    void aMergeOfACommitAnotherLaneWaitsForJoinsThatLane() {
        assertDrawn("""
                ●
                │ ○─╮
                ├─○ │
                ● │ │
                ●─╯ │
                ●───╯
                """, "t: b", "u: v a", "v: c b", "b: c", "c: a", "a:");
    }

    @Test
    void twoRootsAreTwoLanesAndAFreeOneIsTakenAgain() {
        assertDrawn("""
                ●
                │ ●
                │ ●
                ●
                ●
                """, "b: a", "y: x", "x:", "a:", "z:");
    }

    @Test
    void aParentOnTheNextPageKeepsItsLaneOpenAndTheRowsAboveDoNotMove() {
        CommitGraph first = CommitGraph.of(commits("m: b x", "b: a"));
        assertEquals("○─╮\n● │", drawn(first));
        assertEquals(2, first.open().size());

        CommitGraph both = first.with(commits("o: p q", "x: a", "a:"));

        assertEquals(first.rows(), both.rows().subList(0, 2));
        assertEquals(CommitGraph.of(commits("m: b x", "b: a", "o: p q", "x: a", "a:")), both);
    }

    @Test
    void aParentListedBeforeItsChildLeavesNoLaneOpen() {
        CommitGraph graph = CommitGraph.of(commits("a:", "b: a"));

        assertEquals("●\n●", drawn(graph));
        assertEquals(List.of(), graph.open());
    }

    @Test
    void aLaneKeepsItsColourAndItsNeighbourHasAnother() {
        CommitGraph graph = CommitGraph.of(commits("m: b x", "x: a", "b: a", "a:"));

        int main = graph.rows().get(0).cells().get(0).colour();
        int side = graph.rows().get(0).cells().get(2).colour();
        assertNotEquals(main, side);
        assertEquals(side, graph.rows().get(0).cells().get(1).colour(), "a link has the colour of the lane it opens");
        assertEquals(side, graph.rows().get(1).cells().get(2).colour());
        assertEquals(side, graph.rows().get(3).cells().get(2).colour());
        assertEquals(main, graph.rows().get(3).cells().get(0).colour());
    }
}
