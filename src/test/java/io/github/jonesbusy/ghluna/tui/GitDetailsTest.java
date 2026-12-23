package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitSetting;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The key i on the overview: what git knows of the repository. */
class GitDetailsTest {

    private static final Instant FIRST = TestClock.NOW.minus(Duration.ofDays(900));
    private static final Instant LATEST = TestClock.NOW.minus(Duration.ofHours(3));

    private static final RepoStats.History HISTORY =
            new RepoStats.History(Optional.of(12345L), Optional.of(FIRST), Optional.of(42));

    private static RepoStats clone(RepoStats.History history, boolean shallow) {
        return new RepoStats(
                true,
                Optional.of("main"),
                Optional.of(LATEST),
                history,
                Optional.of(3),
                Optional.of(17),
                Optional.of(8),
                Optional.of(12_900_000L),
                false,
                shallow,
                Optional.empty(),
                Optional.of(RepoStats.HashAlgorithm.SHA1),
                Optional.of("files"));
    }

    private static RepoStats github(RepoStats.History history, boolean empty) {
        return new RepoStats(
                false,
                Optional.of("main"),
                empty ? Optional.empty() : Optional.of(LATEST),
                history,
                Optional.of(empty ? 0 : 20),
                Optional.empty(),
                Optional.of(8),
                Optional.empty(),
                empty,
                false,
                Optional.empty(),
                Optional.of(RepoStats.HashAlgorithm.SHA256),
                Optional.empty());
    }

    private static RepoPopup.GitDetails details(AppModel model) {
        return assertInstanceOf(
                RepoPopup.GitDetails.class, model.state().open().work().popup().orElseThrow());
    }

    private static AppModel opened() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertInstanceOf(Effect.LoadStats.class, model.update(Command.ASSIGN));
        return model;
    }

    @Test
    void iOnTheOverviewReadsTheClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        Effect.LoadStats load = assertInstanceOf(Effect.LoadStats.class, model.update(Command.ASSIGN));

        assertEquals(Optional.of(CloneFixtures.CLONE), load.checkout());
        assertEquals(Optional.of("main"), load.branch());
        assertTrue(details(model).stats().isEmpty());
    }

    @Test
    void offlineTheCloneIsStillRead() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Unavailable("offline"));

        Effect.LoadStats load = assertInstanceOf(Effect.LoadStats.class, model.update(Command.ASSIGN));

        assertEquals(Optional.of(CloneFixtures.CLONE), load.checkout());
    }

    @Test
    void theFiguresShowAsTheyComeAndALateAnswerOfAClosedPopupIsDropped() {
        AppModel model = opened();
        long id = details(model).requestId();

        model.onStats(id, clone(RepoStats.History.UNREAD, false), false);
        assertFalse(details(model).done());
        model.onStats(id, clone(HISTORY, false), true);
        assertTrue(details(model).done());
        assertEquals(HISTORY, details(model).stats().orElseThrow().history());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
        model.update(Command.ASSIGN);
        model.onStats(id, clone(HISTORY, false), true);
        assertTrue(details(model).stats().isEmpty());
    }

    @Test
    void aFailureKeepsTheFiguresReadBefore() {
        AppModel model = opened();
        model.onStats(details(model).requestId(), clone(RepoStats.History.UNREAD, false), false);

        model.onStatsFailure(details(model).requestId(), "git stopped");

        assertTrue(details(model).stats().isPresent());
        assertEquals(Optional.of("git stopped"), details(model).failure());
    }

    private static final List<GitSetting> SETTINGS = List.of(
            new GitSetting("local", ".git/config", "user.email", Optional.of("me@work.example"), false),
            new GitSetting("global", "/home/me/.gitconfig", "user.email", Optional.of("me@home.example"), true),
            new GitSetting("local", ".git/config", "core.bare", Optional.empty(), false),
            new GitSetting("system", "/etc/gitconfig", "credential.helper", Optional.of("***"), false),
            new GitSetting(
                    "local",
                    ".git/config",
                    "remote.origin.url",
                    Optional.of("https://***@github.com/octocat/gh-luna.git"),
                    false));

    private static AppModel onConfig() {
        AppModel model = opened();
        Effect.LoadGitSettings load = assertInstanceOf(Effect.LoadGitSettings.class, model.update(Command.NEXT_TAB));
        assertEquals(CloneFixtures.CLONE, load.checkout());
        model.onGitSettings(load.requestId(), SETTINGS);
        return model;
    }

    private static RepoPopup.Config config(AppModel model) {
        return details(model).shownConfig().orElseThrow();
    }

    @Test
    void tabReadsTheConfigurationOnceAndTheFiguresStillArriveUnderIt() {
        AppModel model = onConfig();
        assertEquals(SETTINGS, config(model).shown());

        model.onStats(details(model).requestId(), clone(HISTORY, false), true);
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertTrue(details(model).stats().isPresent());
        assertTrue(details(model).shownConfig().isEmpty());
        assertEquals(Effect.NONE, model.update(Command.PREVIOUS_TAB), "it is not read again");
        assertEquals(SETTINGS, config(model).shown());
    }

    @Test
    void typingFiltersEnterKeepsTheFilterAndEscClearsItThenCloses() {
        AppModel model = onConfig();
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        "LOCAL url".codePoints().forEach(c -> model.update(new Action.Type(c)));
        assertEquals(List.of(SETTINGS.get(4)), config(model).shown());

        model.update(Command.OPEN);
        assertFalse(model.state().filtering());
        assertEquals(
                new Effect.Copy("remote.origin.url=https://***@github.com/octocat/gh-luna.git", "remote.origin.url"),
                model.update(Command.COPY_SHA));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", config(model).filter());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void withoutACloneGitHubIsAskedAndThereIsNoConfigurationToList() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));

        Effect.LoadStats load = assertInstanceOf(Effect.LoadStats.class, model.update(Command.ASSIGN));

        assertEquals(Optional.empty(), load.checkout());
        assertEquals(Optional.of("main"), load.branch());
        assertEquals(KeyMap.GIT_DETAILS_HINTS, AppView.hintsFor(model.state()));
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertFalse(details(model).onConfig());
    }

    @Test
    void configFrames() throws IOException {
        AppModel model = onConfig();
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("git-config-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("git-config-60x16.txt", model, 60, 16);
        model.update(Command.START_FILTER);
        "user".codePoints().forEach(c -> model.update(new Action.Type(c)));
        ScreensGoldenTest.assertGolden("git-config-filter-80x24.txt", model, 80, 24);
    }

    @Test
    void sizesReadAsGitWritesThem() {
        assertEquals("0 B", AppView.bytes(0));
        assertEquals("1.0 KiB", AppView.bytes(1024));
        assertEquals("12.3 MiB", AppView.bytes(12_900_000));
        assertEquals("2048.0 TiB", AppView.bytes(2048L << 40));
    }

    @Test
    void theHintsAndTheHelpNameTheKey() {
        AppModel model = opened();
        assertEquals(KeyMap.CLONE_DETAILS_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("i", "git details")));
        assertTrue(KeyMap.SECTIONS.stream()
                .flatMap(section -> section.hints().stream())
                .map(KeyMap.Hint::key)
                .toList()
                .containsAll(List.of("i")));
    }

    @Test
    void cloneFrame() throws IOException {
        AppModel model = opened();
        model.onStats(details(model).requestId(), clone(HISTORY, false), true);
        ScreensGoldenTest.assertGolden("git-details-clone-80x24.txt", model, 80, 24);
    }

    @Test
    void smallFrame() throws IOException {
        AppModel model = opened();
        model.onStats(details(model).requestId(), clone(HISTORY, false), true);
        ScreensGoldenTest.assertGolden("git-details-clone-60x16.txt", model, 60, 16);
    }

    @Test
    void loadingFrame() throws IOException {
        AppModel model = opened();
        model.onStats(details(model).requestId(), clone(RepoStats.History.UNREAD, false), false);
        ScreensGoldenTest.assertGolden("git-details-loading-80x24.txt", model, 80, 24);
    }

    @Test
    void shallowFrame() throws IOException {
        AppModel model = opened();
        RepoStats read = clone(RepoStats.History.UNREAD, true).withHistoryOf(github(HISTORY, false));
        model.onStats(details(model).requestId(), read, true);
        ScreensGoldenTest.assertGolden("git-details-shallow-80x24.txt", model, 80, 24);
    }

    @Test
    void gitHubFrameWithoutTheContributorsItRefused() throws IOException {
        AppModel model = opened();
        model.onStats(details(model).requestId(), github(HISTORY.withContributors(Optional.empty()), false), true);
        ScreensGoldenTest.assertGolden("git-details-github-80x24.txt", model, 80, 24);
    }

    @Test
    void emptyFrame() throws IOException {
        AppModel model = opened();
        model.onStats(
                details(model).requestId(),
                github(RepoStats.History.UNREAD, true).withHash(Optional.empty()),
                true);
        ScreensGoldenTest.assertGolden("git-details-empty-80x24.txt", model, 80, 24);
    }
}
