package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.RepoActionTest.frame;
import static io.github.jonesbusy.ghluna.tui.RepoActionTest.popup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.RepoAction.Change;
import io.github.jonesbusy.ghluna.tui.RepoAction.Target;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@code *} in the repository list: unstars the marked repositories of the starred scope, stars them elsewhere. */
class ListStarsTest {

    private static final RepoRef MINE = new RepoRef("octocat", "gh-luna");
    private static final RepoRef QUARKUS = new RepoRef("quarkusio", "quarkus");
    private static final RepoRef TAMBOUI = new RepoRef("tamboui", "tamboui");
    private static final RepoRef PICOCLI = new RepoRef("remkop", "picocli");

    /** The list of {@code scope}, signed in as octocat, GitHub having listed {@code repos}. */
    private static AppModel list(RepoScope scope, List<RepoRef> repos) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        if (scope instanceof RepoScope.Starred) {
            model.update(Command.CHANGE_SCOPE);
            model.update(Command.MOVE_DOWN);
            Effect.Load load = assertInstanceOf(Effect.Load.class, model.update(Command.OPEN));
            assertEquals(scope, load.scope());
            id = load.requestId();
            model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        }
        model.onLocals(id, List.of());
        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", repos));
        return model;
    }

    private static AppModel starred() {
        return list(new RepoScope.Starred(), List.of(QUARKUS, TAMBOUI, PICOCLI));
    }

    private static void select(AppModel model, RepoRef repo) {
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

    private static void mark(AppModel model, RepoRef... repos) {
        for (RepoRef repo : repos) {
            select(model, repo);
            model.update(Command.MARK);
        }
    }

    private static boolean hinted(AppModel model, String label) {
        return AppView.hintsFor(model.state()).contains(new KeyMap.Hint("*", label));
    }

    @Test
    void starInTheStarredScopeUnstarsTheMarkedOnesOnEnterAlone() {
        AppModel model = starred();
        mark(model, QUARKUS, PICOCLI);
        assertTrue(hinted(model, "unstar 2"), AppView.hintsFor(model.state()).toString());

        assertEquals(Effect.NONE, model.update(Command.STAR));
        RepoAction.Bulk bulk = assertInstanceOf(RepoAction.Bulk.class, popup(model));
        assertEquals(Change.UNSTAR, bulk.change());
        assertFalse(model.state().typingRepoName(), "a star is easy to give back: Enter confirms it");
        assertTrue(frame(model, 100, 24).contains("Unstar 2 repositories on GitHub?"), frame(model, 100, 24));

        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        assertEquals(Change.UNSTAR, run.change());
        assertEquals(
                List.of(Target.of(PICOCLI), Target.of(QUARKUS)).stream()
                        .sorted(Comparator.comparing(target -> target.repo().fullName()))
                        .toList(),
                run.targets().stream()
                        .sorted(Comparator.comparing(target -> target.repo().fullName()))
                        .toList());
    }

    @Test
    void theUnstarredOnesLeaveTheListOnceItIsReadAgain() {
        AppModel model = starred();
        select(model, TAMBOUI);
        model.update(Command.STAR);
        Effect.ChangeRepos run = assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN));
        model.onRepoChangeStep(run.requestId(), TAMBOUI, true, "Unstarred.");

        Effect.Load load = assertInstanceOf(Effect.Load.class, model.onRepoActionDone(run.requestId(), true, "Done."));
        model.update(Command.CLOSE_OVERLAY);
        model.onRemote(load.requestId(), new RepoListing.Listed("octocat", "GH_TOKEN", List.of(QUARKUS, PICOCLI)));

        assertFalse(model.state().picker().entries().stream()
                .anyMatch(entry -> entry.repo().equals(TAMBOUI)));
    }

    @Test
    void starInAnotherScopeStars() {
        AppModel model = list(new RepoScope.Personal(), List.of(MINE));
        select(model, MINE);
        assertTrue(hinted(model, "star"));
        model.update(Command.STAR);
        assertEquals(
                Change.STAR,
                assertInstanceOf(RepoAction.Bulk.class, popup(model)).change());
        assertEquals(
                Change.STAR,
                assertInstanceOf(Effect.ChangeRepos.class, model.update(Command.OPEN))
                        .change());
    }

    @Test
    void unstarringFromTheOverviewReadsTheStarredListAgain() {
        AppModel model = starred();
        select(model, QUARKUS);
        model.update(Command.OPEN);
        model.onRepoInfo(
                model.state().open().requestId(), new RepoInfo.Details(QUARKUS, false, Optional.empty(), "main"));
        model.onRepoLicenceAndWatch(
                model.state().open().requestId(),
                new RepoInfoClient.LicenceAndWatch(
                        Optional.empty(),
                        Optional.of(Subscription.UNSUBSCRIBED),
                        Optional.of(new RepoInfo.Stars(10, true))));
        model.update(Command.STAR);
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        long before = model.state().picker().requestId();

        Effect next = model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.UNSTAR, true, "Unstarred quarkusio/quarkus", Optional.empty()));

        Effect.Load load = assertInstanceOf(Effect.Load.class, next, "the starred list no longer holds it");
        assertEquals(new RepoScope.Starred(), load.scope());
        assertTrue(load.requestId() > before);
        assertTrue(model.state().picker().remote().isPresent(), "the list keeps its rows until GitHub answers again");
    }
}
