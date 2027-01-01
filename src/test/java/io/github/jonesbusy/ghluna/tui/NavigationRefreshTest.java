package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageEntry;
import io.github.jonesbusy.ghluna.github.ProfileClient.Pin;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** What a change or a jump leaves on the screens behind it, and the keys their status bar offers. */
class NavigationRefreshTest {

    private static AppModel home() {
        return new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    /** The Search screen with #42 and #43 found, the cursor on #42. */
    private static AppModel searched() {
        AppModel model = home();
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery query = GlobalSearchTest.submit(model, "is:pr");
        model.onGlobalSearch(query.requestId(), new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(43))));
        return model;
    }

    private static Profile alice() {
        return new Profile(
                "Alice",
                false,
                "",
                "",
                "",
                "",
                1,
                List.of(new Pin("Alice/demo", "", "", 1), new Pin("Alice/other", "", "", 1)),
                "",
                "",
                "",
                false,
                null,
                null,
                "",
                List.of("Org"),
                false);
    }

    private static AppModel onProfile(AppModel model) {
        model.profiles.show(900, "Alice");
        model.profiles.answer(900, Optional.of(alice()), "");
        return model;
    }

    private static Optional<String> hint(AppModel model, String key) {
        return AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals(key))
                .map(KeyMap.Hint::label)
                .findFirst();
    }

    private static void type(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    // Force push

    @Test
    void aForcePushReadsGitHubAgainToo() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 1, 0, 0));
        Effect.CheckLease check = assertInstanceOf(Effect.CheckLease.class, model.update(Command.PUSH));
        model.onLease(check.requestId(), new Git.Lease("feat/x", "origin", "new", "old", List.of("1234567 Title")));
        Effect.ForcePush push = assertInstanceOf(Effect.ForcePush.class, model.update(Command.OPEN));
        Effect after = model.onRewriteDone(push.requestId(), new Note(true, "Pushed with lease"));
        assertNotNull(Effects.find(after, Effect.LoadWork.class));
        assertNotNull(Effects.find(after, Effect.LoadRepo.class));
        assertEquals(
                "Pushed with lease", model.state().open().note().orElseThrow().text());
    }
}
