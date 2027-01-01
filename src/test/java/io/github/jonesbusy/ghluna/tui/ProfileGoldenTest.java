package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.github.ProfileClient.Contributions;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageEntry;
import io.github.jonesbusy.ghluna.github.ProfileClient.Pin;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.github.ProfileClient.Version;
import io.github.jonesbusy.ghluna.github.RepoListing.Owners;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ProfileGoldenTest {
    @Test
    void packages() throws Exception {
        var model = new AppModel(
                new AppModel.Startup(Path.of("."), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        model.profiles.show(101, "Team");
        model.profiles.answer(
                101,
                Optional.of(new Profile(
                        "Team", true, "", "", "", "", 0, List.of(), "", "", "", false, null, null, "", List.of(),
                        false)),
                "");
        var before = model.state();
        var load = (Effect.LoadPackages) model.update(KeyMap.actionFor(KeyEvent.ofChar('P'), KeyMap.Mode.BROWSE));
        assertFrame("packages-loading-80x24.txt", model.state(), 80, 24);
        var image = new PackageEntry(
                "tools/api", "container", "", "https://github.com/orgs/Team/packages/container/package/tools%2Fapi");
        model.profiles.listed(
                load.requestId(), List.of(new PackageEntry("library", "maven", "Team/lib", ""), image), "");
        model.update(Command.MOVE_DOWN);
        assertFrame("packages-80x24.txt", model.state(), 80, 24);
        var versions = (Effect.LoadVersions) model.update(Command.OPEN);
        assertEquals(image, versions.entry());
        model.profiles.versioned(
                versions.requestId(),
                List.of(new Version("sha256:" + "a".repeat(64), List.of("stable", "v1"), "2026-01-02")),
                "");
        assertFrame("versions-60x16.txt", model.state(), 60, 16);
        assertEquals(new Effect.OpenUrl(image.url()), model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(image, model.state().profile().packages().list().selected());
        var retry = (Effect.LoadVersions) model.update(Command.OPEN);
        model.profiles.versioned(retry.requestId(), List.of(), "Access denied");
        model.profiles.versioned(versions.requestId(), List.of(), "");
        assertFrame("versions-denied-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, model.state());
        var empty = (Effect.LoadPackages) model.update(Command.PUSH);
        model.profiles.listed(empty.requestId(), List.of(), "");
        assertFrame("packages-empty-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, model.state());
    }

    @Test
    void retrace() {
        var model = PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(), List.of()));
        var before = model.state();
        model.profiles.show(101, "Alice");
        model.profiles.answer(
                101,
                Optional.of(new Profile(
                        "Alice",
                        false,
                        "",
                        "",
                        "",
                        "",
                        1,
                        List.of(new Pin("Alice/demo", "", "", 1)),
                        "",
                        "",
                        "",
                        false,
                        null,
                        null,
                        "",
                        List.of("Org"),
                        false)),
                "");
        for (var screen : List.of(AppState.Screen.REPOSITORY, AppState.Screen.PICKER, AppState.Screen.PROFILE)) {
            model.update(Command.MOVE_DOWN);
            model.update(Command.OPEN);
            assertEquals(screen, model.state().screen());
            assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to @Alice")));
            model.update(Command.CLOSE_OVERLAY);
            assertEquals("Alice", model.state().profile().login());
        }
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before.open().repo(), model.state().open().repo());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
    }

    private static final AppView MONO = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
    private static final AppView COLOUR = new AppView(Theme.RGB, "1.2.3", TestClock.FIXED);

    private static String frame(AppView view, AppState state, int width, int height) {
        return Frames.toPlainText(Frames.render(view.render(state, width, height), width, height))
                .replace('\\', '/');
    }

    static void assertFrame(String name, AppState state, int width, int height) throws IOException {
        String actual = frame(MONO, state, width, height);
        if (Boolean.getBoolean("golden.update")) {
            // The file is first available on the test classpath on the next build.
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
            return;
        }
        try (InputStream in =
                Objects.requireNonNull(ProfileGoldenTest.class.getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
        assertEquals(actual, frame(COLOUR, state, width, height), "colour adds nothing the text lacks");
    }

    @Test
    void profiles() throws Exception {
        var model = new AppModel(
                new AppModel.Startup(Path.of("."), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        model.onOwners(model.state().picker().requestId(), new Owners("Alice", "test", List.of()));
        var before = model.state();
        var load = (Effect.LoadProfile) model.update(Command.LINKED);
        model.profiles.answer(load.requestId(), Optional.empty(), "");
        assertFrame("profile-missing-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, model.state());
        model.profiles.show(10, "Alice");
        model.profiles.answer(10, Optional.empty(), "Access denied");
        assertFrame("profile-error-80x24.txt", model.state(), 80, 24);
        for (String kind : List.of("user", "org", "empty")) {
            boolean org = kind.equals("org");
            var p = new Profile(
                    "Alice",
                    org,
                    kind.equals("empty") ? "" : "Alice Example",
                    "",
                    "",
                    "",
                    0,
                    List.of(),
                    "",
                    "",
                    "",
                    false,
                    null,
                    null,
                    "",
                    List.of(),
                    org);
            model.profiles.show(11, "Alice");
            model.profiles.answer(11, Optional.of(p), "");
            assertFrame("profile-" + kind + "-80x24.txt", model.state(), 80, 24);
        }
        assertFrame("profile-narrow-60x16.txt", model.state(), 60, 16);
        var original = model.state().feed();
        model.update(Command.WITHDRAW_REVIEW);
        assertEquals(AppState.Screen.FEED, model.state().screen());
        model.onFeed(model.state().feed().requestId(), List.of());
        assertFrame("profile-activity-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.PROFILE, model.state().screen());
        assertEquals(original, model.state().feed());
        model.profiles.year(
                11,
                new Contributions(
                        4105, IntStream.range(0, 53).map(i -> i % 9).boxed().toList(), true));
        assertFrame("profile-year-80x24.txt", model.state(), 80, 24);
        assertFrame("profile-year-60x16.txt", model.state(), 60, 16);
        model.profiles.year(11, new Contributions(0, List.of(0), false));
        assertFrame("profile-quiet-80x24.txt", model.state(), 80, 24);
        var profile = model.profiles.page.data();
        var previous = model.profiles.page.year();
        model.profiles.show(12, "alice");
        assertEquals(previous, model.profiles.page.year());
        model.profiles.answer(12, Optional.of(profile), "");
        assertEquals(previous, model.profiles.page.year());

        model.profiles.show(13, "Other");
        var early = new Contributions(4, List.of(4), false);
        model.profiles.year(13, early);
        model.profiles.answer(13, Optional.of(profile), "");
        model.profiles.year(12, previous);
        assertEquals(early, model.profiles.page.year());
    }

    @Test
    void sections() throws Exception {
        var model = new AppModel(
                new AppModel.Startup(Path.of("."), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        model.profiles.show(20, "octocat");
        var profile = new Profile(
                "octocat",
                false,
                "Mona Lisa",
                "Builds small terminal tools and looks after a few Java libraries.\nLikes octopuses, long walks and short commits.",
                "Bern, Switzerland",
                "https://octocat.example",
                1204,
                List.of(
                        new Pin("octocat/hello-world", "My first repository on GitHub", "Java", 12345),
                        new Pin("acme/a-repository-with-quite-a-long-name-to-cut", "", "TypeScript", 87),
                        new Pin(
                                "octocat/dotfiles",
                                "日本語 and a description long enough to be cut on a narrow tile",
                                "",
                                0)),
                "they/them",
                "@acme",
                "On holiday",
                true,
                1,
                2310,
                "2011-01-25",
                List.of("acme", "jenkinsci", "quarkusio"),
                false);
        model.profiles.answer(20, Optional.of(profile), "");
        assertFrame("profile-sections-short-60x16.txt", model.state(), 60, 16);
        model.profiles.year(
                20,
                new Contributions(
                        4105, IntStream.range(0, 53).map(i -> i % 9).boxed().toList(), true));
        assertFrame("profile-sections-80x24.txt", model.state(), 80, 24);
        model.update(Command.MOVE_DOWN);
        assertEquals("octocat/hello-world", model.state().profile().selected().name());
        assertFrame("profile-sections-120x32.txt", model.state(), 120, 32);
        model.update(Command.PAGE_DOWN);
        assertEquals("quarkusio", model.state().profile().selected().name());
        assertFrame("profile-sections-last-80x24.txt", model.state(), 80, 24);
        assertFrame("profile-sections-last-60x16.txt", model.state(), 60, 16);
        model.profiles.answer(20, Optional.empty(), "Access denied");
        assertFrame("profile-sections-stale-80x24.txt", model.state(), 80, 24);
    }
}
