package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The discussions of the open repository: the keys of their tab and GitHub's answers. {@link AppModel} routes to it,
 * and {@link ModelHost} is all it knows of the rest of the screen.
 */
final class DiscussionModel {

    private final ModelHost host;

    DiscussionModel(ModelHost host) {
        this.host = host;
    }

    private OpenRepo open() {
        return host.state().open();
    }

    private DiscussionsTab tab() {
        return open().work().discussions();
    }

    private void setTab(DiscussionsTab tab) {
        host.setWork(open().work().withDiscussions(tab));
    }

    /** Whether the discussions tab is on screen, with no pull request or issue open over it. */
    boolean onTab() {
        return host.state().screen() == Screen.REPOSITORY
                && !open().work().detailOpen()
                && open().work().section() == Section.DISCUSSIONS;
    }

    /** The keys that mean something of their own on the tab; empty for one that does what it does on every tab. */
    Optional<Effect> command(Command command) {
        return switch (command) {
            case CHANGE_SCOPE -> Optional.of(toggleClosed());
            default -> Optional.empty();
        };
    }

    /** The tab was selected: its list is read the first time. */
    Effect shown() {
        return tab().asked() ? Effect.NONE : load();
    }

    /** Whether a refresh of the repository reads them again: once looked at, while GitHub says they are enabled. */
    boolean rereads() {
        return tab().asked() && Section.shown(open().info()).contains(Section.DISCUSSIONS);
    }

    /** Reads the discussions, as many pages as the tab holds. Those on screen stay meanwhile. */
    Effect load() {
        long id = host.nextId();
        DiscussionsTab tab = tab();
        int pages = tab.pagesToRead();
        setTab(tab.requesting(id));
        return new Effect.LoadDiscussions(id, open().repo(), tab.scope(), pages);
    }

    /** The key c: the closed discussions too, or the open ones only again. */
    private Effect toggleClosed() {
        setTab(tab().withScope(new DiscussionsTab.Scope(!tab().scope().closed())));
        return load();
    }

    /** The next page, when the cursor nears the end of the ones read and GitHub has more. */
    Effect grow() {
        DiscussionsTab tab = tab();
        if (!tab.wantsMore()) {
            return Effect.NONE;
        }
        long id = host.nextId();
        setTab(tab.growing(id));
        return new Effect.LoadMoreDiscussions(
                id, open().repo(), tab.scope(), tab.paging().next().orElseThrow());
    }

    /** What {@code o} opens: the selected discussion, or the list on GitHub without one. */
    static String url(OpenRepo open) {
        return open.work()
                .discussions()
                .selected()
                .map(Discussion::url)
                .filter(url -> !url.isBlank())
                .orElse("https://github.com/" + open.repo().fullName() + "/discussions");
    }

    void note(Note note) {
        setTab(tab().withNotice(Optional.of(note)));
    }

    /** A page of the read {@code requestId} arrived, the {@code pages}th: the answer holds those before it too. */
    void onDiscussions(long requestId, DiscussionClient.Listed answer, int pages) {
        update(requestId, tab -> tab.answered(answer, pages));
    }

    void onDiscussionsFailure(long requestId, String message) {
        update(requestId, tab -> tab.failed(message));
    }

    void onDiscussionsSignIn(long requestId) {
        update(requestId, DiscussionsTab::needingSignIn);
    }

    void onMoreDiscussions(long requestId, DiscussionClient.Listed answer) {
        updateGrowing(requestId, tab -> tab.grown(answer));
    }

    void onMoreDiscussionsFailure(long requestId, String message) {
        updateGrowing(requestId, tab -> tab.notGrown(message));
    }

    private void update(long requestId, UnaryOperator<DiscussionsTab> change) {
        if (open() != null && tab().requestId() == requestId) {
            setTab(change.apply(tab()));
        }
    }

    private void updateGrowing(long requestId, UnaryOperator<DiscussionsTab> change) {
        if (open() != null && tab().waitsForMore(requestId)) {
            setTab(change.apply(tab()));
        }
    }
}
