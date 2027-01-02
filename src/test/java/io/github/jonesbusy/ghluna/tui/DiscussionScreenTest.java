package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.QUESTIONS;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.discussion;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.enabled;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.in;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.onTab;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.tab;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Conversation;
import io.github.jonesbusy.ghluna.github.DiscussionComment;
import io.github.jonesbusy.ghluna.github.DiscussionDetail;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.ReactionTally;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** One discussion: its conversation, the reader over it, a refresh, and the way back to the tab. */
class DiscussionScreenTest {

    private static final Instant NOW = TestClock.FIXED.instant();
    private static final String URL = "https://github.com/octocat/gh-luna/discussions/12";
    private static final Discussion ROW = discussion(12, "How do I open a pull request?", QUESTIONS);

    private static DiscussionComment comment(String id, int hoursAgo, String body, DiscussionComment... replies) {
        return new DiscussionComment(
                new Comment(
                        "hubot",
                        NOW.minus(Duration.ofHours(hoursAgo)),
                        body,
                        false,
                        id.hashCode(),
                        id,
                        new Comment.Moderation(false, Optional.empty(), false, false)),
                URL + "#" + id,
                0,
                false,
                false,
                false,
                List.of(replies),
                replies.length);
    }

    private static DiscussionComment answer(DiscussionComment base) {
        return new DiscussionComment(
                base.comment().withReactions(new ReactionTally(Map.of(Reaction.HEART, 2), Set.of(Reaction.HEART))),
                base.url(),
                4,
                true,
                true,
                false,
                base.replies(),
                base.replyCount());
    }

    private static DiscussionComment deleted(DiscussionComment base) {
        return new DiscussionComment(
                base.comment(), base.url(), 0, false, false, true, base.replies(), base.replyCount());
    }

    private static DiscussionComment hidden(DiscussionComment base) {
        Comment comment = base.comment();
        return new DiscussionComment(
                new Comment(
                        comment.author(),
                        comment.createdAt(),
                        comment.body(),
                        false,
                        comment.id(),
                        comment.nodeId(),
                        new Comment.Moderation(true, Optional.of(HideReason.SPAM), false, false)),
                base.url(),
                0,
                false,
                false,
                false,
                base.replies(),
                base.replyCount());
    }

    private static DiscussionDetail detail(Optional<DiscussionDetail.Poll> poll) {
        return new DiscussionDetail(
                in(ROW, "answered"),
                new Comment("mona", NOW.minus(Duration.ofDays(3)), "It says `403`. See #7 by @hubot.", false),
                Optional.empty(),
                Lock.UNLOCKED,
                false,
                poll);
    }

    /** Oldest first, as GitHub lists them: the answer with a reply, one deleted with a reply, one hidden, the newest. */
    private static List<DiscussionComment> comments() {
        return List.of(
                answer(comment("answer", 60, "The token needs the `repo` scope.", comment("thanks", 50, "Thanks!"))),
                deleted(comment("gone", 40, "", comment("reply", 30, "What did it say?"))),
                hidden(comment("spam", 20, "Buy now")),
                comment("newest", 1, "Same here."));
    }

    private static Conversation conversation(List<DiscussionComment> comments, int total, boolean reading) {
        return new Conversation(detail(Optional.empty()), comments, total, reading);
    }

    private static Effect.LoadDiscussion open(AppModel model) {
        model.update(Command.MOVE_DOWN);
        return Effects.find(model.update(Command.OPEN), Effect.LoadDiscussion.class);
    }

    static AppModel onDiscussion() {
        AppModel model = onTab();
        Effect.LoadDiscussion load = open(model);
        model.discussions().onDiscussion(load.requestId(), conversation(comments(), 4, false));
        return model;
    }

    static DiscussionScreen screen(AppModel model) {
        return model.state().open().work().discussion().orElseThrow();
    }

    private static List<String> ids(AppModel model) {
        return screen(model).entries().stream().map(DiscussionScreen.Entry::id).toList();
    }

    private static String on(AppModel model) {
        return screen(model).selected().orElseThrow().id();
    }

    private static void moveTo(AppModel model, String id) {
        model.update(Command.HOME);
        while (!on(model).equals(id)) {
            model.update(Command.MOVE_DOWN);
        }
    }

    private static String frame(AppModel model) {
        return ScreensGoldenTest.frame(model, 100, 40);
    }

    private static String escLabel(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals("esc"))
                .findFirst()
                .orElseThrow()
                .label();
    }

    @Test
    void theAnswerComesFirstThenTheNewestCommentsWithTheirRepliesUnderThem() {
        AppModel model = onDiscussion();
        assertEquals(List.of("D_12", "answer", "thanks", "newest", "spam", "gone", "reply"), ids(model));
        String frame = frame(model);
        assertTrue(frame.contains("✓ answer · ↑ 4"), frame);
        assertTrue(frame.contains("hidden as spam"), frame);
        assertFalse(frame.contains("Buy now"), "a hidden comment is folded");
        assertTrue(frame.contains("· deleted"), frame);
        assertTrue(frame.contains("What did it say?"), "the replies of a deleted comment stay");
    }

    @Test
    void aReplyMarkedAsAnswerBringsItsThreadFirst() {
        AppModel model = onTab();
        Effect.LoadDiscussion load = open(model);
        DiscussionComment thread = comment("old", 90, "Try this", answer(comment("fix", 80, "It works")));
        model.discussions()
                .onDiscussion(load.requestId(), conversation(List.of(thread, comment("newest", 1, "Hi")), 2, false));
        assertEquals(List.of("D_12", "old", "fix", "newest"), ids(model));
        assertEquals(
                1,
                screen(model).entries().stream()
                        .filter(DiscussionScreen.Entry::answer)
                        .count());
    }

    @Test
    void theRowOfTheTabShowsUntilGitHubAnswers() {
        AppModel model = onTab();
        open(model);
        String frame = frame(model);
        assertTrue(frame.contains("#12  How do I open a pull request from another repository?"), frame);
        assertTrue(frame.contains("Asking GitHub for the discussion"), frame);
        assertSame(Effect.NONE, model.update(Command.OPEN));
        assertEquals(new Effect.OpenUrl(URL), model.update(Command.OPEN_BROWSER));
    }

    @Test
    void enterReadsAnEntryAndItsLinksOpen() {
        AppModel model = onDiscussion();
        model.update(Command.OPEN);
        assertTrue(model.state().reader().orElseThrow().description());
        assertEquals("close", escLabel(model));
        String reader = frame(model);
        assertFalse(reader.contains("e edit"), "nothing is changed from here");
        assertTrue(reader.contains("tab link"), reader);

        model.update(Command.NEXT_TAB);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "open")));
        Effect.ResolveReference resolve = Effects.find(model.update(Command.OPEN), Effect.ResolveReference.class);
        assertEquals(7, resolve.number());
        model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
        assertTrue(model.state().open().work().discussion().isEmpty(), "one of the three is open at a time");

        Effect back = model.update(Command.CLOSE_OVERLAY);
        assertEquals(12, screen(model).number());
        assertEquals(12, Effects.find(back, Effect.LoadDiscussion.class).number(), "it is read again");
        assertTrue(screen(model).note().isEmpty());
        assertEquals(7, ids(model).size());
    }

    @Test
    void aReferenceIsDroppedOnceTheDiscussionIsLeft() {
        AppModel model = onDiscussion();
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        Effect.ResolveReference resolve = Effects.find(model.update(Command.OPEN), Effect.ResolveReference.class);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertSame(Effect.NONE, model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(model.state().open().work().issue().isEmpty());
    }

    @Test
    void aHiddenCommentReadsAndADeletedOneSaysWhyItDoesNot() {
        AppModel model = onDiscussion();
        moveTo(model, "spam");
        model.update(Command.OPEN);
        assertTrue(frame(model).contains("Buy now"));
        assertTrue(frame(model).contains("hidden as spam"));
        model.update(Command.CLOSE_OVERLAY);

        moveTo(model, "gone");
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isEmpty());
        assertTrue(frame(model).contains("This comment was deleted"));
        model.update(Command.MOVE_UP);
        assertFalse(frame(model).contains("This comment was deleted"));
    }

    @Test
    void oOpensTheEntryUnderTheCursorAndCapitalOCopiesIt() {
        AppModel model = onDiscussion();
        assertEquals(new Effect.OpenUrl(URL), model.update(Command.OPEN_BROWSER));
        moveTo(model, "thanks");
        assertEquals(new Effect.OpenUrl(URL + "#thanks"), model.update(Command.OPEN_BROWSER));
        assertEquals(
                URL + "#thanks",
                Effects.find(model.update(Command.COPY_LINK), Effect.Copy.class).text());
        model.onCopied(new AppState.OpenRepo.Note(true, "Copied"));
        assertTrue(frame(model).contains("✓ Copied"));
    }

    @Test
    void escGoesBackOneStepAtATimeToHome() {
        AppModel model = onDiscussion();
        model.update(Command.OPEN);
        assertEquals("close", escLabel(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isEmpty());
        assertEquals("back to discussions", escLabel(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(12, tab(model).selected().orElseThrow().number());
        assertEquals("back to dashboard", escLabel(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void tabLeavesForTheTabsAndTheKeysOfTheTabDoNothing() {
        AppModel model = onDiscussion();
        for (Command key : List.of(Command.SORT, Command.RESET, Command.TAB_PULLS, Command.CLOSE, Command.REACT)) {
            assertSame(Effect.NONE, model.update(key), key.name());
            assertEquals(12, screen(model).number(), key.name());
            assertTrue(
                    model.state().sortMenu().isEmpty()
                            && model.state().repoPopup().isEmpty(),
                    key.name());
            assertFalse(model.state().filtering(), key.name());
        }
        model.update(Command.NEXT_TAB);
        assertTrue(model.state().open().work().discussion().isEmpty());
        assertEquals(Section.DISCUSSIONS, model.state().open().work().section());
    }

    @Test
    void aRefreshKeepsTheTextAndTheCursorOnItsComment() {
        AppModel model = onDiscussion();
        moveTo(model, "newest");
        Effect.LoadDiscussion again = Effects.find(model.update(Command.REFRESH), Effect.LoadDiscussion.class);
        assertEquals(7, ids(model).size(), "the text stays meanwhile");

        List<DiscussionComment> next = new ArrayList<>(comments());
        next.add(comment("later", 0, "Me too"));
        model.discussions().onDiscussion(again.requestId(), conversation(next, 5, false));
        assertEquals("newest", on(model));
        assertEquals("later", ids(model).get(3));

        Effect.LoadDiscussion failing = Effects.find(model.update(Command.REFRESH), Effect.LoadDiscussion.class);
        model.discussions()
                .onDiscussionFailure(failing.requestId(), "#12 is no longer a discussion of octocat/gh-luna");
        assertEquals(8, ids(model).size());
        assertTrue(frame(model).contains("#12 is no longer a discussion of octocat/gh-luna"));
    }

    @Test
    void theOlderCommentsArriveWithoutMovingTheCursorOrShrinkingARefresh() {
        AppModel model = onTab();
        Effect.LoadDiscussion load = open(model);
        List<DiscussionComment> all = new ArrayList<>();
        for (int index = 0; index < 150; index++) {
            all.add(comment("c" + index, 400 - index, "Comment " + index));
        }
        model.discussions().onDiscussion(load.requestId(), conversation(all.subList(50, 150), 150, true));
        assertTrue(frame(model).contains("100 of 150 comments ⋯"));
        model.update(Command.END);
        assertEquals("c50", on(model));
        assertTrue(frame(model).contains("Reading older comments"));
        model.discussions().onDiscussion(load.requestId(), conversation(all, 150, false));
        assertEquals("c50", on(model));
        assertEquals(151, ids(model).size());

        moveTo(model, "c3");
        Effect.LoadDiscussion again = Effects.find(model.update(Command.REFRESH), Effect.LoadDiscussion.class);
        model.discussions().onDiscussion(again.requestId(), conversation(all.subList(50, 150), 150, true));
        assertEquals("c3", on(model));
        assertEquals(151, ids(model).size());

        model.discussions().onDiscussion(again.requestId(), conversation(all, 1150, false));
        model.update(Command.END);
        assertTrue(frame(model).contains("The 1000 oldest comments are not read here"), frame(model));
    }

    @Test
    void anAnswerForADiscussionSinceLeftIsDropped() {
        AppModel model = onTab();
        Effect.LoadDiscussion first = open(model);
        model.update(Command.CLOSE_OVERLAY);
        model.discussions().onDiscussion(first.requestId(), conversation(comments(), 4, false));
        assertTrue(model.state().open().work().discussion().isEmpty());

        Effect.LoadDiscussion second = open(model);
        assertEquals(25, second.number());
        model.discussions().onDiscussion(first.requestId(), conversation(comments(), 4, false));
        assertTrue(screen(model).entries().isEmpty());
        model.discussions().onDiscussionFailure(first.requestId(), "offline");
        assertTrue(screen(model).failure().isEmpty());
        model.discussions().onDiscussionSignIn(second.requestId());
        assertTrue(frame(model).contains("Sign in to read the discussion"));
    }

    @Test
    void theRowOfTheTabFollowsWhatWasRead() {
        AppModel model = onDiscussion();
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(tab(model).selected().orElseThrow().answered());
    }

    @Test
    void discussionsTurnedOffCloseTheOneOnScreen() {
        AppModel model = onDiscussion();
        model.onRepoInfo(model.state().open().requestId(), enabled().withDiscussions(false));
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        assertTrue(model.state().open().work().discussion().isEmpty());
    }

    @Test
    void noCommentsIsWorded() {
        AppModel model = onTab();
        Effect.LoadDiscussion load = open(model);
        model.discussions().onDiscussion(load.requestId(), conversation(List.of(), 0, false));
        assertTrue(frame(model).contains("No comments yet."));
    }

    @Test
    void enterOnTheFilteredTabOpensToo() {
        AppModel model = onTab();
        model.update(Command.START_FILTER);
        "token".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        Effect.LoadDiscussion load = assertInstanceOf(Effect.LoadDiscussion.class, model.update(Command.OPEN));
        assertEquals(25, load.number());
        assertFalse(model.state().filtering());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("token", tab(model).filter().keyword());
    }

    @Test
    void goldenFrames() throws IOException {
        AppModel model = onDiscussion();
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("discussion-60x16.txt", model, 60, 16);
        ScreensGoldenTest.assertGolden("discussion-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("discussion-120x24.txt", model, 120, 24);

        AppModel poll = onTab();
        Effect.LoadDiscussion load = open(poll);
        DiscussionDetail.Poll question = new DiscussionDetail.Poll(
                "Which name?",
                64,
                List.of(
                        new DiscussionDetail.Poll.Option("QuarkusCon", 13, true),
                        new DiscussionDetail.Poll.Option("Quarkus:Dev", 44, false),
                        new DiscussionDetail.Poll.Option("QuarkusOne", 7, false)));
        poll.discussions()
                .onDiscussion(load.requestId(), new Conversation(detail(Optional.of(question)), List.of(), 0, false));
        ScreensGoldenTest.assertGolden("discussion-poll-80x24.txt", poll, 80, 24);
    }

    @Test
    void jumpListsReferencesAndPeopleInBothViews() {
        AppModel model = onDiscussion();
        for (boolean reader : List.of(false, true)) {
            if (reader) model.update(Command.OPEN);
            var ask = assertInstanceOf(Effect.ResolveMentions.class, model.update(Command.LINKED));
            assertEquals(7, ask.references().getFirst().number());
            assertTrue(frame(model).contains("@  mentions   @hubot"), frame(model));
            if (!reader) model.update(Command.CLOSE_OVERLAY);
        }
        model.update(Command.MOVE_DOWN);
        assertEquals(
                "hubot",
                Effects.find(model.update(Command.OPEN), Effect.LoadProfile.class)
                        .login());
    }

    private AppModel withLink(String url) {
        AppModel model = onTab();
        model.discussions()
                .onDiscussion(open(model).requestId(), conversation(List.of(comment("linked", 1, url)), 1, false));
        model.update(Command.END);
        return model;
    }

    @Test
    void repositoryAndDiscussionReturnToTheirComment() {
        String repo = "https://github.com/renovatebot/renovate";
        for (String suffix : List.of("", "/discussions/41734")) {
            AppModel model = withLink(repo + suffix);
            var load = Effects.find(model.update(Command.LINKED), Effect.LoadRepo.class);
            assertEquals("renovatebot/renovate", load.repo().fullName());
            var next = model.onRepoInfo(load.requestId(), enabled());
            if (!suffix.isEmpty())
                assertEquals(
                        41734,
                        assertInstanceOf(Effect.LoadDiscussion.class, next).number());
            assertEquals("back to discussion", escLabel(model));
            model.update(Command.CLOSE_OVERLAY);
            assertEquals("linked", on(model));
        }
    }

    @Test
    void disabledOrAbandonedDestinationDoesNotReadDiscussion() {
        for (boolean leave : List.of(false, true)) {
            AppModel model = withLink("https://github.com/o/r/discussions/1");
            model.update(Command.OPEN);
            model.update(Command.NEXT_LINK);
            var load = Effects.find(model.update(Command.OPEN), Effect.LoadRepo.class);
            if (leave) model.update(Command.CLOSE_OVERLAY);
            assertSame(Effect.NONE, model.onRepoInfo(load.requestId(), enabled().withDiscussions(leave)));
            if (!leave) assertTrue(model.state().open().note().isPresent());
        }
    }

    @Test
    void mixedLinksResolveOnlyNumberedItemsAndReturnFromAPull() {
        AppModel model = withLink(
                "https://github.com/o/r https://github.com/o/r/pull/42 https://github.com/o/r/discussions/3 @mona");
        var ask = assertInstanceOf(Effect.ResolveMentions.class, model.update(Command.LINKED));
        assertEquals(1, ask.references().size());
        assertEquals(42, ask.references().getFirst().number());
        assertTrue(frame(model).contains("≡  discussion o/r #3"), frame(model));
        model.update(Command.MOVE_DOWN);
        var resolve = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.OPEN));
        model.onReference(resolve.requestId(), WorkItem.Kind.PULL_REQUEST);
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
        assertEquals(
                12,
                Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.LoadDiscussion.class)
                        .number());
        assertEquals("linked", on(model));
    }

    private static DiscussionComment allowed(DiscussionComment row) {
        return new DiscussionComment(
                row.comment(),
                row.url(),
                0,
                false,
                false,
                false,
                row.replies(),
                row.replyCount(),
                new DiscussionDetail.Permissions(true, true, true, false, true));
    }

    private static AppModel writable(Optional<Subscription> state) {
        AppModel model = onTab();
        DiscussionDetail detail = new DiscussionDetail(
                ROW,
                detail(Optional.empty()).description(),
                Optional.empty(),
                Lock.UNLOCKED,
                false,
                Optional.empty(),
                new DiscussionDetail.Permissions(true, true),
                true,
                state);
        var thread = allowed(comment("parent", 2, "Comment", allowed(comment("reply", 1, "Reply"))));
        model.discussions().onDiscussion(open(model).requestId(), new Conversation(detail, List.of(thread), 1, false));
        return model;
    }

    @Test
    void reactionsOnDescriptionCommentAndReplyRequireConfirmation() {
        for (String id : List.of("D_12", "parent", "reply")) {
            AppModel model = writable(Optional.empty());
            moveTo(model, id);
            if (id.equals("reply")) model.update(Command.OPEN);
            assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("+", "react")));
            assertSame(Effect.NONE, model.update(Command.REACT));
            assertTrue(frame(model).contains("React to"), frame(model));
            model.update(Command.MARK);
            assertSame(Effect.NONE, model.update(Command.OPEN));
            assertTrue(frame(model).contains("thumbs up"), frame(model));
            model.update(Command.CLOSE_OVERLAY);
            assertTrue(screen(model).edit().picker().isPresent());
            model.update(Command.OPEN);
            var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            var diff = assertInstanceOf(DiscussionOperation.React.class, run.operation())
                    .change();
            assertEquals(id, diff.subjectId());
            assertEquals(List.of(Reaction.THUMBS_UP), diff.added());
            assertSame(Effect.NONE, model.update(Command.OPEN));
            var result = new DiscussionOperation.Reacted(
                    new Reactions(id, Map.of(Reaction.THUMBS_UP, 3), Set.of(Reaction.THUMBS_UP), true));
            model.discussions().changed(run.requestId() + 1, result);
            assertTrue(screen(model).edit().active());
            model.discussions().changed(run.requestId(), result);
            assertEquals(id, on(model));
            assertEquals(
                    3,
                    screen(model).selected().orElseThrow().comment().reactions().count(Reaction.THUMBS_UP));
            model.update(Command.REACT);
            model.update(Command.OPEN);
            var remove = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            assertEquals(
                    List.of(Reaction.THUMBS_UP),
                    assertInstanceOf(DiscussionOperation.React.class, remove.operation())
                            .change()
                            .removed());
            model.discussions().failed(remove.requestId(), "Refused");
            assertTrue(frame(model).contains("Refused"));
        }
    }

    @Test
    void votesFollowTheEntryAndUpdateTheList() {
        for (String id : List.of("D_12", "parent", "reply")) {
            var model = writable(Optional.empty());
            moveTo(model, id);
            for (boolean add : List.of(true, false)) {
                assertTrue(AppView.hintsFor(model.state())
                        .contains(new KeyMap.Hint("u", add ? "upvote" : "remove upvote")));
                assertSame(Effect.NONE, model.update(Command.UPDATE));
                var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
                var vote = assertInstanceOf(DiscussionOperation.Vote.class, run.operation());
                assertEquals(id, vote.id());
                assertEquals(add, vote.add());
                model.discussions()
                        .changed(
                                run.requestId(),
                                new DiscussionOperation.Voted(id, new DiscussionClient.Vote(add ? 6 : 5, add, !add)));
                assertEquals(add, screen(model).selected().orElseThrow().upvoted());
                assertEquals(
                        id.equals("D_12") && add ? 6 : 5,
                        tab(model).selected().orElseThrow().upvotes());
            }
        }
    }

    @Test
    void subscriptionIsForTheDiscussionEvenFromAReply() {
        for (var state : List.of(
                Optional.<Subscription>empty(),
                Optional.of(Subscription.IGNORED),
                Optional.of(Subscription.SUBSCRIBED),
                Optional.of(Subscription.UNSUBSCRIBED))) {
            var model = writable(state);
            moveTo(model, "reply");
            boolean subscribe = !state.equals(Optional.of(Subscription.SUBSCRIBED));
            assertTrue(AppView.hintsFor(model.state())
                    .contains(new KeyMap.Hint("W", subscribe ? "subscribe" : "unsubscribe")));
            assertSame(Effect.NONE, model.update(Command.WATCH));
            var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            var watch = assertInstanceOf(DiscussionOperation.Watch.class, run.operation());
            assertEquals("D_12", watch.id());
            assertEquals(subscribe ? Subscription.SUBSCRIBED : Subscription.UNSUBSCRIBED, watch.state());
            model.discussions().changed(run.requestId(), new DiscussionOperation.Watching(watch.state()));
            assertTrue(AppView.hintsFor(model.state())
                    .contains(new KeyMap.Hint("W", subscribe ? "unsubscribe" : "subscribe")));
        }
    }

    @Test
    void noActionsWithoutPermissions() {
        var model = onDiscussion();
        for (var command : List.of(Command.UPDATE, Command.WATCH, Command.REACT)) {
            assertSame(Effect.NONE, model.update(command));
            assertFalse(screen(model).edit().active());
        }
        assertFalse(AppView.hintsFor(model.state()).stream()
                .anyMatch(h -> List.of("+", "u", "W").contains(h.key())));
    }

    @Test
    void repliesUseTheTopLevelParentAndRetainADraftOnRefusal() {
        for (String id : List.of("D_12", "parent", "reply")) {
            var model = writable(Optional.empty());
            moveTo(model, id);
            model.update(Command.REPLY);
            assertTrue(model.state().editingText());
            model.update(new Action.Paste("hello"));
            model.update(Command.PREVIEW);
            assertTrue(frame(model).contains("hello"));
            model.update(Command.SAVE);
            assertFalse(model.state().editingText());
            var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            var post = assertInstanceOf(DiscussionOperation.Post.class, run.operation());
            assertEquals(id.equals("D_12") ? Optional.empty() : Optional.of("parent"), post.parent());
            if (id.equals("reply")) assertTrue(post.body().startsWith("@hubot "));
            assertSame(Effect.NONE, model.update(Command.OPEN));
            model.discussions().failed(run.requestId(), "Permission denied");
            assertTrue(frame(model).contains("Permission denied"), frame(model));
            assertTrue(frame(model).contains("hello"));
        }
    }

    @Test
    void commentCompletesAndSelectsThePostedNode() {
        var model = onDiscussion();
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.SAVE);
        assertTrue(model.state().editingText());
        model.update(new Action.Type('@'));
        assertTrue(frame(model).contains("hubot"));
        model.update(new Action.Paste("hubot hello"));
        model.update(Command.SAVE);
        var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
        var read = assertInstanceOf(
                Effect.LoadDiscussion.class,
                model.discussions()
                        .refreshAfter(run.requestId(), new DiscussionOperation.Refresh(Optional.of("posted"))));
        model.discussions()
                .onDiscussion(read.requestId(), conversation(List.of(comment("posted", 0, "hello")), 1, false));
        assertEquals("posted", on(model));
    }

    @Test
    void answerSelectionUsesEachCommentNode() {
        for (String id : List.of("parent", "reply")) {
            var model = writable(Optional.empty());
            moveTo(model, id);
            model.update(Command.APPROVE);
            assertTrue(frame(model).contains("Mark this entry"), frame(model));
            var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            var change = assertInstanceOf(DiscussionOperation.CommentChange.class, run.operation());
            assertEquals(id, change.id());
            assertEquals(DiscussionClient.CommentAction.MARK, change.action());
            var load = assertInstanceOf(
                    Effect.LoadDiscussion.class,
                    model.discussions()
                            .refreshAfter(run.requestId(), new DiscussionOperation.Refresh(Optional.empty())));
            model.discussions().onDiscussion(load.requestId(), conversation(comments(), 4, false));
            assertTrue(tab(model).selected().orElseThrow().answered());
        }
    }

    @Test
    void onlyEditableCommentsOpenAnEditorAndFailureKeepsText() {
        var model = writable(Optional.empty());
        moveTo(model, "reply");
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        model.update(new Action.Paste("new text"));
        model.update(Command.SAVE);
        var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
        assertEquals(
                DiscussionClient.CommentAction.EDIT,
                assertInstanceOf(DiscussionOperation.CommentChange.class, run.operation())
                        .action());
        model.discussions().failed(run.requestId(), "Denied");
        assertTrue(frame(model).contains("new text"));
        assertTrue(frame(model).contains("Denied"));
    }

    @Test
    void unmarkAndReplaceAndDeleteNameTheirConsequences() {
        for (boolean unmark : List.of(true, false)) {
            var model = onTab();
            var base = comment("C", 1, "test", comment("reply", 0, "hi"));
            var row = new DiscussionComment(
                    new Comment(
                            "mona",
                            NOW,
                            "test",
                            false,
                            1,
                            "C",
                            new Comment.Moderation(false, Optional.empty(), true, true)),
                    base.url(),
                    0,
                    false,
                    unmark,
                    false,
                    base.replies(),
                    1,
                    new DiscussionDetail.Permissions(false, false, !unmark, unmark, false));
            model.discussions().onDiscussion(open(model).requestId(), conversation(List.of(row), 1, false));
            moveTo(model, "C");
            model.update(Command.APPROVE);
            assertTrue(frame(model).contains(unmark ? "Unmark" : "Replace"), frame(model));
            model.update(Command.CLOSE_OVERLAY);
            model.update(Command.MODERATE);
            model.update(Command.END);
            model.update(Command.OPEN);
            assertTrue(frame(model).contains("1 reply"), frame(model));
        }
    }

    @Test
    void createFromCategoryRetainsDraftAndOpensTheNewDiscussion() {
        var model = onTab();
        var load = assertInstanceOf(Effect.DiscussionDestinations.class, model.update(Command.FORK));
        var category = new DiscussionClient.Category("C", "ask", "Ask", "Questions");
        model.discussions().destinations(load.requestId(), new DiscussionClient.Destination("repo", List.of(category)));
        var form = assertInstanceOf(Effect.DiscussionForm.class, model.update(Command.OPEN));
        model.discussions().form(form.requestId(), category.template("", ""), Optional.of("Bad form"));
        assertTrue(frame(model).contains("Bad form"));
        model.update(Command.SAVE);
        assertTrue(model.state().editingText());
        model.update(new Action.Paste("Question"));
        model.update(Command.NEXT_TAB);
        model.update(new Action.Paste("Help me"));
        model.update(Command.PREVIEW);
        assertTrue(frame(model).contains("Help me"));
        model.update(Command.SAVE);
        assertTrue(frame(model).contains("Ask"), frame(model));
        var run = assertInstanceOf(Effect.CreateDiscussion.class, model.update(Command.OPEN));
        assertEquals("C", run.categoryId());
        assertEquals("Help me", run.body());
        assertSame(Effect.NONE, model.update(Command.OPEN));
        model.discussions().creationFailed(run.requestId(), "Denied");
        assertTrue(frame(model).contains("Question"));
        model.update(Command.SAVE);
        var retry = assertInstanceOf(Effect.CreateDiscussion.class, model.update(Command.OPEN));
        assertInstanceOf(
                Effect.LoadDiscussion.class,
                model.discussions().created(retry.requestId(), discussion(87, "Question", QUESTIONS)));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(87, tab(model).selected().orElseThrow().number());
    }

    private static Discussion managedRow(boolean closed) {
        return new Discussion(
                ROW.id(),
                ROW.number(),
                ROW.title(),
                ROW.url(),
                ROW.author(),
                QUESTIONS,
                closed,
                false,
                false,
                false,
                0,
                0,
                List.of(),
                Map.of(),
                NOW,
                NOW,
                new Discussion.Access(true, true, true, true));
    }

    private static DiscussionDetail managedDetail(boolean closed) {
        return new DiscussionDetail(
                managedRow(closed),
                detail(Optional.empty()).description(),
                Optional.empty(),
                Lock.UNLOCKED,
                false,
                Optional.empty());
    }

    private static AppModel managed() {
        var model = onTab();
        model.discussions()
                .onDiscussion(open(model).requestId(), new Conversation(managedDetail(false), List.of(), 0, false));
        return model;
    }

    @Test
    void closeCyclesAndRemovesTheRowFromTheTab() {
        var model = managed();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        model.update(Command.CLOSE);
        assertTrue(frame(model).contains("outdated"), frame(model));
        model.update(Command.CLOSE);
        var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
        assertEquals(
                "DUPLICATE",
                assertInstanceOf(DiscussionOperation.Manage.class, run.operation())
                        .change()
                        .value());
        model.discussions().changed(run.requestId(), new DiscussionOperation.Managed(managedDetail(true)));
        assertTrue(model.state().open().work().discussion().isEmpty());
        assertFalse(tab(model).rows().stream().anyMatch(row -> row.number() == 12));
    }

    @Test
    void titleAndDescriptionAreSeparateAndRetainRefusedText() {
        for (boolean body : List.of(true, false)) {
            var model = managed();
            if (body) model.update(Command.OPEN);
            model.update(Command.EDIT_TITLE);
            model.update(new Action.Paste("fresh"));
            model.update(Command.SAVE);
            var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
            var change = assertInstanceOf(DiscussionOperation.Manage.class, run.operation())
                    .change();
            assertEquals(body ? DiscussionClient.Field.BODY : DiscussionClient.Field.TITLE, change.field());
            model.discussions().failed(run.requestId(), "Denied");
            assertTrue(frame(model).contains("fresh"), frame(model));
            assertTrue(frame(model).contains("Denied"), frame(model));
        }
    }

    @Test
    void lockAndLabelsRequireConfirmation() {
        var model = managed();
        model.update(Command.LOCK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(screen(model).edit().proposed().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        var load = assertInstanceOf(Effect.DiscussionLabels.class, model.update(Command.HISTORY));
        model.discussions().labels(load.requestId(), new DiscussionClient.Labels(Map.of("bug", "L1"), Map.of()));
        model.update(Command.MARK);
        model.update(Command.OPEN);
        var run = assertInstanceOf(Effect.RunDiscussion.class, model.update(Command.OPEN));
        assertEquals(
                List.of("L1"),
                assertInstanceOf(DiscussionOperation.Manage.class, run.operation())
                        .change()
                        .add());
    }

    @Test
    void linkedCommentOnAnotherPage() {
        var model = withLink("https://github.com/o/r/discussions/12#discussioncomment-65");
        var repo = Effects.find(model.update(Command.LINKED), Effect.LoadRepo.class);
        var load = assertInstanceOf(Effect.LoadDiscussion.class, model.onRepoInfo(repo.requestId(), enabled()));
        model.discussions().onDiscussion(load.requestId(), conversation(List.of(), 1, true));
        model.discussions().onDiscussion(load.requestId(), conversation(List.of(comment("A", 1, "later")), 1, false));
        assertEquals("A", on(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("linked", on(model));
    }

    @Test
    void backThroughIssueAndDiscussion() {
        var model = onDiscussion();
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        var resolve = Effects.find(model.update(Command.OPEN), Effect.ResolveReference.class);
        var issue = Effects.find(model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE), Effect.LoadIssue.class);
        model.onIssueHead(
                issue.requestId(),
                IssueFixtures.issue(
                        WorkItem.State.OPEN,
                        "",
                        List.of(),
                        List.of(),
                        "https://github.com/o/r/discussions/12#discussioncomment-45"));
        model.update(Command.OPEN);
        model.update(Command.NEXT_LINK);
        var load = Effects.find(model.update(Command.OPEN), Effect.LoadRepo.class);
        var read = assertInstanceOf(Effect.LoadDiscussion.class, model.onRepoInfo(load.requestId(), enabled()));
        model.discussions().onDiscussion(read.requestId(), conversation(List.of(), 0, false));
        assertTrue(screen(model).note().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(12, screen(model).number());
    }

    @Test
    void theAuthorOfTheEntryOpensInBothViews() {
        AppModel model = onDiscussion();
        for (Command move : List.of(Command.HOME, Command.END)) {
            model.update(move);
            String author = screen(model).selected().orElseThrow().comment().author();
            for (boolean reader : List.of(false, true)) {
                if (reader) model.update(Command.OPEN);
                assertTrue(AppView.hintsFor(model.state()).contains(KeyMap.AUTHOR_HINT));
                var open = model.state().open();
                assertEquals(
                        author,
                        assertInstanceOf(Effect.LoadProfile.class, model.update(Command.AUTHOR))
                                .login());
                model.update(Command.CLOSE_OVERLAY);
                assertEquals(open, model.state().open());
                assertEquals(reader, model.state().reader().isPresent());
            }
            model.update(Command.CLOSE_OVERLAY);
        }
    }
}
