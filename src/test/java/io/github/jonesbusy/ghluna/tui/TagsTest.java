package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.TagDeletion;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The tags over the overview: a clone's, which can be created and pushed after a confirmation, or GitHub's for a
 * repository that is not cloned, where a new tag is made on GitHub after a check and a confirmation.
 */
class TagsTest {

    private static final String SHA_1 = "1111111aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SHA_2 = "2222222bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String SHA_3 = "3333333ccccccccccccccccccccccccccccccccc";

    private static Tag tag(String name, String sha, int days, boolean annotated, Tag.Remote remote) {
        return new Tag(
                name, sha, Optional.of(TestClock.NOW.minus(Duration.ofDays(days))), annotated, Optional.of(remote));
    }

    private static final Tag.Local LOCAL = new Tag.Local(
            List.of(
                    tag("v1.2.0", SHA_1, 1, true, Tag.Remote.MISSING),
                    tag("v1.1.0", SHA_2, 30, true, Tag.Remote.PUSHED),
                    tag("v1.0.0", SHA_3, 90, false, Tag.Remote.MOVED)),
            "origin",
            Optional.empty());

    private static RepoPopup popup(AppModel model) {
        return model.state().open().work().popup().orElseThrow();
    }

    private static RepoPopup.Tags tags(AppModel model) {
        return assertInstanceOf(RepoPopup.Tags.class, popup(model));
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static List<String> hints(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    /** A clone on its overview with T pressed and its tags read. */
    private static AppModel withTags() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));
        model.onLocalTags(load.requestId(), LOCAL);
        return model;
    }

    private static AppModel notCloned() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.onRepoInfo(
                model.state().open().requestId(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        return model;
    }

    @Test
    void tOnTheOverviewOfACloneReadsItsTags() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));

        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals(model.state().open().path(), load.checkout());
        assertTrue(tags(model).local());
        assertTrue(tags(model).tags().isEmpty(), "loading");
        assertTrue(model.state().filtering(), "letters go to the filter");
        assertTrue(hints(model).contains("esc close"), hints(model).toString());
    }

    @Test
    void theOverviewOffersT() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        assertTrue(hints(model).contains("T tags"), hints(model).toString());
    }

    @Test
    void aTypedNameNoTagHasOpensTheFormAndAMessageMakesItAnnotated() {
        AppModel model = withTags();
        type(model, "v2.0.0");
        assertTrue(tags(model).onNew(), "the only row is the new tag");
        assertTrue(hints(model).contains("enter create"), hints(model).toString());

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        RepoPopup.NewTag form = assertInstanceOf(RepoPopup.NewTag.class, popup(model));
        assertEquals("v2.0.0", form.name());
        assertTrue(model.state().editingText(), "the message takes the letters");
        type(model, "Release 2.0.0");
        model.update(Command.NEXT_TAB);
        type(model, "Breaking");

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(((RepoPopup.NewTag) popup(model)).proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        Effect.CreateTag create = assertInstanceOf(Effect.CreateTag.class, model.update(Command.OPEN));

        assertEquals(model.state().open().path().orElseThrow(), create.checkout());
        assertEquals("v2.0.0", create.name());
        assertEquals(Optional.empty(), create.commit(), "the checked-out commit");
        assertEquals(Optional.of("Release 2.0.0\n\nBreaking"), create.message());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "one creation at a time");

        Effect.LoadTags reload = assertInstanceOf(
                Effect.LoadTags.class, model.onTagCreated(create.requestId(), "Created the tag v2.0.0 on 4444444."));
        RepoPopup.Tags back = tags(model);
        assertEquals(LOCAL.tags(), back.tags().orElseThrow(), "the tags read stay until the new answer");
        assertEquals("", back.filter());
        assertTrue(back.note().orElseThrow().ok());

        List<Tag> after = new ArrayList<>(List.of(tag("v2.0.0", SHA_1, 0, true, Tag.Remote.MISSING)));
        after.addAll(LOCAL.tags());
        model.onLocalTags(reload.requestId(), new Tag.Local(after, "origin", Optional.empty()));
        assertEquals("v2.0.0", tags(model).selected().orElseThrow().name());
    }

    @Test
    void noMessageMakesALightweightTag() {
        AppModel model = withTags();
        type(model, "light");
        model.update(Command.OPEN);
        model.update(Command.SAVE);

        Effect.CreateTag create = assertInstanceOf(Effect.CreateTag.class, model.update(Command.OPEN));

        assertEquals(Optional.empty(), create.message());
    }

    @Test
    void aRefusedTagKeepsTheFormWithGitsReason() {
        AppModel model = withTags();
        type(model, "v2");
        model.update(Command.OPEN);
        type(model, "Notes");
        model.update(Command.SAVE);
        Effect.CreateTag create = (Effect.CreateTag) model.update(Command.OPEN);

        model.onTagRefused(create.requestId(), "fatal: 'v2' is not a valid tag name.");

        RepoPopup.NewTag form = assertInstanceOf(RepoPopup.NewTag.class, popup(model));
        assertEquals(Optional.of("fatal: 'v2' is not a valid tag name."), form.note());
        assertEquals("Notes", form.message().title().text());
        assertTrue(form.writing());
    }

    @Test
    void escGoesBackOneStepAtATime() {
        AppModel model = withTags();
        type(model, "v2");
        model.update(Command.OPEN);
        model.update(Command.SAVE);

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(((RepoPopup.NewTag) popup(model)).proposed(), "the confirmation goes first");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2", tags(model).filter(), "then the form, back to the tags as they were");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", tags(model).filter(), "then the filter");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty(), "then the tags");
    }

    @Test
    void escInAFormWithAMessageAsksFirst() {
        AppModel model = withTags();
        type(model, "v2");
        model.update(Command.OPEN);
        type(model, "Notes");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((RepoPopup.NewTag) popup(model)).message().discarding());
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(RepoPopup.Tags.class, popup(model));
    }

    @Test
    void enterOnATagTheRemoteLacksProposesItsPushAndEnterAgainPushesIt() {
        AppModel model = withTags();
        assertEquals("v1.2.0", tags(model).selected().orElseThrow().name());
        assertTrue(hints(model).contains("enter push"), hints(model).toString());

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals("v1.2.0", tags(model).pushing().orElseThrow().name());
        assertFalse(model.state().filtering(), "the confirmation takes the keys");
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(tags(model).pushing().isEmpty(), "Esc cancels");
        model.update(Command.OPEN);
        Effect.PushTag push = assertInstanceOf(Effect.PushTag.class, model.update(Command.OPEN));

        assertEquals("origin", push.remote());
        assertEquals("v1.2.0", push.name());
        assertEquals(model.state().open().path().orElseThrow(), push.checkout());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "one push at a time");

        model.update(Command.MOVE_DOWN);
        Effect.LoadTags reload = assertInstanceOf(
                Effect.LoadTags.class, model.onTagPushed(push.requestId(), "v1.2.0", "Pushed the tag v1.2.0."));
        assertTrue(tags(model).note().orElseThrow().ok());
        model.onLocalTags(
                reload.requestId(),
                new Tag.Local(
                        List.of(
                                tag("v1.1.0", SHA_2, 30, true, Tag.Remote.PUSHED),
                                tag("v1.2.0", SHA_1, 1, true, Tag.Remote.PUSHED)),
                        "origin",
                        Optional.empty()));
        assertEquals("v1.2.0", tags(model).selected().orElseThrow().name(), "the cursor follows the tag");
        assertEquals(
                Optional.of(Tag.Remote.PUSHED),
                tags(model).selected().orElseThrow().remote());
    }

    @Test
    void aRefusedPushKeepsTheTagsWithGitsReason() {
        AppModel model = withTags();
        model.update(Command.OPEN);
        Effect.PushTag push = (Effect.PushTag) model.update(Command.OPEN);

        model.onTagPushRefused(push.requestId(), "Permission denied");

        RepoPopup.Tags tags = tags(model);
        assertFalse(tags.note().orElseThrow().ok());
        assertTrue(tags.note().orElseThrow().text().contains("Permission denied"));
        assertTrue(tags.typing());
    }

    @Test
    void aPushedTagOrOneMovedOnTheRemoteIsNotProposed() {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);
        assertFalse(hints(model).contains("enter push"), hints(model).toString());

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(tags(model).pushing().isEmpty());
        assertTrue(tags(model).note().orElseThrow().text().contains("already on origin"));

        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(tags(model).pushing().isEmpty());
        assertTrue(tags(model).note().orElseThrow().text().contains("never forces"));
    }

    @Test
    void anAnswerForAnotherReadIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadTags first = (Effect.LoadTags) model.update(Command.TAGS);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadTags second = (Effect.LoadTags) model.update(Command.TAGS);

        model.onLocalTags(first.requestId(), LOCAL);
        assertTrue(tags(model).tags().isEmpty());

        model.onLocalTags(second.requestId(), LOCAL);
        assertEquals(3, tags(model).tags().orElseThrow().size());
    }

    @Test
    void anAnswerForAnotherPushIsDropped() {
        AppModel model = withTags();
        model.update(Command.OPEN);
        Effect.PushTag push = (Effect.PushTag) model.update(Command.OPEN);

        assertEquals(Effect.NONE, model.onTagPushed(push.requestId() + 1, "v1.2.0", "Pushed."));
        model.onTagPushRefused(push.requestId() + 1, "no");

        assertTrue(tags(model).running().isPresent(), "still waiting for its own answer");
        assertTrue(tags(model).note().isEmpty());
    }

    @Test
    void deleteOnATagNotPushedOffersOnlyALocalDeletion() {
        AppModel model = withTags();
        assertTrue(hints(model).contains("del delete"), hints(model).toString());

        assertEquals(Effect.NONE, model.update(Command.DELETE), "the remote lacks it: GitHub is not asked");
        RepoPopup.Tags.Deletion deletion = tags(model).deletion().orElseThrow();
        assertEquals(1, deletion.choices().size());
        assertEquals("locally", deletion.choices().getFirst().where());
        assertFalse(model.state().filtering(), "the ways to delete take the keys");
        assertEquals(KeyMap.BRANCH_DELETE_HINTS, AppView.hintsFor(model.state()));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(tags(model).deletion().orElseThrow().proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        Effect.DeleteTags delete = assertInstanceOf(Effect.DeleteTags.class, model.update(Command.OPEN));

        assertEquals(model.state().open().path().orElseThrow(), delete.checkout());
        assertEquals(List.of(new TagDeletion("v1.2.0", true, Optional.empty())), delete.deletions());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "one deletion at a time");

        Effect.LoadTags reload = assertInstanceOf(
                Effect.LoadTags.class, model.onTagsDeleted(delete.requestId(), "Deleted the tag v1.2.0 locally."));
        assertEquals(LOCAL.tags(), tags(model).tags().orElseThrow(), "the tags read stay until the new answer");
        assertTrue(tags(model).note().orElseThrow().ok());
        model.onLocalTags(reload.requestId(), new Tag.Local(LOCAL.tags().subList(1, 3), "origin", Optional.empty()));
        assertEquals("v1.1.0", tags(model).selected().orElseThrow().name(), "the cursor on the next tag");
        assertTrue(tags(model).deletion().isEmpty());
    }

    @Test
    void aPushedTagIsDeletedOnBothSidesAndTheConfirmationNamesItsRelease() {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);

        Effect.FindTagReleases find = assertInstanceOf(Effect.FindTagReleases.class, model.update(Command.DELETE));
        assertEquals(PullFixtures.GH_LUNA, find.repo());
        assertEquals(List.of("v1.1.0"), find.names());
        assertEquals(
                List.of("locally", "on origin", "locally and on origin"),
                tags(model).deletion().orElseThrow().choices().stream()
                        .map(RepoPopup.Tags.Choice::where)
                        .toList());

        model.update(Command.END);
        assertEquals(Effect.NONE, model.update(Command.OPEN), "the remote's ways wait for GitHub");
        assertFalse(tags(model).deletion().orElseThrow().proposed());

        model.onTagReleases(find.requestId(), List.of("v1.1.0"));
        model.update(Command.OPEN);
        RepoPopup.Tags.Deletion deletion = tags(model).deletion().orElseThrow();
        assertTrue(deletion.proposed());
        assertEquals(List.of("v1.1.0"), deletion.releasesHit());
        Effect.DeleteTags delete = assertInstanceOf(Effect.DeleteTags.class, model.update(Command.OPEN));

        assertEquals(List.of(new TagDeletion("v1.1.0", true, Optional.of("origin"))), delete.deletions());
    }

    @Test
    void aRefusalOnTheRemoteReadsTheTagsAgainWithGitsReason() {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);
        Effect.FindTagReleases find = (Effect.FindTagReleases) model.update(Command.DELETE);
        model.onTagReleasesUnknown(find.requestId(), "sign in to read the releases");
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of("sign in to read the releases"),
                tags(model).deletion().orElseThrow().unchecked(),
                "GitHub could not say, and the confirmation tells so");
        Effect.DeleteTags delete = (Effect.DeleteTags) model.update(Command.OPEN);
        assertEquals(List.of(new TagDeletion("v1.1.0", false, Optional.of("origin"))), delete.deletions());

        Effect.LoadTags reload = assertInstanceOf(
                Effect.LoadTags.class, model.onTagDeletionRefused(delete.requestId(), "protected tag"));

        RepoPopup.Tags tags = tags(model);
        assertFalse(tags.note().orElseThrow().ok());
        assertTrue(tags.note().orElseThrow().text().contains("protected tag"));
        assertTrue(tags.typing());
        model.onLocalTags(reload.requestId(), LOCAL);
        assertEquals("v1.1.0", tags(model).selected().orElseThrow().name(), "the cursor stays on the tag kept");
    }

    @Test
    void spaceMarksSeveralTagsAndDeleteActsOnThemAll() {
        AppModel model = withTags();
        type(model, " ");
        model.update(Command.MOVE_DOWN);
        type(model, " ");
        assertEquals(List.of("v1.2.0", "v1.0.0"), tags(model).marked());
        assertEquals("", tags(model).filter(), "space is no part of a tag's name");

        Effect.FindTagReleases find = assertInstanceOf(Effect.FindTagReleases.class, model.update(Command.DELETE));
        assertEquals(List.of("v1.0.0"), find.names(), "only the tag the remote has");
        model.onTagReleases(find.requestId(), List.of());
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.DeleteTags delete = (Effect.DeleteTags) model.update(Command.OPEN);

        assertEquals(
                List.of(
                        new TagDeletion("v1.2.0", true, Optional.empty()),
                        new TagDeletion("v1.0.0", true, Optional.of("origin"))),
                delete.deletions(),
                "the tag the remote lacks goes here only");
        model.onTagsDeleted(delete.requestId(), "Deleted 2 tags.");
        assertTrue(tags(model).marked().isEmpty());
    }

    @Test
    void escLeavesTheDeletionOneStepAtATime() {
        AppModel model = withTags();
        model.update(Command.DELETE);
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(tags(model).deletion().orElseThrow().proposed(), "the confirmation goes first");
        assertEquals(KeyMap.BRANCH_DELETE_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(tags(model).deletion().isEmpty(), "then the ways to delete");
        assertTrue(model.state().filtering());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty(), "then the tags");
    }

    @Test
    void answersForAnotherDeletionAreDropped() {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);
        Effect.FindTagReleases find = (Effect.FindTagReleases) model.update(Command.DELETE);
        model.onTagReleases(find.requestId() + 1, List.of("v1.1.0"));
        assertFalse(tags(model).deletion().orElseThrow().checked());

        model.onTagReleases(find.requestId(), List.of());
        model.update(Command.OPEN);
        Effect.DeleteTags delete = (Effect.DeleteTags) model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.onTagsDeleted(delete.requestId() + 1, "Deleted."));
        assertTrue(tags(model).running().isPresent(), "still waiting for its own answer");
    }

    @Test
    void githubsTagsCannotBeDeleted() {
        AppModel model = notCloned();
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);
        model.onGitHubTags(
                load.requestId(),
                new Tag.Page(List.of(Tag.onGitHub("v1.0.0", SHA_1, Optional.of(TestClock.NOW), true)), false));

        assertEquals(Effect.NONE, model.update(Command.DELETE));
        type(model, " ");

        assertTrue(tags(model).deletion().isEmpty());
        assertTrue(tags(model).marked().isEmpty());
        assertFalse(hints(model).contains("del delete"), hints(model).toString());
    }

    @Test
    void tInTheHistoryOfACloneTagsTheCommitUnderTheCursorAndEscGoesBackToIt() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        Commit second = new Commit(SHA_2, "Second change", "alice", TestClock.NOW);
        model.onHistory(
                history.requestId(),
                new CommitClient.CommitPage(
                        List.of(new Commit(SHA_1, "First change", "bob", TestClock.NOW), second), false));
        model.update(Command.MOVE_DOWN);

        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));
        model.onLocalTags(load.requestId(), LOCAL);
        assertEquals(Optional.of(second), tags(model).target());
        assertTrue(hints(model).contains("esc back"), hints(model).toString());

        type(model, "v0.9");
        model.update(Command.OPEN);
        model.update(Command.SAVE);
        Effect.CreateTag create = assertInstanceOf(Effect.CreateTag.class, model.update(Command.OPEN));
        assertEquals(Optional.of(SHA_2), create.commit());

        model.onTagRefused(create.requestId(), "no");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.History back = assertInstanceOf(RepoPopup.History.class, popup(model));
        assertEquals(1, back.commits().cursor(), "the history as it was");
    }

    @Test
    void aRepositoryNotClonedListsGitHubsTagsWithNothingToPush() {
        AppModel model = notCloned();

        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));
        assertEquals(Optional.empty(), load.checkout());
        model.onGitHubTags(
                load.requestId(),
                new Tag.Page(List.of(Tag.onGitHub("v1.0.0", SHA_1, Optional.of(TestClock.NOW), true)), true));

        RepoPopup.Tags tags = tags(model);
        assertFalse(tags.local());
        assertTrue(tags.more());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing to push");
        assertTrue(tags(model).pushing().isEmpty());
        assertEquals(List.of("↑↓ choose", "esc close"), hints(model));
        type(model, "v2");
        assertEquals(Optional.of("v2"), tags(model).newName());
        assertTrue(hints(model).contains("enter create"), hints(model).toString());
    }

    /** A repository that is not cloned, its tags on GitHub read and a new name typed. */
    private static AppModel newGitHubTag(String name) {
        AppModel model = notCloned();
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);
        model.onGitHubTags(
                load.requestId(),
                new Tag.Page(List.of(Tag.onGitHub("v1.0.0", SHA_1, Optional.of(TestClock.NOW), true)), true));
        type(model, name);
        model.update(Command.OPEN);
        return model;
    }

    private static final Commit HEAD = new Commit(SHA_3, "Ship it", "mona", TestClock.NOW);

    @Test
    void aTagOnGitHubIsCheckedThenConfirmedThenMadeOnTheHeadOfTheDefaultBranch() {
        AppModel model = newGitHubTag("v2.0.0");
        RepoPopup.NewTag form = assertInstanceOf(RepoPopup.NewTag.class, popup(model));
        assertTrue(form.onGitHub());
        type(model, "Release 2.0.0");

        Effect.CheckGitHubTag check = assertInstanceOf(Effect.CheckGitHubTag.class, model.update(Command.SAVE));
        assertEquals(PullFixtures.GH_LUNA, check.repo());
        assertEquals("v2.0.0", check.name());
        assertEquals(Optional.empty(), check.target());
        assertEquals("main", check.branch());
        assertTrue(((RepoPopup.NewTag) popup(model)).checking());
        assertFalse(((RepoPopup.NewTag) popup(model)).proposed(), "not before GitHub answers");
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter waits for the check");

        model.onGitHubTagFree(check.requestId() + 1, HEAD);
        assertFalse(((RepoPopup.NewTag) popup(model)).proposed(), "an answer for another check is dropped");
        model.onGitHubTagFree(check.requestId(), HEAD);
        assertTrue(((RepoPopup.NewTag) popup(model)).proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.CreateGitHubTag create = assertInstanceOf(Effect.CreateGitHubTag.class, model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, create.repo());
        assertEquals("v2.0.0", create.name());
        assertEquals(SHA_3, create.sha());
        assertEquals(Optional.of("Release 2.0.0"), create.message());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "one creation at a time");

        Effect.LoadTags reload = assertInstanceOf(
                Effect.LoadTags.class, model.onTagCreated(create.requestId(), "Created the tag v2.0.0"));
        assertEquals(Optional.empty(), reload.checkout(), "read again from GitHub");
        assertEquals(1, tags(model).tags().orElseThrow().size(), "the tags read stay until the new answer");
        model.onGitHubTags(
                reload.requestId(),
                new Tag.Page(
                        List.of(
                                Tag.onGitHub("v1.0.0", SHA_1, Optional.of(TestClock.NOW), true),
                                Tag.onGitHub("v2.0.0", SHA_3, Optional.of(TestClock.NOW), true)),
                        true));
        assertEquals("v2.0.0", tags(model).selected().orElseThrow().name());
    }

    @Test
    void aNameGitHubAlreadyHasKeepsTheFormAndSaysSo() {
        AppModel model = newGitHubTag("v0.1.0");
        type(model, "Old");
        Effect.CheckGitHubTag check = (Effect.CheckGitHubTag) model.update(Command.SAVE);

        model.onGitHubTagTaken(check.requestId());

        RepoPopup.NewTag form = assertInstanceOf(RepoPopup.NewTag.class, popup(model));
        assertFalse(form.proposed());
        assertEquals(Optional.of("v0.1.0 is already a tag on GitHub: choose another name"), form.note());
        assertEquals("Old", form.message().title().text(), "nothing typed is lost");
        assertTrue(model.state().editingText());
    }

    @Test
    void aRefusedTagOnGitHubKeepsTheFormWithGitHubsReason() {
        AppModel model = newGitHubTag("v2");
        Effect.CheckGitHubTag check = (Effect.CheckGitHubTag) model.update(Command.SAVE);
        model.onGitHubTagFree(check.requestId(), HEAD);
        Effect.CreateGitHubTag create = (Effect.CreateGitHubTag) model.update(Command.OPEN);
        assertEquals(Optional.empty(), create.message(), "no message, a lightweight tag");

        model.onTagRefused(create.requestId(), "GitHub refused the tag: Resource not accessible by integration");

        RepoPopup.NewTag form = assertInstanceOf(RepoPopup.NewTag.class, popup(model));
        assertFalse(form.proposed());
        assertEquals(Optional.of("GitHub refused the tag: Resource not accessible by integration"), form.note());
    }

    @Test
    void escInTheConfirmationOfATagOnGitHubGoesBackToTheForm() {
        AppModel model = newGitHubTag("v2");
        Effect.CheckGitHubTag check = (Effect.CheckGitHubTag) model.update(Command.SAVE);
        model.onGitHubTagFree(check.requestId(), HEAD);

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(((RepoPopup.NewTag) popup(model)).proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("v2", tags(model).filter());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void tInTheHistoryOnGitHubTagsTheCommitUnderTheCursor() {
        AppModel model = notCloned();
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        Commit second = new Commit(SHA_2, "Second change", "alice", TestClock.NOW);
        model.onHistory(
                history.requestId(),
                new CommitClient.CommitPage(
                        List.of(new Commit(SHA_1, "First change", "bob", TestClock.NOW), second), false));
        model.update(Command.MOVE_DOWN);
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);
        model.onGitHubTags(load.requestId(), new Tag.Page(List.of(), false));
        type(model, "v0.9");
        model.update(Command.OPEN);

        Effect.CheckGitHubTag check = assertInstanceOf(Effect.CheckGitHubTag.class, model.update(Command.SAVE));
        assertEquals(Optional.of(second), check.target());
        model.onGitHubTagFree(check.requestId(), second);
        Effect.CreateGitHubTag create = assertInstanceOf(Effect.CreateGitHubTag.class, model.update(Command.OPEN));
        assertEquals(SHA_2, create.sha());
    }

    @Test
    void aFailedReadSaysWhy() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);

        model.onTagsFailure(load.requestId(), "not a git repository");

        assertEquals(
                Optional.of("Cannot list the tags: not a git repository"),
                tags(model).failure());
    }

    @Test
    void shiftTStillTogglesTheDraftOfAPullRequest() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        model.update(Command.TAGS);

        assertTrue(model.state().open().work().pull().orElseThrow().proposed().isPresent());
    }

    @Test
    void tags80x24() throws IOException {
        AppModel model = withTags();
        ScreensGoldenTest.assertGolden("tags-80x24.txt", model, 80, 24);
    }

    @Test
    void tagsNewName60x16() throws IOException {
        AppModel model = withTags();
        type(model, "v1.3");
        ScreensGoldenTest.assertGolden("tags-new-60x16.txt", model, 60, 16);
    }

    @Test
    void tagsOnGitHub80x24() throws IOException {
        AppModel model = notCloned();
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);
        model.onGitHubTags(
                load.requestId(),
                new Tag.Page(
                        List.of(
                                Tag.onGitHub(
                                        "v1.0.0", SHA_1, Optional.of(TestClock.NOW.minus(Duration.ofDays(2))), true),
                                Tag.onGitHub("v0.9.0", SHA_2, Optional.empty(), false)),
                        false));
        ScreensGoldenTest.assertGolden("tags-github-80x24.txt", model, 80, 24);
    }

    @Test
    void newTag80x24() throws IOException {
        AppModel model = withTags();
        type(model, "v1.3.0");
        model.update(Command.OPEN);
        type(model, "Release 1.3.0");
        ScreensGoldenTest.assertGolden("new-tag-80x24.txt", model, 80, 24);
    }

    @Test
    void newTagConfirm80x24() throws IOException {
        AppModel model = withTags();
        type(model, "v1.3.0");
        model.update(Command.OPEN);
        type(model, "Release 1.3.0");
        model.update(Command.SAVE);
        ScreensGoldenTest.assertGolden("new-tag-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void newTagOnGitHubConfirm80x24() throws IOException {
        AppModel model = newGitHubTag("v1.3.0");
        type(model, "Release 1.3.0");
        Effect.CheckGitHubTag check = (Effect.CheckGitHubTag) model.update(Command.SAVE);
        model.onGitHubTagFree(check.requestId(), HEAD);
        ScreensGoldenTest.assertGolden("new-tag-github-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void tagPushConfirm80x24() throws IOException {
        AppModel model = withTags();
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("tag-push-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void tagsMarked80x24() throws IOException {
        AppModel model = withTags();
        type(model, " ");
        model.update(Command.MOVE_DOWN);
        type(model, " ");
        ScreensGoldenTest.assertGolden("tags-marked-80x24.txt", model, 80, 24);
    }

    @Test
    void tagDeletionChoices80x24() throws IOException {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);
        Effect.FindTagReleases find = (Effect.FindTagReleases) model.update(Command.DELETE);
        model.onTagReleases(find.requestId(), List.of("v1.1.0"));
        ScreensGoldenTest.assertGolden("tag-delete-80x24.txt", model, 80, 24);
    }

    @Test
    void tagDeletionConfirmNamesTheRelease80x24() throws IOException {
        AppModel model = withTags();
        model.update(Command.MOVE_DOWN);
        Effect.FindTagReleases find = (Effect.FindTagReleases) model.update(Command.DELETE);
        model.onTagReleases(find.requestId(), List.of("v1.1.0"));
        model.update(Command.END);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("tag-delete-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void aTagPushedOrDeletedReadsTheRunsAndTheReleasesAlreadyShown() {
        AppModel model = withTags();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.TAB_ACTIONS);
        model.update(Command.TAB_RELEASES);
        model.update(Command.TAB_OVERVIEW);
        Effect.LoadTags load = Effects.find(model.update(Command.TAGS), Effect.LoadTags.class);
        model.onLocalTags(load.requestId(), LOCAL);
        model.update(Command.OPEN);
        Effect.PushTag push = assertInstanceOf(Effect.PushTag.class, model.update(Command.OPEN));

        Effect pushed = model.onTagPushed(push.requestId(), "v1.2.0", "Pushed the tag v1.2.0.");

        Effects.find(pushed, Effect.LoadRuns.class);
        model.onLocalTags(Effects.find(pushed, Effect.LoadTags.class).requestId(), LOCAL);
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        Effect.DeleteTags delete = Effects.find(model.update(Command.OPEN), Effect.DeleteTags.class);
        Effects.find(model.onTagsDeleted(delete.requestId(), "Deleted v1.2.0."), Effect.LoadReleases.class);
    }

    @Test
    void theTagsReadWhileANewOneIsNamedAreThereOnceTheFormCloses() {
        AppModel model = withTags();
        model.update(Command.OPEN);
        Effect.PushTag push = assertInstanceOf(Effect.PushTag.class, model.update(Command.OPEN));
        Effect.LoadTags load = assertInstanceOf(
                Effect.LoadTags.class, model.onTagPushed(push.requestId(), "v1.2.0", "Pushed the tag v1.2.0."));
        type(model, "v9.9.9");
        model.update(Command.OPEN);
        assertInstanceOf(RepoPopup.NewTag.class, popup(model));

        model.onLocalTags(
                load.requestId(),
                new Tag.Local(List.of(tag("v1.2.0", SHA_1, 1, true, Tag.Remote.PUSHED)), "origin", Optional.empty()));
        assertInstanceOf(RepoPopup.NewTag.class, popup(model), "the form stays");
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(1, tags(model).tags().orElseThrow().size());
    }
}
