package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Change;
import io.github.jonesbusy.ghluna.github.DiscussionClient.CommentAction;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Field;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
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
                && open().work().discussion().isEmpty()
                && open().work().section() == Section.DISCUSSIONS;
    }

    /** The discussion on screen. */
    Optional<DiscussionScreen> shownDiscussion() {
        return host.state().screen() == Screen.REPOSITORY && !open().work().detailOpen()
                ? open().work().discussion()
                : Optional.empty();
    }

    private Effect setDiscussion(DiscussionScreen screen) {
        host.setWork(open().work().withDiscussion(Optional.of(screen)));
        return Effect.NONE;
    }

    /** Enter on the tab: the discussion under the cursor. */
    Effect openSelected() {
        return tab().selected()
                .map(row -> {
                    long id = host.nextId();
                    setTab(tab().withNotice(Optional.empty()));
                    setDiscussion(DiscussionScreen.opening(id, row));
                    return (Effect) new Effect.LoadDiscussion(id, open().repo(), row.number());
                })
                .orElse(Effect.NONE);
    }

    /** Reads the discussion on screen again: its text and the cursor stay meanwhile. */
    Effect rereadDiscussion() {
        return open().work()
                .discussion()
                .map(screen -> {
                    long id = host.nextId();
                    setDiscussion(screen.requesting(id));
                    return (Effect) new Effect.LoadDiscussion(id, open().repo(), screen.number());
                })
                .orElse(Effect.NONE);
    }

    /**
     * The keys of an open discussion. Those of the tab under it, or of a pull request, do nothing here; empty for one
     * that does the same on every screen.
     */
    Optional<Effect> discussionCommand(DiscussionScreen screen, Command command, int pageRows) {
        OptionalInt step = AppModel.scrollStep(command, pageRows);
        if (step.isPresent()) {
            return Optional.of(setDiscussion(screen.moved(step.getAsInt())));
        }
        return switch (command) {
            case CLOSE, EDIT_TITLE, RESET, HISTORY, LOCK ->
                Optional.of(screen.manageable()
                        .map(row -> manage(screen, row, command))
                        .orElse(Effect.NONE));
            case APPROVE ->
                Optional.of(screen.answerTarget()
                        .map(entry -> propose(
                                screen,
                                new DiscussionOperation.CommentChange(
                                        entry.id(),
                                        entry.answer() ? CommentAction.UNMARK : CommentAction.MARK,
                                        "",
                                        entry.answer()
                                                ? "Unmark this answer"
                                                : screen.discussion().get().answered()
                                                        ? "Replace the current answer with this entry"
                                                        : "Mark this entry as the answer")))
                        .orElse(Effect.NONE));
            case MODERATE ->
                Optional.of(screen.moderation()
                        .map(menu -> popup(Optional.of(menu)))
                        .orElse(Effect.NONE));
            case CHANGE_SCOPE, REPLY -> Optional.of(compose(screen, command == Command.REPLY));
            case REACT -> Optional.of(react(screen));
            case UPDATE ->
                Optional.of(screen.actionable()
                        .filter(entry -> entry.permissions().upvote() || entry.upvoted())
                        .map(entry -> propose(
                                screen,
                                new DiscussionOperation.Vote(
                                        entry.id(),
                                        !entry.upvoted(),
                                        entry.kind() == DiscussionScreen.Kind.DESCRIPTION
                                                ? "the description"
                                                : "@" + entry.comment().author() + "'s comment")))
                        .orElse(Effect.NONE));
            case WATCH ->
                Optional.of(screen.watch().map(watch -> propose(screen, watch)).orElse(Effect.NONE));
            case OPEN -> Optional.of(read(screen));
            case REFRESH -> Optional.of(rereadDiscussion());
            // Tab leaves a pull request for the tabs too
            case CLOSE_OVERLAY, NEXT_TAB, PREVIOUS_TAB -> {
                host.setWork(open().work().withDiscussion(Optional.empty()));
                yield Optional.of(Effect.NONE);
            }
            case QUIT,
                    EXIT,
                    TOGGLE_HELP,
                    OPEN_BROWSER,
                    COPY_LINK,
                    SELECT_TEXT,
                    SHOW_DASHBOARD,
                    SHOW_INBOX,
                    SHOW_FEED,
                    SHOW_PICKER -> Optional.empty();
            default -> Optional.of(Effect.NONE);
        };
    }

    /** Enter on an entry: its whole text in the comment popup. */
    private Effect read(DiscussionScreen screen) {
        Optional<DiscussionScreen.Entry> entry = screen.selected();
        if (entry.isEmpty()) {
            return Effect.NONE;
        }
        if (entry.get().deleted()) {
            return setDiscussion(
                    screen.withNote(Optional.of(Note.info("This comment was deleted: GitHub keeps no text of it"))));
        }
        host.showReader(
                new AppState.Reader(entry.get().comment(), 0, entry.get().kind() == DiscussionScreen.Kind.DESCRIPTION));
        return Effect.NONE;
    }

    void onDiscussion(long requestId, DiscussionClient.Conversation answer) {
        updateDiscussion(requestId, screen -> screen.answered(answer));
        if (open() != null
                && open().work()
                        .discussion()
                        .filter(screen -> screen.requestId() == requestId)
                        .isPresent()) {
            setTab(tab().updated(answer.detail().discussion()));
        }
    }

    void onDiscussionFailure(long requestId, String message) {
        updateDiscussion(requestId, screen -> screen.failed(message));
    }

    void onDiscussionSignIn(long requestId) {
        updateDiscussion(requestId, DiscussionScreen::needingSignIn);
    }

    private void updateDiscussion(long requestId, UnaryOperator<DiscussionScreen> change) {
        if (open() != null) {
            open().work()
                    .discussion()
                    .filter(screen -> screen.requestId() == requestId)
                    .ifPresent(screen -> setDiscussion(change.apply(screen)));
        }
    }

    /** The keys that mean something of their own on the tab; empty for one that does what it does on every tab. */
    Optional<Effect> command(Command command) {
        return switch (command) {
            case CLOSE ->
                Optional.of(tab().selected()
                        .filter(Discussion::canToggle)
                        .map(row -> toggle(DiscussionScreen.opening(0, row), row, "RESOLVED"))
                        .orElse(Effect.NONE));
            case FORK -> Optional.of(start());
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
                if (shownDiscussion().isPresent()) {
                    var screen = shownDiscussion().get();
                    var row = screen.discussion().get();
                    if (chosen.isEmpty()
                            || chosen.get().id().equals(row.category().id())) yield Effect.NONE;
                    yield change(
                            screen,
                            new Change(Field.CATEGORY, chosen.get().id()),
                            "Move to " + chosen.get().name()
                                    + (row.answered() && !chosen.get().answerable()
                                            ? " (this category does not support answers)"
                                            : ""));
                }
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
                popup -> popup.withCategories(
                        categories,
                        shownDiscussion()
                                .flatMap(DiscussionScreen::discussion)
                                .map(Discussion::category)
                                .or(() -> tab().scope().category())));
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

    /**
     * What {@code o} opens: the comment under the cursor of an open discussion, or the selected discussion, or the list
     * on GitHub without one.
     */
    static String url(OpenRepo open) {
        Optional<DiscussionScreen> screen = open.work().discussion();
        if (screen.isPresent()) {
            return screen.get()
                    .selected()
                    .map(DiscussionScreen.Entry::url)
                    .or(() -> screen.get().discussion().map(row -> row.url()))
                    .orElse("https://github.com/" + open.repo().fullName() + "/discussions/"
                            + screen.get().number());
        }
        return open.work()
                .discussions()
                .selected()
                .map(Discussion::url)
                .filter(url -> !url.isBlank())
                .orElse("https://github.com/" + open.repo().fullName() + "/discussions");
    }

    /** A note on the open discussion, or else on the tab. */
    void note(Note note) {
        shownDiscussion()
                .ifPresentOrElse(
                        screen -> setDiscussion(screen.withNote(Optional.of(note))),
                        () -> setTab(tab().withNotice(Optional.of(note))));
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

    Effect react(DiscussionScreen screen) {
        return screen.actionable()
                .filter(entry -> entry.permissions().react())
                .map(entry -> {
                    var tally = entry.comment().reactions();
                    var picker = PullPopup.React.loading(
                                    0, entry.comment(), entry.kind() == DiscussionScreen.Kind.DESCRIPTION)
                            .withReactions(new Reactions(entry.id(), tally.counts(), tally.mine(), true));
                    return picker(screen, picker);
                })
                .orElse(Effect.NONE);
    }

    private Effect picker(DiscussionScreen screen, PullPopup.React picker) {
        return setDiscussion(screen.editing(new DiscussionScreen.Edit(Optional.of(picker), Optional.empty(), 0)));
    }

    private Effect propose(DiscussionScreen screen, DiscussionOperation operation) {
        return setDiscussion(
                screen.editing(new DiscussionScreen.Edit(screen.edit().picker(), Optional.of(operation), 0)));
    }

    Effect editCommand(DiscussionScreen screen, Command command) {
        var edit = screen.edit();
        if (edit.running() != 0) return Effect.NONE;
        if (command == Command.QUIT) return Effect.QUIT;
        if (edit.proposed().isPresent()) {
            if (command == Command.CLOSE
                    && edit.proposed().get() instanceof DiscussionOperation.Manage manage
                    && manage.change().field() == Field.CLOSE)
                return toggle(
                        screen,
                        screen.discussion().get(),
                        switch (manage.change().value()) {
                            case "RESOLVED" -> "OUTDATED";
                            case "OUTDATED" -> "DUPLICATE";
                            default -> "RESOLVED";
                        });
            if (command == Command.CLOSE_OVERLAY && screen.fromTabProposal()) return backToList(Optional.empty());
            if (command == Command.CLOSE_OVERLAY)
                return setDiscussion(screen.editing(new DiscussionScreen.Edit(edit.picker(), Optional.empty(), 0)));
            if (command != Command.OPEN) return Effect.NONE;
            long id = host.nextId();
            setDiscussion(screen.editing(new DiscussionScreen.Edit(edit.picker(), Optional.empty(), id))
                    .withNote(Optional.of(Note.info("Saving…"))));
            return new Effect.RunDiscussion(
                    id, open().repo(), screen.number(), edit.proposed().get());
        }
        var react = (PullPopup.React) edit.picker().orElseThrow();
        return switch (command) {
            case MOVE_UP -> picker(screen, react.moved(-1));
            case MOVE_DOWN -> picker(screen, react.moved(1));
            case HOME -> picker(screen, react.moved(-AppModel.FAR));
            case END -> picker(screen, react.moved(AppModel.FAR));
            case MARK -> picker(screen, react.toggled());
            case CLOSE_OVERLAY -> setDiscussion(screen.editing(DiscussionScreen.Edit.NONE));
            case OPEN -> {
                var chosen = react.change().isPresent() ? react : react.toggled();
                yield propose(
                        screen.editing(new DiscussionScreen.Edit(Optional.of(chosen), Optional.empty(), 0)),
                        new DiscussionOperation.React(
                                (PullChange.Reactions) chosen.change().orElseThrow()));
            }
            default -> Effect.NONE;
        };
    }

    void changed(long id, DiscussionOperation.Result result) {
        if (open() == null) return;
        open().work()
                .discussion()
                .filter(screen -> screen.edit().running() == id && id != 0)
                .ifPresent(screen -> {
                    if (screen.fromTabProposal() && result instanceof DiscussionOperation.Managed managed) {
                        setTab(tab().updated(managed.detail().discussion()));
                        backToList(Optional.empty());
                        return;
                    }
                    var updated =
                            DiscussionOperation.updated(screen.conversation().orElseThrow(), result);
                    setDiscussion(screen.answered(updated).editing(DiscussionScreen.Edit.NONE));
                    setTab(tab().updated(updated.detail().discussion()));
                });
    }

    void failed(long id, String message) {
        if (open() == null) return;
        if (open().work()
                .discussion()
                .filter(screen -> screen.fromTabProposal() && screen.edit().running() == id)
                .isPresent()) {
            backToList(Optional.of(Note.refused(message)));
            return;
        }

        open().work()
                .discussion()
                .filter(screen -> screen.edit().running() == id && id != 0)
                .ifPresent(screen -> setDiscussion(
                        screen.editing(new DiscussionScreen.Edit(screen.edit().picker(), Optional.empty(), 0))
                                .withNote(Optional.of(Note.refused(message)))));
    }

    Effect popup(Optional<PullPopup> value) {
        var screen = shownDiscussion().orElseThrow();
        return setDiscussion(screen.editing(new DiscussionScreen.Edit(value, Optional.empty(), 0)));
    }

    private Effect compose(DiscussionScreen screen, boolean reply) {
        if (screen.loading()
                || screen.conversation().isEmpty()
                || reply && screen.actionable().isEmpty()) return Effect.NONE;
        PullPopup.Compose draft = PullPopup.Compose.blank();
        if (reply) {
            var entry = screen.selected().orElseThrow();
            if (entry.kind() == DiscussionScreen.Kind.DESCRIPTION)
                draft = PullPopup.Compose.replyingTo(
                        entry.comment(), host.state().picker().login());
            else {
                String author = entry.comment().author();
                String start = entry.kind() == DiscussionScreen.Kind.REPLY ? "@" + author + " " : "";
                draft = new PullPopup.Compose(
                        Optional.of(author), start, TextEdit.of("").typed(start), false, OptionalInt.empty());
            }
        }
        popup(Optional.of(draft));
        if (screen.conversation().get().detail().lock().locked())
            note(Note.refused("Locked discussion. Only collaborators can comment"));
        return Effect.NONE;
    }

    Effect post(PullPopup.Compose draft) {
        var screen = shownDiscussion().orElseThrow();
        if (draft.change().isEmpty()) {
            note(Note.refused(draft.nothingToPost()));
            return Effect.NONE;
        }
        var parent = draft.replyTo().isPresent() ? screen.parent() : Optional.<String>empty();
        return propose(
                screen,
                new DiscussionOperation.Post(
                        screen.discussion().orElseThrow().id(),
                        ((PullChange.Comment) draft.change().get()).body(),
                        parent,
                        parent.flatMap(id -> draft.replyTo())));
    }

    Effect refreshAfter(long id, DiscussionOperation.Refresh result) {
        if (open() == null) return Effect.NONE;
        return open().work()
                .discussion()
                .filter(screen -> screen.edit().running() == id && id != 0)
                .map(screen -> {
                    long request = host.nextId();
                    setDiscussion(screen.editing(DiscussionScreen.Edit.NONE)
                            .requesting(request)
                            .focusing(result.focus()));
                    return (Effect) new Effect.LoadDiscussion(request, open().repo(), screen.number());
                })
                .orElse(Effect.NONE);
    }

    Effect changeBody(PullPopup.Body body) {
        if (body.comment().isEmpty() && body.changed() && !body.edit().text().isBlank())
            return change(
                    shownDiscussion().get(), new Change(Field.BODY, body.edit().text()), "Update description");
        if (!body.changed() || body.edit().text().isBlank()) {
            note(Note.refused("Enter changed, nonblank text"));
            return Effect.NONE;
        }
        return propose(
                shownDiscussion().orElseThrow(),
                new DiscussionOperation.CommentChange(
                        body.comment().orElseThrow().nodeId(),
                        CommentAction.EDIT,
                        body.edit().text(),
                        "Edit your comment"));
    }

    Effect moderate(PullPopup.Moderate.Choice choice) {
        var screen = shownDiscussion().orElseThrow();
        var entry = screen.selected().orElseThrow();
        if (choice.operation() != PullOperation.DELETE_COMMENT)
            return propose(screen, new DiscussionOperation.Moderate(entry.id(), choice));
        String replies = entry.replyCount() == 0
                ? ""
                : " with " + entry.replyCount() + (entry.replyCount() == 1 ? " reply" : " replies");
        return propose(
                screen,
                new DiscussionOperation.CommentChange(
                        entry.id(), CommentAction.DELETE, "", "Delete this comment" + replies));
    }

    private Effect showDraft(RepoPopup.NewIssue issue) {
        host.setWork(open().work().withPopup(Optional.ofNullable(issue)));
        return Effect.NONE;
    }

    private Effect start() {
        long id = host.nextId();
        showDraft(RepoPopup.NewIssue.loading(id).forDiscussion(new DiscussionClient.Destination("", List.of())));
        return new Effect.DiscussionDestinations(id, open().repo());
    }

    private Optional<RepoPopup.NewIssue> draft() {
        if (open() == null) return Optional.empty();
        return open().work()
                .popup()
                .filter(RepoPopup.NewIssue.class::isInstance)
                .map(RepoPopup.NewIssue.class::cast)
                .filter(issue -> issue.destination().isPresent());
    }

    void destinations(long id, DiscussionClient.Destination destination) {
        if (destination.categories().isEmpty()) {
            destinationFailure(id, "No categories available for posting");
            return;
        }
        draft().filter(issue -> issue.requestId() == id).ifPresent(issue -> {
            var templates = new IssueTemplates(
                    destination.categories().stream()
                            .map(category -> category.template("", ""))
                            .toList(),
                    false,
                    List.of(),
                    open().repo().fullName());
            var menu = issue.forDiscussion(destination).withTemplates(templates);
            int selected = tab().scope()
                    .category()
                    .map(category -> destination.categories().stream()
                            .map(DiscussionClient.Category::id)
                            .toList()
                            .indexOf(category.id()))
                    .orElse(0);
            showDraft(menu.moved(Math.max(0, selected)));
        });
    }

    void destinationFailure(long id, String reason) {
        draft().filter(issue -> issue.requestId() == id).ifPresent(issue -> {
            showDraft(null);
            note(Note.refused(reason));
        });
    }

    Effect choose(RepoPopup.NewIssue issue) {
        var category = issue.destination().get().categories().get(issue.clampedCursor());
        if (category.slug().equals("polls"))
            return new Effect.OpenUrl(
                    "https://github.com/" + open().repo().fullName() + "/discussions/new?category=polls");
        long id = host.nextId();
        showDraft(issue.started(id));
        return new Effect.DiscussionForm(id, open().repo(), category);
    }

    void form(long id, IssueTemplate template, Optional<String> error) {
        draft().filter(issue -> issue.running().orElse(0L) == id)
                .ifPresent(issue -> showDraft(issue.withDraft(Optional.of(RepoPopup.NewIssue.Draft.of(template)))
                        .withNote(error)));
    }

    Effect create(RepoPopup.NewIssue issue) {
        var draft = issue.draft().orElseThrow();
        long id = host.nextId();
        showDraft(issue.started(id));
        return new Effect.CreateDiscussion(
                id,
                issue.destination().get().repositoryId(),
                draft.template().file(),
                draft.title().text().strip(),
                draft.body().text());
    }

    Effect created(long id, Discussion row) {
        if (draft().filter(issue -> issue.running().orElse(0L) == id).isEmpty()) return Effect.NONE;
        showDraft(null);
        setTab(tab().including(row));
        long read = host.nextId();
        setDiscussion(DiscussionScreen.opening(read, row));
        return new Effect.LoadDiscussion(read, open().repo(), row.number());
    }

    void creationFailed(long id, String error) {
        draft().filter(issue -> issue.running().orElse(0L) == id)
                .ifPresent(issue -> showDraft(issue.withNote(Optional.of(error))));
    }

    private Effect backToList(Optional<Note> note) {
        host.setWork(open().work().withDiscussion(Optional.empty()).withDiscussions(tab().withNotice(note)));
        return Effect.NONE;
    }

    private Effect change(DiscussionScreen screen, Change change, String prompt) {
        return propose(
                screen, new DiscussionOperation.Manage(screen.discussion().get().id(), change, prompt));
    }

    private Effect toggle(DiscussionScreen screen, Discussion row, String reason) {
        return row.closed()
                ? change(screen, new Change(Field.REOPEN, ""), "Reopen discussion")
                : change(
                        screen,
                        new Change(Field.CLOSE, reason),
                        "Close as " + reason.toLowerCase(Locale.ROOT) + " (x changes reason)");
    }

    private Effect manage(DiscussionScreen screen, Discussion row, Command command) {
        return switch (command) {
            case CLOSE -> row.canToggle() ? toggle(screen, row, "RESOLVED") : Effect.NONE;
            case EDIT_TITLE ->
                row.access().update() ? popup(Optional.of(PullPopup.Title.of(row.title()))) : Effect.NONE;
            case RESET -> row.access().update() ? openCategories() : Effect.NONE;
            case LOCK ->
                row.locked()
                        ? change(screen, new Change(Field.UNLOCK, ""), "Unlock conversation")
                        : popup(Optional.of(PullPopup.Lock.of()));
            case HISTORY -> {
                if (!row.access().label()) yield Effect.NONE;
                long id = host.nextId();
                popup(Optional.of(PullPopup.Labels.loading(id, row.labels())));
                yield new Effect.DiscussionLabels(id, open().repo());
            }
            default -> Effect.NONE;
        };
    }

    Effect title(PullPopup.Title title) {
        if (title.change().isEmpty()) {
            note(Note.refused("Enter a different nonblank title"));
            return Effect.NONE;
        }
        return change(
                shownDiscussion().get(),
                new Change(Field.TITLE, title.text().strip()),
                "Rename to " + title.text().strip());
    }

    Effect lock(PullPopup.Lock lock) {
        var reason = PullPopup.Lock.choices().get(lock.cursor());
        return change(
                shownDiscussion().get(),
                new Change(Field.LOCK, reason.map(Enum::name).orElse("")),
                PullPopup.Lock.label(reason));
    }

    void labels(long id, DiscussionClient.Labels labels) {
        shownDiscussion().ifPresent(screen -> {
            if (screen.popup().orElse(null) instanceof PullPopup.Labels menu && menu.requestId() == id) {
                var ready = menu.withAvailable(List.copyOf(labels.ids().keySet()), labels.colors());
                setDiscussion(screen.withLabels(labels.ids())
                        .editing(new DiscussionScreen.Edit(Optional.of(ready), Optional.empty(), 0)));
            }
        });
    }

    void labelsFailed(long id, String message) {
        if (shownDiscussion().flatMap(DiscussionScreen::popup).orElse(null) instanceof PullPopup.Labels menu
                && menu.requestId() == id) popup(Optional.of(menu.withFailure(message)));
    }

    Effect applyLabels(PullPopup.Labels menu) {
        var screen = shownDiscussion().get();
        if (menu.change().orElse(null) instanceof PullChange.Labels diff) {
            var ids = screen.labelIds();
            if (!ids.keySet().containsAll(diff.added()) || !ids.keySet().containsAll(diff.removed())) {
                note(Note.refused("Labels changed. Reopen the picker"));
                return Effect.NONE;
            }
            return change(
                    screen,
                    new Change(
                            Field.LABELS,
                            "",
                            diff.added().stream().map(ids::get).toList(),
                            diff.removed().stream().map(ids::get).toList()),
                    "Labels: add " + diff.added() + ", remove " + diff.removed());
        }
        return popup(Optional.empty());
    }

    Effect byTitle(String title) {
        long id = host.nextId();
        setTab(tab().withScope(new Scope(true, Optional.empty()))
                .withFilter(ListFilter.initial().withKeyword(title, false))
                .searching(id));
        return new Effect.FindDiscussion(id, open().repo(), title);
    }

    Effect foundTitle(long id, String title, DiscussionClient.Listed answer) {
        if (open() == null || !tab().found().waitsFor(id)) return Effect.NONE;
        onFound(id, answer, 1);
        var exact = answer.discussions().stream()
                .filter(row -> row.title().equals(title))
                .toList();
        if (!onTab()
                || host.state().repoPopup().isPresent()
                || !tab().filter().keyword().equals(title)) return Effect.NONE;
        if (exact.size() != 1
                || answer.next().isPresent()
                || answer.total() > answer.discussions().size()) {
            note(Note.info("No unique title match. Choose a discussion"));
            return loadList();
        }
        long read = host.nextId();
        int number = exact.getFirst().number();
        setDiscussion(DiscussionScreen.linked(read, number));
        return new Effect.LoadDiscussion(read, open().repo(), number);
    }
}
