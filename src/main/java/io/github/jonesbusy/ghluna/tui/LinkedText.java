package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A text of the repository screen whose links {@code ]} and {@code [} choose, outside the comment popup: a release's
 * notes, the text of a security alert or advisory, a Markdown file and the README tile with the focus. The model and the
 * view lay it out the same way, so the link the model chose is the one the view marks.
 *
 * @param place names the text, so a {@link ChosenLink} holds only in it: {@code release:12}, {@code file:docs/a.md@sha}
 * @param rows the text laid out at the width it is drawn
 */
record LinkedText(String place, List<CommentText.Row> rows) {

    LinkedText {
        rows = List.copyOf(rows);
    }

    /** The text with links to choose on the screen of {@code state}, drawn {@code width} columns wide. */
    static Optional<LinkedText> of(AppState state, int width) {
        AppState.OpenRepo open = state.open();
        if (state.screen() != AppState.Screen.REPOSITORY
                || open == null
                || open.work().detailOpen()) {
            return Optional.empty();
        }
        Optional<RepoPopup> popup = state.repoPopup();
        if (popup.isEmpty()) {
            return readme(state, width);
        }
        int textWidth = AppView.readerTextWidth(width);
        return switch (popup.get()) {
            case RepoPopup.ReleasePage page ->
                Optional.of(new LinkedText(
                        releasePlace(page.release()),
                        CommentText.layout(page.release().notes(), textWidth, open.textLinks())));
            case RepoPopup.Security security
            when security.readOnly() && security.page().isPresent() ->
                Optional.of(new LinkedText(
                        alertPlace(security.page().get().alert()),
                        CommentText.layout(
                                SecurityModel.alertDescription(
                                        security.page().get().alert(), textWidth),
                                textWidth,
                                open.textLinks())));
            case RepoPopup.File file
            when file.laidOut() && file.text().isPresent() ->
                Optional.of(new LinkedText(
                        filePlace(file),
                        CommentText.layout(file.text().get(), textWidth, open.links(file.path(), file.commit()))));
            default -> Optional.empty();
        };
    }

    /** The README tile, while R gave it the keys on the overview. */
    private static Optional<LinkedText> readme(AppState state, int width) {
        AppState.OpenRepo open = state.open();
        ReadmeTile tile = open.work().readme();
        if (open.work().section() != Section.OVERVIEW
                || state.upstream().isPresent()
                || state.filtering()
                || !AppView.readmeFocused(open, width)
                || tile.readme().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new LinkedText(readmePlace(tile), tile.rows(AppView.readmeWidth(width))));
    }

    static String releasePlace(Release release) {
        return "release:" + release.id();
    }

    static String alertPlace(SecurityAlert alert) {
        return "alert:" + alert.kind() + ":" + alert.id();
    }

    static String filePlace(RepoPopup.File file) {
        return "file:" + file.path() + "@" + file.commit().orElse("");
    }

    static String readmePlace(ReadmeTile tile) {
        return "readme:" + tile.readme().map(ContentClient.Readme::path).orElse("");
    }

    List<CommentText.Link> links() {
        return CommentText.links(rows);
    }

    /** The link chosen in this text, if {@code chosen} is one of its links. */
    Optional<CommentText.Link> chosen(ChosenLink chosen) {
        int index = chosen.in(place);
        List<CommentText.Link> links = links();
        return index >= 0 && index < links.size() ? Optional.of(links.get(index)) : Optional.empty();
    }

    /** The runs of row {@code row} that show the chosen link, which the view marks. */
    static Set<Integer> marked(Optional<CommentText.Link> link, int row) {
        return link.map(chosen -> chosen.places().stream()
                        .filter(place -> place.row() == row)
                        .map(CommentText.Place::run)
                        .collect(Collectors.toSet()))
                .orElse(Set.of());
    }
}
