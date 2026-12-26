package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Modifier;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitDetail;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The commit view: a commit's diff under its message, its people, its parents, its signature and its checks. */
class CommitViewTest {

    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";

    private static final Commit COMMIT = new Commit(
            SHA,
            "Fix the parser",
            "alice",
            TestClock.NOW.minus(Duration.ofHours(5)),
            Optional.of(Signature.unverified("unknown_key")));

    private static final CommitDetail DETAIL = new CommitDetail(
            SHA,
            "Fix the parser\n\nIt failed on empty input.\n\nCo-authored-by: Bob <bob@example.com>",
            new CommitDetail.Person("Alice", "alice@example.com", "alice", TestClock.NOW.minus(Duration.ofHours(6))),
            new CommitDetail.Person(
                    "GitHub", "noreply@github.com", "web-flow", TestClock.NOW.minus(Duration.ofHours(5))),
            List.of("aaaaaaa1111111111111111111111111111111111", "bbbbbbb2222222222222222222222222222222222"),
            Optional.of(Signature.unverified("unknown_key")));

    private static final List<FileDiff> FILES =
            List.of(new FileDiff("src/Parser.java", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new")));

    private static final CommitChecks CHECKS = new CommitChecks(
            new PullDetail.Checks(
                    List.of(
                            new Check(
                                    "build",
                                    Check.Outcome.FAILING,
                                    "failure",
                                    "",
                                    Optional.empty(),
                                    Optional.empty(),
                                    Optional.empty()),
                            new Check(
                                    "lint",
                                    Check.Outcome.PASSING,
                                    "success",
                                    "",
                                    Optional.empty(),
                                    Optional.empty(),
                                    Optional.empty())),
                    Optional.empty()),
            List.of(new CommitChecks.Pull(12, "Fix the parser on empty input", WorkItem.State.MERGED)),
            Optional.empty());

    /** A clone on its overview with the history open and Enter pressed on its one commit. */
    private static AppModel opened(List<Effect> effects) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));
        model.onHistory(load.requestId(), new CommitClient.CommitPage(List.of(COMMIT), false));
        effects.addAll(Effects.flatten(model.update(Command.OPEN)));
        return model;
    }

    private static PullPopup.Diff diff(AppModel model) {
        return assertInstanceOf(
                        RepoPopup.History.class,
                        model.state().open().work().popup().orElseThrow())
                .commits()
                .diff()
                .orElseThrow();
    }

    private static <T extends Effect> T find(List<Effect> effects, Class<T> kind) {
        return effects.stream()
                .filter(kind::isInstance)
                .map(kind::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + kind.getSimpleName() + " in " + effects));
    }

    @Test
    void enterOnACommitReadsItsChecksBesideItsFiles() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);

        Effect.LoadCommitChecks checks = find(effects, Effect.LoadCommitChecks.class);
        assertEquals(SHA, checks.sha());
        assertEquals(PullFixtures.GH_LUNA, checks.repo());
        assertEquals(SHA, find(effects, Effect.LoadCommitDiff.class).sha());
        assertEquals(checks.requestId(), diff(model).about().orElseThrow().checksId());
    }

    @Test
    void theCommitAndItsChecksFillTheViewAndAStaleAnswerIsDropped() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        Effect.LoadCommitChecks checks = find(effects, Effect.LoadCommitChecks.class);

        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        model.onCommitChecks(checks.requestId() + 1000, CHECKS);
        assertTrue(diff(model).about().orElseThrow().checks().isEmpty(), "an answer for another read is dropped");

        model.onCommitChecks(checks.requestId(), CHECKS);
        PullPopup.About about = diff(model).about().orElseThrow();
        assertEquals(Optional.of(DETAIL), about.detail());
        assertEquals(Optional.of(CHECKS), about.checks());
        assertEquals(Optional.of(FILES), diff(model).files());
    }

    @Test
    void theCursorStaysOnItsLineWhenTheChecksArrive() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        model.update(Command.END);
        DiffText.Layout before = DiffText.layout(diff(model), AppView.readerTextWidth(80), true);
        Optional<DiffText.Anchor> line = before.anchorAt(diff(model).cursor());
        assertTrue(line.isPresent(), "the cursor is on a line of the patch");

        model.onCommitChecks(find(effects, Effect.LoadCommitChecks.class).requestId(), CHECKS);

        DiffText.Layout after = DiffText.layout(diff(model), AppView.readerTextWidth(80), true);
        assertTrue(after.rows().size() > before.rows().size(), "the checks take rows above the files");
        assertEquals(line, after.anchorAt(diff(model).cursor()));
    }

    @Test
    void yCopiesTheFullHashOfTheCommitInTheListAndInItsView() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));
        model.onHistory(load.requestId(), new CommitClient.CommitPage(List.of(COMMIT), false));

        Effect.Copy fromList = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        assertEquals(SHA, fromList.text());

        effects.addAll(Effects.flatten(model.update(Command.OPEN)));
        Effect.Copy fromView = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        assertEquals(SHA, fromView.text());
        assertTrue(fromView.what().contains(SHA), fromView.what());
    }

    @Test
    void aCommitOfAPullRequestReadsItsChecksToo() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits load = Effects.find(model.update(Command.NEXT_TAB), Effect.LoadCommits.class);
        model.onCommits(load.requestId(), List.of(COMMIT));

        Effect opened = model.update(Command.OPEN);

        assertEquals(SHA, Effects.find(opened, Effect.LoadCommitChecks.class).sha());
        assertEquals(
                SHA,
                assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA))
                        .text());
    }

    /** The style of the cell at {@code offset} in the first place {@code text} shows on screen. */
    private static Style styleAt(Buffer buffer, String text, int offset) {
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                row.append(buffer.get(x, y).symbol());
            }
            int at = row.indexOf(text);
            if (at >= 0) {
                return buffer.get(at + offset, y).style();
            }
        }
        throw new AssertionError("Not on screen: " + text + "\n" + Frames.toPlainText(buffer));
    }

    @Test
    void onlyTheSymbolOfACheckOrASignatureTakesItsColourAndTheNameIsALabel() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        model.onCommitChecks(find(effects, Effect.LoadCommitChecks.class).requestId(), CHECKS);
        Theme theme = Theme.RGB;
        Buffer buffer =
                Frames.render(new AppView(theme, "1.2.3", TestClock.FIXED).render(model.state(), 80, 40), 80, 40);

        assertEquals(theme.label(), styleAt(buffer, "Checks     ✗ 1/2 passed", 0), "the fact's name is a label");
        assertEquals(
                Optional.of(theme.error()),
                styleAt(buffer, "✗ 1/2 passed", 0).fg(),
                "one failing check fails the commit, as in the commit lists");
        assertEquals(theme.label(), styleAt(buffer, "Signature  !", 0));
        assertEquals(theme.label(), styleAt(buffer, "Author     Alice", 0), "as every other fact's name");
        assertEquals(Optional.of(theme.error()), styleAt(buffer, "✗ build", 0).fg());
        assertEquals(Optional.of(theme.success()), styleAt(buffer, "✓ lint", 0).fg());
        assertEquals(
                Optional.of(theme.warning()), styleAt(buffer, "! Unverified", 0).fg());
        assertEquals(Optional.empty(), styleAt(buffer, "✓ lint", 2).fg(), "the check's name stays plain");
        assertEquals(Optional.empty(), styleAt(buffer, "! Unverified", 2).fg());
        assertEquals(Optional.of(theme.success()), styleAt(buffer, "+new", 0).fg(), "an added line stays green");
    }

    @Test
    void withoutColourAFailedCheckStillStandsOutAndKeepsItsSymbol() {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        model.onCommitChecks(find(effects, Effect.LoadCommitChecks.class).requestId(), CHECKS);
        Buffer buffer =
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24);

        assertTrue(styleAt(buffer, "✗ build", 0).addModifiers().contains(Modifier.BOLD));
        assertTrue(styleAt(buffer, "Checks", 0).addModifiers().contains(Modifier.DIM), "the name is dim");
        assertTrue(styleAt(buffer, "✗ build", 2).addModifiers().isEmpty(), "the check's name is plain");
    }

    @Test
    void commitView80x24() throws IOException {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        ScreensGoldenTest.assertGolden("commit-view-reading-80x24.txt", model, 80, 24);

        model.onCommitChecks(find(effects, Effect.LoadCommitChecks.class).requestId(), CHECKS);
        ScreensGoldenTest.assertGolden("commit-view-80x24.txt", model, 80, 24);
    }

    @Test
    void commitView60x16() throws IOException {
        List<Effect> effects = new ArrayList<>();
        AppModel model = opened(effects);
        model.onCommitDiff(
                find(effects, Effect.LoadCommitDiff.class).requestId(), new CommitClient.CommitRead(DETAIL, FILES));
        model.onCommitChecks(find(effects, Effect.LoadCommitChecks.class).requestId(), CHECKS);
        ScreensGoldenTest.assertGolden("commit-view-60x16.txt", model, 60, 16);
    }
}
