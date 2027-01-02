package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.KeyModifiers;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class KeyMapTest {
    @Test
    void repositoryShortcutNeedsASelectedRow() {
        var hints = KeyMap.feedHints(false, false, false);
        assertEquals(hints, KeyMap.withRepository(hints, false));
        assertTrue(KeyMap.withRepository(hints, true).contains(new KeyMap.Hint("g", "repository")));
    }

    @Test
    void jobLogsOfferFindAndGiveEscapeBackAfterClearing() {
        AppModel model = ActionsTest.onLog();
        var before = AppView.hintsFor(model.state());
        assertTrue(before.contains(new KeyMap.Hint("/", "find")));
        model.update(KeyMap.actionFor(KeyEvent.ofChar('/'), KeyMap.Mode.BROWSE));
        assertEquals(KeyMap.FIND_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(before, AppView.hintsFor(model.state()));
    }

    @Test
    void scopeProfile() {
        assertTrue(KeyMap.CONTEXT_HINTS.contains(new KeyMap.Hint("tab", "profile")));
    }

    @Test
    void onlyRemovableAnswersOfferDelete() {
        KeyMap.Hint remove = new KeyMap.Hint("del", "remove");
        assertTrue(KeyMap.agentEndedHints(true, true, true, true).contains(remove));
        assertFalse(KeyMap.agentEndedHints(true, true, true, false).contains(remove));
    }

    @Test
    void steeringIsOfferedOnlyWhenTheTabCanTakeInput() {
        KeyMap.Hint steer = new KeyMap.Hint("R", "steer");
        assertTrue(KeyMap.agentTabHints(true).contains(steer));
        assertFalse(KeyMap.agentTabHints(false).contains(steer));
        assertTrue(KeyMap.agentsHints(true, true, true, false, "home", false, false)
                .contains(steer));
    }

    @Test
    void markedAgentsOfferCleanupEvenWhenTheCursorIsOnARunningAgent() {
        List<KeyMap.Hint> hints = KeyMap.agentsHints(true, true, true, true, "home", true, false);
        assertEquals(new KeyMap.Hint("del", "remove marked"), hints.getFirst());
        assertTrue(hints.contains(new KeyMap.Hint("ctrl+a", "mark ended")));
    }

    @Test
    void mapsKeysInBrowseMode() {
        assertEquals(Command.COPY_SHA, KeyMap.actionFor(KeyEvent.ofChar('y'), KeyMap.Mode.BROWSE));
        assertEquals(Command.WORKTREES, KeyMap.actionFor(KeyEvent.ofChar('Y'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MARK, KeyMap.actionFor(KeyEvent.ofChar(' '), KeyMap.Mode.BROWSE));
        assertEquals(Command.COPILOT, KeyMap.actionFor(KeyEvent.ofChar('g'), KeyMap.Mode.BROWSE));
        assertEquals(Command.EDIT_TITLE, KeyMap.actionFor(KeyEvent.ofChar('e'), KeyMap.Mode.BROWSE));
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.BROWSE));
        assertEquals(Command.EXIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.REFRESH, KeyMap.actionFor(KeyEvent.ofChar('r'), KeyMap.Mode.BROWSE));
        assertEquals(Command.TOGGLE_HELP, KeyMap.actionFor(KeyEvent.ofChar('?'), KeyMap.Mode.BROWSE));
        assertEquals(Command.DOCTOR, KeyMap.actionFor(KeyEvent.ofChar('!'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('!'), KeyMap.actionFor(KeyEvent.ofChar('!'), KeyMap.Mode.FILTER));
        // : asks a coding agent, and stays a colon in every field that takes text
        assertEquals(Command.AGENT, KeyMap.actionFor(KeyEvent.ofChar(':'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type(':'), KeyMap.actionFor(KeyEvent.ofChar(':'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type(':'), KeyMap.actionFor(KeyEvent.ofChar(':'), KeyMap.Mode.EDIT));
        assertEquals(new Action.Type(':'), KeyMap.actionFor(KeyEvent.ofChar(':'), KeyMap.Mode.CONTEXT));
        // ; opens the agents screen, and is typed in every field that takes text
        assertEquals(Command.SHOW_AGENTS, KeyMap.actionFor(KeyEvent.ofChar(';'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type(';'), KeyMap.actionFor(KeyEvent.ofChar(';'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type(';'), KeyMap.actionFor(KeyEvent.ofChar(';'), KeyMap.Mode.EDIT));
        assertEquals(Command.SECURITY, KeyMap.actionFor(KeyEvent.ofChar('$'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('$'), KeyMap.actionFor(KeyEvent.ofChar('$'), KeyMap.Mode.FILTER));
        // x closes a pull request or an issue, and dismisses an alert in the security popup; its comment takes it as
        // text
        assertEquals(Command.CLOSE, KeyMap.actionFor(KeyEvent.ofChar('x'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('x'), KeyMap.actionFor(KeyEvent.ofChar('x'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('['), KeyMap.actionFor(KeyEvent.ofChar('['), KeyMap.Mode.FILTER));
        assertEquals(Command.SHOW_PICKER, KeyMap.actionFor(KeyEvent.ofChar('p'), KeyMap.Mode.BROWSE));
        assertEquals(Command.PUSH, KeyMap.actionFor(KeyEvent.ofChar('P'), KeyMap.Mode.BROWSE));
        assertEquals(Command.START_FILTER, KeyMap.actionFor(KeyEvent.ofChar('/'), KeyMap.Mode.BROWSE));
        assertEquals(Command.UPSTREAM, KeyMap.actionFor(KeyEvent.ofChar('f'), KeyMap.Mode.BROWSE));
        assertEquals(Command.ASSIGN, KeyMap.actionFor(KeyEvent.ofChar('i'), KeyMap.Mode.BROWSE));
        assertEquals(Command.ASSIGNEES, KeyMap.actionFor(KeyEvent.ofChar('I'), KeyMap.Mode.BROWSE));
        assertEquals(Command.REVIEWERS, KeyMap.actionFor(KeyEvent.ofChar('Q'), KeyMap.Mode.BROWSE));
        assertEquals(Command.FORKS, KeyMap.actionFor(KeyEvent.ofChar('F'), KeyMap.Mode.BROWSE));
        assertEquals(Command.FORK, KeyMap.actionFor(KeyEvent.ofChar('n'), KeyMap.Mode.BROWSE));
        assertEquals(Command.SHOW_INBOX, KeyMap.actionFor(KeyEvent.ofChar('N'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofChar('j'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofChar('k'), KeyMap.Mode.BROWSE));
        assertEquals(Command.LINKED, KeyMap.actionFor(KeyEvent.ofChar('J'), KeyMap.Mode.BROWSE));
        assertEquals(Command.AUTHOR, KeyMap.actionFor(KeyEvent.ofChar('@'), KeyMap.Mode.BROWSE));
        assertEquals(Command.NEXT_LINK, KeyMap.actionFor(KeyEvent.ofChar(']'), KeyMap.Mode.BROWSE));
        assertEquals(Command.PREVIOUS_LINK, KeyMap.actionFor(KeyEvent.ofChar('['), KeyMap.Mode.BROWSE));
        assertEquals(Command.RELATIONS, KeyMap.actionFor(KeyEvent.ofChar('K'), KeyMap.Mode.BROWSE));
        assertEquals(Command.DELETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DELETE), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DOWN), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.UP), KeyMap.Mode.BROWSE));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.BROWSE));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), KeyMap.Mode.BROWSE));
    }

    @Test
    void capitalRRepliesAndCComments() {
        assertEquals(Command.REPLY, KeyMap.actionFor(KeyEvent.ofChar('R'), KeyMap.Mode.BROWSE));
        assertEquals(Command.CHANGE_SCOPE, KeyMap.actionFor(KeyEvent.ofChar('c'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('R'), KeyMap.actionFor(KeyEvent.ofChar('R'), KeyMap.Mode.EDIT));
    }

    @Test
    void theRerunChoicesOfferEnterOnceTheJobsAreReadAndSayWhereEscGoes() {
        assertEquals(
                List.of(
                        new KeyMap.Hint("enter", "choose"),
                        new KeyMap.Hint("↑↓", "move"),
                        new KeyMap.Hint("o", "browser"),
                        new KeyMap.Hint("esc", "back"),
                        new KeyMap.Hint("q", "quit")),
                KeyMap.rerunHints(true, false));
        assertEquals(
                List.of(new KeyMap.Hint("o", "browser"), new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit")),
                KeyMap.rerunHints(false, true));
    }

    @Test
    void commentAndReplyAreOfferedOnlyWhenAccepted() {
        List<String> keys = KeyMap.pullHints(KeyMap.Offers.NONE, false, true, true, true).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(keys.containsAll(List.of("c", "R")));
        List<String> loading = KeyMap.issueHints(KeyMap.Offers.NONE, false, false, false, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertFalse(loading.contains("c"));
        assertFalse(loading.contains("R"));
    }

    @Test
    void approveAndMergeAreTheLettersAOrM() {
        assertEquals(Command.APPROVE, KeyMap.actionFor(KeyEvent.ofChar('a'), KeyMap.Mode.BROWSE));
        // Shift+a withdraws the approval a gave
        assertEquals(Command.WITHDRAW_REVIEW, KeyMap.actionFor(KeyEvent.ofChar('A'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MERGE, KeyMap.actionFor(KeyEvent.ofChar('m'), KeyMap.Mode.BROWSE));
        // While filtering, the same letter is typed text, not a pull request command
        assertEquals(new Action.Type('a'), KeyMap.actionFor(KeyEvent.ofChar('a'), KeyMap.Mode.FILTER));
    }

    @Test
    void ctrlVPastesTheClipboardWhereTextIsTypedOnly() {
        KeyEvent ctrlV = KeyEvent.ofChar('v', KeyModifiers.CTRL);
        assertEquals(Command.PASTE, KeyMap.actionFor(ctrlV, KeyMap.Mode.EDIT));
        assertEquals(Command.PASTE, KeyMap.actionFor(ctrlV, KeyMap.Mode.FILTER));
        assertEquals(Command.PASTE, KeyMap.actionFor(ctrlV, KeyMap.Mode.CONTEXT));
        assertEquals(Command.NONE, KeyMap.actionFor(ctrlV, KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('v'), KeyMap.actionFor(KeyEvent.ofChar('v'), KeyMap.Mode.EDIT));
    }

    @Test
    void hTogglesStaleItemsAndIsTypedWhileFiltering() {
        assertEquals(Command.TOGGLE_STALE, KeyMap.actionFor(KeyEvent.ofChar('h'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('h'), KeyMap.actionFor(KeyEvent.ofChar('h'), KeyMap.Mode.FILTER));
    }

    @Test
    void gAsksCopilotForAReviewAndIsTypedInAnEditor() {
        assertEquals(Command.LOCK, KeyMap.actionFor(KeyEvent.ofChar('z'), KeyMap.Mode.BROWSE));
        assertEquals(Command.LOCK, KeyMap.actionFor(KeyEvent.ofChar('Z'), KeyMap.Mode.BROWSE));
        assertEquals(Command.COPILOT, KeyMap.actionFor(KeyEvent.ofChar('g'), KeyMap.Mode.BROWSE));
        assertEquals(Command.COPILOT, KeyMap.actionFor(KeyEvent.ofChar('G'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('g'), KeyMap.actionFor(KeyEvent.ofChar('g'), KeyMap.Mode.EDIT));
    }

    @Test
    void tTogglesTheDraftAndIsTypedInAnEditor() {
        assertEquals(Command.DRAFT, KeyMap.actionFor(KeyEvent.ofChar('t'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('t'), KeyMap.actionFor(KeyEvent.ofChar('t'), KeyMap.Mode.EDIT));
    }

    @Test
    void shiftTListsTheTagsAndIsTypedInAFilter() {
        assertEquals(Command.TAGS, KeyMap.actionFor(KeyEvent.ofChar('T'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('T'), KeyMap.actionFor(KeyEvent.ofChar('T'), KeyMap.Mode.FILTER));
    }

    @Test
    void theDraftHintNamesWhatTWouldDo() {
        assertTrue(labels(Optional.of(PullOperation.MARK_READY)).contains("ready"));
        assertTrue(labels(Optional.of(PullOperation.CONVERT_TO_DRAFT)).contains("draft"));
        List<String> none = labels(Optional.empty());
        assertFalse(none.contains("ready") || none.contains("draft"));
    }

    private static List<String> labels(Optional<PullOperation> draft) {
        return KeyMap.pullHints(KeyMap.Offers.NONE, false, false, true, false, false, false, draft).stream()
                .map(KeyMap.Hint::label)
                .toList();
    }

    @Test
    void capitalHManagesACommentAndIsTypedInAnEditor() {
        assertEquals(Command.MODERATE, KeyMap.actionFor(KeyEvent.ofChar('H'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('H'), KeyMap.actionFor(KeyEvent.ofChar('H'), KeyMap.Mode.EDIT));
    }

    @Test
    void plusReactsAndIsTypedInAnEditor() {
        assertEquals(Command.REACT, KeyMap.actionFor(KeyEvent.ofChar('+'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('+'), KeyMap.actionFor(KeyEvent.ofChar('+'), KeyMap.Mode.EDIT));
    }

    @Test
    void theReactHintNeedsARowAndTheItem() {
        assertTrue(KeyMap.pullHints(KeyMap.Offers.NONE, false, true, true).contains(new KeyMap.Hint("+", "react")));
        assertFalse(KeyMap.pullHints(KeyMap.Offers.NONE, false, false, true).contains(new KeyMap.Hint("+", "react")));
        assertFalse(KeyMap.issueHints(KeyMap.Offers.NONE, false, true, false).contains(new KeyMap.Hint("+", "react")));
    }

    @Test
    void theManageHintShowsOnlyOnAComment() {
        List<String> onComment = KeyMap.pullHints(KeyMap.Offers.NONE, false, true, true, true, true).stream()
                .map(KeyMap.Hint::key)
                .toList();
        List<String> onDescription = KeyMap.pullHints(KeyMap.Offers.NONE, false, true, true, true, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(onComment.contains("H"), onComment.toString());
        assertFalse(onDescription.contains("H"), onDescription.toString());
    }

    @Test
    void theHintOffersWhatHWouldDoNow() {
        List<String> hiding = KeyMap.dashboardHints(false, false, false, true).stream()
                .map(KeyMap.Hint::label)
                .toList();
        List<String> showing = KeyMap.dashboardHints(false, false, false, false).stream()
                .map(KeyMap.Hint::label)
                .toList();
        assertTrue(hiding.contains("show stale"), hiding.toString());
        assertTrue(showing.contains("hide stale"), showing.toString());
        assertTrue(hiding.contains("filter"), hiding.toString());
    }

    @Test
    void assignIsIAndUnassignSharesUWithUpdate() {
        assertEquals(Command.ASSIGN, KeyMap.actionFor(KeyEvent.ofChar('i'), KeyMap.Mode.BROWSE));
        assertEquals(Command.UPDATE, KeyMap.actionFor(KeyEvent.ofChar('u'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('i'), KeyMap.actionFor(KeyEvent.ofChar('i'), KeyMap.Mode.FILTER));
    }

    @Test
    void theDashboardOffersUnassignOnTheAssignedTileAndAssignElsewhere() {
        List<String> elsewhere = KeyMap.dashboardHints(false, false, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(elsewhere.contains("i"));
        assertFalse(elsewhere.contains("u"));

        List<String> assigned = KeyMap.dashboardHints(false, false, true).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(assigned.contains("u"));
        assertFalse(assigned.contains("i"));

        List<String> marked = KeyMap.dashboardHints(true, false, true).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(marked.containsAll(List.of("i", "u")));
    }

    @Test
    void oOpensTheSelectedItemOnlyWhileBrowsing() {
        assertEquals(Command.OPEN_BROWSER, KeyMap.actionFor(KeyEvent.ofChar('o'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('o'), KeyMap.actionFor(KeyEvent.ofChar('o'), KeyMap.Mode.FILTER));
    }

    @Test
    void spaceMarksAPullRequestOnlyWhileBrowsing() {
        assertEquals(Command.MARK, KeyMap.actionFor(KeyEvent.ofChar(' '), KeyMap.Mode.BROWSE));
        // In the filter a space is part of the text typed
        assertEquals(new Action.Type(' '), KeyMap.actionFor(KeyEvent.ofChar(' '), KeyMap.Mode.FILTER));
    }

    @Test
    void theDashboardOffersApproveAndMergeOnTheCursorOrTheMarks() {
        List<String> unmarked = KeyMap.dashboardHints(false, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(unmarked.containsAll(List.of("space", "a", "m")), unmarked.toString());

        List<String> marked = KeyMap.dashboardHints(true, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(marked.containsAll(List.of("a", "m", "esc")));
        assertEquals(KeyMap.CONFIRM_HINTS, KeyMap.dashboardHints(true, true));
    }

    @Test
    void aProposedIssueCloseOffersTheOtherReason() {
        assertEquals(
                List.of("enter", "x", "esc", "q"),
                KeyMap.confirmHints(PullOperation.CLOSE, true).stream()
                        .map(KeyMap.Hint::key)
                        .toList());
        assertEquals(
                "not planned",
                KeyMap.confirmHints(PullOperation.CLOSE, true).get(1).label());
        assertEquals(
                "completed",
                KeyMap.confirmHints(PullOperation.CLOSE_NOT_PLANNED, true)
                        .get(1)
                        .label());
        assertEquals(KeyMap.CONFIRM_HINTS, KeyMap.confirmHints(PullOperation.CLOSE, false));
        assertEquals(KeyMap.CONFIRM_HINTS, KeyMap.confirmHints(PullOperation.ASSIGN, true));
    }

    @Test
    void theIssuesTabOffersMarkingCloseAndAssignment() {
        List<String> keys =
                KeyMap.repositoryTabHints(Section.ISSUES, Optional.empty(), false, false, "dashboard").stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        assertTrue(keys.containsAll(List.of("n", "space", "x", "i u")), keys.toString());
    }

    @Test
    void tChangesTheDraftStateFromThePullRequestListsButNotTheIssuesTab() {
        List<String> pulls =
                KeyMap.repositoryTabHints(Section.PULLS, Optional.empty(), false, false, "dashboard").stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        List<String> issues =
                KeyMap.repositoryTabHints(Section.ISSUES, Optional.empty(), false, false, "dashboard").stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        List<String> dashboard = KeyMap.dashboardHints(false, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(pulls.contains("t"), pulls.toString());
        assertFalse(issues.contains("t"), issues.toString());
        assertTrue(dashboard.contains("t"), dashboard.toString());
    }

    @Test
    void nOffersANewPullOnThePullRequestsTab() {
        assertEquals(Command.FORK, KeyMap.actionFor(KeyEvent.ofChar('n'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('n'), KeyMap.actionFor(KeyEvent.ofChar('n'), KeyMap.Mode.EDIT));
        assertTrue(KeyMap.repositoryTabHints(Section.PULLS, Optional.empty(), false, false, "dashboard")
                .contains(new KeyMap.Hint("n", "new pull request")));
    }

    @Test
    void theOverviewWithFilesOffersTheReadmeAndTheLaidOutReadmeHasNoColumns() {
        List<KeyMap.Hint> overview = KeyMap.repositoryTabHints(
                Section.OVERVIEW,
                Optional.empty(),
                false,
                false,
                "dashboard",
                true,
                false,
                true,
                false,
                false,
                false,
                Optional.empty(),
                false);
        List<KeyMap.Hint> wide = KeyMap.withReadme(overview);
        assertEquals(new KeyMap.Hint("r", "refresh"), wide.get(wide.indexOf(new KeyMap.Hint("R", "readme")) + 1));
        assertFalse(KeyMap.fileHints(true).stream().anyMatch(hint -> hint.key().equals("←→")));
        assertTrue(KeyMap.fileHints(false).contains(new KeyMap.Hint("e", "edit")));
        assertTrue(KeyMap.fileHints(true).contains(new KeyMap.Hint("e", "edit")));
    }

    @Test
    void thePullRequestsTabOffersApproveMergeAndCloseOnTheCursorOrTheMarks() {
        List<KeyMap.Hint> bare = KeyMap.repositoryTabHints(
                Section.PULLS,
                Optional.empty(),
                false,
                false,
                "dashboard",
                true,
                false,
                false,
                false,
                false,
                false,
                Optional.empty(),
                false);
        assertTrue(bare.stream().map(KeyMap.Hint::key).toList().contains("a m x"));
        assertEquals(new KeyMap.Hint("esc", "back to dashboard"), bare.get(1));

        List<KeyMap.Hint> marked = KeyMap.repositoryTabHints(
                Section.PULLS,
                Optional.empty(),
                false,
                false,
                "dashboard",
                true,
                false,
                false,
                false,
                false,
                false,
                Optional.empty(),
                true);
        assertEquals(new KeyMap.Hint("esc", "clear"), marked.get(1));
    }

    @Test
    void pullHintsOnlyOfferWhatWouldBeAccepted() {
        List<String> none = KeyMap.pullHints(KeyMap.Offers.NONE, false, false, false).stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertFalse(none.contains("a"));
        assertFalse(none.contains("m"));
        assertTrue(none.contains("esc"));
        assertTrue(none.contains("?") && none.contains("q"));

        List<String> both = KeyMap.pullHints(
                        new KeyMap.Offers(true, Optional.of(PullOperation.ADMIN_MERGE), false, false, false),
                        false,
                        false,
                        false)
                .stream()
                .map(KeyMap.Hint::label)
                .toList();
        assertTrue(both.contains("approve"));
        assertTrue(both.contains("admin merge"));
    }

    @Test
    void tabMovesAlongTheTabsOnlyWhileBrowsing() {
        assertEquals(Command.NEXT_TAB, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.BROWSE));
        assertEquals(
                Command.PREVIOUS_TAB,
                KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB, KeyModifiers.SHIFT), KeyMap.Mode.BROWSE));
        // A filter or the login field must not lose the keyboard to a stray Tab: in a filter it completes a qualifier
        assertEquals(Command.COMPLETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.FILTER));
        assertEquals(
                Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB, KeyModifiers.SHIFT), KeyMap.Mode.FILTER));
        // Where a name or a phrase is typed, Tab is the popup's own: the fork deletion includes or skips blocked forks
        assertEquals(Command.COMPLETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.CONTEXT));
        assertEquals(
                Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB, KeyModifiers.SHIFT), KeyMap.Mode.CONTEXT));
        // In an editor, Tab moves between its fields: the new issue's title and description
        assertEquals(Command.NEXT_TAB, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.EDIT));
        assertEquals(
                Command.PREVIOUS_TAB,
                KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB, KeyModifiers.SHIFT), KeyMap.Mode.EDIT));
    }

    @Test
    void theAppBindingsLeaveTabToTheKeyMap() {
        // Bound to focus moves, TamboUI swallows Tab before the app's handler runs
        KeyEvent tab = KeyEvent.ofKey(KeyCode.TAB, GhLunaApp.BINDINGS);
        KeyEvent shiftTab = KeyEvent.ofKey(KeyCode.TAB, KeyModifiers.SHIFT, GhLunaApp.BINDINGS);
        assertFalse(tab.isFocusNext());
        assertFalse(shiftTab.isFocusPrevious());
        assertEquals(Command.NEXT_TAB, KeyMap.actionFor(tab, KeyMap.Mode.BROWSE));
        assertEquals(Command.PREVIOUS_TAB, KeyMap.actionFor(shiftTab, KeyMap.Mode.BROWSE));
    }

    @Test
    void ignoresOtherKeysAndModifiedLetters() {
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('~'), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('r', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.BROWSE));
    }

    @Test
    void typesIntoTheFilterInsteadOfRunningCommands() {
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('r'), KeyMap.actionFor(KeyEvent.ofChar('r'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('/'), KeyMap.actionFor(KeyEvent.ofChar('/'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('é'), KeyMap.actionFor(KeyEvent.ofChar('é'), KeyMap.Mode.FILTER));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.FILTER));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.FILTER));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), KeyMap.Mode.FILTER));
        assertEquals(Command.EXIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), KeyMap.Mode.FILTER));
        // The branch picker marks every branch shown with Ctrl+A: a while typing is still a letter
        assertEquals(Command.MARK_ALL, KeyMap.actionFor(KeyEvent.ofChar('a', KeyModifiers.CTRL), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('a'), KeyMap.actionFor(KeyEvent.ofChar('a'), KeyMap.Mode.FILTER));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('a', KeyModifiers.CTRL), KeyMap.Mode.CONTEXT));
    }

    @Test
    void namedKeysAreNeverTyped() {
        assertEquals(Command.COMPLETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.FILTER));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.F1), KeyMap.Mode.FILTER));
    }

    @Test
    void theSettingsKeyIsInTheHelpAndTypedAsText() {
        assertEquals(Command.SETTINGS, KeyMap.actionFor(KeyEvent.ofChar(','), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type(','), KeyMap.actionFor(KeyEvent.ofChar(','), KeyMap.Mode.EDIT));
        assertEquals(
                List.of(","),
                KeyMap.matching("settings").stream()
                        .flatMap(section -> section.hints().stream())
                        .map(KeyMap.Hint::key)
                        .toList());
    }

    @Test
    void theTopicsKeyIsInTheHelpAndNotInTheBar() {
        assertEquals(Command.EDIT_LABELS, KeyMap.actionFor(KeyEvent.ofChar('L'), KeyMap.Mode.BROWSE));
        assertTrue(KeyMap.repositoryTabHints(Section.OVERVIEW, Optional.empty(), false, false, "repos").stream()
                .noneMatch(hint -> hint.key().equals("L") || hint.label().equals("topics")));
        assertEquals(
                List.of("L"),
                KeyMap.matching("topics").stream()
                        .flatMap(section -> section.hints().stream())
                        .map(KeyMap.Hint::key)
                        .toList());
        assertEquals(
                List.of(
                        new KeyMap.Hint("enter", "add"),
                        new KeyMap.Hint("↑↓", "choose"),
                        new KeyMap.Hint("esc", "close")),
                KeyMap.topicHints(true, false));
        assertEquals(
                List.of(
                        new KeyMap.Hint("type", "a topic"),
                        new KeyMap.Hint("del", "remove"),
                        new KeyMap.Hint("↑↓", "choose"),
                        new KeyMap.Hint("esc", "close")),
                KeyMap.topicHints(false, true));
    }

    @Test
    void hintsMatchBindings() {
        for (KeyMap.Hint hint : KeyMap.PICKER_HINTS) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), KeyMap.Mode.BROWSE) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
        List<KeyMap.Hint> shown = new ArrayList<>(KeyMap.dashboardHints(true, false));
        shown.addAll(
                KeyMap.repositoryTabHints(Section.OVERVIEW, Optional.of(RepoOperation.UPDATE), true, true, "repos"));
        shown.addAll(KeyMap.repositoryTabHints(Section.PULLS, Optional.empty(), false, false, "repos"));
        for (KeyMap.Hint hint : shown) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), KeyMap.Mode.BROWSE) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
    }

    @Test
    void dashboardAndTabKeysAreBoundWhileBrowsingOnly() {
        assertEquals(Command.SHOW_DASHBOARD, KeyMap.actionFor(KeyEvent.ofChar('d'), KeyMap.Mode.BROWSE));
        assertEquals(Command.TAB_OVERVIEW, KeyMap.actionFor(KeyEvent.ofChar('1'), KeyMap.Mode.BROWSE));
        assertEquals(Command.TAB_PULLS, KeyMap.actionFor(KeyEvent.ofChar('2'), KeyMap.Mode.BROWSE));
        assertEquals(Command.TAB_ISSUES, KeyMap.actionFor(KeyEvent.ofChar('3'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('2'), KeyMap.actionFor(KeyEvent.ofChar('2'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('d'), KeyMap.actionFor(KeyEvent.ofChar('d'), KeyMap.Mode.CONTEXT));
    }

    @Test
    void contextModeTypesLettersIntoTheLoginField() {
        assertEquals(new Action.Type('j'), KeyMap.actionFor(KeyEvent.ofChar('j'), KeyMap.Mode.CONTEXT));
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.CONTEXT));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.CONTEXT));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.CONTEXT));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DOWN), KeyMap.Mode.CONTEXT));
    }

    @Test
    void pageKeysMoveTheListInBrowseAndFilterModes() {
        assertEquals(Command.PAGE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_UP), KeyMap.Mode.BROWSE));
        assertEquals(Command.PAGE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_DOWN), KeyMap.Mode.BROWSE));
        assertEquals(Command.HOME, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.HOME), KeyMap.Mode.BROWSE));
        assertEquals(Command.END, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.END), KeyMap.Mode.BROWSE));
        assertEquals(Command.PAGE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_DOWN), KeyMap.Mode.FILTER));
    }

    @Test
    void cChangesTheScopeOnlyWhileBrowsing() {
        assertEquals(Command.CHANGE_SCOPE, KeyMap.actionFor(KeyEvent.ofChar('c'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('c'), KeyMap.actionFor(KeyEvent.ofChar('c'), KeyMap.Mode.FILTER));
    }

    @Test
    void arrowsFoldAndUnfoldWhileBrowsingAndMoveTheCaretWhileTyping() {
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.BROWSE));
        assertEquals(Command.UNFOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.RIGHT), KeyMap.Mode.BROWSE));
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.FILTER));
        // The model moves the caret with them while a text is typed
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.CONTEXT));
        assertEquals(Command.UNFOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.RIGHT), KeyMap.Mode.CONTEXT));
        assertEquals(Command.DELETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DELETE), KeyMap.Mode.CONTEXT));
    }

    @Test
    void everyRepositoryActionHasItsOwnKeyAndEnterOnlyConfirms() {
        assertEquals(Command.SYNC_FORK, KeyMap.actionFor(KeyEvent.ofChar('s'), KeyMap.Mode.BROWSE));
        assertEquals(Command.SORT, KeyMap.actionFor(KeyEvent.ofChar('S'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('S'), KeyMap.actionFor(KeyEvent.ofChar('S'), KeyMap.Mode.FILTER));
        assertEquals(Command.UPDATE, KeyMap.actionFor(KeyEvent.ofChar('u'), KeyMap.Mode.BROWSE));
        // In the filter, u is text
        assertEquals(new Action.Type('u'), KeyMap.actionFor(KeyEvent.ofChar('u'), KeyMap.Mode.FILTER));
    }

    @Test
    void eLAndVEditTheTitleOrTheLabelsOrShowTheDiff() {
        assertEquals(Command.EDIT_TITLE, KeyMap.actionFor(KeyEvent.ofChar('e'), KeyMap.Mode.BROWSE));
        // Off the overview, the model edits the labels with either
        assertEquals(Command.HISTORY, KeyMap.actionFor(KeyEvent.ofChar('l'), KeyMap.Mode.BROWSE));
        assertEquals(Command.EDIT_LABELS, KeyMap.actionFor(KeyEvent.ofChar('L'), KeyMap.Mode.BROWSE));
        assertEquals(Command.VIEW_DIFF, KeyMap.actionFor(KeyEvent.ofChar('v'), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('V'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('e'), KeyMap.actionFor(KeyEvent.ofChar('e'), KeyMap.Mode.FILTER));
    }

    @Test
    void zEAndYOpenTheStashesRemotesAndWorktreesOfAClone() {
        assertEquals(Command.LOCK, KeyMap.actionFor(KeyEvent.ofChar('z'), KeyMap.Mode.BROWSE));
        // E is e wherever the remotes popup cannot open: the model tells them apart
        assertEquals(Command.REMOTES, KeyMap.actionFor(KeyEvent.ofChar('E'), KeyMap.Mode.BROWSE));
        assertEquals(Command.WORKTREES, KeyMap.actionFor(KeyEvent.ofChar('Y'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('E'), KeyMap.actionFor(KeyEvent.ofChar('E'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('Y'), KeyMap.actionFor(KeyEvent.ofChar('Y'), KeyMap.Mode.FILTER));
    }

    @Test
    void ctrlRListsTheSavedRepliesInAnEditorOnly() {
        KeyEvent ctrlR = KeyEvent.ofChar('r', KeyModifiers.CTRL);
        assertEquals(Command.SAVED_REPLIES, KeyMap.actionFor(ctrlR, KeyMap.Mode.EDIT));
        for (KeyMap.Mode mode : KeyMap.Mode.values()) {
            if (mode != KeyMap.Mode.EDIT) {
                assertEquals(Command.NONE, KeyMap.actionFor(ctrlR, mode), mode.name());
            }
        }
    }

    @Test
    void ctrlAMarksEveryRowWhileBrowsingAndIsTextInAnEditor() {
        KeyEvent ctrlA = KeyEvent.ofChar('a', KeyModifiers.CTRL);
        assertEquals(Command.MARK_ALL, KeyMap.actionFor(ctrlA, KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(ctrlA, KeyMap.Mode.EDIT));
    }

    @Test
    void theWorktreesHintsNameTheMarkedCount() {
        assertTrue(KeyMap.worktreeHints(true, false, 0, true).contains(new KeyMap.Hint("del", "remove")));
        assertTrue(KeyMap.worktreeHints(true, false, 0, true).contains(new KeyMap.Hint("space", "mark")));
        assertTrue(KeyMap.worktreeHints(true, false, 0, true).contains(new KeyMap.Hint("ctrl+a", "mark all")));
        assertTrue(KeyMap.worktreeHints(true, false, 3, true).contains(new KeyMap.Hint("del", "remove 3")));
        assertTrue(KeyMap.worktreeHints(true, false, 0, true).contains(new KeyMap.Hint("enter", "open")));
        assertFalse(KeyMap.worktreeHints(true, false, 0, false).contains(new KeyMap.Hint("enter", "open")));
        assertFalse(KeyMap.worktreeHints(false, false, 0, true).contains(new KeyMap.Hint("space", "mark")));
    }

    @Test
    void inTheEditorLettersAreTextAndTheArrowsMoveInIt() {
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.EDIT));
        assertEquals(new Action.Type(' '), KeyMap.actionFor(KeyEvent.ofChar(' '), KeyMap.Mode.EDIT));
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.EDIT));
        assertEquals(Command.UNFOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.RIGHT), KeyMap.Mode.EDIT));
        assertEquals(Command.HOME, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.HOME), KeyMap.Mode.EDIT));
        assertEquals(Command.END, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.END), KeyMap.Mode.EDIT));
        assertEquals(Command.DELETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DELETE), KeyMap.Mode.EDIT));
        // The branch picker types its filter, and Delete deletes the branch under the cursor
        assertEquals(Command.DELETE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DELETE), KeyMap.Mode.FILTER));
        assertEquals(Command.UPDATE, KeyMap.actionFor(KeyEvent.ofChar('u'), KeyMap.Mode.BROWSE));
        assertEquals(Command.UPDATE_DEFAULT, KeyMap.actionFor(KeyEvent.ofChar('U'), KeyMap.Mode.BROWSE));
        assertEquals(Command.BRANCHES, KeyMap.actionFor(KeyEvent.ofChar('b'), KeyMap.Mode.BROWSE));
        assertEquals(Command.PULL_BRANCH, KeyMap.actionFor(KeyEvent.ofChar('B'), KeyMap.Mode.BROWSE));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.EDIT));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.EDIT));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), KeyMap.Mode.EDIT));
        assertEquals(Command.EXIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), KeyMap.Mode.EDIT));
        // Tab moves between an editor's fields; an editor with one field ignores it, so it never leaves the editor
        assertEquals(Command.NEXT_TAB, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.EDIT));
    }

    @Test
    void thePullBarOffersDiffTitleAndLabelsOnceThePullRequestHasArrived() {
        List<String> keys =
                KeyMap.pullHints(new KeyMap.Offers(true, Optional.empty(), false, false, false), false, false, true)
                        .stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        assertTrue(keys.containsAll(List.of("v", "e", "l")), keys.toString());
        List<String> before =
                KeyMap.pullHints(new KeyMap.Offers(true, Optional.empty(), false, false, false), false, false, false)
                        .stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        assertFalse(before.contains("e"), before.toString());
    }

    @Test
    void theIssueBarNamesWhereEscGoesAndOffersOnlyWhatWouldBeAccepted() {
        assertTrue(KeyMap.issueHints(new KeyMap.Offers(false, Optional.empty(), true, false, false), false, true, true)
                .contains(new KeyMap.Hint("T", "transfer")));
        assertFalse(
                KeyMap.issueHints(KeyMap.Offers.NONE, false, true, true).contains(new KeyMap.Hint("T", "transfer")));
        List<String> keys =
                KeyMap.issueHints(new KeyMap.Offers(false, Optional.empty(), false, true, false), false, true, true)
                        .stream()
                        .map(KeyMap.Hint::key)
                        .toList();
        assertEquals("esc", keys.getFirst());
        assertTrue(keys.containsAll(List.of("i", "e", "l", "enter")), keys.toString());
        assertFalse(keys.contains("u"), keys.toString());
        assertFalse(keys.contains("v"), keys.toString());
        assertEquals(
                "back to dashboard",
                KeyMap.issueHints(KeyMap.Offers.NONE, true, false, false)
                        .getFirst()
                        .label());
    }

    @Test
    void bOpensTheBranchesAndIsTypedInAFilter() {
        assertEquals(Command.BRANCHES, KeyMap.actionFor(KeyEvent.ofChar('b'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('b'), KeyMap.actionFor(KeyEvent.ofChar('b'), KeyMap.Mode.FILTER));
    }

    @Test
    void ctrlSAndThePageKeysWorkInTheEditor() {
        assertEquals(Command.SAVE, KeyMap.actionFor(KeyEvent.ofChar('s', KeyModifiers.CTRL), KeyMap.Mode.EDIT));
        assertEquals(new Action.Type('s'), KeyMap.actionFor(KeyEvent.ofChar('s'), KeyMap.Mode.EDIT));
        assertEquals(Command.PAGE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_DOWN), KeyMap.Mode.EDIT));
        assertEquals(Command.PAGE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_UP), KeyMap.Mode.EDIT));
    }

    @Test
    void ctrlPPreviewsInTheEditorOnly() {
        assertEquals(Command.PREVIEW, KeyMap.actionFor(KeyEvent.ofChar('p', KeyModifiers.CTRL), KeyMap.Mode.EDIT));
        assertEquals(new Action.Type('p'), KeyMap.actionFor(KeyEvent.ofChar('p'), KeyMap.Mode.EDIT));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('p', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('p', KeyModifiers.CTRL), KeyMap.Mode.FILTER));
    }

    @Test
    void wResetsAndXDeletes() {
        assertEquals(Command.RESET, KeyMap.actionFor(KeyEvent.ofChar('w'), KeyMap.Mode.BROWSE));
        assertEquals(Command.CLOSE, KeyMap.actionFor(KeyEvent.ofChar('x'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('w'), KeyMap.actionFor(KeyEvent.ofChar('w'), KeyMap.Mode.EDIT));
    }

    @Test
    void asteriskStarsAndIsTextInTheFilter() {
        assertEquals(Command.STAR, KeyMap.actionFor(KeyEvent.ofChar('*'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('*'), KeyMap.actionFor(KeyEvent.ofChar('*'), KeyMap.Mode.FILTER));
        List<KeyMap.Hint> hints = KeyMap.withStar(List.of(new KeyMap.Hint("r", "refresh")), true);
        assertEquals(List.of(new KeyMap.Hint("*", "unstar"), new KeyMap.Hint("r", "refresh")), hints);
    }

    @Test
    void shiftWWatchesAndIsTextInAnEditor() {
        assertEquals(Command.WATCH, KeyMap.actionFor(KeyEvent.ofChar('W'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('W'), KeyMap.actionFor(KeyEvent.ofChar('W'), KeyMap.Mode.EDIT));
    }

    @Test
    void theOverviewBarOffersBranchAndResetOnlyWhenAccepted() {
        List<String> keys = KeyMap.repositoryTabHints(
                        Section.OVERVIEW,
                        Optional.empty(),
                        false,
                        false,
                        "repos",
                        true,
                        false,
                        true,
                        false,
                        true,
                        true,
                        Optional.of("delete fork"))
                .stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(keys.containsAll(List.of("b", "w", "x", "enter")), keys.toString());
        List<String> none = KeyMap.repositoryTabHints(
                        Section.OVERVIEW,
                        Optional.empty(),
                        false,
                        false,
                        "repos",
                        true,
                        false,
                        false,
                        false,
                        false,
                        false,
                        Optional.empty())
                .stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertFalse(none.contains("x"), none.toString());
        assertFalse(none.contains("w"), none.toString());
        assertFalse(none.contains("b"), none.toString());
    }

    @Test
    void fiveOpensTheReleasesAndCapitalOCopiesALink() {
        assertEquals(Command.TAB_RELEASES, KeyMap.actionFor(KeyEvent.ofChar('5'), KeyMap.Mode.BROWSE));
        assertEquals(Command.OPEN_BROWSER, KeyMap.actionFor(KeyEvent.ofChar('o'), KeyMap.Mode.BROWSE));
        assertEquals(Command.COPY_LINK, KeyMap.actionFor(KeyEvent.ofChar('O'), KeyMap.Mode.BROWSE));
        assertEquals(Command.COPY_SHA, KeyMap.actionFor(KeyEvent.ofChar('y'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('y'), KeyMap.actionFor(KeyEvent.ofChar('y'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('O'), KeyMap.actionFor(KeyEvent.ofChar('O'), KeyMap.Mode.FILTER));
    }

    @Test
    void capitalOFollowsOWhereverOOpensALink() {
        assertEquals(
                List.of(new KeyMap.Hint("o", "browser"), KeyMap.COPY_LINK_HINT, new KeyMap.Hint("q", "quit")),
                KeyMap.withCopyLink(List.of(new KeyMap.Hint("o", "browser"), new KeyMap.Hint("q", "quit"))));
        List<KeyMap.Hint> none = List.of(new KeyMap.Hint("q", "quit"));
        assertEquals(none, KeyMap.withCopyLink(none));
        List<KeyMap.Hint> offered = List.of(new KeyMap.Hint("O", "copy"), new KeyMap.Hint("o", "browser"));
        assertEquals(offered, KeyMap.withCopyLink(offered), "O is not offered twice");
    }

    @Test
    void discussionHelpListsFeedbackKeys() {
        assertTrue(KeyMap.SECTIONS.stream()
                .flatMap(section -> section.hints().stream())
                .anyMatch(hint -> hint.key().equals("+ u W")));
    }

    @Test
    void discussionLinksUseCapitalJ() {
        assertEquals(Command.LINKED, KeyMap.actionFor(KeyEvent.ofChar('J'), KeyMap.Mode.BROWSE));
        assertTrue(KeyMap.DISCUSSION_HINTS.contains(KeyMap.TEXT_LINKS_HINT));
    }

    @Test
    void sixOpensTheDiscussionsAndIsTextInAFilter() {
        assertEquals(Command.TAB_DISCUSSIONS, KeyMap.actionFor(KeyEvent.ofChar('6'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('6'), KeyMap.actionFor(KeyEvent.ofChar('6'), KeyMap.Mode.FILTER));
    }

    @Test
    void theReleasesTabOffersItsKeysBeforeRefresh() {
        List<String> keys = KeyMap.repositoryTabHints(Section.RELEASES, Optional.empty(), false, false, "home").stream()
                .map(KeyMap.Hint::key)
                .toList();
        assertTrue(keys.indexOf("O") < keys.indexOf("r"), keys.toString());
        assertTrue(keys.contains("/") && keys.contains("S") && keys.contains("o"), keys.toString());
        assertTrue(keys.contains("v"));
        assertEquals(Command.VIEW_DIFF, KeyMap.actionFor(KeyEvent.ofChar('v'), KeyMap.Mode.BROWSE));
        assertEquals("files", KeyMap.releaseHints(false).get(1).label());
        assertEquals("notes", KeyMap.releaseHints(true).get(1).label());
    }

    @Test
    void theInboxBarKeepsItsTriageKeysFirst() {
        List<KeyMap.Hint> hints = KeyMap.inboxHints(false, true, false, false);
        assertEquals(
                List.of("enter", "e", "I", "M"),
                hints.subList(0, 4).stream().map(KeyMap.Hint::key).toList());
        assertEquals("open", hints.getFirst().label());
        List<KeyMap.Hint> elsewhere = KeyMap.inboxHints(false, false, false, false);
        assertEquals("e", elsewhere.getFirst().key(), "Enter never opens the browser: the bar does not offer it");
        assertTrue(elsewhere.contains(new KeyMap.Hint("o", "browser")), elsewhere.toString());
        assertTrue(hints.contains(new KeyMap.Hint("ctrl+a", "mark all")), hints.toString());
        assertTrue(KeyMap.inboxHints(false, true, true, false).contains(new KeyMap.Hint("c", "show read")));
        assertTrue(KeyMap.inboxHints(true, true, false, true).contains(new KeyMap.Hint("esc", "clear")));
    }

    @Test
    void aThreadOpenedFromTheInboxGoesBackThere() {
        List<KeyMap.Hint> hints = KeyMap.backTo(
                "inbox", List.of(new KeyMap.Hint("esc", "back to dashboard"), new KeyMap.Hint("q", "quit")));
        assertEquals(List.of(new KeyMap.Hint("esc", "back to inbox"), new KeyMap.Hint("q", "quit")), hints);
    }

    @Test
    void helpMatchesEveryWordOfTheKeywordInTheKeyOrTheDescription() {
        List<KeyMap.Hint> all = KeyMap.SECTIONS.stream()
                .flatMap(section -> section.hints().stream())
                .toList();
        assertEquals(all.size(), KeyMap.hintCount(KeyMap.matching("")));
        assertEquals(all.size(), KeyMap.hintCount(KeyMap.matching("   ")));
        // Case is ignored, in the key and in the description
        assertEquals(KeyMap.hintCount(KeyMap.matching("tab")), KeyMap.hintCount(KeyMap.matching("TAB")));
        assertTrue(KeyMap.matching("ENTER").stream()
                .flatMap(section -> section.hints().stream())
                .anyMatch(hint -> hint.key().equals("enter")));
        // Every word must match: "review merge" leaves only the row that holds both
        List<KeyMap.Hint> both = KeyMap.matching("review merge").stream()
                .flatMap(section -> section.hints().stream())
                .toList();
        assertEquals(List.of(new KeyMap.Hint("a w m x t", "Approve, review, merge, close, draft; workflow")), both);
        assertEquals(0, KeyMap.hintCount(KeyMap.matching("no such shortcut")));
    }

    @Test
    void aSectionWithNoMatchingShortcutDisappears() {
        List<String> titles =
                KeyMap.matching("inbox").stream().map(KeyMap.HelpSection::title).toList();
        assertEquals(List.of("Move around", "Inbox and feed"), titles);
    }

    @Test
    void minusClosesEveryFolderAndIsTypedInAFilter() {
        assertEquals(Command.COLLAPSE_ALL, KeyMap.actionFor(KeyEvent.ofChar('-'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('-'), KeyMap.actionFor(KeyEvent.ofChar('-'), KeyMap.Mode.FILTER));
    }

    @Test
    void xCancelsARunAfterEnterOnTheTabAndInTheRunPopup() {
        assertEquals(Command.CLOSE, KeyMap.actionFor(KeyEvent.ofChar('x'), KeyMap.Mode.BROWSE));
        List<KeyMap.Hint> run = KeyMap.withCancelRun(KeyMap.RUN_HINTS);
        assertEquals(new KeyMap.Hint("x", "cancel"), run.get(run.indexOf(new KeyMap.Hint("enter", "steps")) + 1));
        List<KeyMap.Hint> steps = KeyMap.withCancelRun(KeyMap.RUN_STEP_HINTS);
        assertEquals(new KeyMap.Hint("x", "cancel"), steps.get(steps.indexOf(new KeyMap.Hint("enter", "log")) + 1));
        // x means nothing else on either screen: no other hint of theirs uses it
        assertTrue(KeyMap.RUN_HINTS.stream().noneMatch(hint -> hint.key().equals("x")));
        assertTrue(KeyMap.RUN_STEP_HINTS.stream().noneMatch(hint -> hint.key().equals("x")));
    }

    @Test
    void delegationKeys() {
        for (char key : new char[] {'b', 'p'}) {
            assertEquals(
                    Command.NONE, KeyMap.actionFor(KeyEvent.ofChar(key, KeyModifiers.CTRL), KeyMap.Mode.AGENT_EDIT));
        }
        for (KeyCode key : List.of(KeyCode.F2, KeyCode.F3, KeyCode.F4)) {
            assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(key), KeyMap.Mode.AGENT_EDIT));
        }
        assertEquals(Command.SAVE, KeyMap.actionFor(KeyEvent.ofChar('s', KeyModifiers.CTRL), KeyMap.Mode.AGENT_EDIT));
        assertEquals(Command.NEXT_TAB, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.AGENT_EDIT));
        assertEquals(
                Command.AGENT_MODEL, KeyMap.actionFor(KeyEvent.ofChar('o', KeyModifiers.CTRL), KeyMap.Mode.AGENT_EDIT));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('o', KeyModifiers.CTRL), KeyMap.Mode.EDIT));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('d', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.PREVIEW, KeyMap.actionFor(KeyEvent.ofChar('p', KeyModifiers.CTRL), KeyMap.Mode.EDIT));
    }

    @Test
    void escapeReturnsFromBaseToHeadThenCloses() {
        assertEquals(
                new KeyMap.Hint("esc", "back"), KeyMap.pullBranchHints(true).getLast());
        assertEquals(
                new KeyMap.Hint("esc", "close"), KeyMap.pullBranchHints(false).getLast());
    }
}
