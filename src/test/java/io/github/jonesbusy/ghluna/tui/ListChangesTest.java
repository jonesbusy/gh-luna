package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.RepoActionTest.frame;
import static io.github.jonesbusy.ghluna.tui.RepoActionTest.popup;
import static io.github.jonesbusy.ghluna.tui.RepoActionTest.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.OpenPulls;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.RepoAction.Change;
import io.github.jonesbusy.ghluna.tui.RepoAction.Target;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Changes on the repositories of the list: marks, then sync, delete, archive and visibility, each confirmed first. */
class ListChangesTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef FORK_A = new RepoRef("octocat", "fork-a");
    private static final RepoRef FORK_B = new RepoRef("octocat", "fork-b");
    private static final RepoRef PUBLIC_A = new RepoRef("octocat", "public-a");
    private static final RepoRef PUBLIC_B = new RepoRef("octocat", "public-b");
    private static final RepoRef SECRET = new RepoRef("octocat", "secret");
    private static final RepoRef OLD = new RepoRef("octocat", "old");
    private static final RepoRef UPSTREAM = new RepoRef("jenkinsci", "plugin");
    private static final RepoRef GONE_A = new RepoRef("octocat", "gone-a");
    private static final RepoRef GONE_B = new RepoRef("octocat", "gone-b");
    private static final RepoRef GONE_OUT = new RepoRef("octocat", "gone-out");

    private static final RepoRef GONE_FORK = new RepoRef("octocat", "gone-fork");
    private static final RepoRef FORK_PARENT = new RepoRef("jenkinsci", "gone-fork");

    private static LocalClone clone(RepoRef repo, Path path) {
        return new LocalClone(repo, path, new Match(new Remote("origin", "git@github.com:" + repo.fullName()), repo));
    }

    /** The user's forks, public, private and archived repositories, someone else's, and clones GitHub lost. */
    private static AppModel list(List<RepoRef> extra) {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(
                id,
                List.of(
                        clone(GONE_A, ROOT.resolve("gone-a")),
                        clone(GONE_B, ROOT.resolve("nested/gone-b")),
                        clone(GONE_OUT, Path.of("/elsewhere/gone-out"))));
        model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        List<RepoRef> repos = new ArrayList<>(List.of(FORK_A, FORK_B, PUBLIC_A, PUBLIC_B, SECRET, OLD, UPSTREAM));
        repos.addAll(extra);
        Map<RepoRef, RepoFlags> flags = new HashMap<>();
        flags.put(FORK_A, new RepoFlags(true, false));
        flags.put(FORK_B, new RepoFlags(true, false));
        flags.put(UPSTREAM, new RepoFlags(true, false));
        flags.put(SECRET, new RepoFlags(false, false, true));
        flags.put(OLD, new RepoFlags(false, true));
        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", repos, flags));
        model.onGone(id, Set.of(GONE_A, GONE_B, GONE_OUT));
        return model;
    }

    private static AppModel list() {
        return list(List.of());
    }

    private static void select(AppModel model, RepoRef repo) {
        model.update(Command.HOME);
        for (int step = 0; step < 100; step++) {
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

    private static void mark(AppModel model, RepoRef... repos) {
        for (RepoRef repo : repos) {
            select(model, repo);
            model.update(Command.MARK);
        }
    }

    private static RepoAction.Bulk bulk(AppModel model) {
        return assertInstanceOf(RepoAction.Bulk.class, popup(model));
    }

    private static String refusal(AppModel model) {
        RepoAction action = popup(model);
        assertTrue(action.finished(), "refused before anything runs");
        return action.outcome().orElseThrow().text();
    }

    @Test
    void aMarkedRepositoryCarriesAnAsteriskOnItsRow() {
        AppModel model = list();
        mark(model, FORK_A);

        String row = frame(model, 80, 24)
                .lines()
                .filter(line -> line.contains("octocat/fork-a"))
                .findFirst()
                .orElseThrow();
        assertTrue(row.contains("*○ octocat/fork-a"), row);
    }

    @Test
    void spaceMarksAndUnmarksRepositoriesUpToTwenty() {
        List<RepoRef> many = new ArrayList<>();
        for (int index = 0; index < 25; index++) {
            many.add(new RepoRef("octocat", "many-" + (char) ('a' + index)));
        }
        AppModel model = list(many);
        mark(model, FORK_A);
        assertTrue(model.state().picker().isMarked(FORK_A));
        mark(model, FORK_A);
        assertFalse(model.state().picker().isMarked(FORK_A), "space again unmarks");

        mark(model, many.toArray(RepoRef[]::new));

        assertEquals(PickerState.MAX_MARKS, model.state().picker().marked().size());
        assertFalse(model.state().picker().isMarked(many.getLast()), "a mark past the most is refused");
        assertTrue(frame(model, 80, 24).contains("20 marked (the most)"));
    }

    @Test
    void anotherScopeDropsTheMarks() {
        AppModel model = list();
        mark(model, FORK_A);
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_UP);
        model.update(Command.OPEN);

        assertTrue(model.state().picker().marked().isEmpty());
    }

    @Test
    void syncRunsOnTheMarkedForksOnEnterAlone() {
        AppModel model = list();
        mark(model, FORK_A, FORK_B);
        select(model, PUBLIC_A);

        assertEquals(Effect.NONE, model.update(Command.SYNC_FORK));
        assertFalse(model.state().typingRepoName(), "a sync changes no data: Enter confirms it");

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(Change.SYNC_FORKS, run.change());
        assertEquals(List.of(Target.of(FORK_A), Target.of(FORK_B)), run.targets(), "the marks, not the cursor");
    }

    @Test
    void syncIsRefusedForARepositoryThatIsNotAFork() {
        AppModel model = list();
        mark(model, FORK_A, PUBLIC_A);

        model.update(Command.SYNC_FORK);

        assertTrue(refusal(model).contains("octocat/public-a is not a fork"), refusal(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void deletingSeveralForksTakesTheChangeAndTheCountTyped() {
        AppModel model = list();
        mark(model, FORK_A, FORK_B);
        Effect.CheckForks check = assertInstanceOf(Effect.CheckForks.class, model.update(Command.CLOSE));
        assertEquals(List.of(FORK_A, FORK_B), check.forks());
        model.onForkChecked(check.requestId(), FORK_A, OpenPulls.of(List.of()), Optional.empty());
        model.onForkChecked(check.requestId(), FORK_B, OpenPulls.of(List.of()), Optional.empty());
        assertEquals("delete 2 forks", bulk(model).phrase());

        type(model, "octocat/fork-a");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "one name does not confirm two forks");
        for (int index = 0; index < "octocat/fork-a".length(); index++) {
            model.update(Command.BACKSPACE);
        }
        type(model, "Delete 2 forks");

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(List.of(Target.of(FORK_A), Target.of(FORK_B)), run.targets());
    }

    @Test
    void aForkWithOpenPullRequestsIsSkippedUnlessTabIncludesIt() {
        AppModel model = list();
        mark(model, FORK_A, FORK_B);
        Effect.CheckForks check = (Effect.CheckForks) model.update(Command.CLOSE);
        model.onForkChecked(check.requestId(), FORK_A, OpenPulls.of(List.of("jenkinsci/plugin#12")), Optional.empty());
        model.onForkChecked(check.requestId(), FORK_B, OpenPulls.of(List.of()), Optional.empty());

        RepoAction.Bulk skipping = bulk(model);
        assertEquals(List.of(Target.of(FORK_B)), skipping.chosen());
        assertEquals("octocat/fork-b", skipping.phrase(), "one fork left: its name confirms it");
        assertTrue(frame(model, 80, 24).contains("1 open pull request: jenkinsci/plugin#12"), frame(model, 80, 24));

        model.update(Command.COMPLETE);
        RepoAction.Bulk including = bulk(model);
        assertEquals(2, including.chosen().size());
        assertEquals("delete 2 forks", including.phrase());
        type(model, "delete 2 forks");

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertTrue(run.force(), "the user chose to close the pull requests");
    }

    @Test
    void aForkWithMoreOpenPullRequestsThanGitHubListedCountsThemAll() {
        AppModel model = list();
        mark(model, FORK_A, FORK_B);
        Effect.CheckForks check = (Effect.CheckForks) model.update(Command.CLOSE);
        model.onForkChecked(
                check.requestId(), FORK_A, new OpenPulls(List.of("jenkinsci/plugin#12"), 25), Optional.empty());

        String frame = frame(model, 120, 24);
        assertTrue(
                frame.contains("! 25 open pull requests: jenkinsci/plugin#12"),
                "GitHub's count, not the 1 listed: " + frame);
    }

    @Test
    void aForkGitHubCouldNotCheckIsHeldBackToo() {
        AppModel model = list();
        select(model, FORK_A);
        Effect.CheckForks check = (Effect.CheckForks) model.update(Command.CLOSE);
        model.onForkChecked(
                check.requestId(), FORK_A, OpenPulls.of(List.of()), Optional.of("GitHub answered HTTP 502"));

        assertTrue(bulk(model).chosen().isEmpty());
        type(model, "octocat/fork-a");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void anAnswerForAnEarlierCheckIsDropped() {
        AppModel model = list();
        select(model, FORK_A);
        Effect.CheckForks first = (Effect.CheckForks) model.update(Command.CLOSE);
        model.update(Command.CLOSE_OVERLAY);
        Effect.CheckForks second = (Effect.CheckForks) model.update(Command.CLOSE);

        model.onForkChecked(first.requestId(), FORK_A, OpenPulls.of(List.of()), Optional.empty());

        assertTrue(bulk(model).waitingForChecks());
        model.onForkChecked(second.requestId(), FORK_A, OpenPulls.of(List.of()), Optional.empty());
        assertFalse(bulk(model).waitingForChecks());
    }

    @Test
    void forksAndSomeoneElsesRepositoryAreNotDeletedTogether() {
        AppModel model = list();
        mark(model, FORK_A, UPSTREAM);

        assertEquals(Effect.NONE, model.update(Command.CLOSE), "GitHub is not even asked");

        assertTrue(refusal(model).contains("jenkinsci/plugin is not yours"), refusal(model));
    }

    @Test
    void clonesAndForksAreDeletedApart() {
        AppModel model = list();
        mark(model, FORK_A, GONE_A);

        model.update(Command.CLOSE);

        assertTrue(refusal(model).contains("deleted apart"), refusal(model));
    }

    @Test
    void xOnAGoneCloneOfTheListDeletesItOnceItsNameIsTyped() {
        AppModel model = list();
        select(model, GONE_A);

        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        RepoAction.Bulk delete = bulk(model);
        assertEquals(Change.DELETE_CLONES, delete.change());
        type(model, "octocat/gone-a");

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(List.of(new Target(GONE_A, Optional.of(ROOT.resolve("gone-a")))), run.targets());
        assertEquals(ROOT, run.root());
    }

    /** The list with the clone of GONE_FORK, whose upstream is FORK_PARENT, and what GitHub answered "not found" for. */
    private static PickerState forkCloneList(RepoScope scope, Set<RepoRef> gone) {
        Match origin = new Match(new Remote("origin", "git@github.com:octocat/gone-fork"), GONE_FORK);
        Match upstream = new Match(new Remote("upstream", "git@github.com:jenkinsci/gone-fork"), FORK_PARENT);
        return PickerState.initial(ROOT, Optional.empty(), scope)
                .withLocals(List.of(
                        new LocalClone(GONE_FORK, ROOT.resolve("gone-fork"), origin, List.of(origin, upstream))))
                .withOwners(new RepoListing.Owners("octocat", "GH_TOKEN", List.of()))
                .withRemote(new RepoListing.Listed("octocat", "GH_TOKEN", List.of(PUBLIC_A), Map.of()))
                .withGone(gone);
    }

    @Test
    void aGoneForkWhoseParentExistsKeepsItsClone() {
        PickerState picker =
                forkCloneList(new RepoScope.Personal(), Set.of(GONE_FORK)).withMarked(List.of(GONE_FORK));
        assertTrue(picker.entries().stream()
                .filter(entry -> entry.repo().equals(GONE_FORK))
                .allMatch(entry -> entry.flags().gone()));

        ListPlan.Plan plan = ListPlan.of(picker, ListPlan.Key.DELETE).orElseThrow();

        ListPlan.Plan.Refuse refuse = assertInstanceOf(ListPlan.Plan.Refuse.class, plan);
        assertEquals(Change.DELETE_CLONES, refuse.change());
        assertTrue(refuse.reason().contains("did not confirm gone"), refuse.reason());
        assertTrue(ListPlan.offer(picker, ListPlan.Key.DELETE).isEmpty(), "x is not offered");
    }

    @Test
    void aForkCloneGoesOnceItsForkAndItsParentAreBothGone() {
        PickerState picker = forkCloneList(new RepoScope.Everything(), Set.of(GONE_FORK, FORK_PARENT))
                .withMarked(List.of(GONE_FORK, FORK_PARENT));

        ListPlan.Plan plan = ListPlan.of(picker, ListPlan.Key.DELETE).orElseThrow();

        assertInstanceOf(ListPlan.Plan.Propose.class, plan);
        assertEquals(Change.DELETE_CLONES, plan.change());
        assertEquals(
                List.of(new Target(GONE_FORK, Optional.of(ROOT.resolve("gone-fork")))),
                plan.targets(),
                "the fork and its parent share the clone: it is deleted once");
    }

    @Test
    void severalGoneClonesAreDeletedOnceThePhraseIsTyped() {
        AppModel model = list();
        mark(model, GONE_A, GONE_B);
        model.update(Command.CLOSE);
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("Delete 2 clones from the disk?"), frame);
        assertTrue(frame.contains("never followed"), frame);

        type(model, "delete 2 clones");
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(2, run.targets().size());

        model.onRepoChangeStep(run.requestId(), GONE_A, true, "Deleted /work/gone-a.");
        model.onRepoChangeStep(run.requestId(), GONE_B, false, "git can still reach the remote origin");
        assertInstanceOf(Effect.Load.class, model.onRepoActionDone(run.requestId(), false, "1 of 2 done"));
        assertEquals(List.of(GONE_B), model.state().picker().marked(), "the failed one stays marked to try again");
        assertTrue(frame(model, 80, 24).contains("git can still reach the remote origin"));
    }

    @Test
    void afterAChangeTheListKeepsItsRowsAndCursorUntilGitHubsLastPage() {
        AppModel model = list();
        select(model, PUBLIC_B);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        type(model, PUBLIC_B.fullName());
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        model.onRepoChangeStep(run.requestId(), PUBLIC_B, true, "Archived");
        int rows = model.state().picker().rows().size();

        Effect.Load load =
                assertInstanceOf(Effect.Load.class, model.onRepoActionDone(run.requestId(), true, "1 of 1 done"));
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(rows, model.state().picker().rows().size(), "the GitHub rows stay while the list is read");
        assertEquals(PUBLIC_B, model.state().picker().selected().orElseThrow().repo());
        assertTrue(model.state().picker().gone().contains(GONE_A));
        // A repository listed first now: the cursor stays on its repository, not on its row
        RepoRef first = new RepoRef("octocat", "aaa");
        model.onRemote(
                load.requestId(), new RepoListing.Partial("octocat", "GH_TOKEN", List.of(first, PUBLIC_A), Map.of()));
        assertEquals(rows, model.state().picker().rows().size(), "a first page does not replace the whole list");
        List<RepoRef> repos =
                new ArrayList<>(List.of(first, FORK_A, FORK_B, PUBLIC_A, PUBLIC_B, SECRET, OLD, UPSTREAM));
        model.onRemote(load.requestId(), new RepoListing.Listed("octocat", "GH_TOKEN", repos, Map.of()));
        assertEquals(PUBLIC_B, model.state().picker().selected().orElseThrow().repo());
    }

    @Test
    void aDeletedCloneLeavesTheListAtOnce() {
        AppModel model = list();
        mark(model, GONE_A);
        model.update(Command.CLOSE);
        type(model, GONE_A.fullName());
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        model.onRepoChangeStep(run.requestId(), GONE_A, true, "Deleted /work/gone-a.");

        model.onRepoActionDone(run.requestId(), true, "1 of 1 done");

        assertTrue(model.state().picker().locals().stream()
                .noneMatch(clone -> clone.repo().equals(GONE_A)));
    }

    @Test
    void aGoneCloneOutsideTheScannedFolderIsNeverDeleted() {
        AppModel model = list();
        select(model, GONE_OUT);

        model.update(Command.CLOSE);

        assertTrue(refusal(model).contains("is not inside"), refusal(model));
    }

    @Test
    void archivingSeveralTakesThePhraseAndUnarchivingTakesEnter() {
        AppModel model = list();
        mark(model, PUBLIC_A, PUBLIC_B);
        model.update(Command.APPROVE);
        assertEquals(Change.ARCHIVE, bulk(model).change());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing typed yet");
        type(model, "archive 2 repositories");
        assertEquals(
                Change.ARCHIVE,
                assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN))
                        .change());

        AppModel other = list();
        select(other, OLD);
        other.update(Command.APPROVE);
        assertEquals(Change.UNARCHIVE, bulk(other).change());
        assertInstanceOf(Effect.ChangeRepos.class, other.update(Command.OPEN));
    }

    @Test
    void archivedAndActiveRepositoriesAreNotArchivedTogether() {
        AppModel model = list();
        mark(model, PUBLIC_A, OLD);

        model.update(Command.APPROVE);

        assertTrue(refusal(model).contains("Some are archived"), refusal(model));
    }

    @Test
    void makingAPrivateRepositoryPublicWarnsAndTakesItsName() {
        AppModel model = list();
        select(model, SECRET);

        model.update(Command.VIEW_DIFF);
        assertEquals(Change.MAKE_PUBLIC, bulk(model).change());
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("Make octocat/secret public?"), frame);
        assertTrue(frame.contains("no secret was ever committed"), frame);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        type(model, "octocat/secret");

        assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
    }

    @Test
    void makingSeveralPrivateTakesThePhrase() {
        AppModel model = list();
        mark(model, PUBLIC_A, PUBLIC_B);
        model.update(Command.VIEW_DIFF);
        assertEquals("make 2 repositories private", bulk(model).phrase());
    }

    @Test
    void visibilityRefusesMixedMarksForksAndGoneRepositories() {
        AppModel mixed = list();
        mark(mixed, PUBLIC_A, SECRET);
        mixed.update(Command.VIEW_DIFF);
        assertTrue(refusal(mixed).contains("Some are private"), refusal(mixed));

        AppModel fork = list();
        select(fork, FORK_A);
        fork.update(Command.VIEW_DIFF);
        assertTrue(refusal(fork).contains("is a fork"), refusal(fork));

        AppModel gone = list();
        select(gone, GONE_A);
        gone.update(Command.VIEW_DIFF);
        assertTrue(refusal(gone).contains("does not show"), refusal(gone));
    }

    @Test
    void theBarOffersOnlyTheChangesThatWouldNotBeRefused() {
        AppModel model = list();
        select(model, FORK_A);
        List<String> keys = AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
        assertTrue(keys.contains("s sync fork"), keys.toString());
        assertTrue(keys.contains("x delete fork"), keys.toString());
        assertTrue(keys.contains("a archive"), keys.toString());
        assertFalse(keys.stream().anyMatch(key -> key.startsWith("v ")), "a fork keeps its network's visibility");

        mark(model, FORK_A, FORK_B);
        keys = AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
        assertTrue(keys.contains("x delete 2 forks"), keys.toString());
    }

    @Test
    void twentyMarkedRepositoriesFitThePopupAtEverySize() {
        List<RepoRef> many = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            many.add(new RepoRef("octocat", "many-" + (char) ('a' + index)));
        }
        AppModel model = list(many);
        mark(model, many.toArray(RepoRef[]::new));
        model.update(Command.APPROVE);
        for (int[] size : new int[][] {{80, 24}, {60, 16}}) {
            String frame = frame(model, size[0], size[1]);
            assertTrue(frame.contains("Archive 20 repositories on GitHub?"), frame);
            assertTrue(frame.contains("more"), frame);
            assertTrue(frame.contains("Type archive 20 repositories to confirm:"), frame);
        }
    }

    @Test
    void oOpensTheRepositoryUnderTheCursorOnGitHub() {
        AppModel model = list();
        select(model, UPSTREAM);
        assertTrue(AppView.hintsFor(model.state(), 200).contains(new KeyMap.Hint("o", "browser")));
        assertEquals(new Effect.OpenUrl("https://github.com/jenkinsci/plugin"), model.update(Command.OPEN_BROWSER));
    }

    @Test
    void theLastRepositoryOfALongChangeShowsWhileItsTurnComes() {
        List<RepoRef> many = new ArrayList<>();
        for (int index = 0; index < PickerState.MAX_MARKS; index++) {
            many.add(new RepoRef("octocat", "many-" + (char) ('a' + index)));
        }
        AppModel model = list(many);
        mark(model, many.toArray(RepoRef[]::new));
        model.update(Command.STAR);
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        many.subList(0, many.size() - 1)
                .forEach(repo -> model.onRepoChangeStep(run.requestId(), repo, true, "Starred"));

        String frame = frame(model, 80, 20);
        assertTrue(frame.contains("octocat/many-t"), frame);
        assertTrue(frame.contains(" more"), frame);
    }
}
