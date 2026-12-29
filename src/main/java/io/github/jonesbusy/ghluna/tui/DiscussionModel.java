package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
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
            case CHANGE_SCOPE ->
                Optional.of(
                        narrow(new Scope(!tab().scope().closed(), tab().scope().category())));
            case RESET -> Optional.of(openCategories());
            case SORT -> Optional.of(openSort());
            // The discussions hide no stale ones
            case TOGGLE_STALE -> Optional.of(Effect.NONE);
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

    /**
     * Reads the discussions, as many pages as the tab holds, and searches the keyword again when GitHub answered it.
     * Those on screen stay meanwhile.
     */
    Effect load() {
        FoundDiscussions found = tab().found();
        boolean searched = found.answers(tab().filter().keyword());
        Effect list = loadList();
        return searched ? Effect.all(list, search(Math.max(1, found.pages()))) : list;
    }

    private Effect loadList() {
        long id = host.nextId();
        DiscussionsTab tab = tab();
        int pages = tab.pagesToRead();
        setTab(tab.requesting(id));
        return new Effect.LoadDiscussions(id, open().repo(), tab.scope(), pages);
    }

    /** The list read for another scope, and a keyword GitHub answered searched in it. */
    private Effect narrow(Scope scope) {
        DiscussionsTab before = tab();
        setTab(before.withScope(scope));
        Effect list = loadList();
        return before.found().answers(before.filter().keyword()) ? Effect.all(list, search(1)) : list;
    }

    /** Esc on a tab narrowed to one category: every category again. Empty when it is not narrowed. */
    Optional<Effect> leaveCategory() {
        if (!onTab()) {
            return Optional.empty();
        }
        Scope scope = tab().scope();
        return scope.category().isPresent()
                ? Optional.of(narrow(new Scope(scope.closed(), Optional.empty())))
                : Optional.empty();
    }

    private Effect openSort() {
        List<String> options = Arrays.stream(DiscussionSort.values())
                .map(DiscussionSort::label)
                .toList();
        int current = tab().sort().ordinal();
        host.showSortMenu(new AppState.SortMenu(options, current, current));
        return Effect.NONE;
    }

    void sort(int index) {
        setTab(tab().withSort(DiscussionSort.values()[index]));
    }

    /**
     * Enter while the keyword is typed: on a list that holds only the newest of GitHub's discussions, GitHub's search is
     * asked for it.
     */
    Effect searchOnEnter() {
        DiscussionsTab tab = tab();
        setTab(tab.withFilter(tab.filter().withTyping(false)));
        if (!tab.wantsSearch()) {
            return Effect.NONE;
        }
        // The same keyword again reads as far as was scrolled, so its rows stay where they were
        FoundDiscussions found = tab.found();
        return search(found.answers(tab.filter().keyword()) ? Math.max(1, found.pages()) : 1);
    }

    private Effect search(int pages) {
        long id = host.nextId();
        setTab(tab().searching(id));
        return new Effect.SearchDiscussions(id, terms(), Optional.empty(), pages);
    }

    private String terms() {
        DiscussionsTab tab = tab();
        return DiscussionSearch.terms(tab.filter().keyword(), open().repo(), tab.scope(), tab.categoryNames());
    }

    private Effect openCategories() {
        long id = host.nextId();
        host.setRepoPopup(RepoPopup.Categories.loading(id));
        return new Effect.LoadDiscussionCategories(id, open().repo());
    }

    /** The category popup: Enter narrows the tab to the one under the cursor, o opens it on GitHub, Esc closes. */
    Effect categoriesCommand(RepoPopup.Categories popup, Command command, int pageRows) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case MOVE_UP -> host.setRepoPopup(popup.moved(-1));
            case MOVE_DOWN -> host.setRepoPopup(popup.moved(1));
            case PAGE_UP -> host.setRepoPopup(popup.moved(-pageRows));
            case PAGE_DOWN -> host.setRepoPopup(popup.moved(pageRows));
            case HOME -> host.setRepoPopup(popup.moved(-popup.cursor()));
            case END ->
                host.setRepoPopup(popup.moved(popup.categories().map(List::size).orElse(0)));
            case REFRESH -> openCategories();
            case CLOSE_OVERLAY -> host.setRepoPopup(Optional.empty());
            case OPEN -> {
                if (popup.categories().isEmpty()) {
                    yield Effect.NONE;
                }
                host.setRepoPopup(Optional.empty());
                Scope scope = tab().scope();
                Optional<DiscussionCategory> chosen = popup.chosen();
                yield chosen.map(DiscussionCategory::id).equals(scope.category().map(DiscussionCategory::id))
                        ? Effect.NONE
                        : narrow(new Scope(scope.closed(), chosen));
            }
            default -> Effect.NONE;
        };
    }

    void onCategories(long requestId, List<DiscussionCategory> categories) {
        host.updateRepoPopup(
                requestId,
                RepoPopup.Categories.class,
                popup -> popup.withCategories(categories, tab().scope().category()));
    }

    void onCategoriesFailure(long requestId, String message) {
        host.updateRepoPopup(requestId, RepoPopup.Categories.class, popup -> popup.withFailure(message));
    }

    /** The next page, when the cursor nears the end of the ones read and GitHub has more. */
    Effect grow() {
        DiscussionsTab tab = tab();
        if (tab.wantsMoreFound()) {
            long id = host.nextId();
            setTab(tab.withFound(tab.found().withGrowing(OptionalLong.of(id))));
            return new Effect.SearchDiscussions(id, terms(), tab.found().next(), 1);
        }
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

    /** What GitHub's search found: from its first page, {@code pages} of them, or the page after those found. */
    void onFound(long requestId, DiscussionClient.Listed answer, int pages) {
        if (open() == null) {
            return;
        }
        FoundDiscussions found = tab().found();
        if (found.waitsFor(requestId)) {
            setTab(tab().withFound(found.answered(answer, pages)));
        } else if (found.waitsForMore(requestId)) {
            setTab(tab().withFound(found.grown(answer)));
        }
    }

    /** GitHub's search failed: the list keeps its own matches and what was found before, and says why. */
    void onFoundFailure(long requestId, String message) {
        if (open() == null) {
            return;
        }
        FoundDiscussions found = tab().found();
        if (found.waitsFor(requestId)) {
            setTab(tab().withFound(found.failed(message)));
        } else if (found.waitsForMore(requestId)) {
            setTab(tab().withFound(found.withGrowing(OptionalLong.empty()))
                    .withNotice(Optional.of(Note.refused("Cannot search GitHub further: " + message))));
        }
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
