package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Modifier;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * A reference in a release's notes, an alert's text, a Markdown file or the README opens in gh-luna, by
 * the link ] chose, and Esc comes back to the same place.
 */
class TextReferenceNavigationTest {

    private static final AppView VIEW = new AppView(Theme.RGB, "1.2.3", TestClock.FIXED);
    private static final String SEVEN = "https://github.com/octocat/gh-luna/issues/7";
    private static final String ELSEWHERE = "https://github.com/tamboui/tamboui/issues/659";
    private static final String COMMIT = "https://github.com/octocat/gh-luna/commit/f14d7de";
    private static final RepoRef TAMBOUI = new RepoRef("tamboui", "tamboui");

    /** Lines enough to scroll any popup, then a reference here, one elsewhere and a commit. */
    private static final String TEXT =
            IntStream.rangeClosed(1, 40).mapToObj(line -> "- Change " + line).collect(Collectors.joining("\n"))
                    + "\n\nFixes #7, see tamboui/tamboui#659 and " + COMMIT + ".\n";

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
    static AppModel onRelease(String notes) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadReleases load = assertInstanceOf(Effect.LoadReleases.class, model.update(Command.TAB_RELEASES));
        model.onReleases(load.requestId(), List.of(release(notes)));
        model.update(Command.OPEN);
        page(model);
        return model;
    }

    static RepoPopup.ReleasePage page(AppModel model) {
        return assertInstanceOf(
                RepoPopup.ReleasePage.class, model.state().repoPopup().orElseThrow());
    }

    private static List<KeyMap.Hint> hints(AppModel model) {
        return AppView.hintsFor(model.state());
    }

    private static Effect.ResolveReference resolve(Effect effect) {
        return assertInstanceOf(Effect.ResolveReference.class, effect);
    }

    // Release notes

    @Test
    void inAReleaseBracketsChooseALinkThatOpensOnGitHubIsCopiedOrOpensHereAndEscComesBack() {
        AppModel model = onRelease(TEXT);
        assertTrue(hints(model).contains(KeyMap.LINK_HINT));
        assertEquals(
                new Effect.OpenUrl(release(TEXT).url()),
                model.update(Command.OPEN_BROWSER),
                "o opens the release while no link is chosen");

        // [ from no link takes the last one, a commit, and scrolls the notes down to it
        model.update(Command.PREVIOUS_LINK);
        assertTrue(page(model).scroll() > 0, "the chosen link scrolls into view");
        assertEquals(new Effect.OpenUrl(COMMIT), model.update(Command.OPEN_BROWSER));
        assertTrue(hints(model).contains(new KeyMap.Hint("enter", "open")));
        assertInstanceOf(Effect.LoadCommitDiff.class, model.update(Command.OPEN));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(new Effect.OpenUrl(COMMIT), model.update(Command.OPEN_BROWSER));

        model.update(Command.PREVIOUS_LINK);
        model.update(Command.PREVIOUS_LINK);
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));
        assertEquals(new Effect.Copy(SEVEN, SEVEN), model.update(Command.COPY_LINK));
        assertTrue(hints(model).contains(new KeyMap.Hint("enter", "open")));
        int scroll = page(model).scroll();

        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, resolve.repo());
        assertEquals(7, resolve.number());
        assertEquals("Opening #7", page(model).note().orElseThrow().text());
        Effect.LoadIssue load =
                assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertEquals(7, load.number());
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to v2.0.0")));

        model.update(Command.CLOSE_OVERLAY);

        assertFalse(model.state().open().work().detailOpen());
        assertEquals(Section.RELEASES, model.state().open().work().section());
        assertEquals(scroll, page(model).scroll(), "the notes are where they were");
        assertTrue(page(model).note().isEmpty(), "the note that it was opening is gone");
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER), "the link is still chosen");

        // Esc lets the link go, then closes the release
        model.update(Command.CLOSE_OVERLAY);
        page(model);
        assertEquals(new Effect.OpenUrl(release(TEXT).url()), model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aReferenceInTheNotesOpensItHereAndACommitOnGitHub() {
        AppModel model = onRelease(TEXT);

        model.update(Command.PREVIOUS_LINK);
        assertEquals(new Effect.OpenUrl(COMMIT), model.update(Command.OPEN_BROWSER));
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadPull.class, model.onReference(resolve.requestId(), WorkItem.Kind.PULL_REQUEST));
        assertEquals(7, model.state().open().work().pull().orElseThrow().number());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2.0.0", page(model).release().tag());
    }

    @Test
    void aReferenceElsewhereOpensWithItsRepositoryAndEscBringsBackTheRelease() {
        AppModel model = onRelease(TEXT);
        model.update(Command.NEXT_LINK);
        model.update(Command.NEXT_LINK);

        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertEquals(TAMBOUI, resolve.repo());
        Effect.Batch open = assertInstanceOf(
                Effect.Batch.class, model.onReference(resolve.requestId(), WorkItem.Kind.PULL_REQUEST));
        assertTrue(open.effects().stream()
                .anyMatch(effect ->
                        effect instanceof Effect.LoadPull load && load.repo().equals(TAMBOUI) && load.number() == 659));
        assertEquals(TAMBOUI, model.state().open().repo());

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(PullFixtures.GH_LUNA, model.state().open().repo());
        assertEquals(Section.RELEASES, model.state().open().work().section());
        assertEquals("v2.0.0", page(model).release().tag());
    }

    @Test
    void anAnswerForAReleaseLeftIsDropped() {
        AppModel model = onRelease(TEXT);
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Effect.NONE, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void aFailureSaysWhyOnTheRelease() {
        AppModel model = onRelease(TEXT);
        model.update(Command.NEXT_LINK);
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));

        model.onReferenceFailure(resolve.requestId(), "Not Found");

        assertEquals(
                "Cannot open tamboui/tamboui#659: Not Found",
                page(model).note().orElseThrow().text());
    }

    @Test
    void notesWithoutALinkOfferNoBracket() {
        AppModel model = onRelease("Nothing to follow.");
        assertFalse(hints(model).contains(KeyMap.LINK_HINT));
        assertEquals(Effect.NONE, model.update(Command.NEXT_LINK));
    }

    @Test
    void aReleaseFromTheInboxComesBackThroughTheReleaseTheTabAndTheInbox() {
        AppModel model = InboxTest.inboxWithRelease(9);
        long id = InboxTest.releasesRead(model.update(Command.OPEN));
        model.onReleases(id, List.of(release(TEXT)));
        assertEquals("v2.0.0", page(model).release().tag());

        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2.0.0", page(model).release().tag());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2.0.0", page(model).release().tag());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(Section.RELEASES, model.state().open().work().section());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void theChosenLinkIsReversedInTheNotes() {
        AppModel model = onRelease("Fixes #7 and #8.");
        model.update(Command.NEXT_LINK);
        Buffer buffer = Frames.render(VIEW.render(model.state(), 80, 24), 80, 24);

        assertTrue(styleOf(buffer, "#7").addModifiers().contains(Modifier.REVERSED));
        assertFalse(styleOf(buffer, "#8").addModifiers().contains(Modifier.REVERSED));
    }

    @Test
    void releaseWithAChosenLink80x24() throws IOException {
        AppModel model = onRelease(TEXT);
        model.update(Command.PREVIOUS_LINK);
        model.update(Command.PREVIOUS_LINK);
        model.update(Command.PREVIOUS_LINK);
        ScreensGoldenTest.assertGolden("release-link-80x24.txt", model, 80, 24);
    }

    // Security alerts and advisories

    private static SecurityAdvisory advisory(String description) {
        return new SecurityAdvisory(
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
                "https://github.com/octocat/gh-luna/security/advisories/GHSA-abcd-efgh-ijkl");
    }

    /** The security popup on the advisories tab, the advisory's page open. */
    static AppModel onAdvisory(String description) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadSecurityAlerts first =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(first.requestId(), new SecurityClient.Listed(List.of()));
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertEquals(SecurityKind.ADVISORIES, load.kind());
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of(advisory(description))));
        model.update(Command.OPEN);
        alertPage(model);
        return model;
    }

    static SecurityPopup.AlertPage alertPage(AppModel model) {
        return assertInstanceOf(SecurityPopup.class, model.state().repoPopup().orElseThrow())
                .page()
                .orElseThrow();
    }

    @Test
    void inAnAdvisoryTheChosenReferenceOpensHereAndEscComesBackToThePage() {
        AppModel model = onAdvisory(TEXT);
        assertTrue(hints(model).contains(KeyMap.LINK_HINT));

        model.update(Command.NEXT_LINK);
        int scroll = alertPage(model).scroll();
        assertTrue(scroll > 0, "the chosen link scrolls into view");
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertEquals("Opening #7", alertPage(model).note().orElseThrow().text());
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to GHSA-abcd-efgh-ijkl")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals("GHSA-abcd-efgh-ijkl", alertPage(model).alert().id());
        assertEquals(scroll, alertPage(model).scroll());
        assertTrue(alertPage(model).note().isEmpty());
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));
        // Esc lets the link go, then goes back to the list
        model.update(Command.CLOSE_OVERLAY);
        alertPage(model);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(
                assertInstanceOf(SecurityPopup.class, model.state().repoPopup().orElseThrow())
                        .page()
                        .isEmpty());
    }

    @Test
    void aReferenceInAnAdvisoryOpensItHere() {
        AppModel model = onAdvisory("Reported in #7.");
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("GHSA-abcd-efgh-ijkl", alertPage(model).alert().id());
    }

    // Markdown files

    /** A clone's Markdown file open, read as {@code text}. */
    static AppModel onMarkdown(String text) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("NOTES.md", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onFile(read.requestId(), text);
        file(model);
        return model;
    }

    static RepoPopup.File file(AppModel model) {
        return assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void inAMarkdownFileTheChosenReferenceOpensHereAndEscComesBackToTheFile() {
        AppModel model = onMarkdown(TEXT);
        assertTrue(hints(model).contains(KeyMap.LINK_HINT));

        model.update(Command.NEXT_LINK);
        int scroll = file(model).scroll();
        assertTrue(scroll > 0);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertEquals("Opening #7", model.state().open().note().orElseThrow().text());
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to NOTES.md")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals("NOTES.md", file(model).path());
        assertEquals(scroll, file(model).scroll());
        assertTrue(model.state().open().note().isEmpty());
        // Esc lets the link go; then Enter and Esc close the file, as before
        model.update(Command.CLOSE_OVERLAY);
        file(model);
        model.update(Command.OPEN);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aReferenceInAMarkdownFileOpensItHere() {
        AppModel model = onMarkdown("See #7.");
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("NOTES.md", file(model).path());
    }

    // The README tile

    private static final int WIDE = 120;

    private static AppModel withReadme(String text) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.NONE, 10, WIDE, 24);
        model.onLocalReadme(model.state().open().requestId(), Optional.of(new ContentClient.Readme("README.md", text)));
        return model;
    }

    private static ReadmeTile tile(AppModel model) {
        return model.state().open().work().readme();
    }

    @Test
    void inTheReadmeTheChosenReferenceOpensHereAndEscComesBackToTheTile() {
        AppModel model = withReadme(TEXT);
        assertFalse(AppView.hintsFor(model.state(), WIDE).contains(KeyMap.LINK_HINT), "only once R gave it the keys");
        model.update(Command.REPLY);
        assertTrue(tile(model).focused());
        assertTrue(AppView.hintsFor(model.state(), WIDE).contains(KeyMap.LINK_HINT));

        model.update(Command.NEXT_LINK);
        int scroll = tile(model).scroll();
        assertTrue(scroll > 0);
        assertTrue(AppView.hintsFor(model.state(), WIDE).contains(new KeyMap.Hint("enter", "open")));
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(AppView.hintsFor(model.state(), WIDE).contains(new KeyMap.Hint("esc", "back to README.md")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        assertTrue(tile(model).focused(), "the tile keeps the keys");
        assertEquals(scroll, tile(model).scroll());
        assertEquals(new Effect.OpenUrl(SEVEN), model.update(Command.OPEN_BROWSER));
        // Esc lets the link go, then gives the keys back to the files; Enter without a link reads the README whole
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(tile(model).focused());
        model.update(Command.OPEN);
        assertEquals("README.md", file(model).path());
    }

    @Test
    void aReferenceInTheReadmeOpensItHere() {
        AppModel model = withReadme("See #7.");
        model.update(Command.REPLY);
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = resolve(model.update(Command.OPEN));
        assertInstanceOf(Effect.LoadIssue.class, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void theChosenLinkIsReversedInTheReadme() {
        AppModel model = withReadme("Fixes #7 and #8.");
        model.update(Command.REPLY);
        model.update(Command.NEXT_LINK);
        model.update(Command.NEXT_LINK);
        Buffer buffer = Frames.render(VIEW.render(model.state(), WIDE, 24), WIDE, 24);

        assertFalse(styleOf(buffer, "#7").addModifiers().contains(Modifier.REVERSED));
        assertTrue(styleOf(buffer, "#8").addModifiers().contains(Modifier.REVERSED));
    }

    @Test
    void readmeWithAChosenLink120x24() throws IOException {
        AppModel model = withReadme(TEXT);
        model.update(Command.REPLY);
        model.update(Command.NEXT_LINK);
        ScreensGoldenTest.assertGolden("readme-link-120x24.txt", model, WIDE, 24);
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
}
