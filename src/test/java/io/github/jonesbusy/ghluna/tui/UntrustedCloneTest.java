package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A clone whose own git config can run a program is read only once the user trusts its folder. */
class UntrustedCloneTest {

    private static final String FOUND = UntrustedFolderException.message(List.of("core.sshcommand"));

    /** The repository opened in its clone, GitHub's facts read, and the clone found untrusted. */
    private static AppModel untrusted() {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone =
                new LocalClone(PullFixtures.GH_LUNA, CloneFixtures.CLONE, new Match(remote, PullFixtures.GH_LUNA));
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        model.onUntrusted(id, FOUND);
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of(IssueFixtures.item())));
        model.onRepoDone(id);
        model.onWorkDone(id);
        return model;
    }

    @Test
    void theOverviewAsksToTrustTheFolderAndSaysWhatItFound() {
        AppModel model = untrusted();

        assertEquals(Optional.of(RepoOperation.TRUST), model.state().open().proposed());
        assertEquals(FOUND, model.state().open().note().orElseThrow().text());
        assertTrue(model.state().open().git().isEmpty(), "nothing was read from the clone");
    }

    @Test
    void enterTrustsTheFolderThenReadsTheRepositoryAgain() {
        AppModel model = untrusted();

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.TRUST, run.operation());
        assertEquals(Optional.of(CloneFixtures.CLONE), run.path());

        Effect reload = model.onOperationDone(
                new OperationResult(run.requestId(), RepoOperation.TRUST, true, "Trusted", Optional.empty()));
        assertTrue(
                Effects.flatten(reload).stream()
                        .anyMatch(effect -> effect instanceof Effect.LoadRepo load
                                && load.path().equals(Optional.of(CloneFixtures.CLONE))),
                "the clone is read again: " + reload);
    }

    @Test
    void escLeavesTheFolderUntrustedAndKeepsTheReason() {
        AppModel model = untrusted();

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().open().proposed().isEmpty());
        assertEquals(FOUND, model.state().open().note().orElseThrow().text());
    }

    @Test
    void rAsksAgainAndAStaleAnswerIsDropped() {
        AppModel model = untrusted();
        model.update(Command.CLOSE_OVERLAY);
        long old = model.state().open().requestId();
        assertInstanceOf(Effect.class, model.update(Command.REFRESH));
        long current = model.state().open().requestId();
        assertTrue(current != old, "r reads the repository again");

        model.onUntrusted(old, FOUND);
        assertTrue(model.state().open().proposed().isEmpty());

        model.onUntrusted(current, FOUND);
        assertEquals(Optional.of(RepoOperation.TRUST), model.state().open().proposed());
    }
}
