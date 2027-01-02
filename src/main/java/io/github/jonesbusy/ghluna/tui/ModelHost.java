package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * What a model of one area ({@link AgentModel}, {@link SecurityModel}, {@link DiscussionModel}) needs from the rest of the screen: the state, and
 * the few ways to change it. {@link AppModel} is behind it. Keep it small.
 */
interface ModelHost {
    /** {@code value} with {@code added} at the caret of the input typed. */
    String typedInto(String value, String added);

    /** {@code value} without the character before the caret. */
    String erasedFrom(String value);

    /** {@code value} with the word at the caret completed. */
    String completedIn(String value, List<String> vocabulary);

    /** The state without the agents, which {@link AgentModel} keeps. */
    AppState state();

    int width();

    int height();

    long nextId();

    /** The open repository with {@code work} in place of its tabs and lists. */
    void setWork(RepoWork work);

    void showScreen(Screen screen, Screen home, OpenRepo open);

    /** Reads the open repository again, with the pull request or the issue open in it. */
    Effect reloadRepo();

    Effect refreshAssignment();

    void composeFollowUp();

    /** Reads the pull request or the issue on screen. */
    Effect loadItem();

    Effect loadDashboard();

    /** Asks again for what a popup of the repository still waited for when it was left. */
    Effect backTo(Optional<RepoPopup> popup);

    Optional<Path> localClone(RepoRef repo);

    /** Every clone the scan found so far, with the one gh-luna was started in. */
    List<LocalClone> clones();

    boolean changeRunsInOpenRepo();

    Effect openTextLinks(TextLinks list, RepoRef repo);

    Effect textLinksCommand(TextLinks list, Command command, int pageRows);

    /**
     * The keys that read a diff of git's: the cursor, the files, the hash of its commit.
     *
     * @param set puts the diff back where it is shown
     * @param close what Esc does
     */
    Effect readDiff(PullPopup.Diff diff, Command command, Function<PullPopup.Diff, Effect> set, Supplier<Effect> close);

    /** Shows {@code popup} over the repository, or none. */
    Effect setRepoPopup(Optional<? extends RepoPopup> popup);

    default Effect setRepoPopup(RepoPopup popup) {
        return setRepoPopup(Optional.of(popup));
    }

    /** Changes the popup that waits for {@code requestId}, even while another is written over it. */
    <T extends RepoPopup> void updateRepoPopup(long requestId, Class<T> kind, UnaryOperator<T> change);

    /** Shows a comment or a description in full, over the screen. */
    void showReader(AppState.Reader reader);

    void showSortMenu(AppState.SortMenu menu);

    /** Opens a pull request of any repository over the item or the list on screen, which Esc brings back. */
    Effect openLinkedPull(ItemRef pull);

    /** Opens a pull request of the open repository on its screen, the popup kept under it. */
    Effect openPull(int number);

    /** The keys of the link chosen in a text of {@code visible} rows; empty when the page handles the key. */
    Optional<Effect> linkCommand(Command command, int visible, int scroll, IntFunction<Effect> scrollTo);

    /** The sessions deleted right after a merge are settled: {@code outcome} says how it went. */
    void sessionsCleanedUp(Note outcome);

    /** What Esc does without the popup. */
    Effect closeOverlay();
}
