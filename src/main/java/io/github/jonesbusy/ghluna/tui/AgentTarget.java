package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * What {@code :} asks a coding agent about on the screen on view. The key and its hint in the status bar both come from
 * {@link #on}, so the bar shows it exactly where it works.
 *
 * @param context names the item or the failed job, as {@link AgentPopup.Delegation#context} keeps it; empty for the
 *     repository
 * @param row the number of the item under the cursor of a list, which holds neither its description nor its diff; empty
 *     when what is asked about is open
 */
record AgentTarget(String context, OptionalInt row) {

    static Optional<Integer> cloudIssue(AppState state, int width) {
        OpenRepo open = state.open();
        if (state.screen() != Screen.REPOSITORY
                || open == null
                || covered(state, width)
                || state.overlaid()
                || open.proposed().isPresent()) {
            return Optional.empty();
        }
        RepoWork work = open.work();
        if (work.detail().isPresent()) {
            return work.issue()
                    .filter(issue -> issue.proposed().isEmpty()
                            && issue.head()
                                    .map(head -> head.state() == WorkItem.State.OPEN)
                                    .orElse(true))
                    .map(IssueScreen::number);
        }
        return work.pane()
                .filter(_ -> work.section() == Section.ISSUES
                        && work.bulk().proposed().isEmpty()
                        && !state.filtering())
                .flatMap(Pane::selected)
                .filter(item -> item.state() == WorkItem.State.OPEN)
                .map(WorkItem::number);
    }

    /** The issue {@link #cloudIssue} found in {@code open}, for an agent in the clone of a fork. */
    static AgentTarget issue(OpenRepo open, int number) {
        return new AgentTarget(
                IssueBrief.label(number),
                open.work().detail().isPresent() ? OptionalInt.empty() : OptionalInt.of(number));
    }

    /** Empty where there is nothing to ask about, without a clone, and under whatever takes the keys first. */
    static Optional<AgentTarget> on(AppState state, int width) {
        OpenRepo open = state.open();
        if (state.screen() != Screen.REPOSITORY || open == null || open.path().isEmpty() || covered(state, width)) {
            return Optional.empty();
        }
        Optional<JobBrief> job = JobBrief.shown(state);
        if (job.isPresent()) {
            return opened(job.get().label());
        }
        RepoWork work = open.work();
        if (state.detailPopup().orElse(null) instanceof PullPopup.Diff) {
            return work.pull().flatMap(pull -> opened(PullBrief.label(pull.number())));
        }
        if (state.overlaid() || open.proposed().isPresent()) {
            return Optional.empty();
        }
        if (work.detail().isPresent()) {
            return work.detail()
                    .filter(detail -> detail.proposed().isEmpty())
                    .flatMap(detail -> opened(
                            detail instanceof PullScreen
                                    ? PullBrief.label(detail.number())
                                    : IssueBrief.label(detail.number())));
        }
        return switch (work.section()) {
            case OVERVIEW -> opened("");
            case PULLS, ISSUES ->
                work.pane()
                        .filter(_ -> work.bulk().proposed().isEmpty() && !state.filtering())
                        .flatMap(Pane::selected)
                        .map(item -> new AgentTarget(
                                work.section() == Section.PULLS
                                        ? PullBrief.label(item.number())
                                        : IssueBrief.label(item.number()),
                                OptionalInt.of(item.number())));
            case ACTIONS, RELEASES, AGENTS, DISCUSSIONS -> Optional.empty();
        };
    }

    /**
     * The review thread under the cursor of a pull request's diff, or of one of its commits': {@code a} asks about it
     * alone, and is offered exactly where this is present.
     */
    static Optional<ReviewThread> thread(AppState state, int width) {
        OpenRepo open = state.open();
        if (state.screen() != Screen.REPOSITORY || open == null || open.path().isEmpty() || covered(state, width)) {
            return Optional.empty();
        }
        Optional<PullPopup.Diff> diff = switch (state.detailPopup().orElse(null)) {
            case PullPopup.Diff whole -> Optional.of(whole);
            case PullPopup.Commits commits -> commits.diff();
            case null, default -> Optional.empty();
        };
        return diff.filter(_ -> open.work().pull().flatMap(PullScreen::head).isPresent())
                .filter(shown -> shown.files().isPresent() && !proposing(shown))
                .flatMap(shown ->
                        AppModel.threadAt(shown, DiffText.layout(shown, AppView.readerTextWidth(width), true)));
    }

    private static boolean proposing(PullPopup.Diff diff) {
        return diff.threads()
                        .filter(threads -> threads.deletion().isPresent()
                                || threads.resolution().isPresent())
                        .isPresent()
                || diff.viewed().flatMap(PullPopup.Viewed::toggle).isPresent();
    }

    private static Optional<AgentTarget> opened(String context) {
        return Optional.of(new AgentTarget(context, OptionalInt.empty()));
    }

    /** Whether something is over the screen and its popup: a job's log and a diff are popups {@code :} works in. */
    private static boolean covered(AppState state, int width) {
        return state.helpVisible()
                || state.doctor().isPresent()
                || state.quitAsked()
                || state.repoAction().isPresent()
                || state.upstream().isPresent()
                || state.sortMenu().isPresent()
                || state.reader().isPresent()
                || TextLinks.shown(state, width).isPresent();
    }
}
