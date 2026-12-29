package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A repository whose discussions are enabled, and the discussions it holds. */
final class DiscussionFixtures {

    static final DiscussionCategory QUESTIONS = new DiscussionCategory("C_qa", "Q&A", true);
    static final DiscussionCategory IDEAS = new DiscussionCategory("C_ideas", "Ideas", false);
    static final DiscussionCategory NEWS = new DiscussionCategory("C_news", "Announcements", false);

    private static final Instant NOW = TestClock.FIXED.instant();

    private DiscussionFixtures() {}

    static RepoInfo.Details enabled() {
        return new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main").withDiscussions(true);
    }

    /** The overview of a clone whose repository has discussions, none of them read. */
    static AppModel repository() {
        return CloneFixtures.insideAClone(CloneFixtures.clean(), enabled());
    }

    static Discussion discussion(int number, String title, DiscussionCategory category) {
        return new Discussion(
                "D_" + number,
                number,
                title,
                "https://github.com/octocat/gh-luna/discussions/" + number,
                "mona",
                category,
                false,
                false,
                false,
                false,
                number % 10,
                number % 7,
                List.of(),
                Map.of(),
                NOW.minus(Duration.ofDays(60)),
                NOW.minus(Duration.ofHours(number)));
    }

    /** {@code states} among closed, answered, locked and pinned. */
    static Discussion in(Discussion base, String... states) {
        List<String> all = List.of(states);
        return new Discussion(
                base.id(),
                base.number(),
                base.title(),
                base.url(),
                base.author(),
                base.category(),
                all.contains("closed"),
                all.contains("answered"),
                all.contains("locked"),
                all.contains("pinned"),
                base.comments(),
                base.upvotes(),
                base.labels(),
                base.labelColors(),
                base.createdAt(),
                base.updatedAt());
    }

    /** One of each state: pinned, unanswered, answered, open where nothing is answered, and locked. */
    static List<Discussion> discussions() {
        return List.of(
                in(discussion(90, "Welcome to the discussions", NEWS), "pinned"),
                discussion(12, "How do I open a pull request from another repository?", QUESTIONS),
                in(discussion(25, "Which token scopes does it need?", QUESTIONS), "answered"),
                discussion(38, "Show the milestones of an issue", IDEAS),
                in(discussion(41, "Roadmap for next year", IDEAS), "locked"));
    }

    static DiscussionClient.Listed page(List<Discussion> discussions, int total, String next) {
        return new DiscussionClient.Listed(
                discussions, total, Optional.of(next).filter(cursor -> !cursor.isEmpty()), false);
    }

    /** On the discussions tab, {@link #discussions()} read. */
    static AppModel onTab() {
        AppModel model = repository();
        Effect.LoadDiscussions load = Effects.find(model.update(Command.TAB_DISCUSSIONS), Effect.LoadDiscussions.class);
        model.discussions().onDiscussions(load.requestId(), page(discussions(), 5, ""), 1);
        return model;
    }

    static DiscussionsTab tab(AppModel model) {
        return model.state().open().work().discussions();
    }
}
