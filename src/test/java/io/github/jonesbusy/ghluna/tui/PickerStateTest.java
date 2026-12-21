package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The rows of the repository list, worked out once for the many times one frame asks for them. */
class PickerStateTest {

    private static final RepoListing LISTED = new RepoListing.Listed(
            "octocat",
            "GH_TOKEN",
            List.of(new RepoRef("octocat", "hello"), new RepoRef("octocat", "world"), new RepoRef("github", "docs")));

    private static PickerState listed() {
        return PickerState.initial(Path.of("."), Optional.empty(), new RepoScope.Everything())
                .withRemote(LISTED);
    }

    @Test
    void aMoveOfTheCursorKeepsTheRows() {
        PickerState state = listed();
        List<PickerState.Row> rows = state.rows();
        assertSame(rows, state.rows());
        assertSame(rows, state.withCursor(2).rows(), "the cursor changes no row");
    }

    @Test
    void whatTheRowsDependOnWorksThemOutAgain() {
        PickerState state = listed();
        List<PickerState.Row> rows = state.rows();
        PickerState.Row.Header first = (PickerState.Row.Header) rows.getFirst();

        List<PickerState.Row> folded = state.withFolded(Set.of(first.group())).rows();
        assertEquals(new PickerState.Row.Header(first.group(), first.count(), true), folded.getFirst());
        assertNotEquals(rows.size(), folded.size(), "the folded group hides its repositories");

        assertEquals(
                1,
                state.withFilter("docs", true, 0).rows().stream()
                        .filter(PickerState.Row.Item.class::isInstance)
                        .count());
        assertEquals(
                rows,
                state.withRemote(new RepoListing.Listed("octocat", "GH_TOKEN", List.of()))
                        .withRemote(LISTED)
                        .rows());
        assertEquals(
                List.of(),
                state.withRemote(new RepoListing.Listed("octocat", "GH_TOKEN", List.of()))
                        .rows());
        assertEquals(rows, state.rows());
    }
}
