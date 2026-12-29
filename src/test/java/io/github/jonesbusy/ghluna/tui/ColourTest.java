package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Color;
import dev.tamboui.style.Modifier;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.RepoListing.Listed;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Where colour carries meaning: folders, names to act on, statuses and GitHub's label colours. */
class ColourTest {

    private static final Theme THEME = Theme.RGB;
    private static final AppView VIEW = new AppView(THEME, "1.2.3", TestClock.FIXED);

    private static Buffer render(AppModel model) {
        return Frames.render(VIEW.render(model.state(), 80, 24), 80, 24);
    }

    /** The style of the first cell of {@code text} on screen. */
    private static Style styleOf(Buffer buffer, String text) {
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                row.append(buffer.get(x, y).symbol());
            }
            int at = row.indexOf(text);
            if (at >= 0) {
                return buffer.get(at, y).style();
            }
        }
        throw new AssertionError("Not on screen: " + text + "\n" + Frames.toPlainText(buffer));
    }

    @Test
    void theUsersAndTheirOrganisationsForksStandOutInThePopup() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of("my-org")));
        model.onRemote(
                id,
                new RepoListing.Listed("octocat", "GH_TOKEN", List.of(new RepoRef("octocat", "gh-luna")), Map.of()));
        model.update(Command.MOVE_DOWN);
        AppModel.Effect.FindForks find = (AppModel.Effect.FindForks) model.update(Command.FORKS);
        model.onForks(
                find.requestId(),
                RepoForks.of(List.of(
                        new RepoRef("stranger", "gh-luna"),
                        new RepoRef("my-org", "gh-luna"),
                        new RepoRef("octocat", "gh-luna-fork"))));
        Buffer buffer = render(model);

        Style organisation = styleOf(buffer, "my-org/gh-luna");
        assertEquals(Optional.of(THEME.accent()), organisation.fg());
        assertTrue(organisation.addModifiers().contains(Modifier.BOLD), "it stands out without colour too");
        Style other = styleOf(buffer, "stranger/gh-luna");
        assertEquals(Optional.empty(), other.fg());
        assertFalse(other.addModifiers().contains(Modifier.BOLD));
    }

    @Test
    void eachLaneOfTheCommitGraphHasItsColour() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        AppModel.Effect.LoadHistory load = (AppModel.Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(
                load.requestId(),
                new CommitClient.CommitPage(CommitGraphTest.commits("m1: b1 x1", "x1: a0", "b1: a0", "a0:"), false));
        Buffer buffer = render(model);

        assertEquals(Optional.of(THEME.lane(0)), styleOf(buffer, "○").fg());
        assertEquals(Optional.of(THEME.lane(1)), styleOf(buffer, "╮ m1").fg());
        assertEquals(Optional.of(THEME.lane(1)), styleOf(buffer, "● x1").fg());
        assertEquals(Optional.of(THEME.lane(0)), styleOf(buffer, "● │ b1").fg());
    }

    private static AppModel withFiles() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(
                model.state().open().requestId(), List.of(".github/ci.yml", ".gitignore", "README.md", "src/App.java"));
        model.update(Command.UNFOLD);
        return model;
    }

    @Test
    void foldersStandOutAndGuidesStayQuiet() {
        Buffer buffer = render(withFiles());
        Style folder = styleOf(buffer, "src/");
        assertEquals(Optional.of(THEME.accent()), folder.fg());
        assertTrue(folder.addModifiers().contains(Modifier.BOLD));
        assertEquals(Optional.of(THEME.muted()), styleOf(buffer, ".gitignore").fg(), "a dotfile steps back");
        assertEquals(Optional.of(THEME.muted()), styleOf(buffer, "▶").fg(), "a closed folder's arrow stays quiet");
        assertEquals(Optional.of(THEME.accent()), styleOf(buffer, "▼").fg(), "an open folder's arrow says it is open");
        assertEquals(Optional.of(THEME.border()), styleOf(buffer, "└─").fg(), "guides are drawn like the borders");
    }

    @Test
    void anAlertsBarAndLabelTakeItsColourAndItsTextStaysPlain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        AppModel.Effect.ReadFile read = (AppModel.Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "> [!WARNING]\n> Back up first.\n\n> [!CAUTION]\n> No undo.\n");
        Buffer buffer = render(model);

        assertEquals(Optional.of(THEME.warning()), styleOf(buffer, "┃ Warning").fg());
        Style label = styleOf(buffer, "Warning");
        assertEquals(Optional.of(THEME.warning()), label.fg());
        assertTrue(label.addModifiers().contains(Modifier.BOLD), "the label reads without colour too");
        assertEquals(Optional.empty(), styleOf(buffer, "Back up first.").fg());
        assertEquals(Optional.of(THEME.error()), styleOf(buffer, "┃ No undo.").fg());
    }

    @Test
    void codeInAMarkdownFileTakesItsSyntaxAndDiffColours() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        AppModel.Effect.ReadFile read = (AppModel.Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "```java\nreturn \"quoted\";\n```\n\n```diff\n-gone\n+added\n```\n");
        Buffer buffer = render(model);

        assertEquals(Optional.of(THEME.keyword()), styleOf(buffer, "return").fg());
        assertEquals(Optional.of(THEME.string()), styleOf(buffer, "\"quoted\"").fg());
        assertEquals(Optional.of(THEME.error()), styleOf(buffer, "-gone").fg());
        assertEquals(Optional.of(THEME.success()), styleOf(buffer, "+added").fg());
    }

    @Test
    void deletedTextAndAFencesLanguageStandApartWithAndWithoutColour() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        AppModel.Effect.ReadFile read = (AppModel.Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(
                read.requestId(),
                "Kept ~~removed [gone](https://github.com/o/r)~~\n\n```java\nreturn \"quoted\";\n```\n");
        Buffer colour = render(model);
        Buffer mono =
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24);

        for (Buffer buffer : List.of(colour, mono)) {
            assertTrue(styleOf(buffer, "removed").addModifiers().contains(Modifier.CROSSED_OUT));
            Style link = styleOf(buffer, "gone");
            assertTrue(link.addModifiers().containsAll(List.of(Modifier.CROSSED_OUT, Modifier.UNDERLINED)));
            assertFalse(styleOf(buffer, "Kept").addModifiers().contains(Modifier.CROSSED_OUT));
            assertTrue(styleOf(buffer, "─ java").addModifiers().contains(Modifier.ITALIC));
        }
        assertEquals(Optional.of(THEME.muted()), styleOf(colour, "removed").fg());
        assertEquals(Optional.of(THEME.accent()), styleOf(colour, "gone").fg());
        assertEquals(Optional.of(THEME.muted()), styleOf(colour, "─ java").fg());
        assertTrue(styleOf(mono, "removed").addModifiers().contains(Modifier.DIM));
        assertTrue(styleOf(mono, "─ java").addModifiers().contains(Modifier.DIM));
    }

    @Test
    void aLinkIsUnderlinedInTheAccentAndABadgeSaysItsStatusInColour() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        AppModel.Effect.ReadFile read = (AppModel.Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(
                read.requestId(),
                "See [linked](https://github.com/o/r) and ![license](https://img.shields.io/badge/license-MIT-blue)\n");
        Buffer buffer = render(model);

        Style link = styleOf(buffer, "linked");
        assertEquals(Optional.of(THEME.accent()), link.fg());
        assertTrue(link.addModifiers().contains(Modifier.UNDERLINED));
        assertTrue(styleOf(buffer, "license").addModifiers().contains(Modifier.REVERSED));
        assertEquals(Optional.of(THEME.accent()), styleOf(buffer, "MIT").fg());
    }

    @Test
    void aReferenceReadsAsALinkAndTheOneTabChoseIsReversed() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(PullFixtures.comment("dave", "Fixes #7, see o/r#5, not `#8`", "2026-12-12T09:00:00Z")),
                List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        Buffer buffer = render(model);

        Style same = styleOf(buffer, "#7,");
        assertEquals(Optional.of(THEME.accent()), same.fg());
        assertTrue(same.addModifiers().contains(Modifier.UNDERLINED));
        assertFalse(same.addModifiers().contains(Modifier.REVERSED));
        assertTrue(styleOf(buffer, "o/r#5").addModifiers().contains(Modifier.REVERSED));
        assertFalse(styleOf(buffer, "#8").addModifiers().contains(Modifier.UNDERLINED));
    }

    @Test
    void anApprovalIsGreenAndAChangeRequestYellow() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(),
                List.of(PullFixtures.review("bob", "APPROVED"), PullFixtures.review("carol", "CHANGES_REQUESTED"))));
        Buffer buffer = render(model);
        assertEquals(
                Optional.of(THEME.success()),
                styleOf(buffer, "✓ approved by bob").fg());
        assertEquals(
                Optional.of(THEME.warning()),
                styleOf(buffer, "✗ changes requested by carol").fg());
    }

    @Test
    void aViewedFileSaysSoInGreenApartFromItsName() {
        String longName = "src/main/java/io/github/jonesbusy/ghluna/tui/AVeryLongClassNameThatWraps.java";
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        AppModel.Effect.LoadDiff load = (AppModel.Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(
                load.requestId(),
                List.of(
                        new FileDiff("App.java", "", "modified", 1, 0, Optional.of("@@ -1 +1,2 @@\n a\n+b")),
                        new FileDiff(longName, "", "modified", 1, 0, Optional.of("@@ -1 +1,2 @@\n a\n+b"))));
        model.onViewedFiles(
                load.viewedId(),
                new ViewedFiles(
                        "PR_1", Map.of("App.java", ViewedFiles.State.VIEWED, longName, ViewedFiles.State.DISMISSED)));
        Buffer buffer = render(model);
        assertEquals(Optional.of(THEME.success()), styleOf(buffer, "✓ viewed").fg());
        assertEquals(Optional.empty(), styleOf(buffer, "App.java").fg(), "the name keeps its own style");
        assertEquals(
                Optional.of(THEME.warning()),
                styleOf(buffer, "viewed, changed since").fg(),
                "a mark after a wrapped name stays whole and coloured");
    }

    @Test
    void branchesAreNamesToActOnAndNotAForkIsAPlainFact() {
        Buffer buffer = render(CloneFixtures.insideAClone(CloneFixtures.clean()));
        assertEquals(Optional.of(THEME.reference()), styleOf(buffer, "main, up").fg());
        assertEquals(Optional.of(THEME.success()), styleOf(buffer, "up to date").fg());
        assertEquals(Optional.of(THEME.muted()), styleOf(buffer, "not a fork").fg());
    }

    @Test
    void commentAuthorsStandOutAndABotWearsASign() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), "It crashes."),
                List.of(
                        PullFixtures.comment("dependabot[bot]", "Bumps picocli", "2026-12-12T12:10:00Z"),
                        PullFixtures.comment("dave", "Same here", "2026-12-12T09:00:00Z")));
        Buffer buffer = render(model);
        assertEquals(Optional.of(THEME.reference()), styleOf(buffer, "dave ·").fg());
        assertEquals(
                Optional.of(THEME.reference()), styleOf(buffer, "dependabot ·").fg(), "the sign replaces [bot]");
        assertEquals(
                Optional.of(THEME.muted()), styleOf(buffer, AppView.BOT_SIGN).fg());
    }

    @Test
    void labelsKeepGitHubsColours() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        WorkItem base = IssueFixtures.item();
        WorkItem labelled = new WorkItem(
                base.kind(),
                base.repo(),
                base.number(),
                base.title(),
                base.author(),
                base.state(),
                false,
                Optional.empty(),
                List.of("bug", "docs"),
                Instant.parse("2026-12-14T10:00:00Z"),
                base.url(),
                Map.of("bug", 0xD73A4A, "docs", 0x5319E7));
        model.onIssues(model.state().open().listsId(), new Items.Ready(List.of(labelled)));
        model.update(Command.TAB_ISSUES);
        Buffer buffer = render(model);
        assertEquals(
                Optional.of(Color.rgb(0xD7, 0x3A, 0x4A)), styleOf(buffer, "bug").fg());
        assertEquals(
                Optional.of(THEME.labelColor(Optional.of(0x5319E7)).fg().orElseThrow()),
                styleOf(buffer, "docs").fg(),
                "a dark label is lightened to read on a dark screen");
    }

    @Test
    void aDarkLabelIsLightenedAndALightOneKept() {
        assertTrue(Theme.luminance(Theme.readable(0x5319E7)) >= Theme.LABEL_LUMINANCE);
        assertEquals(0xFBCA04, Theme.readable(0xFBCA04));
        assertEquals(0xD73A4A, Theme.readable(0xD73A4A), "GitHub's bug red reads as it is");
        assertEquals(0xFFFFFF, Theme.readable(0xFFFFFF));
        assertEquals(THEME.label(), THEME.labelColor(Optional.empty()), "no colour from GitHub: secondary text");
        assertEquals(Theme.ANSI.label(), Theme.ANSI.labelColor(Optional.of(0xD73A4A)));
    }

    @Test
    void theLastActivityIsGreenWithinAWeekYellowWithinAMonthRedAfter() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((AppModel.Effect.LoadDashboard)
                        ((AppModel.Effect.Batch) model.start()).effects().get(1))
                .requestId();
        WorkItem base = PullFixtures.item(1);
        List<WorkItem> items = List.of(
                aged(base, 1, TestClock.NOW.minus(Duration.ofDays(2))),
                aged(base, 2, TestClock.NOW.minus(Duration.ofDays(20))),
                aged(base, 3, TestClock.NOW.minus(Duration.ofDays(90))));
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(items));
        // Items idle for a month are hidden until h shows them
        model.update(Command.TOGGLE_STALE);
        Buffer buffer = render(model);
        assertEquals(Optional.of(THEME.success()), styleOf(buffer, " 2d").fg());
        assertEquals(Optional.of(THEME.warning()), styleOf(buffer, "20d").fg());
        assertEquals(Optional.of(THEME.error()), styleOf(buffer, " 3mo").fg());
    }

    private static WorkItem aged(WorkItem base, int number, Instant updated) {
        return new WorkItem(
                base.kind(),
                base.repo(),
                number,
                base.title() + " " + number,
                base.author(),
                base.state(),
                false,
                base.branch(),
                List.of(),
                updated,
                base.url());
    }

    @Test
    void aForkAndAnArchivedRepositoryEachHaveTheirColour() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        RepoRef fork = new RepoRef("octocat", "copy");
        RepoRef old = new RepoRef("octocat", "old");
        model.onRemote(
                id,
                new Listed(
                        "octocat",
                        "GH_TOKEN",
                        List.of(fork, old),
                        Map.of(fork, new RepoFlags(true, false, true), old, new RepoFlags(false, true))));
        Buffer buffer = render(model);
        assertEquals(Optional.of(THEME.reference()), styleOf(buffer, "fork ").fg());
        assertEquals(Optional.of(THEME.warning()), styleOf(buffer, "archived").fg());
        assertEquals(Optional.of(THEME.restricted()), styleOf(buffer, "private").fg());
    }

    /** A sub-issue of #7, the way GitHub links it. */
    private static Linked subIssue(int number, String title, WorkItem.State state) {
        Linked item = PullFixtures.linked(WorkItem.Kind.ISSUE, number, title, state);
        return new Linked(item.kind(), item.repo(), number, title, state, item.url(), Linked.Relation.SUB_ISSUE);
    }

    @Test
    void aLinkedRowCutForItsLongTitleKeepsTheColoursOfTheOthers() {
        AppModel model = IssueFixtures.linkedIssue(List.of(
                subIssue(9, "Under the cursor", WorkItem.State.OPEN),
                subIssue(18, "Show a logo", WorkItem.State.OPEN),
                subIssue(
                        56,
                        "Render the README closer to GitHub: HTML, alerts, tables and every badge",
                        WorkItem.State.OPEN)));
        model.update(Command.LINKED);

        Buffer buffer = render(model);

        assertTrue(Frames.toPlainText(buffer).contains("..."), "the long title is cut");
        Style shortRow = styleOf(buffer, "#18");
        Style cutRow = styleOf(buffer, "#56");
        assertEquals(Optional.of(THEME.reference()), cutRow.fg(), "the reference keeps its colour");
        assertEquals(shortRow, cutRow);
        assertEquals(styleOf(buffer, "Show a logo"), styleOf(buffer, "Render the README"), "the title stays plain");
        assertEquals(styleOf(buffer, "sub-issue  #18"), styleOf(buffer, "sub-issue  #56"));
    }

    @Test
    void aReadNotificationStepsBackAndAnUnreadOneStandsOut() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        model.start();
        AppModel.Effect.LoadInbox load = (AppModel.Effect.LoadInbox) model.update(Command.SHOW_INBOX);
        model.onInbox(load.requestId(), List.of(InboxTest.REVIEW, InboxTest.MENTION, InboxTest.RELEASE));

        Buffer buffer = render(model);
        Style unread = styleOf(buffer, "Shell is slow");
        assertTrue(unread.addModifiers().contains(Modifier.BOLD));
        assertEquals(Optional.empty(), unread.fg());
        assertEquals(Optional.of(THEME.accent()), styleOf(buffer, "● issue").fg());
        Style read = styleOf(buffer, "v1.2.0");
        assertEquals(Optional.of(THEME.muted()), read.fg());
        assertFalse(read.addModifiers().contains(Modifier.BOLD));
        assertEquals(Optional.of(THEME.muted()), styleOf(buffer, "1d │").fg(), "a read thread's age stays quiet");

        Buffer mono =
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24);
        assertTrue(styleOf(mono, "v1.2.0").addModifiers().contains(Modifier.DIM), "read is dim without colour");
        assertFalse(styleOf(mono, "Shell is slow").addModifiers().contains(Modifier.DIM));
    }
}
