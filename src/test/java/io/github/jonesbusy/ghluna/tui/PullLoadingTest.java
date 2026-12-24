package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.PullScreen.Part;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The pull request screen fills in part by part, and a change reads again only what it changed. */
class PullLoadingTest {

    private static List<Effect> flatten(Effect effect) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .flatMap(child -> flatten(child).stream())
                    .toList();
        }
        return List.of(effect);
    }

    private static <T extends Effect> List<T> all(Effect effect, Class<T> type) {
        return flatten(effect).stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static AppModel onThePullsTab() {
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

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    @Test
    void eachPartShowsAsSoonAsItArrives() {
        AppModel model = onThePullsTab();
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.OPEN));
        assertEquals(Part.all(), load.parts());

        model.onPullHead(load.requestId(), PullFixtures.clean());
        assertTrue(pull(model).detail().isPresent(), "the merge status needs only the head");
        assertTrue(pull(model).checks().isEmpty());
        assertTrue(pull(model).loading(Part.CHECKS));

        model.onPullComments(load.requestId(), 42, List.of(PullFixtures.comment("dave", "Hi", "2026-12-04T09:00:00Z")));
        model.onPullChecks(
                load.requestId(),
                42,
                new PullDetail.Checks(List.of(PullFixtures.check("build", Check.Outcome.PASSING)), Optional.empty()));

        assertEquals(1, pull(model).comments().orElseThrow().size());
        assertEquals(1, pull(model).checks().orElseThrow().items().size());
        assertFalse(pull(model).loading(Part.CHECKS));
        assertTrue(pull(model).reviews().isEmpty(), "the reviews have not arrived yet");
    }

    @Test
    void aFailedPartSaysWhyAndTheOthersStillShow() {
        AppModel model = onThePullsTab();
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.OPEN));
        model.onPullHead(load.requestId(), PullFixtures.clean());
        model.onPullFailure(load.requestId(), 42, Part.COMMENTS, "HTTP 502");

        assertEquals(Optional.of("HTTP 502"), pull(model).failure(Part.COMMENTS));
        assertTrue(pull(model).failure().isEmpty());
        assertTrue(pull(model).head().isPresent());
    }

    @Test
    void anAssignmentReadsOnlyTheHeadAndTheChecksStillArrive() {
        AppModel model = onThePullsTab();
        Effect.LoadPull opening = assertInstanceOf(Effect.LoadPull.class, model.update(Command.OPEN));
        model.onPullHead(opening.requestId(), PullFixtures.clean());

        model.update(Command.ASSIGN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.ASSIGN, 42, true, "Assigned #42 to you"));

        List<Effect.LoadPull> loads = all(after, Effect.LoadPull.class);
        assertEquals(1, loads.size());
        assertEquals(Set.of(Part.HEAD, Part.EVENTS), loads.get(0).parts());
        assertTrue(all(after, Effect.LoadRepo.class).isEmpty(), "the repository did not change");
        assertTrue(all(after, Effect.LoadWork.class).isEmpty(), "the lists did not change");

        // The slow checks of the opening are still awaited: the new read of the head does not drop them
        model.onPullChecks(opening.requestId(), 42, PullDetail.Checks.none());
        assertTrue(pull(model).checks().isPresent());
    }

    @Test
    void anApprovalReadsTheHeadAndTheReviews() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.APPROVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.APPROVE, 42, true, "Approved #42"));

        assertEquals(
                EnumSet.of(Part.HEAD, Part.REVIEWS, Part.EVENTS),
                all(after, Effect.LoadPull.class).get(0).parts());
    }

    @Test
    void aMergeReadsTheHeadAndTheListsButNotTheChecks() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.MERGE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.MERGE, 42, true, "Merged #42"));

        assertEquals(
                Set.of(Part.HEAD, Part.EVENTS),
                all(after, Effect.LoadPull.class).get(0).parts());
        assertEquals(1, all(after, Effect.LoadWork.class).size());
        assertTrue(all(after, Effect.LoadRepo.class).isEmpty());
    }

    @Test
    void refreshOnAPullRequestReadsThePullRequestAloneAndKeepsWhatIsShown() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        Effect effect = model.update(Command.REFRESH);

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, effect);
        assertEquals(Part.all(), load.parts());
        assertEquals(Optional.of("abc123"), load.headSha());
        assertEquals(Optional.of("main"), load.base());
        assertTrue(pull(model).head().isPresent(), "the last answer stays while GitHub is read again");
        assertTrue(pull(model).loading(Part.HEAD));
    }

    @Test
    void theItemsNewCommentsMentionAreLookedUpEvenWhenTheHeadFailsLast() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        long id = PullFixtures.openedPull(model.update(Command.REFRESH));
        model.onPullReviews(id, 42, List.of());
        model.onPullComments(id, 42, List.of(PullFixtures.comment("dave", "See #9", "2026-12-12T09:00:00Z")));

        Effect.ResolveMentions asked =
                assertInstanceOf(Effect.ResolveMentions.class, model.onPullFailure(id, 42, "HTTP 502"));

        assertEquals(9, asked.references().getFirst().number());
    }

    @Test
    void aRenameReadsTheListOfPullRequestsAlone() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Items reading = new Items.Ready(List.of(), Optional.empty(), false, 1, true, OptionalInt.empty());
        model.onIssues(model.state().open().listsId(), reading);
        Effect.LoadWork both = renamed(model);
        assertTrue(both.issuePages() > 0, "the issues were still on their way: their answer is dropped");

        model.onPulls(both.requestId(), new Items.Ready(List.of()));
        model.onIssues(both.requestId(), new Items.Ready(List.of()));
        both = renamed(model);
        assertTrue(both.issuePages() > 0, "the pins of the issues come after their last page");

        model.onPulls(both.requestId(), new Items.Ready(List.of()));
        model.onIssues(both.requestId(), new Items.Ready(List.of()));
        model.onWorkDone(both.requestId());
        Effect.LoadWork alone = renamed(model);
        assertTrue(alone.pullPages() > 0);
        assertEquals(0, alone.issuePages(), "no issue shows the title of a pull request");
    }

    private static Effect.LoadWork renamed(AppModel model) {
        model.update(Command.EDIT_TITLE);
        model.update(new Action.Type('!'));
        model.update(Command.OPEN);
        Effect.RunPull run = Effects.find(model.update(Command.OPEN), Effect.RunPull.class);
        return Effects.find(
                model.onPullActionDone(
                        new PullActionResult(run.requestId(), PullOperation.RENAME, 42, true, "Renamed #42")),
                Effect.LoadWork.class);
    }
}
