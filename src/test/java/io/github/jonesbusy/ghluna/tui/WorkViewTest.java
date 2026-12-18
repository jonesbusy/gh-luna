package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.style.Modifier;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Headless frames of the dashboard and the repository tabs, at 80x24 and a fixed clock. */
class WorkViewTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");
    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", Clock.fixed(NOW, ZoneOffset.UTC));
    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    /** The header text drawn as the active chip: reversed, since the view under test has no colour. */
    static String activeTab(AppModel model) {
        Buffer buffer = Frames.render(VIEW.render(model.state(), 80, 24), 80, 24);
        StringBuilder active = new StringBuilder();
        for (int x = 0; x < 80; x++) {
            Cell cell = buffer.get(x, 0);
            if (cell.style().addModifiers().contains(Modifier.REVERSED)) {
                active.append(cell.symbol());
            }
        }
        return active.toString().strip();
    }

    private static AppModel dashboard() {
        return new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    private static long dashboardRequest(AppModel model) {
        return model.start() instanceof Effect.Batch batch
                ? batch.effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow()
                : 0;
    }

    private static AppModel insideAClone() {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone = new LocalClone(GH_LUNA, ROOT.resolve("gh-luna"), new Match(remote, GH_LUNA));
        return new AppModel(new AppModel.Startup(ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
    }

    @Test
    void theDashboardGroupsItsItemsAndShowsTheSelectedOneInFull() {
        AppModel model = dashboard();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(
                id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(DOTFILES, 7))));

        String frame = frame(model);

        assertEquals("Dashboard", activeTab(model));
        assertTrue(frame.contains("Your pull requests 1"), frame);
        assertTrue(frame.contains("Review requested 0"), frame);
        assertTrue(frame.contains("None"), frame);
        assertTrue(frame.contains("Assigned to you 1"), frame);
        assertTrue(frame.contains("#7"), frame);
        assertTrue(frame.contains("octocat/dotfiles"), frame);
        assertTrue(frame.contains("#42  Change 42"), frame);
        assertTrue(frame.contains("open · pull request · octocat/gh-luna · by octocat · 3h ago"), frame);
        assertTrue(frame.contains("https://github.com/octocat/gh-luna/pull/42"), frame);
        assertTrue(frame.contains("space  mark  i  assign me  enter  open"), frame);
    }

    @Test
    void aSignedOutDashboardSaysWhatToDo() {
        AppModel model = dashboard();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.NeedsSignIn());
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.NeedsSignIn());
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.NeedsSignIn());

        String frame = frame(model);

        assertTrue(frame.contains("Sign in to see your work"), frame);
        assertTrue(frame.contains("Sign in to see this list"), frame);
    }

    @Test
    void aFailedSearchShowsTheReasonInItsGroup() {
        AppModel model = dashboard();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Failed("GitHub answered HTTP 503 for /search/issues"));

        assertTrue(frame(model).contains("GitHub answered HTTP 503 for /search/issues"));
    }

    @Test
    void thePullRequestsTabShowsItsCountAndTheSelectedDetail() {
        AppModel model = insideAClone();
        model.update(Command.TAB_PULLS);
        model.onPulls(
                model.state().open().requestId(),
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));

        String frame = frame(model);

        assertTrue(frame.contains("Overview"), frame);
        assertEquals("Pulls 2", activeTab(model));
        assertTrue(frame.contains("feat/42"), frame);
        assertTrue(frame.contains("#43"), frame);
        assertTrue(frame.contains("Change 43"), frame);
        assertTrue(frame.contains("open · pull request · octocat/gh-luna · by octocat"), frame);
    }

    @Test
    void aCountHasAPlusOnlyWhenGitHubHasMore() {
        List<WorkItem> pulls = IntStream.rangeClosed(1, 30)
                .mapToObj(number -> WorkNavigationTest.pull(GH_LUNA, number))
                .toList();
        AppModel model = insideAClone();
        model.update(Command.TAB_PULLS);

        model.onPulls(model.state().open().requestId(), new Items.Ready(pulls));
        assertEquals("Pulls 30", activeTab(model), "every open pull request is in: 30 is the total");

        model.onPulls(model.state().open().requestId(), new Items.Ready(pulls, Optional.empty(), true));
        assertEquals("Pulls 30+", activeTab(model));
    }

    @Test
    void anEmptyListSaysSoAndAMissingSignInAsks() {
        AppModel model = insideAClone();
        model.update(Command.TAB_PULLS);
        model.onPulls(model.state().open().requestId(), new Items.Ready(List.of()));
        assertTrue(frame(model).contains("No open pull requests in this repository."));

        model.onIssues(model.state().open().requestId(), new Items.NeedsSignIn());
        model.update(Command.TAB_ISSUES);
        assertTrue(frame(model).contains("Sign in to see issues"), frame(model));
    }

    @Test
    void ageIsShortAndRelative() {
        assertEquals("now", AppView.age(NOW.minus(Duration.ofSeconds(10)), NOW));
        assertEquals("5m", AppView.age(NOW.minus(Duration.ofMinutes(5)), NOW));
        assertEquals("3h", AppView.age(NOW.minus(Duration.ofHours(3)), NOW));
        assertEquals("5d", AppView.age(NOW.minus(Duration.ofDays(5)), NOW));
        assertEquals("4mo", AppView.age(NOW.minus(Duration.ofDays(120)), NOW));
        assertEquals("2y", AppView.age(NOW.minus(Duration.ofDays(800)), NOW));
    }
}
