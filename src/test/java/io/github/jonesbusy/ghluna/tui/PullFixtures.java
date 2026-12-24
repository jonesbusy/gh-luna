package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Pull requests for the tests: the fields a screen reads, with the rest fixed. */
final class PullFixtures {

    static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    private PullFixtures() {}

    static PullRequest pull(
            WorkItem.State state, boolean draft, Optional<Boolean> mergeable, String mergeState, boolean adminAccess) {
        return new PullRequest(
                GH_LUNA,
                42,
                "Add the thing",
                "alice",
                state,
                draft,
                "main",
                "feature",
                "abc123",
                mergeable,
                mergeState,
                adminAccess,
                "https://github.com/octocat/gh-luna/pull/42");
    }

    /** The same pull request with auto-merge on, merging with {@code method} once its requirements pass. */
    static PullRequest autoMerging(PullRequest pull, MergeMethod method) {
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                pull.assignees(),
                pull.labels(),
                pull.body(),
                pull.labelColors(),
                Optional.of(method),
                pull.settings());
    }

    /** An open pull request that GitHub can merge: clean, not a draft. */
    static PullRequest clean() {
        return pull(WorkItem.State.OPEN, false, Optional.of(true), "clean", false);
    }

    static PullDetail detail(PullRequest pull) {
        return new PullDetail(pull, List.of(), List.of(), PullDetail.Checks.none());
    }

    static PullDetail withComments(PullRequest pull, List<Comment> comments, List<Review> reviews) {
        return new PullDetail(pull, reviews, comments, PullDetail.Checks.none());
    }

    static PullDetail withChecks(PullDetail detail, List<Check> checks, Optional<String> failure) {
        return new PullDetail(
                detail.pull(), detail.reviews(), detail.comments(), new PullDetail.Checks(checks, failure));
    }

    static Check check(String name, Check.Outcome outcome) {
        return new Check(name, outcome);
    }

    static Comment comment(String author, String body, String when) {
        return new Comment(author, Instant.parse(when), body, false);
    }

    static Review review(String author, String state) {
        return new Review(author, state, Instant.parse("2026-12-01T10:00:00Z"));
    }

    /** The id the pull request was opened under: its answers carry it. */
    static long openedPull(AppModel.Effect effect) {
        if (effect instanceof AppModel.Effect.LoadPull load) {
            return load.requestId();
        }
        if (effect instanceof AppModel.Effect.Batch batch) {
            return batch.effects().stream()
                    .filter(AppModel.Effect.LoadPull.class::isInstance)
                    .map(AppModel.Effect.LoadPull.class::cast)
                    .findFirst()
                    .orElseThrow()
                    .requestId();
        }
        throw new AssertionError("No pull request was read: " + effect);
    }

    /** A repository on its pull requests tab, with #42 opened and GitHub's answer for it. */
    static AppModel openPull(PullDetail detail) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Action.Command.TAB_PULLS);
        long pull = openedPull(model.update(Action.Command.OPEN));
        model.onPullDetail(pull, detail);
        return model;
    }

    /** #42 opened, with only the pull request itself answered: reviews, comments and checks still on their way. */
    static AppModel openingPull(PullRequest head) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Action.Command.TAB_PULLS);
        long pull = openedPull(model.update(Action.Command.OPEN));
        model.onPullHead(pull, head);
        return model;
    }

    /** #42 opened and every part answered, with {@code links} as the issues it closes. */
    static AppModel linkedPull(List<Linked> links) {
        AppModel model = openingPull(clean());
        long id = model.state().open().work().pull().orElseThrow().loading().get(PullScreen.Part.LINKED);
        model.onPullReviews(id, 42, List.of());
        model.onPullComments(id, 42, List.of());
        model.onPullChecks(id, 42, PullDetail.Checks.none());
        model.onPullLinked(id, 42, links);
        model.onPullEvents(id, 42, List.of());
        return model;
    }

    /** A linked issue or pull request of {@link #GH_LUNA}. */
    static Linked linked(WorkItem.Kind kind, int number, String title, WorkItem.State state) {
        String path = kind == WorkItem.Kind.ISSUE ? "/issues/" : "/pull/";
        return new Linked(kind, GH_LUNA, number, title, state, "https://github.com/octocat/gh-luna" + path + number);
    }

    /** {@link #clean()} with labels. */
    static PullRequest labelled(String... labels) {
        PullRequest pull = clean();
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                pull.assignees(),
                List.of(labels));
    }

    /** {@code pull} assigned to {@code logins}. */
    static PullRequest assigned(PullRequest pull, String... logins) {
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                List.of(logins),
                pull.labels());
    }

    /** {@link #clean()} with a description. */
    static PullRequest described(String body) {
        PullRequest pull = clean();
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                pull.assignees(),
                pull.labels(),
                body);
    }

    /** The pull request row as the pull requests tab lists it. */
    static WorkItem item(int number) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                GH_LUNA,
                number,
                "Add the thing",
                "alice",
                WorkItem.State.OPEN,
                false,
                Optional.of("feature"),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/pull/" + number);
    }
}
