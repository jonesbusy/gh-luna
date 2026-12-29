package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.IDEAS;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.NEWS;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.QUESTIONS;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.discussion;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.discussions;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.in;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.onTab;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.page;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.repository;
import static io.github.jonesbusy.ghluna.tui.DiscussionFixtures.tab;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The keyword, GitHub's search, the category and the order of the discussions tab. */
class DiscussionSearchTest {

    private static final List<DiscussionCategory> CATEGORIES = List.of(
            new DiscussionCategory("C_news", "Announcements", false, "Updates from maintainers"),
            new DiscussionCategory("C_ideas", "Ideas", false, "Share ideas for new features"),
            new DiscussionCategory("C_qa", "Q&A", true, "Ask the community for help"));

    private static void type(AppModel model, String keyword) {
        model.update(Command.START_FILTER);
        keyword.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static List<Integer> numbers(AppModel model) {
        return tab(model).rows().stream().map(Discussion::number).toList();
    }

    private static List<Integer> matching(String keyword) {
        AppModel model = onTab();
        type(model, keyword);
        return numbers(model);
    }

    private static String escLabel(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals("esc"))
                .findFirst()
                .orElseThrow()
                .label();
    }

    private static String frame(AppModel model) {
        return ScreensGoldenTest.frame(model, 120, 24);
    }

    /** The five discussions of the fixtures, out of 2650. */
    private static AppModel onPartOfTheList() {
        AppModel model = repository();
        Effect.LoadDiscussions load = Effects.find(model.update(Command.TAB_DISCUSSIONS), Effect.LoadDiscussions.class);
        model.discussions().onDiscussions(load.requestId(), page(discussions(), 2650, "c1"), 1);
        return model;
    }

    private static Effect.SearchDiscussions search(AppModel model, String keyword) {
        type(model, keyword);
        return assertInstanceOf(Effect.SearchDiscussions.class, model.update(Command.OPEN));
    }

    private static List<Discussion> many(int first, int count) {
        List<Discussion> all = new ArrayList<>();
        for (int number = first; number > first - count; number--) {
            all.add(discussion(number, "Discussion " + number, IDEAS));
        }
        return all;
    }

    @Test
    void theKeywordMatchesWordsAndQualifiers() {
        assertEquals(List.of(12), matching("pull request"));
        assertEquals(List.of(25), matching("#25"));
        assertEquals(List.of(12, 25), matching("category:q&a"));
        assertEquals(List.of(38, 41), matching("category:idea"));
        assertEquals(List.of(90), matching("-category:q&a -category:ideas"));
        assertEquals(List.of(25), matching("is:answered"));
        assertEquals(List.of(12), matching("is:unanswered"), "a category without answers has none unanswered");
        assertEquals(List.of(90), matching("is:pinned"));
        assertEquals(List.of(41), matching("is:locked"));
        assertEquals(List.of(), matching("is:closed"));
        assertEquals(5, matching("author:mona").size());
        assertEquals(List.of(), matching("label:bug"));
    }

    @Test
    void tabCompletesTheQualifiersOfTheTab() {
        AppModel model = onTab();
        type(model, "is:una");
        model.update(Command.COMPLETE);
        assertEquals("is:unanswered ", tab(model).filter().keyword());
    }

    @Test
    void escClearsTheKeywordThenLeavesTheCategoryThenTheRepository() {
        AppModel model = onTab();
        choose(model, 3);
        type(model, "how");
        assertEquals("clear", escLabel(model));
        model.update(Command.MOVE_DOWN);
        assertEquals("clear", escLabel(model));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", tab(model).filter().keyword());
        assertEquals("all categories", escLabel(model));

        Effect.LoadDiscussions all = Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.LoadDiscussions.class);
        assertTrue(all.scope().category().isEmpty());
        assertEquals("back to dashboard", escLabel(model));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void enterSearchesGitHubOnlyWhenTheListIsPartial() {
        AppModel whole = onTab();
        type(whole, "roadmap");
        assertInstanceOf(
                Effect.LoadDiscussion.class, whole.update(Command.OPEN), "every discussion is here already: it opens");
        assertFalse(tab(whole).filter().typing());

        AppModel model = onPartOfTheList();
        type(model, "roadmap");
        assertTrue(frame(model).contains("Enter searches all of GitHub's discussions"));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "search GitHub")));
        Effect.SearchDiscussions search = assertInstanceOf(Effect.SearchDiscussions.class, model.update(Command.OPEN));
        assertEquals("repo:octocat/gh-luna is:open roadmap", search.terms());
        assertTrue(frame(model).contains("Searching GitHub for the discussions matching \"roadmap\""));

        model.discussions().onFound(search.requestId(), page(many(700, 2), 2, ""), 1);
        assertEquals(List.of(41, 699, 700), numbers(model), "what GitHub matched in the text shows too");
        assertTrue(frame(model).contains("2 found on GitHub"), frame(model));
    }

    @Test
    void onlyThePinsAreNotSearched() {
        AppModel model = onPartOfTheList();
        type(model, "is:pinned");
        assertInstanceOf(
                Effect.LoadDiscussion.class, model.update(Command.OPEN), "GitHub's search does not know the pins");

        AppModel both = onPartOfTheList();
        Effect.SearchDiscussions search = search(both, "is:pinned welcome");
        assertEquals("repo:octocat/gh-luna is:open welcome", search.terms());
        both.discussions()
                .onFound(
                        search.requestId(),
                        page(
                                List.of(
                                        discussion(90, "Welcome to the discussions", NEWS),
                                        discussion(700, "Hi", IDEAS)),
                                2,
                                ""),
                        1);
        assertEquals(List.of(90), numbers(both), "the list knows it is pinned, though the search does not say");
    }

    @Test
    void theTermsAreQuotedAndNameTheWholeCategory() {
        RepoTerms terms = (keyword, scope) -> DiscussionSearch.terms(
                keyword, PullFixtures.GH_LUNA, scope, List.of("Q&A", "Design Discussions", "Quarkus \"Blog\""));
        String repo = "repo:octocat/gh-luna ";
        assertEquals(repo + "is:open category:\"q&a\"", terms.of("category:q&a", Scope.OPEN));
        assertEquals(repo + "is:open category:\"Design Discussions\"", terms.of("category:design", Scope.OPEN));
        assertEquals(repo + "is:open -label:\"good first\"", terms.of("-label:\"good first\"", Scope.OPEN));
        assertEquals(repo + "label:area/rest is:locked", terms.of("label:area/rest is:locked", closed()));
        Scope questions = new Scope(false, Optional.of(QUESTIONS));
        assertEquals(repo + "is:open category:\"Q&A\" token", terms.of("token", questions));
        Scope quoted = new Scope(false, Optional.of(new DiscussionCategory("C", "The \"best\"", false)));
        assertEquals(repo + "is:open token", terms.of("token", quoted), "checked on what is found instead");
    }

    private interface RepoTerms {
        String of(String keyword, Scope scope);
    }

    private static Scope closed() {
        return new Scope(true, Optional.empty());
    }

    @Test
    void whatWasFoundGrowsOnMovementAndSaysWhereGitHubStops() {
        AppModel model = onPartOfTheList();
        Effect.SearchDiscussions search = search(model, "discussion");
        model.discussions().onFound(search.requestId(), page(many(900, 100), 3000, "s1"), 1);

        Effect.SearchDiscussions more = assertInstanceOf(Effect.SearchDiscussions.class, model.update(Command.END));
        assertEquals(Optional.of("s1"), more.after());
        assertSame(Effect.NONE, model.update(Command.MOVE_UP));
        model.discussions().onFound(more.requestId(), page(many(800, 100), 3000, "s2"), 1);
        assertEquals(200, tab(model).found().discussions().size());

        Effect.SearchDiscussions failing = assertInstanceOf(Effect.SearchDiscussions.class, model.update(Command.END));
        model.discussions().onFoundFailure(failing.requestId(), "rate limit");
        assertTrue(frame(model).contains("Cannot search GitHub further: rate limit"));
        assertEquals(200, tab(model).found().discussions().size());

        AppModel limit = onPartOfTheList();
        Effect.SearchDiscussions all = search(limit, "discussion");
        limit.discussions().onFound(all.requestId(), page(many(9000, 1000), 3000, ""), 10);
        limit.update(Command.END);
        assertTrue(frame(limit).contains("GitHub's search lists no more than 1000: narrow the keyword"));
    }

    @Test
    void aFailedSearchKeepsTheMatchesOfTheListAndSaysWhy() {
        AppModel model = onPartOfTheList();
        Effect.SearchDiscussions search = search(model, "roadmap");
        model.discussions().onFoundFailure(search.requestId(), "rate limit");
        assertEquals(List.of(41), numbers(model));
        assertTrue(frame(model).contains("Cannot search GitHub: rate limit"));
    }

    @Test
    void anAnswerToAnEarlierSearchIsDropped() {
        AppModel model = onPartOfTheList();
        Effect.SearchDiscussions first = search(model, "roadmap");
        model.update(Command.CLOSE_OVERLAY);
        Effect.SearchDiscussions second = search(model, "token");
        model.discussions().onFound(first.requestId(), page(many(700, 2), 2, ""), 1);
        assertEquals(List.of(25), numbers(model));
        model.discussions().onFound(second.requestId(), page(many(800, 1), 1, ""), 1);
        assertEquals(List.of(25, 800), numbers(model));
        type(model, " scopes");
        assertEquals(List.of(25), numbers(model), "it was found for another keyword");
    }

    @Test
    void aRefreshAndCSearchTheKeywordAgain() {
        AppModel model = onPartOfTheList();
        Effect.SearchDiscussions first = search(model, "roadmap");
        model.discussions().onFound(first.requestId(), page(many(700, 2), 2, ""), 1);

        Effect.SearchDiscussions again = Effects.find(model.update(Command.REFRESH), Effect.SearchDiscussions.class);
        assertEquals(List.of(41, 699, 700), numbers(model), "what was found stays until the answer");
        model.discussions().onFound(again.requestId(), page(many(700, 1), 1, ""), 1);
        assertEquals(List.of(41, 700), numbers(model));

        Effect.SearchDiscussions closed =
                Effects.find(model.update(Command.CHANGE_SCOPE), Effect.SearchDiscussions.class);
        assertEquals("repo:octocat/gh-luna roadmap", closed.terms());
    }

    /** The category popup opened, answered, and its row {@code row} chosen. */
    private static Effect choose(AppModel model, int row) {
        Effect.LoadDiscussionCategories load =
                assertInstanceOf(Effect.LoadDiscussionCategories.class, model.update(Command.RESET));
        model.discussions().onCategories(load.requestId(), CATEGORIES);
        model.update(Command.HOME);
        for (int step = 0; step < row; step++) {
            model.update(Command.MOVE_DOWN);
        }
        return model.update(Command.OPEN);
    }

    @Test
    void aCategoryNarrowsTheTabUntilEveryCategoryIsChosen() {
        AppModel model = onTab();
        Effect.LoadDiscussions load = Effects.find(choose(model, 3), Effect.LoadDiscussions.class);
        assertEquals("C_qa", load.scope().category().orElseThrow().id());
        assertTrue(model.state().repoPopup().isEmpty());
        model.discussions().onDiscussions(load.requestId(), page(List.of(discussion(12, "How?", QUESTIONS)), 1, ""), 1);
        assertTrue(frame(model).contains("Discussions 1 · Q&A"));

        Effect.LoadDiscussionCategories again =
                assertInstanceOf(Effect.LoadDiscussionCategories.class, model.update(Command.RESET));
        model.discussions().onCategories(again.requestId(), CATEGORIES);
        assertSame(Effect.NONE, model.update(Command.OPEN), "the cursor is on the category shown");

        assertTrue(Effects.find(choose(model, 0), Effect.LoadDiscussions.class)
                .scope()
                .category()
                .isEmpty());
    }

    @Test
    void theCategoryPopupSaysWhyItIsEmptyAndClosesWithEsc() {
        AppModel model = onTab();
        Effect.LoadDiscussionCategories load =
                assertInstanceOf(Effect.LoadDiscussionCategories.class, model.update(Command.RESET));
        assertTrue(frame(model).contains("Asking GitHub for the categories"));
        assertSame(Effect.NONE, model.update(Command.OPEN));
        model.discussions().onCategoriesFailure(load.requestId(), "offline");
        assertTrue(frame(model).contains("Cannot read the categories: offline"));
        assertEquals("close", escLabel(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(Section.DISCUSSIONS, model.state().open().work().section());
        model.discussions().onCategories(load.requestId(), CATEGORIES);
        assertTrue(model.state().repoPopup().isEmpty(), "a late answer opens nothing");
    }

    @Test
    void theOrderChangesAndTheCursorStaysOnItsDiscussion() {
        AppModel model = onTab();
        model.update(Command.MOVE_DOWN);
        sort(model, DiscussionSort.UPVOTES);
        // 90, 12, 25, 38 and 41 have 6, 5, 4, 3 and 6 upvotes
        assertEquals(List.of(41, 90, 12, 25, 38), numbers(model));
        assertEquals(12, tab(model).selected().orElseThrow().number());
        assertTrue(frame(model).contains("Discussions 5 · by most upvoted"));

        sort(model, DiscussionSort.COMMENTS);
        assertEquals(List.of(38, 25, 12, 41, 90), numbers(model));
        sort(model, DiscussionSort.TITLE);
        assertEquals(List.of(12, 41, 38, 90, 25), numbers(model));
        sort(model, DiscussionSort.CATEGORY);
        assertEquals(List.of(90, 38, 41, 12, 25), numbers(model));
        sort(model, DiscussionSort.LEAST_UPDATED);
        assertEquals(List.of(90, 41, 38, 25, 12), numbers(model));
        sort(model, DiscussionSort.UPDATED);
        assertEquals(List.of(90, 12, 25, 38, 41), numbers(model), "the pinned one is first again");
    }

    private static void sort(AppModel model, DiscussionSort order) {
        model.update(Command.SORT);
        assertEquals(
                DiscussionSort.values().length,
                model.state().sortMenu().orElseThrow().options().size());
        for (int step = 0; step < DiscussionSort.values().length; step++) {
            model.update(Command.MOVE_UP);
        }
        for (int step = 0; step < order.ordinal(); step++) {
            model.update(Command.MOVE_DOWN);
        }
        model.update(Command.OPEN);
    }

    @Test
    void hHidesNothingHere() {
        AppModel model = onTab();
        assertSame(Effect.NONE, model.update(Command.TOGGLE_STALE));
        assertEquals(5, tab(model).rows().size());
    }

    @Test
    void goldenFrames() throws IOException {
        AppModel popup = onTab();
        Effect.LoadDiscussionCategories load =
                assertInstanceOf(Effect.LoadDiscussionCategories.class, popup.update(Command.RESET));
        ScreensGoldenTest.assertGolden("discussion-categories-loading-80x24.txt", popup, 80, 24);
        popup.discussions().onCategories(load.requestId(), CATEGORIES);
        popup.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("discussion-categories-60x16.txt", popup, 60, 16);
        ScreensGoldenTest.assertGolden("discussion-categories-80x24.txt", popup, 80, 24);
        ScreensGoldenTest.assertGolden("discussion-categories-120x24.txt", popup, 120, 24);

        AppModel found = onPartOfTheList();
        Effect.SearchDiscussions search = search(found, "is:open discussion");
        found.discussions()
                .onFound(
                        search.requestId(),
                        page(List.of(in(discussion(700, "Found", QUESTIONS), "answered")), 1, ""),
                        1);
        ScreensGoldenTest.assertGolden("discussions-found-80x24.txt", found, 80, 24);
    }
}
