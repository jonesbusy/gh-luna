package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * While a comment or a description is written, {@code @} offers the conversation's participants and the repository's
 * assignable users, and {@code #} its issues and pull requests, filtered as the word grows. Each list is read once per
 * editor; Enter or Tab puts the choice in, Esc closes the list and keeps the text.
 */
class CompletionTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    private static AppModel composing() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(
                        PullFixtures.comment("dave", "Why a loop?", "2026-12-12T09:00:00Z"),
                        PullFixtures.comment("dependabot[bot]", "Bumped", "2026-12-11T09:00:00Z")),
                List.of()));
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        model.update(Command.CHANGE_SCOPE);
        return model;
    }

    private static PullPopup.Compose compose(AppModel model) {
        return (PullPopup.Compose) model.state().detailPopup().orElseThrow();
    }

    private static Effect type(AppModel model, String text) {
        Effect last = Effect.NONE;
        for (int codePoint : text.codePoints().toArray()) {
            Effect effect = model.update(new Action.Type(codePoint));
            if (effect != Effect.NONE) {
                last = effect;
            }
        }
        return last;
    }

    private static List<String> labels(AppModel model) {
        return model.state().completionOffer().orElseThrow().choices().stream()
                .map(Completion.Choice::label)
                .toList();
    }

    private static WorkItem issue(int number, String title) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                GH_LUNA,
                number,
                title,
                "erin",
                WorkItem.State.CLOSED,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    @Test
    void atOffersTheParticipantsThenTheAssignableUsersReadOnce() {
        AppModel model = composing();
        Effect.LoadAssignees load = assertInstanceOf(Effect.LoadAssignees.class, type(model, "Thanks @"));
        assertEquals(GH_LUNA, load.repo());
        Completion.Offer offer = model.state().completionOffer().orElseThrow();
        assertTrue(offer.reading());
        // The signed-in user and bots are never offered; the description's author comes after the comments'
        assertEquals("@dave", offer.choices().getFirst().label());
        assertTrue(labels(model).stream().noneMatch(label -> label.contains("bot") || label.equals("@octocat")));

        model.onAssignees(load.requestId(), List.of("carol", "Dave", "octocat"));
        assertEquals("@carol", labels(model).getLast());
        assertEquals(1, labels(model).stream().filter("@dave"::equalsIgnoreCase).count(), "a login is offered once");

        type(model, "ca");
        assertEquals(List.of("@carol"), labels(model));
        assertEquals(KeyMap.COMPLETION_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.OPEN);
        assertEquals("Thanks @carol ", compose(model).edit().text());
        assertTrue(model.state().completionOffer().isEmpty());
        assertEquals(KeyMap.COMMENT_COMPOSE_HINTS, AppView.hintsFor(model.state()));

        assertEquals(Effect.NONE, type(model, "and @"), "the users are read once per editor");
        assertTrue(labels(model).contains("@carol"));
    }

    @Test
    void theArrowsChooseAndTabPicks() {
        AppModel model = composingWith(List.of("carol"));
        List<String> offered = labels(model);
        model.update(Command.MOVE_DOWN);
        model.update(Command.NEXT_TAB);
        assertEquals(offered.get(1) + " ", compose(model).edit().text());
        model.update(Command.MOVE_UP);
        assertTrue(model.state().completionOffer().isEmpty(), "up moves in the text once the word is done");
    }

    private static AppModel composingWith(List<String> people) {
        AppModel model = composing();
        long id = ((Effect.LoadAssignees) type(model, "@")).requestId();
        model.onAssignees(id, people);
        return model;
    }

    @Test
    void escClosesTheListOnlyThenTheWordAfterANewSignOpensItAgain() {
        AppModel model = composingWith(List.of("carol"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().completionOffer().isEmpty());
        assertEquals("@", compose(model).edit().text());
        assertTrue(model.state().detailPopup().isPresent(), "the composer stays");
        type(model, "c");
        assertTrue(model.state().completionOffer().isEmpty(), "the word Esc closed stays closed");
        model.update(Command.OPEN);
        assertEquals("@c\n", compose(model).edit().text(), "Enter breaks the line once the list is closed");
        type(model, "@c");
        // A login that starts with the word comes before one that only holds it
        assertEquals(List.of("@carol", "@alice"), labels(model));
    }

    @Test
    void hashOffersTheIssuesAndPullRequestsFilteredByNumberOrTitle() {
        AppModel model = composing();
        Effect.LoadReferences load = assertInstanceOf(Effect.LoadReferences.class, type(model, "See #"));
        assertEquals(GH_LUNA, load.repo());
        model.onReferences(load.requestId(), List.of(issue(7, "Crash on start"), issue(71, "Slow list")));
        // The item written on (#42) is not offered
        assertEquals(List.of("#7", "#71"), labels(model));
        type(model, "7");
        assertEquals(List.of("#7", "#71"), labels(model));
        type(model, "1");
        assertEquals(List.of("#71"), labels(model));
        model.update(Command.NEXT_TAB);
        assertEquals("See #71 ", compose(model).edit().text());

        type(model, "#crash");
        assertEquals(List.of("#7"), labels(model));
    }

    @Test
    void anAnswerForAClosedComposerIsDropped() {
        AppModel model = composing();
        long id = ((Effect.LoadAssignees) type(model, "@")).requestId();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CHANGE_SCOPE);
        Effect again = type(model, "@");
        assertInstanceOf(Effect.LoadAssignees.class, again);
        model.onAssignees(id, List.of("mallory"));
        assertTrue(labels(model).stream().noneMatch("@mallory"::equals));
    }

    @Test
    void theDescriptionEditorOffersThemToo() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.described("Fixes the loop.")));
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        model.update(Command.END);
        Effect.LoadReferences load = assertInstanceOf(Effect.LoadReferences.class, type(model, " Closes #"));
        model.onReferences(load.requestId(), List.of(issue(9, "Loop")));
        model.update(Command.OPEN);
        PullPopup.Body body = (PullPopup.Body) model.state().detailPopup().orElseThrow();
        assertEquals("Fixes the loop. Closes #9 ", body.edit().text());
    }

    @Test
    void aFailedReadIsShownInTheList() {
        AppModel model = composing();
        long id = ((Effect.LoadReferences) type(model, "#")).requestId();
        model.onReferencesFailure(id, "rate limited");
        Completion.Offer offer = model.state().completionOffer().orElseThrow();
        assertEquals(Optional.of("Cannot read the issues and pull requests: rate limited"), offer.failure());
    }

    @Test
    void aWordStartsAfterASpaceOrABracketOnly() {
        assertEquals(Optional.empty(), Completion.wordAt(atEnd("mail me@home")));
        assertEquals(Optional.empty(), Completion.wordAt(atEnd("## Heading")));
        assertEquals(Optional.empty(), Completion.wordAt(atEnd("##")));
        assertEquals(Optional.empty(), Completion.wordAt(atEnd("@carol done")));
        assertEquals(Optional.of(new Completion.Word('#', 0, 1, "12")), Completion.wordAt(atEnd("(#12")));
        assertEquals(Optional.of(new Completion.Word('@', 0, 0, "jo-b")), Completion.wordAt(atEnd("@jo-b")));
    }

    @Test
    void aSpaceAlreadyAfterTheWordIsKept() {
        TextEdit edit = new TextEdit(List.of("hi @ca there"), 0, 6);
        Completion.Word word = Completion.wordAt(edit).orElseThrow();
        TextEdit done = Completion.accepted(edit, word, new Completion.Choice("@carol ", "@carol", ""));
        assertEquals("hi @carol there", done.text());
        assertEquals(10, done.column());
    }

    @Test
    void theParticipantsAreTheNewestCommentersFirstAndTheAuthorLast() {
        List<Comment> conversation = List.of(
                PullFixtures.comment("alice", "body", "2026-12-01T09:00:00Z"),
                PullFixtures.comment("dave", "new", "2026-12-12T09:00:00Z"),
                PullFixtures.comment("erin", "old", "2026-12-02T09:00:00Z"));
        assertEquals(List.of("dave", "erin", "alice"), Completion.participants(conversation));
    }

    @Test
    void thePreviewOffersNothingAndEscGoesBackToTheSourceWithTheChoices() {
        AppModel model = composing();
        type(model, "Thanks @");
        assertTrue(model.state().completionOffer().isPresent());
        model.update(Command.PREVIEW);
        assertTrue(compose(model).previewing());
        assertEquals(Optional.empty(), model.state().completionOffer());
        assertEquals(KeyMap.PREVIEW_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(compose(model).previewing());
        assertEquals("@dave", labels(model).getFirst());
    }

    @Test
    void yourOwnCommentIsEditedWithTheSameChoices() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(
                        new Comment(
                                "octocat",
                                Instant.parse("2026-12-13T09:00:00Z"),
                                "Done",
                                false,
                                11,
                                "IC_a",
                                Comment.Moderation.UNKNOWN),
                        PullFixtures.comment("dave", "Why a loop?", "2026-12-12T09:00:00Z")),
                List.of()));
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        PullPopup.Body body = (PullPopup.Body) model.state().detailPopup().orElseThrow();
        assertTrue(body.comment().isPresent());
        model.update(Command.END);
        assertInstanceOf(Effect.LoadAssignees.class, type(model, " @d"));
        assertEquals("@dave", labels(model).getFirst());
        model.update(Command.OPEN);
        assertEquals(
                "Done @dave ",
                ((PullPopup.Body) model.state().detailPopup().orElseThrow())
                        .edit()
                        .text());
    }

    private static TextEdit atEnd(String text) {
        return new TextEdit(List.of(text), 0, text.length());
    }
}
