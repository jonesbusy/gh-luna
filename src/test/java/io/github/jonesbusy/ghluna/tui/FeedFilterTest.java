package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Kind;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The feed's filter: by event type, repository and actor, on the events already read, and kept between runs. */
class FeedFilterTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");

    private static FeedEvent event(
            String id, String actor, RepoRef repo, String verb, Subject subject, String title, int minutes, Kind kind) {
        return new FeedEvent(
                id,
                actor,
                repo,
                verb,
                subject,
                title,
                TestClock.NOW.minus(Duration.ofMinutes(minutes)),
                "https://github.com/" + repo.fullName() + "/events/" + id,
                kind);
    }

    private static final FeedEvent MERGED =
            event("1", "hubot", GH_LUNA, "merged", new Subject.Item(true, 42, "feat/feed"), "", 5, Kind.PULL);
    private static final FeedEvent PUSH =
            event("2", "monalisa", DOTFILES, "pushed", new Subject.Commits("abc"), "to main", 10, Kind.PUSH);
    private static final FeedEvent COMMENT = event(
            "3", "hubot", DOTFILES, "commented", new Subject.Item(false, 7, ""), "Shell is slow", 90, Kind.COMMENT);
    private static final FeedEvent STAR =
            event("4", "monalisa", GH_LUNA, "starred", new Subject.Repository(GH_LUNA), "", 120, Kind.STAR);
    private static final FeedEvent OTHER_STAR =
            event("5", "defunkt", GH_LUNA, "starred", new Subject.Repository(GH_LUNA), "", 130, Kind.STAR);
    private static final FeedEvent FORK = event(
            "6",
            "defunkt",
            GH_LUNA,
            "forked",
            new Subject.Repository(new RepoRef("defunkt", "gh-luna")),
            "to defunkt/gh-luna",
            140,
            Kind.FORK);
    private static final FeedEvent BRANCH = event(
            "7", "hubot", GH_LUNA, "created", new Subject.Commits("feat/old"), "branch feat/old", 60 * 27, Kind.CREATE);

    private static final List<FeedEvent> EVENTS = List.of(MERGED, PUSH, COMMENT, STAR, OTHER_STAR, FORK, BRANCH);

    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        return model;
    }

    private static AppModel feed(AppModel model) {
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        model.onFeed(load.requestId(), EVENTS);
        model.onFeedTitles(load.requestId(), Map.of("octocat/gh-luna#42", "Show the activity feed"));
        return model;
    }

    /** Types {@code text} after {@code /} and ends the typing with Home: the effects of every key, in order. */
    private static List<Effect> filter(AppModel model, String text) {
        List<Effect> effects = new ArrayList<>();
        effects.add(model.update(Command.START_FILTER));
        text.codePoints().forEach(codePoint -> effects.add(model.update(new Action.Type(codePoint))));
        effects.add(model.update(Command.HOME));
        return effects;
    }

    private static List<String> saved(List<Effect> effects) {
        List<Effect> all = new ArrayList<>(effects);
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index) instanceof Effect.Batch batch) {
                all.addAll(batch.effects());
            }
        }
        return all.stream()
                .filter(Effect.SaveFeedFilter.class::isInstance)
                .map(effect -> ((Effect.SaveFeedFilter) effect).keyword())
                .toList();
    }

    private static List<String> ids(AppModel model) {
        return model.state().feed().rows().stream()
                .flatMap(group -> group.events().stream())
                .map(FeedEvent::id)
                .toList();
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), width, height), width, height));
    }

    @Test
    void aTypeFilterHidesStarsAndForksAndIsSavedOnceTyped() {
        AppModel model = feed(dashboard());
        List<Effect> effects = filter(model, "-type:star -type:fork");

        assertEquals(List.of("1", "2", "3", "7"), ids(model));
        assertEquals(List.of("-type:star -type:fork"), saved(effects), "saved once, when a move ends the typing");
        assertTrue(frame(model, 80, 24).contains("Feed 4 of 7 events"));
    }

    @Test
    void enterEndsTheTypingOpensTheEventAndSavesTheKeyword() {
        AppModel model = feed(dashboard());
        model.update(Command.START_FILTER);
        "type:pr".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        Effect effect = model.update(Command.OPEN);

        assertEquals(List.of("type:pr"), saved(List.of(effect)));
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen(), "the pull request opens, as in the inbox");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.FEED, model.state().screen());
        assertEquals("type:pr", model.state().feed().filter().keyword(), "the filter is still there on the way back");
    }

    @Test
    void aKeywordHalfTypedIsNotSaved() {
        AppModel model = feed(dashboard());
        List<Effect> effects = new ArrayList<>();
        effects.add(model.update(Command.START_FILTER));
        "type:push".codePoints().forEach(codePoint -> effects.add(model.update(new Action.Type(codePoint))));

        assertEquals(List.of("2"), ids(model), "the rows follow the keyword as it is typed");
        assertEquals(List.of(), saved(effects));
        assertEquals(KeyMap.FILTER_HINTS, AppView.hintsFor(model.state()));
    }

    @Test
    void anActorFilterSplitsAGroupOfStarsGivenByOthersToo() {
        AppModel model = feed(dashboard());
        filter(model, "actor:monalisa");

        assertEquals(List.of("2", "4"), ids(model));
        assertEquals(
                List.of("monalisa"),
                model.state().feed().rows().get(1).actors(),
                "defunkt's star is left out of the row");
    }

    @Test
    void aRepositoryFilterAndPlainWordsNarrowTogether() {
        AppModel model = feed(dashboard());
        filter(model, "repo:dotfiles hubot");
        assertEquals(List.of("3"), ids(model));

        model.update(Command.CLOSE_OVERLAY);
        filter(model, "\"activity feed\"");
        assertEquals(List.of("1"), ids(model), "a word matches the title read after the events");
    }

    @Test
    void tabCompletesTheKindOfEvent() {
        AppModel model = feed(dashboard());
        model.update(Command.START_FILTER);
        "-type:st".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        model.update(Command.COMPLETE);
        assertEquals("-type:star ", model.state().feed().filter().keyword());
        assertTrue(frame(model, 80, 24).contains("/ -type:star"));
    }

    @Test
    void aFilterThatKeepsFewEventsSaysItCannotLookPastWhatGitHubListed() {
        AppModel model = feed(dashboard());
        filter(model, "type:fork");
        assertTrue(frame(model, 100, 24).contains("Only 1 of the 7 events GitHub lists match: it lists none older"));

        model.update(Command.CLOSE_OVERLAY);
        filter(model, "type:release");
        assertTrue(frame(model, 100, 24).contains("None of the 7 events GitHub lists match"));

        model.update(Command.CLOSE_OVERLAY);
        String all = frame(model, 100, 24);
        assertTrue(all.contains("GitHub lists nothing older"));
        assertFalse(all.contains("GitHub lists match"));
    }

    @Test
    void escClearsTheNoteThenTheFilterAndSavesItEmpty() {
        AppModel model = feed(dashboard());
        filter(model, "type:push");
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "clear filter")));

        model.onFeedFilterUnsaved("Permission denied");
        assertTrue(frame(model, 80, 24).contains("Filter kept for this run only: Permission denied"));
        assertEquals(List.of(), saved(List.of(model.update(Command.CLOSE_OVERLAY))), "the note goes first");
        assertEquals(List.of("2"), ids(model));

        assertEquals(List.of(""), saved(List.of(model.update(Command.CLOSE_OVERLAY))));
        assertEquals(7, ids(model).size());
        assertFalse(AppView.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals("esc")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY), "the feed is home: Esc has nothing to close");
    }

    @Test
    void theFilterSavedByAnEarlierRunAppliesFromTheStartAndIsNotSavedAgain() {
        AppModel model = dashboard();
        model.restoreFeedFilter("-type:star ");
        assertEquals(List.of(), saved(List.of(model.update(Command.MOVE_DOWN))));

        feed(model);
        assertEquals(List.of("1", "2", "3", "6", "7"), ids(model));
        assertTrue(frame(model, 80, 24).contains("/ -type:star"));
    }

    @Test
    void aRefreshKeepsTheCursorOnItsEventAmongTheFilteredRows() {
        AppModel model = feed(dashboard());
        filter(model, "hubot");
        model.update(Command.MOVE_DOWN);
        assertEquals("3", model.state().feed().selected().orElseThrow().newest().id());

        Effect.LoadFeed again = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH));
        FeedEvent newer = event("9", "hubot", GH_LUNA, "closed", new Subject.Item(false, 8, ""), "Old", 1, Kind.ISSUE);
        List<FeedEvent> next = new ArrayList<>(List.of(newer));
        next.addAll(EVENTS);
        model.onFeed(again.requestId(), next);

        assertEquals("3", model.state().feed().selected().orElseThrow().newest().id());
    }

    @Test
    void feedFiltered80x24() throws IOException {
        AppModel model = feed(dashboard());
        filter(model, "-type:star -type:fork");
        ScreensGoldenTest.assertGolden("feed-filtered-80x24.txt", model, 80, 24);
    }
}
