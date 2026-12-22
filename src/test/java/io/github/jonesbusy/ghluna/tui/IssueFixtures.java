package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Issues for the tests: the fields a screen reads, with the rest fixed. */
final class IssueFixtures {

    private IssueFixtures() {}

    static Issue issue(WorkItem.State state, String reason, List<String> assignees, List<String> labels, String body) {
        return new Issue(
                PullFixtures.GH_LUNA,
                7,
                "Crash on start",
                "bob",
                state,
                reason,
                Instant.parse("2026-12-10T13:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/7",
                assignees,
                labels,
                body);
    }

    static Issue open() {
        return issue(WorkItem.State.OPEN, "", List.of(), List.of("bug"), "It crashes **every** time.");
    }

    /** The issue row as the issues tab lists it. */
    static WorkItem item() {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                7,
                "Crash on start",
                "bob",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of("bug"),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/7");
    }

    /** A repository on its issues tab, with #7 opened: returns the model and the request it sent. */
    static AppModel opening() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of(item())));
        model.update(Action.Command.TAB_ISSUES);
        model.update(Action.Command.OPEN);
        return model;
    }

    /** The request the open issue waits for: answers must carry it. */
    static long request(AppModel model) {
        return model.state().open().work().issue().orElseThrow().loading().get(IssueScreen.Part.HEAD);
    }

    /** #7 opened and every part answered, with {@code links} as the pull requests that close it. */
    static AppModel linkedIssue(List<Linked> links) {
        AppModel model = opening();
        long id = request(model);
        model.onIssueHead(id, open());
        model.onIssueComments(id, 7, List.of());
        model.onIssueLinked(id, 7, links);
        model.onIssueEvents(id, 7, List.of());
        return model;
    }

    /** #7 opened, with GitHub's answer for the issue and its comments. */
    static AppModel opened(Issue issue, List<Comment> comments) {
        AppModel model = opening();
        long id = request(model);
        model.onIssueHead(id, issue);
        model.onIssueComments(id, 7, comments);
        model.onIssueLinked(id, 7, List.of());
        model.onIssueEvents(id, 7, List.of());
        return model;
    }
}
