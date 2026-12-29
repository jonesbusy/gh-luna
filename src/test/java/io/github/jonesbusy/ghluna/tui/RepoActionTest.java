package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.OpenPulls;
import io.github.jonesbusy.ghluna.github.RepoInfo.Details;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Forking a repository of the list, and deleting one of the user's own forks, each from a popup. */
class RepoActionTest {

    private static final RepoRef UPSTREAM = new RepoRef("jenkinsci", "plugin");
    private static final RepoRef MY_FORK = new RepoRef("octocat", "fork");
    private static final RepoRef MINE = new RepoRef("octocat", "gh-luna");

    /** The list in the everything scope: someone else's repository, the user's fork, and the user's own repository. */
    static AppModel list() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of("my-org", "jenkinsci")));
        model.onRemote(
                id,
                new RepoListing.Listed(
                        "octocat",
                        "GH_TOKEN",
                        List.of(UPSTREAM, MY_FORK, MINE),
                        Map.of(MY_FORK, new RepoFlags(true, false))));
        return model;
    }

    /** Moves the cursor to the row of {@code repo}. */
    static void select(AppModel model, RepoRef repo) {
        model.update(Command.HOME);
        for (int step = 0; step < 20; step++) {
            if (model.state()
                    .picker()
                    .selected()
                    .map(entry -> entry.repo().equals(repo))
                    .orElse(false)) {
                return;
            }
            model.update(Command.MOVE_DOWN);
        }
        throw new AssertionError("Not in the list: " + repo);
    }

    static RepoAction popup(AppModel model) {
        return model.state().repoAction().orElseThrow();
    }

    static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void nOffersTheUserFirstThenTheirOrganisationsButNotTheOwner() {
        AppModel model = list();
        select(model, UPSTREAM);

        assertEquals(Effect.NONE, model.update(Command.FORK));

        RepoAction.Fork fork = assertInstanceOf(RepoAction.Fork.class, popup(model));
        assertEquals(List.of("octocat", "my-org"), fork.targets(), "jenkinsci owns it: no fork into itself");
        assertEquals("octocat", fork.target(), "personal by default");
    }

    @Test
    void enterForksIntoTheChosenTargetAndTheListIsReadAgainAfter() {
        AppModel model = list();
        select(model, UPSTREAM);
        model.update(Command.FORK);
        model.update(Command.MOVE_DOWN);

        Effect.CreateFork create = assertInstanceOf(Effect.CreateFork.class, model.update(Command.OPEN));

        assertEquals(UPSTREAM, create.repo());
        assertEquals("my-org", create.target());
        assertTrue(create.organisation());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY), "esc waits while the fork runs");
        assertTrue(model.state().repoAction().isPresent());

        Effect after = model.onRepoActionDone(create.requestId(), true, "Forked into my-org/plugin");

        assertInstanceOf(Effect.Load.class, after);
        assertTrue(popup(model).outcome().orElseThrow().ok());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoAction().isEmpty());
    }

    @Test
    void aFailedForkSaysWhyAndReadsNothing() {
        AppModel model = list();
        select(model, UPSTREAM);
        model.update(Command.FORK);
        Effect.CreateFork create = (Effect.CreateFork) model.update(Command.OPEN);

        assertEquals(Effect.NONE, model.onRepoActionDone(create.requestId(), false, "octocat/plugin already exists"));

        assertFalse(popup(model).outcome().orElseThrow().ok());
    }

    @Test
    void theUsersOwnRepositoryIsNotForked() {
        AppModel model = list();
        select(model, MINE);

        model.update(Command.FORK);

        assertTrue(popup(model).finished());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void xDeletesTheUsersForkOnlyOnceItsNameIsTyped() {
        AppModel model = list();
        select(model, MY_FORK);
        Effect.CheckForks check = assertInstanceOf(Effect.CheckForks.class, model.update(Command.CLOSE));
        RepoAction.Bulk delete = assertInstanceOf(RepoAction.Bulk.class, popup(model));
        assertTrue(delete.typing());
        assertTrue(model.state().typingRepoName());
        type(model, "octocat/fork");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing runs before GitHub listed the pull requests");
        model.update(Command.CLOSE_OVERLAY);

        check = assertInstanceOf(Effect.CheckForks.class, model.update(Command.CLOSE));
        model.onForkChecked(check.requestId(), MY_FORK, OpenPulls.of(List.of()), Optional.empty());

        type(model, "octocat/for");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a partial name never deletes");
        type(model, "q");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "letters are text, q does not quit");
        model.update(Command.BACKSPACE);
        type(model, "k");

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(RepoAction.Change.DELETE_FORKS, run.change());
        assertEquals(List.of(RepoAction.Target.of(MY_FORK)), run.targets());
        assertEquals("octocat", run.login());
        assertFalse(run.force(), "GitHub is asked again just before, unless the user included forks with pulls");
        model.onRepoChangeStep(run.requestId(), MY_FORK, true, "Deleted on GitHub.");
        assertInstanceOf(Effect.Load.class, model.onRepoActionDone(run.requestId(), true, "Done."));
    }

    /** Opens {@code repo} from the list, on its overview, with GitHub's answer about it. */
    private static AppModel overview(RepoRef repo, boolean fork) {
        AppModel model = list();
        select(model, repo);
        model.update(Command.OPEN);
        model.onRepoInfo(
                model.state().open().requestId(),
                new Details(repo, fork, fork ? Optional.of(UPSTREAM) : Optional.empty(), "main"));
        return model;
    }

    @Test
    void xOnTheOverviewOfTheUsersForkDeletesItThenReadsItAgain() {
        AppModel model = overview(MY_FORK, true);
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        Effect.CheckForks check = assertInstanceOf(Effect.CheckForks.class, model.update(Command.CLOSE));
        RepoAction.Bulk delete = assertInstanceOf(RepoAction.Bulk.class, popup(model));
        assertTrue(delete.typing());
        model.onForkChecked(check.requestId(), MY_FORK, OpenPulls.of(List.of()), Optional.empty());

        type(model, "octocat/fork");
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(List.of(RepoAction.Target.of(MY_FORK)), run.targets());

        model.onRepoChangeStep(run.requestId(), MY_FORK, true, "Deleted on GitHub.");
        Effect.Batch after =
                assertInstanceOf(Effect.Batch.class, model.onRepoActionDone(run.requestId(), true, "Done."));
        assertTrue(after.effects().stream().anyMatch(Effect.Load.class::isInstance));
        assertTrue(after.effects().stream()
                .flatMap(effect -> effect instanceof Effect.Batch batch ? batch.effects().stream() : Stream.of(effect))
                .anyMatch(Effect.LoadRepo.class::isInstance));
    }

    @Test
    void xOnTheOverviewOfARepositoryThatIsNotAForkIsRefused() {
        AppModel model = overview(MINE, false);
        model.update(Command.CLOSE);
        RepoAction delete = popup(model);
        assertTrue(delete.finished());
        assertTrue(delete.outcome().orElseThrow().text().contains("not a fork"));
    }

    @Test
    void xOnTheOverviewOfSomeoneElsesForkIsRefused() {
        AppModel model = overview(UPSTREAM, true);
        model.update(Command.CLOSE);
        assertTrue(popup(model).finished());
        assertTrue(popup(model).outcome().orElseThrow().text().contains("not yours"));
    }

    private static List<String> bar(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    /** A clone of someone else's repository, with the signed-in user known. */
    private static AppModel cloneOfSomeoneElse(GitStatus status) {
        AppModel model = CloneFixtures.insideAClone(status);
        model.onOwners(
                model.state().picker().requestId(), new RepoListing.Owners("someone", "GH_TOKEN", List.of("my-org")));
        return model;
    }

    @Test
    void nOnTheOverviewForksTheRepositoryAndStaysThere() {
        AppModel model = overview(UPSTREAM, false);
        assertTrue(bar(model).contains("n fork"), bar(model).toString());

        assertEquals(Effect.NONE, model.update(Command.FORK));
        RepoAction.Fork fork = assertInstanceOf(RepoAction.Fork.class, popup(model));
        assertEquals(UPSTREAM, fork.repo());
        assertEquals(List.of("octocat", "my-org"), fork.targets());

        Effect.CreateFork create = assertInstanceOf(Effect.CreateFork.class, model.update(Command.OPEN));
        assertEquals(UPSTREAM, create.repo());
        assertInstanceOf(
                Effect.Load.class, model.onRepoActionDone(create.requestId(), true, "Forked into octocat/plugin"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoAction().isEmpty());
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        assertEquals(UPSTREAM, model.state().open().repo());
    }

    @Test
    void nOnTheOverviewOfTheUsersOwnRepositoryForksNothing() {
        AppModel model = overview(MINE, false);
        assertFalse(bar(model).contains("n fork"), bar(model).toString());
        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertTrue(model.state().repoAction().isEmpty());
    }

    @Test
    void nInACloneForksOnTheDefaultBranchOnly() {
        AppModel onDefault = cloneOfSomeoneElse(CloneFixtures.clean());
        assertTrue(bar(onDefault).contains("n fork"), bar(onDefault).toString());
        assertEquals(Effect.NONE, onDefault.update(Command.FORK));
        assertInstanceOf(RepoAction.Fork.class, popup(onDefault));

        AppModel pushed = cloneOfSomeoneElse(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 0, 0));
        assertFalse(bar(pushed).contains("n fork"), bar(pushed).toString());
        assertInstanceOf(Effect.LoadPullForm.class, pushed.update(Command.FORK));

        AppModel unpushed = cloneOfSomeoneElse(new GitStatus("feat/x", Optional.empty(), 0, 0, 0, 0));
        assertEquals(Effect.NONE, unpushed.update(Command.FORK));
        assertTrue(unpushed.state().repoAction().isEmpty(), "the note says to push the branch first");
    }

    @Test
    void aRepositoryThatIsNotAForkIsNeverOfferedForDeletion() {
        AppModel model = list();
        select(model, MINE);

        model.update(Command.CLOSE);

        RepoAction delete = popup(model);
        assertTrue(delete.finished());
        assertTrue(delete.outcome().orElseThrow().text().contains("not a fork"));
    }

    @Test
    void someoneElsesRepositoryIsNeverOfferedForDeletion() {
        AppModel model = list();
        select(model, UPSTREAM);

        model.update(Command.CLOSE);

        assertTrue(popup(model).finished());
    }

    @Test
    void escClosesThePopupBeforeAnythingRuns() {
        AppModel model = list();
        select(model, MY_FORK);
        model.update(Command.CLOSE);

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().repoAction().isEmpty());
    }

    @Test
    void anAnswerForAnotherRunIsDropped() {
        AppModel model = list();
        select(model, UPSTREAM);
        model.update(Command.FORK);
        Effect.CreateFork create = (Effect.CreateFork) model.update(Command.OPEN);

        assertEquals(Effect.NONE, model.onRepoActionDone(create.requestId() + 1, true, "elsewhere"));

        assertTrue(popup(model).running().isPresent());
    }

    static String frame(AppModel model, int width, int height) {
        AppView view = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
        return Frames.toPlainText(Frames.render(view.render(model.state(), width, height), width, height));
    }

    @Test
    void theForkPopupNamesEachDestinationAndFitsTheMinimumSize() {
        AppModel model = list();
        select(model, UPSTREAM);
        model.update(Command.FORK);
        for (int[] size : new int[][] {{80, 24}, {60, 16}}) {
            String frame = frame(model, size[0], size[1]);
            assertTrue(frame.contains("Fork jenkinsci/plugin into"), frame);
            assertTrue(frame.contains("octocat/plugin"), frame);
            assertTrue(frame.contains("my-org/plugin"), frame);
            assertTrue(frame.contains("enter"), frame);
        }
    }

    @Test
    void theDeletePopupWarnsAndShowsWhatIsTyped() {
        AppModel model = list();
        select(model, MY_FORK);
        Effect.CheckForks check = (Effect.CheckForks) model.update(Command.CLOSE);
        assertTrue(frame(model, 80, 24).contains("Asking GitHub for open pull requests"));
        model.onForkChecked(check.requestId(), MY_FORK, OpenPulls.of(List.of()), Optional.empty());
        type(model, "octo");
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("Delete octocat/fork on GitHub?"), frame);
        assertTrue(frame.contains("cannot be undone"), frame);
        assertTrue(frame.contains("> octo"), frame);
    }

    @Test
    void aDeletedForkLeavesWhatGitHubsSearchFoundToo() {
        FoundRepos found = new FoundRepos(List.of(MY_FORK, UPSTREAM), Map.of(), Map.of(), Map.of(), 2);
        PickerSearch search = PickerSearch.NONE.searching("fork", 1).answered(1, found);

        assertEquals(List.of(UPSTREAM), search.without(List.of(MY_FORK)).reposFor("fork"));
    }
}
