package io.github.jonesbusy.ghluna.tui;

import java.util.Optional;

/** User intents. Input maps to these; the model only sees actions, never raw keys. */
public sealed interface Action {

    enum Command implements Action {
        /** q: asks before quitting. */
        QUIT,
        /** Ctrl+C: quits at once, from any mode. */
        EXIT,
        REFRESH,
        TOGGLE_HELP,
        CLOSE_OVERLAY,
        MOVE_UP,
        MOVE_DOWN,
        PAGE_UP,
        PAGE_DOWN,
        HOME,
        END,
        FOLD,
        UNFOLD,
        UPDATE,
        UPDATE_DEFAULT,
        PULL_BRANCH,
        SYNC_FORK,
        APPROVE,
        WITHDRAW_REVIEW,
        MERGE,
        MARK,
        CLOSE,
        RESET,
        ASSIGN,
        /** I: the assignee picker on a pull request, an issue or the marked items; in the inbox, mark read as i. */
        ASSIGNEES,
        /** Q: the reviewer picker on a pull request, as GitHub's own Q; it quits as q everywhere else. */
        REVIEWERS,
        OPEN_BROWSER,
        UPSTREAM,
        FORKS,
        FORK,
        CHANGE_SCOPE,
        OPEN,
        START_FILTER,
        TOGGLE_STALE,
        SORT,
        COMPLETE,
        /** Ctrl+A: in the branch picker, the inbox and other lists with marks, marks every row shown, or unmarks them when all are marked. */
        MARK_ALL,
        /**
         * Ctrl+V: in an editor, a filter or a field typed, the system's clipboard, read and pasted as the terminal's own
         * paste would be.
         */
        PASTE,
        /** The middle button: in an editor, the primary selection of X11 or Wayland, pasted. */
        PASTE_SELECTION,
        BACKSPACE,
        DELETE,
        SAVE,
        /** Ctrl+P: in the comment composer, switches between the Markdown source and the laid-out comment. */
        PREVIEW,
        /** Ctrl+R: in a Markdown editor, the user's saved replies on GitHub, one of which Enter inserts. */
        SAVED_REPLIES,
        /** Opens the models of the coding agent a question is typed for. */
        AGENT_MODEL,
        EDIT_TITLE,
        /** L: on the overview, the topics; elsewhere, the labels. */
        EDIT_LABELS,
        /** l: on the overview, the commits of the default branch; elsewhere, the labels. */
        HISTORY,
        /** R: reply to the comment under the cursor on a pull request or an issue; the README on the overview. */
        REPLY,
        /** H: hide, unhide or delete the comment under the cursor on a pull request or an issue; h elsewhere. */
        MODERATE,
        /** +: the reaction popup on the description or the comment under the cursor of a pull request or an issue. */
        REACT,
        /** z: on a pull request or an issue, lock its conversation for a reason, or unlock it; the stashes of a clone. */
        LOCK,
        /**
         * W: on a pull request or an issue, subscribe to it or unsubscribe; elsewhere in a repository, the watch popup
         * that chooses which notifications its activity sends.
         */
        WATCH,
        /** $: the security alerts of the repository, from any of its tabs. */
        SECURITY,
        /** *: stars the repository on its overview, or unstars it. */
        STAR,
        /** g: the Copilot popup on a pull request, to ask Copilot for a review; on the overview, search the files; in a history, the graph. */
        COPILOT,
        /** -: on the overview, close every folder of the file tree. */
        COLLAPSE_ALL,
        /** t: on a pull request, mark a draft ready for review, or convert it back to a draft. */
        DRAFT,
        /** T: on the overview, the tags of the repository, to create one or push it in a clone; t elsewhere. */
        TAGS,
        VIEW_DIFF,
        /** J: on a pull request, the issues it closes; on an issue, the pull requests that close it. */
        LINKED,
        /** The key @: the profile of who wrote the description, the comment or the reply under the cursor, or in the reader. */
        AUTHOR,
        /** K: on an issue, its parent, sub-issues and dependencies; on a pull request, the issues it closes. */
        RELATIONS,
        /** C: every check of a pull request's head commit, and the log of a GitHub Actions job among them. */
        CHECKS,
        /** P: pushes the clone's branch on the overview; the repository list elsewhere, as p. */
        PUSH,
        /** E: the remotes of a clone on its overview; e elsewhere. */
        REMOTES,
        /** Y: the worktrees of a clone on its overview. */
        WORKTREES,
        /** b: the branch picker on the overview; on a pull request, the popup that updates its branch. */
        BRANCHES,
        SHOW_PICKER,
        SHOW_DASHBOARD,
        /** N: the inbox, the signed-in user's GitHub notifications. */
        SHOW_SEARCH,
        SHOW_INBOX,
        /** The feed: a click on its tab, or F on the dashboard and the inbox. */
        SHOW_FEED,
        /** ;: the agents screen, every coding agent run of the session, from any screen. */
        SHOW_AGENTS,
        TAB_OVERVIEW,
        TAB_PULLS,
        TAB_ISSUES,
        TAB_ACTIONS,
        TAB_RELEASES,
        /** A click on the agents tab of a repository: ; shows the runs of every repository. */
        TAB_AGENTS,
        /** 6: the discussions tab, on a repository that has them. */
        TAB_DISCUSSIONS,
        /** O: copies to the clipboard the link o would open, or in a release the download link of the chosen file. */
        COPY_LINK,
        /** y: copies the full hash of the commit on view. */
        COPY_SHA,
        /**
         * V: releases the mouse so the terminal selects and copies text as usual, or captures it again for clicks and
         * the wheel.
         */
        SELECT_TEXT,
        /** !: the doctor popup, over any screen: the token, its scopes, the rate limits and the local tools. */
        DOCTOR,
        /**
         * {@code :}: asks a coding agent about the clone on the overview, or opens the last question again, from any
         * screen.
         */
        AGENT,
        NEXT_TAB,
        PREVIOUS_TAB,
        /** ]: the next link of the text on screen, a comment, release notes, an alert, a Markdown file or the README. */
        NEXT_LINK,
        /** [: the link before. */
        PREVIOUS_LINK,
        NONE
    }

    /** A printable character typed while a filter, the scope dialog, the branch picker or an editor takes text. */
    record Type(int codePoint) implements Action {}

    /**
     * A click on a list row: selects the row at {@code index} of the list on screen, then opens it as Enter would. On
     * the dashboard, {@code tile} says which tile the row belongs to. Never confirms a proposal.
     */
    record Pick(Optional<Dashboard.Group> tile, int index) implements Action {}

    /** Text pasted into the terminal: typed into an open editor, ignored elsewhere. */
    record Paste(String text) implements Action {}

    /** The wheel over the README tile on the overview: scrolls it by {@code rows}, up when negative. */
    record ScrollReadme(int rows) implements Action {}

    /** A click on a link: opens it in the browser, as {@code o} would. */
    record OpenLink(String url, boolean mention) implements Action {
        public OpenLink(String url) {
            this(url, false);
        }
    }
}
