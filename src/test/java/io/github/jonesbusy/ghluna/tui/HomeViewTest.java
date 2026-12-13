package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Color;
import io.github.jonesbusy.ghluna.github.LookupResult;
import io.github.jonesbusy.ghluna.github.Viewer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * Headless render tests at fixed sizes. Update the golden file with {@code ./mvnw test -Dgolden.update=true} and
 * review the diff.
 */
class HomeViewTest {

    private static final HomeView VIEW = new HomeView(Theme.MONO, "1.2.3");

    private static HomeState state(LookupResult account) {
        return new HomeState(account, false, false, 1);
    }

    private static String frame(HomeState state, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(state, width, height), width, height));
    }

    @Test
    void signedInMatchesTheGoldenFrame() throws IOException {
        String actual =
                frame(state(new LookupResult.SignedIn(new Viewer("octocat", "The Octocat"), "gh auth token")), 80, 24);
        String name = "home-signed-in-80x24.txt";
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
        }
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
    }

    @Test
    void loadingState() {
        String frame = frame(new HomeState(null, true, false, 1), 80, 24);
        assertTrue(frame.contains("⋯ Looking up your GitHub account"), frame);
        assertTrue(frame.contains("⋯ loading"), frame);
    }

    @Test
    void noTokenStateSaysHowToSignIn() {
        String frame = frame(state(new LookupResult.NoToken()), 80, 24);
        assertTrue(frame.contains("! No GitHub token found"), frame);
        assertTrue(frame.contains("gh auth login"), frame);
        assertTrue(frame.contains("GH_TOKEN"), frame);
        assertTrue(frame.contains("! no token"), frame);
    }

    @Test
    void rejectedState() {
        String frame = frame(state(new LookupResult.Rejected("GH_TOKEN")), 80, 24);
        assertTrue(frame.contains("✗ GitHub rejected the token"), frame);
        assertTrue(frame.contains("Token source: GH_TOKEN"), frame);
        assertTrue(frame.contains("gh auth refresh"), frame);
    }

    @Test
    void failedStateShowsTheMessageAndRetry() {
        String frame = frame(state(new LookupResult.Failed("Connection refused")), 80, 24);
        assertTrue(frame.contains("✗ Could not read your account from GitHub"), frame);
        assertTrue(frame.contains("Connection refused"), frame);
        assertTrue(frame.contains("press r to try again"), frame);
    }

    @Test
    void statusBarShowsKeyHintsInEveryState() {
        for (LookupResult account : new LookupResult[] {
            null, new LookupResult.NoToken(), new LookupResult.Failed("x"), new LookupResult.Rejected("x")
        }) {
            String[] lines = frame(new HomeState(account, account == null, false, 1), 80, 24)
                    .split("\n");
            String statusBar = lines[lines.length - 1];
            assertTrue(statusBar.startsWith(" r refresh  ? help  q quit"), statusBar);
        }
    }

    @Test
    void helpOverlayListsEveryBinding() {
        String frame = frame(new HomeState(new LookupResult.NoToken(), false, true, 1), 80, 24);
        assertTrue(frame.contains("Keys"), frame);
        for (KeyMap.Hint hint : KeyMap.ALL_HINTS) {
            assertTrue(frame.contains(hint.label()), hint.label() + "\n" + frame);
        }
    }

    @Test
    void tooSmallBelowTheMinimum() {
        String frame = frame(state(new LookupResult.NoToken()), 49, 12);
        assertTrue(frame.contains("Terminal too small"), frame);
        assertTrue(frame.contains("49×12, needs at least 50×12"), frame);
        assertFalse(frame.contains("╭"), frame);
    }

    @Test
    void rendersAtTheMinimumSize() {
        String frame = frame(state(new LookupResult.SignedIn(new Viewer("octocat", null), "GH_TOKEN")), 50, 12);
        assertFalse(frame.contains("Terminal too small"), frame);
        assertTrue(frame.contains("Signed in as octocat"), frame);
        assertTrue(frame.contains("q quit"), frame);
    }

    @Test
    void wideAndRightToLeftNamesKeepTheBorderAligned() {
        for (String name : new String[] {"山田太郎", "Zoë 👩‍💻", "مرحبا بالعالم", "été"}) {
            Buffer buffer = Frames.render(
                    VIEW.render(state(new LookupResult.SignedIn(new Viewer("user", name), "GH_TOKEN")), 80, 24),
                    80,
                    24);
            for (int y = 2; y < 22; y++) {
                assertEquals("│", buffer.get(79, y).symbol(), "right border on row " + y + " with name " + name);
            }
            assertTrue(Frames.toPlainText(buffer).contains("Signed in as user"));
        }
    }

    @Test
    void colourThemeColoursTheStatusSymbol() {
        HomeView colour = new HomeView(Theme.COLOR, "1.2.3");
        Buffer buffer = Frames.render(
                colour.render(state(new LookupResult.SignedIn(new Viewer("octocat", null), "x")), 80, 24), 80, 24);
        String[] lines = Frames.toPlainText(buffer).split("\n");
        int row = -1;
        for (int y = 0; y < lines.length; y++) {
            if (lines[y].contains("✓ Signed in")) {
                row = y;
            }
        }
        int column = lines[row].indexOf('✓');
        assertEquals("✓", buffer.get(column, row).symbol());
        assertEquals(Color.GREEN, buffer.get(column, row).style().fg().orElseThrow());
    }
}
