package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Stack;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** K on the pull requests tab lists the repository's stacks; Enter opens one over its top pull request. */
class StackListTest {

    private static Stack.Pull pull(int number, WorkItem.State state) {
        return new Stack.Pull(number, "", "", "feat/" + number, "sha", "", "", state, false);
    }

    private static StackClient.Entry entry(int number, boolean open, String created, String title, int... pulls) {
        List<Stack.Pull> listed = new ArrayList<>();
        for (int index = 0; index < pulls.length; index++) {
            boolean merged = !open || index == 0;
            listed.add(pull(pulls[index], merged ? WorkItem.State.MERGED : WorkItem.State.OPEN));
        }
        return new StackClient.Entry(new Stack(number, "main", open, listed), Instant.parse(created), title, "alice");
    }

    private static final StackClient.Listed LISTED = new StackClient.Listed(
            List.of(
                    entry(397, false, "2026-11-23T10:00:00Z", "Dismiss a security alert", 392, 393, 394, 395, 396),
                    entry(420, true, "2026-12-11T10:00:00Z", "Show the security doctor", 418, 419, 422),
                    entry(430, true, "2026-12-12T09:00:00Z", "Merge a stack", 426, 427)),
            false);

    private static AppModel onPullsTab() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        return model;
    }

    private static AppModel listed() {
        AppModel model = onPullsTab();
        Effect.LoadStacks load = assertInstanceOf(Effect.LoadStacks.class, model.update(Command.RELATIONS));
        model.onStacks(load.requestId(), LISTED);
        return model;
    }

    private static RepoPopup.Stacks popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Stacks.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void kListsTheOpenStacksFirstNewestFirst() {
        AppModel model = listed();

        assertEquals(
                List.of(430, 420),
                popup(model).shown().stream()
                        .map(entry -> entry.stack().number())
                        .toList());
        assertTrue(frame(model, 100, 30).contains("1 merged or closed stack hidden: c shows them"));
    }

    @Test
    void cShowsTheMergedStacksAfterTheOpenOnes() {
        AppModel model = listed();

        model.update(Command.CHANGE_SCOPE);

        assertEquals(
                List.of(430, 420, 397),
                popup(model).shown().stream()
                        .map(entry -> entry.stack().number())
                        .toList());
    }

    @Test
    void anAnswerToAnOlderReadIsDropped() {
        AppModel model = onPullsTab();
        Effect.LoadStacks first = assertInstanceOf(Effect.LoadStacks.class, model.update(Command.RELATIONS));
        Effect.LoadStacks second = assertInstanceOf(Effect.LoadStacks.class, model.update(Command.REFRESH));

        model.onStacks(first.requestId(), LISTED);
        assertTrue(popup(model).stacks().isEmpty());

        model.onStacks(second.requestId(), LISTED);
        assertEquals(3, popup(model).stacks().orElseThrow().size());
    }

    @Test
    void enterOpensTheStackPopupOverTheTopPullRequestAndEscComesBack() {
        AppModel model = listed();

        Effect opened = model.update(Command.OPEN);

        List<Effect> effects = Effects.flatten(opened);
        Effect.LoadStack load = effects.stream()
                .filter(Effect.LoadStack.class::isInstance)
                .map(Effect.LoadStack.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(430, load.stack());
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(427, pull.number(), "the top pull request");
        assertInstanceOf(PullPopup.Stack.class, pull.popup().orElseThrow());

        model.onStack(
                load.requestId(),
                new Stack(430, "main", true, List.of(pull(426, WorkItem.State.OPEN), pull(427, WorkItem.State.OPEN))));
        assertTrue(frame(model, 80, 24).contains("Stack #430"), frame(model, 80, 24));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().orElseThrow().popup().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(
                List.of(430, 420),
                popup(model).shown().stream()
                        .map(entry -> entry.stack().number())
                        .toList(),
                "the stacks wait under the pull request");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void theStatusBarOffersKOnThePullRequestsTab() {
        AppModel model = onPullsTab();

        List<String> hints = AppView.hintsFor(model.state(), 400).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();

        assertTrue(hints.contains("K stacks"), hints.toString());
    }

    @Test
    void theStacks80x24() throws IOException {
        assertGolden("pulls-stacks-80x24.txt", listed(), 80, 24);
    }

    @Test
    void theStacksWithTheMergedOnes80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CHANGE_SCOPE);
        assertGolden("pulls-stacks-merged-80x24.txt", model, 80, 24);
    }
}
