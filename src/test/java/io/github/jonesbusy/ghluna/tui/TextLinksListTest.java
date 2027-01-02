package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.clean;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.comment;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.withComments;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.IssueClient;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * J over a text with links, outside a pull request's or an issue's own screen: release notes, an alert's text, a
 * Markdown file, the README tile and the comment popup list the issues and pull requests the text links to.
 */
class TextLinksListTest {
    @Test
    void selectedRunReportsFailureOverTheSource() {
        String base = "https://github.com/example/project/actions/runs/";
        for (String bad : List.of("0", "-1", "9223372036854775808", "12extra", "123/job/invalid"))
            assertTrue(TextLinks.Destination.directLink(base + bad).isEmpty());
        var model = onMarkdown("[CI](" + base + "53001898880)");
        model.update(Command.NEXT_LINK);
        var before = model.state().open();
        var read = assertInstanceOf(Effect.LoadRun.class, model.update(Command.OPEN));
        model.onJobsFailure(read.requestId(), "Run unavailable");
        assertEquals(
                "Run unavailable",
                assertInstanceOf(CodeJump.Failed.class, model.state().jump().orElseThrow())
                        .message());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, model.state().open());
    }

    @Test
    void linkedRunsOpenByIdAndReturnToThePull() {
        String base = "https://github.com/jonesbusy/gh-luna/actions/runs/";
        String body = base + "53001898880 and [second](" + base + "53182216293) " + base
                + "53001898880?check_suite_focus=true";
        var model = PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", body, "2026-12-01T10:00:00Z")), List.of()));
        model.update(Command.LINKED);
        model.update(Command.MOVE_DOWN);
        var read = assertInstanceOf(Effect.LoadRun.class, model.update(Command.OPEN));
        assertEquals(53182216293L, read.runId());
        assertEquals("jonesbusy/gh-luna", read.repo().fullName());
        var run = ActionsTest.run(read.runId(), "CI", "Build", Check.Outcome.FAILING, "failure", 5);
        model.onRun(read.requestId(), run);
        assertEquals(
                run,
                assertInstanceOf(RepoPopup.Run.class, model.state().repoPopup().orElseThrow())
                        .run());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().detail().isPresent());
    }

    @Test
    void cancellingALinkedRunIgnoresALateAnswer() {
        var model = onMarkdown("[CI](https://github.com/example/project/actions/runs/123/job/456#step:1:2)");
        var read = assertInstanceOf(Effect.LoadRun.class, model.update(Command.LINKED));
        assertEquals(123, read.runId());
        var before = model.state().open();
        model.update(Command.CLOSE_OVERLAY);
        model.onRun(read.requestId(), ActionsTest.run(123, "CI", "Build", Check.Outcome.FAILING, "failure", 5));
        assertEquals(before, model.state().open());
    }

    @Test
    void linkKindsInTheReaderAndOnThePull() throws IOException {
        String body =
                "[commit](https://github.com/jenkins-infra/plugin-modernizer-tool/commit/190af23) [repo](https://github.com/octocat/tools) "
                        + "[file](https://github.com/octocat/tools/blob/main/build.xml) "
                        + "[CI](https://github.com/octocat/tools/actions/runs/123) @Alice";
        var model = reading(PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", body, "2026-12-01T10:00:00Z")), List.of())));
        model.update(Command.LINKED);
        ProfileGoldenTest.assertFrame("reader-link-kinds-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.LINKED);
        ProfileGoldenTest.assertFrame("pull-link-kinds-60x16.txt", model.state(), 60, 16);
        ProfileGoldenTest.assertFrame("pull-link-kinds-120x24.txt", model.state(), 120, 24);
    }

    @Test
    void aTreeLinkOpensItsRepositoryAndReturnsToThePull() {
        String tree = "https://github.com/jenkinsci/bulk-builder-plugin/tree/f61fa27b80f93dc69c5e13d01ae94342a2c46991";
        var model = PullFixtures.openPull(withComments(
                clean(),
                List.of(comment("octocat", "[bulk-builder-plugin](" + tree + ")", "2026-12-01T10:00:00Z")),
                List.of()));
        var source = model.state().open().repo();
        model.update(Command.LINKED);
        assertEquals(
                "jenkinsci/bulk-builder-plugin", model.state().open().repo().fullName());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(source, model.state().open().repo());
        assertTrue(model.state().open().work().detail().isPresent());
    }

    @Test
    void treeLinksAreListedOncePerRepository() {
        String base = "https://github.com/jenkinsci/archetypes";
        var model = reading(PullFixtures.openPull(withComments(
                clean(),
                List.of(comment(
                        "octocat",
                        "[folder](" + base + "/tree/feat/topic/src?tab=readme#usage) [repo](" + base + ") "
                                + "[none](https://github.com/octocat/tools/tree/) @Alice",
                        "2026-12-01T10:00:00Z")),
                List.of())));
        model.update(Command.LINKED);
        var rows = model.state().open().work().textLinks().orElseThrow().rows();
        assertEquals(
                List.of("jenkinsci/archetypes", "@Alice"),
                rows.stream().map(row -> row.label(model.state().open().repo())).toList());
        assertEquals(
                new Effect.OpenUrl(base + "/tree/feat/topic/src?tab=readme#usage"), model.update(Command.OPEN_BROWSER));
    }

    @Test
    void repositoryAndFileInCommentAndConversation() {
        String file = "https://github.com/jonesbusy/gh-luna/blob/main/docs/features.md#delegate-work-in-herdr";
        String body =
                "[repo](https://github.com/jenkinsci/archetypes) [again](https://github.com/jenkinsci/archetypes/) [docs]("
                        + file + ")";
        var model = reading(PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", body, "2026-12-01T10:00:00Z")), List.of())));
        model.update(Command.LINKED);
        var rows = model.state().open().work().textLinks().orElseThrow().rows();
        assertEquals(2, rows.size());
        assertEquals(
                "jenkinsci/archetypes",
                rows.getFirst().label(model.state().open().repo()));
        model.update(Command.MOVE_DOWN);
        assertEquals(new Effect.OpenUrl(file), model.update(Command.OPEN_BROWSER));
        assertInstanceOf(Effect.ReadBlob.class, model.update(Command.OPEN));
        assertEquals(new Effect.OpenUrl(file), model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.LINKED);
        model.update(Command.OPEN);
        assertEquals("jenkinsci/archetypes", model.state().open().repo().fullName());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().detail().isPresent());
    }

    @Test
    void pageMentions() throws IOException {
        for (var model : List.of(onRelease("by @Alice in #7"), onMarkdown("by @Alice"), onAdvisory("by @Alice"))) {
            model.update(Command.NEXT_LINK);
            var before = model.state().open();
            if (model.state().repoPopup().orElseThrow() instanceof RepoPopup.ReleasePage)
                ProfileGoldenTest.assertFrame("profile-release-80x24.txt", model.state(), 80, 24);
            assertEquals("Alice", ((Effect.LoadProfile) model.update(Command.OPEN)).login());
            model.update(Command.CLOSE_OVERLAY);
            assertEquals(before, model.state().open());
        }
    }

    @Test
    void peopleAfterItems() throws IOException {
        AppModel model = reading(PullFixtures.openPull(withComments(
                clean(), List.of(comment("octocat", "@Alice @ALICE #3 @Bob", "2026-12-01T10:00:00Z")), List.of())));
        model.update(Command.LINKED);
        var list = model.state().open().work().textLinks().orElseThrow();
        assertEquals(3, list.rows().size());
        ProfileGoldenTest.assertFrame("profile-text-links-80x24.txt", model.state(), 80, 24);
        model.update(Command.MOVE_DOWN);
        assertEquals("Alice", ((Effect.LoadProfile) model.update(Command.OPEN)).login());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.LINKED);
        ProfileGoldenTest.assertFrame("profile-item-links-80x24.txt", model.state(), 80, 24);
        assertEquals(
                List.of("@Alice", "@Bob"),
                ((PullPopup.Links) model.state().detailPopup().orElseThrow())
                        .others().stream().map(row -> row.label(null)).toList());
    }

    @Test
    void mentionReturnsToChosenLink() {
        AppModel model = reading(PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", "Ask @Alice", "2026-12-01T10:00:00Z")), List.of())));
        model.update(Command.NEXT_LINK);
        var reader = model.state().reader();
        assertEquals("Alice", ((Effect.LoadProfile) model.update(Command.OPEN)).login());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(reader, model.state().reader());
    }

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;
    private static final RepoRef TAMBOUI = new RepoRef("tamboui", "tamboui");
    private static final String SEVEN = "https://github.com/octocat/gh-luna/issues/7";
    private static final String ELSEWHERE = "https://github.com/tamboui/tamboui/issues/659";
    private static final String COMMIT = "https://github.com/octocat/gh-luna/commit/f14d7de";

    /** Lines enough to scroll, then #7 twice, a pull request elsewhere, #12 and a commit. */
    private static final String TEXT =
            IntStream.rangeClosed(1, 40).mapToObj(line -> "- Change " + line).collect(Collectors.joining("\n"))
                    + "\n\nFixes #7, see tamboui/tamboui#659 and " + COMMIT + ".\n\nAlso GH-12 and #7 again.\n";

    private static final Linked CRASH =
            PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN);
    private static final Linked TWELVE =
            PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 12, "Open #12 references", WorkItem.State.MERGED);
    private static final Linked WIDE_CELLS = new Linked(
            WorkItem.Kind.PULL_REQUEST,
            TAMBOUI,
            659,
            "Wide characters in a table cell",
            WorkItem.State.OPEN,
            ELSEWHERE.replace("issues", "pull"),
            Linked.Relation.MENTIONS);

    private static Release release(String notes) {
        return new Release(
                9,
                "v2.0.0",
                "gh-luna 2.0.0",
                notes,
                false,
                false,
                true,
                "alice",
                TestClock.NOW,
                "main",
                "https://github.com/octocat/gh-luna/releases/tag/v2.0.0",
                List.of(),
                List.of());
    }

    /** A clone on the releases tab with v2.0.0 open, its notes {@code notes}. */
    private static AppModel onRelease(String notes) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleases(load.requestId(), List.of(release(notes)));
        model.update(Command.OPEN);
        page(model);
        return model;
    }

    private static RepoPopup.ReleasePage page(AppModel model) {
        return assertInstanceOf(
                RepoPopup.ReleasePage.class, model.state().repoPopup().orElseThrow());
    }

    private static TextLinks list(AppModel model) {
        return TextLinks.shown(model.state(), 80).orElseThrow();
    }

    private static boolean listShown(AppModel model) {
        return TextLinks.shown(model.state(), 80).isPresent();
    }

    private static List<String> rows(AppModel model) {
        return list(model).rows().stream()
                .map(row -> row.reference() == null
                        ? row.label(GH_LUNA)
                        : row.reference().repo().fullName() + "#"
                                + row.reference().number() + " "
                                + row.item().map(Linked::title).orElse("?"))
                .toList();
    }

    private static Effect.ResolveMentions mentions(Effect effect) {
        return assertInstanceOf(Effect.ResolveMentions.class, effect);
    }

    // Release notes

    @Test
    void jListsEachIssueAndPullRequestOnceInReadingOrderAndFillsThemIn() {
        AppModel model = onRelease(TEXT);
        assertTrue(AppView.hintsFor(model.state(), 200).contains(KeyMap.TEXT_LINKS_HINT));

        Effect.ResolveMentions resolve = mentions(model.update(Command.LINKED));

        assertEquals(
                List.of(new ItemRef(GH_LUNA, 7), new ItemRef(TAMBOUI, 659), new ItemRef(GH_LUNA, 12)),
                resolve.references(),
                "each once, in reading order, without the commit");
        assertEquals(
                List.of(
                        "octocat/gh-luna#7 ?",
                        "tamboui/tamboui#659 ?",
                        "octocat/gh-luna#12 ?",
                        "octocat/gh-luna@f14d7de"),
                rows(model),
                "the rows show at once, before GitHub answers");
        assertEquals(KeyMap.withCopyLink(KeyMap.LINKS_HINTS), AppView.hintsFor(model.state()));

        model.onMentions(resolve.requestId(), List.of(TWELVE, CRASH, WIDE_CELLS));

        assertEquals(
                List.of(
                        "octocat/gh-luna#7 Crash on start",
                        "tamboui/tamboui#659 Wide characters in a table cell",
                        "octocat/gh-luna#12 Open #12 references",
                        "octocat/gh-luna@f14d7de"),
                rows(model),
                "each row keeps its place");
        assertEquals(0, list(model).requestId());
    }

    @Test
    void escClosesTheListOntoTheNotesWithTheScrollAndTheChosenLinkKept() {
        AppModel model = onRelease(TEXT);
        model.update(Command.NEXT_LINK);
        int scroll = page(model).scroll();
        ChosenLink chosen = model.state().open().work().link();

        model.update(Command.LINKED);
        model.update(Command.MOVE_DOWN);
        assertEquals(1, list(model).cursor(), "the arrows move in the list, not in the notes");
        assertEquals(scroll, page(model).scroll());

        model.update(Command.CLOSE_OVERLAY);

        assertFalse(listShown(model));
        assertEquals(scroll, page(model).scroll());
        assertEquals(chosen, model.state().open().work().link());
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER), "the link is still chosen");
    }

    @Test
    void enterOpensAnItemReadAlreadyAndEscComesBackToTheNotesNotTheList() {
        AppModel model = onRelease(TEXT);
        model.onMentions(mentions(model.update(Command.LINKED)).requestId(), List.of(CRASH, WIDE_CELLS, TWELVE));
        model.update(Command.END);
        model.update(Command.MOVE_UP);

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.OPEN));

        assertEquals(12, load.number(), "its kind is known: GitHub is not asked again");
        assertEquals(12, model.state().open().work().pull().orElseThrow().number());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to v2.0.0")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals("v2.0.0", page(model).release().tag());
        assertFalse(listShown(model), "Esc comes back to the notes");
    }

    @Test
    void enterOnAnItemOfAnotherRepositoryOpensItWithItsRepository() {
        AppModel model = onRelease(TEXT);
        model.onMentions(mentions(model.update(Command.LINKED)).requestId(), List.of(CRASH, WIDE_CELLS, TWELVE));
        model.update(Command.MOVE_DOWN);
        assertEquals(new Effect.OpenUrl(WIDE_CELLS.url()), model.update(Command.OPEN_BROWSER));
        assertEquals(
                new Effect.Copy(WIDE_CELLS.url(), WIDE_CELLS.url()),
                model.update(Command.COPY_LINK),
                "O copies the item's link");

        Effect.Batch open = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));

        assertTrue(open.effects().stream()
                .anyMatch(effect ->
                        effect instanceof Effect.LoadPull load && load.repo().equals(TAMBOUI) && load.number() == 659));
        assertEquals(TAMBOUI, model.state().open().repo());

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals("v2.0.0", page(model).release().tag());
        assertFalse(listShown(model));
    }

    @Test
    void aSingleLinkHereOpensAtOnce() {
        AppModel model = onRelease("Fixes #7, again #7.");

        Effect.ResolveReference resolve = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.LINKED));

        assertEquals(7, resolve.number());
        assertFalse(listShown(model));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2.0.0", page(model).release().tag());
    }

    @Test
    void aSingleLinkElsewhereIsListed() {
        AppModel model = onRelease("See tamboui/tamboui#659.");

        mentions(model.update(Command.LINKED));

        assertEquals(List.of("tamboui/tamboui#659 ?"), rows(model));
    }

    @Test
    void aTextWithoutAnyIssueOrPullRequestSaysSo() throws IOException {
        AppModel model = onRelease("Built from `f14d7de`.");
        assertFalse(AppView.hintsFor(model.state(), 200).contains(KeyMap.TEXT_LINKS_HINT));

        assertEquals(Effect.NONE, model.update(Command.LINKED));

        assertTrue(list(model).rows().isEmpty());
        assertEquals(
                List.of(new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit")),
                AppView.hintsFor(model.state()));
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("No GitHub links or mentions here"), frame);
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(listShown(model));
        page(model);
    }

    @Test
    void moreThanFiftyReferencesAreReadInBatchesAsTheCursorNearsThem() {
        String notes = IntStream.rangeClosed(1, 120)
                .mapToObj(number -> "- Fix #" + number)
                .collect(Collectors.joining("\n"));
        AppModel model = onRelease(notes);

        Effect.ResolveMentions first = mentions(model.update(Command.LINKED));

        assertEquals(120, list(model).rows().size(), "every reference is listed");
        assertEquals(IssueClient.MENTIONS_LIMIT, first.references().size());
        assertEquals(new ItemRef(GH_LUNA, 1), first.references().getFirst());
        assertEquals(Effect.NONE, model.update(Command.END), "one read at a time");

        model.onMentions(first.requestId(), List.of(CRASH));
        assertEquals("octocat/gh-luna#7 Crash on start", rows(model).get(6));
        assertEquals("octocat/gh-luna#8 ?", rows(model).get(7), "a reference GitHub does not return keeps its row");

        Effect.ResolveMentions second = mentions(model.update(Command.MOVE_UP));
        assertEquals(new ItemRef(GH_LUNA, 51), second.references().getFirst());
        assertEquals(IssueClient.MENTIONS_LIMIT, second.references().size());
        model.onMentions(second.requestId(), List.of());
        Effect.ResolveMentions third = mentions(model.update(Command.MOVE_DOWN));
        assertEquals(
                IntStream.rangeClosed(101, 120)
                        .mapToObj(number -> new ItemRef(GH_LUNA, number))
                        .toList(),
                third.references());
        model.onMentions(third.requestId(), List.of());
        assertEquals(Effect.NONE, model.update(Command.MOVE_UP), "nothing is left to ask");
    }

    @Test
    void theNextBatchIsNotAskedWhileTheCursorIsFarFromIt() {
        String notes = IntStream.rangeClosed(1, 60)
                .mapToObj(number -> "- Fix #" + number)
                .collect(Collectors.joining("\n"));
        AppModel model = onRelease(notes);
        model.onMentions(mentions(model.update(Command.LINKED)).requestId(), List.of());

        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        for (int row = 1; row < IssueClient.MENTIONS_LIMIT - TextLinks.AHEAD - 1; row++) {
            assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        }
        Effect.ResolveMentions next = mentions(model.update(Command.MOVE_DOWN));
        assertEquals(10, next.references().size());
    }

    @Test
    void anAnswerForAClosedListIsDropped() {
        AppModel model = onRelease(TEXT);
        Effect.ResolveMentions first = mentions(model.update(Command.LINKED));
        model.update(Command.CLOSE_OVERLAY);

        model.onMentions(first.requestId(), List.of(CRASH));
        assertTrue(model.state().open().work().textLinks().isEmpty());

        Effect.ResolveMentions second = mentions(model.update(Command.LINKED));
        model.onMentions(first.requestId(), List.of(CRASH));
        assertEquals("octocat/gh-luna#7 ?", rows(model).getFirst(), "the first list's answer is not this one's");
        model.onMentionsFailure(first.requestId(), "late");
        assertTrue(list(model).failure().isEmpty());
        model.onMentions(second.requestId(), List.of(CRASH));
        assertEquals("octocat/gh-luna#7 Crash on start", rows(model).getFirst());
    }

    @Test
    void aFailedReadLeavesTheListUsable() throws IOException {
        AppModel model = onRelease(TEXT);
        Effect.ResolveMentions resolve = mentions(model.update(Command.LINKED));

        model.onMentionsFailure(resolve.requestId(), "Bad credentials");

        assertEquals("Bad credentials", list(model).failure().orElseThrow());
        assertEquals(4, list(model).rows().size());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Cannot read the titles: Bad credentials"));
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER), "o opens the text's link");
        // Its kind unknown, the item is asked of GitHub as a link is
        Effect.ResolveReference open = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.OPEN));
        assertEquals(7, open.number());
        assertFalse(listShown(model));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(open.requestId(), WorkItem.Kind.ISSUE));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2.0.0", page(model).release().tag());
    }

    @Test
    void bracketsDoNotOpenLinksUnderTheList() {
        AppModel model = onRelease(TEXT);
        model.update(Command.LINKED);

        assertEquals(Effect.NONE, model.update(Command.NEXT_LINK));
        assertTrue(listShown(model));
    }

    @Test
    void releaseLinks80x24() throws IOException {
        AppModel model = onRelease(TEXT);
        model.onMentions(mentions(model.update(Command.LINKED)).requestId(), List.of(CRASH, WIDE_CELLS));
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("release-text-links-80x24.txt", model, 80, 24);
    }

    // Security alerts and advisories

    private static AppModel onAdvisory(String description) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadSecurityAlerts first =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(first.requestId(), new SecurityClient.Listed(List.of()));
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertEquals(SecurityKind.ADVISORIES, load.kind());
        model.security()
                .onSecurityAlerts(
                        load.requestId(),
                        new SecurityClient.Listed(List.of(new SecurityAdvisory(
                                "GHSA-abcd-efgh-ijkl",
                                "",
                                "published",
                                AlertSeverity.HIGH,
                                "Path traversal in the archive reader",
                                description,
                                Optional.empty(),
                                List.of(),
                                List.of(),
                                List.of(),
                                "octocat",
                                "hubot",
                                TestClock.NOW,
                                TestClock.NOW,
                                TestClock.NOW,
                                Instant.EPOCH,
                                "https://github.com/octocat/gh-luna/security/advisories/GHSA-abcd-efgh-ijkl"))));
        model.update(Command.OPEN);
        return model;
    }

    @Test
    void anAdvisoryListsItsLinksAndEscComesBackToThePage() {
        AppModel model = onAdvisory(TEXT);

        mentions(model.update(Command.LINKED));

        assertEquals(4, list(model).rows().size());
        assertEquals("GHSA-abcd-efgh-ijkl", list(model).title());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(
                assertInstanceOf(SecurityPopup.class, model.state().repoPopup().orElseThrow())
                        .page()
                        .isPresent());
    }

    // Markdown files

    private static AppModel onMarkdown(String text) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onFile(read.requestId(), text);
        assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow());
        return model;
    }

    @Test
    void aMarkdownFileListsItsLinks() {
        AppModel model = onMarkdown(TEXT);

        Effect.ResolveMentions resolve = mentions(model.update(Command.LINKED));

        assertEquals(3, resolve.references().size());
        assertEquals("NOTES.md", list(model).title());
        model.onMentions(resolve.requestId(), List.of(CRASH));
        model.update(Command.END);
        model.update(Command.MOVE_UP);
        Effect.ResolveReference open = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.OPEN));
        assertEquals(12, open.number());
        assertInstanceOf(Effect.LoadPull.class, model.onReference(open.requestId(), WorkItem.Kind.PULL_REQUEST));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                "NOTES.md",
                assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow())
                        .path());
    }

    // The README tile

    private static final int WIDE = 120;

    @Test
    void theFocusedReadmeListsItsLinks() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.NONE, 10, WIDE, 24);
        model.onLocalReadme(model.state().open().requestId(), Optional.of(new ContentClient.Readme("README.md", TEXT)));
        assertEquals(Effect.NONE, model.update(Command.LINKED), "J does nothing until R gives the README the keys");
        assertTrue(model.state().open().work().textLinks().isEmpty());
        model.update(Command.REPLY);

        mentions(model.update(Command.LINKED));

        TextLinks list = TextLinks.shown(model.state(), WIDE).orElseThrow();
        assertEquals(4, list.rows().size());
        assertEquals(KeyMap.withCopyLink(KeyMap.LINKS_HINTS), AppView.hintsFor(model.state(), WIDE));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().readme().focused(), "the README keeps the keys");
        assertTrue(TextLinks.shown(model.state(), WIDE).isEmpty());
    }

    // The comment popup

    private static final String COMMENT = "See #7, #42 and tamboui/tamboui#659, then #9 and #7 again.";

    /** #42 open, its comment naming #7 twice, the pull request itself, #9 and a pull request elsewhere; then read. */
    private static AppModel readingComment() {
        AppModel model = PullFixtures.openPull(
                withComments(clean(), List.of(comment("octocat", COMMENT, "2026-12-01T10:00:00Z")), List.of()));
        return reading(model);
    }

    /** The same comment, once the conversation's own read of its mentions said what {@code known} are. */
    private static AppModel readingComment(List<Linked> known) {
        AppModel model = PullFixtures.openingPull(clean());
        long id = model.state().open().work().pull().orElseThrow().loading().get(PullScreen.Part.COMMENTS);
        model.onPullReviews(id, 42, List.of());
        Effect.ResolveMentions resolve =
                mentions(model.onPullComments(id, 42, List.of(comment("octocat", COMMENT, "2026-12-01T10:00:00Z"))));
        model.onMentions(resolve.requestId(), known);
        model.onPullChecks(id, 42, PullDetail.Checks.none());
        model.onPullLinked(id, 42, List.of());
        model.onPullEvents(id, 42, List.of());
        return reading(model);
    }

    private static AppModel reading(AppModel model) {
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals("octocat", model.state().reader().orElseThrow().comment().author());
        return model;
    }

    @Test
    void theCommentPopupListsTheLinksOfItsTextWithoutTheItemOnScreen() {
        AppModel model = readingComment();
        assertTrue(AppView.hintsFor(model.state(), 200).contains(KeyMap.TEXT_LINKS_HINT));

        Effect.ResolveMentions resolve = mentions(model.update(Command.LINKED));

        assertEquals(
                List.of(new ItemRef(GH_LUNA, 7), new ItemRef(TAMBOUI, 659), new ItemRef(GH_LUNA, 9)),
                resolve.references());
        assertEquals("octocat's comment", list(model).title());
        model.onMentions(resolve.requestId(), List.of(CRASH));

        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));

        assertEquals(7, load.number());
        assertTrue(model.state().reader().isEmpty());
        assertEquals(
                42,
                model.state()
                        .open()
                        .work()
                        .issue()
                        .orElseThrow()
                        .back()
                        .orElseThrow()
                        .number());
    }

    @Test
    void theCommentPopupAsksOnlyForWhatTheConversationDidNotSayAlready() {
        AppModel model = readingComment(List.of(CRASH, WIDE_CELLS));

        Effect.ResolveMentions resolve = mentions(model.update(Command.LINKED));

        assertEquals(List.of(new ItemRef(GH_LUNA, 9)), resolve.references());
        assertEquals(
                List.of(
                        "octocat/gh-luna#7 Crash on start",
                        "tamboui/tamboui#659 Wide characters in a table cell",
                        "octocat/gh-luna#9 ?"),
                rows(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isPresent(), "Esc comes back to the comment");
    }

    @Test
    void commentLinks80x24() throws IOException {
        AppModel model = readingComment();
        model.onMentions(mentions(model.update(Command.LINKED)).requestId(), List.of(CRASH, WIDE_CELLS));
        ScreensGoldenTest.assertGolden("comment-text-links-80x24.txt", model, 80, 24);
    }

    // Typing

    @Test
    void jIsTypedInFiltersAndEditors() {
        KeyEvent j = KeyEvent.ofChar('J');
        assertEquals(new Action.Type('J'), KeyMap.actionFor(j, KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('J'), KeyMap.actionFor(j, KeyMap.Mode.EDIT));
        assertEquals(Command.LINKED, KeyMap.actionFor(j, KeyMap.Mode.BROWSE));
    }
}
