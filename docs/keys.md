# Keys

[← Back to README](../README.md) · [Features](features.md) · [Configuration](configuration.md)

Press `?` in gh-luna for help; the status bar always shows the keys that work on the current screen.

The help lists every shortcut under a heading for what it does (move around, open and change, lists, pull requests and
issues, inbox). It is one column: `↑` `↓`, `PgUp` `PgDn`, `Home` and `End` scroll it when it is taller than the
terminal. To find one key, press `/` and type a word: the list keeps the shortcuts whose key or description holds every
word typed, case ignored, and a heading stays when one of its shortcuts matches. `Enter` keeps the word and returns the
keys to the help, `Esc` clears the word and then closes the help, and `?` closes it at once.

> [!TIP]
> Nothing changes on GitHub or on disk from a single key. A key that changes something only *proposes* it; `Enter`
> confirms and `Esc` cancels.

## Navigation

| Key | Action |
| --- | --- |
| `↑` `↓`, `j` `k` | Move the selection (on the dashboard, inside the focused tile; on a pull request or an issue, through its description and comments; on the overview, through the files of the clone, or of the branch on GitHub when it is not cloned) |
| `PgUp` `PgDn` | Move a page. On the dashboard, switch focus to the previous or next tile |
| `Home` `End` | First or last row |
| `Tab` `Shift+Tab` | Next or previous tab: Dashboard, Search, Inbox, Feed, Agents, Repositories and round again, or the tabs of the open repository. On a pull request or a discussion, leave it for the repository tabs. While a filter is typed, `Tab` completes a qualifier; in the new issue editor, it moves between the title and the description; in the commit history (`l`) of a clone, it switches between GitHub's commits and the clone's |
| `]` `[` | Choose the next or previous link or reference (`#12`, `owner/name#12`, a link to an issue, a pull request or any GitHub page) in the text on screen, reversed and scrolled into view: release notes, the text of a security alert or advisory, a Markdown file, the README tile once `R` gave it the keys, the answer of a [coding agent](features.md#coding-agents), and the comment popup (where `Tab` does the same). Then `Enter` opens an issue, a pull request or a discussion in gh-luna, in this repository or another (`Esc` comes back to the same place), `o` opens the link in the browser, `O` copies it, and `Esc` lets it go. On a stacked pull request: open the pull request just above (`]`) or just below (`[`) it in its stack, without the stack popup; `Esc` comes back |
| `←` `→` | Repository list: fold or unfold the group under the cursor. Overview: close or open the folder under the cursor (`←` on a file goes to its folder, `→` on an open folder goes into it). In the file viewer: shift long lines. While a filter, a search or a name is typed, anywhere: move the caret in it, and `Delete` erases after it (in the branch, tag and topic popups, `Delete` keeps acting on the row) |
| `-` | Overview: close every folder of the file tree |
| `1` – `6` | Repository overview, pull requests, issues, actions, releases, discussions (`6` only where the repository has [discussions](features.md#discussions)). The [agents tab](features.md#agents-tab-of-a-repository), after the releases, has no number: `Tab` opens it |
| `d` | Dashboard |
| `/` on Search | Edit a [GitHub query](features.md#search). `Enter` searches, then opens the selected result. `←` `→` move the caret in the query. A move in the results keeps an edit not sent yet, for `/` to go on with. `Esc` cancels an edit or clears results. `r` searches again and keeps the results and the cursor until the answer comes. `o` opens the result in the browser, `O` copies its link. |
| `c` on Search | Switch between issues and pull requests and [code](features.md#search-code). On code, `Enter` opens the file at the matching line and `Esc` comes back to the results |
| `/` in a text | [Find a word or a phrase](features.md#find-in-a-text) in the conversation of a pull request, an issue or a discussion, in the comment popup, the conversation with a coding agent, a release's notes, a security alert or advisory, a diff, a file (including blame, and one opened from a code search or a link), a commit opened from a link or a loaded job log. `Enter` ends typing, `n` and `N` go to the next and the previous match, `Esc` clears the search, then goes back |
| `N` | Inbox |
| `F` | Dashboard, Search and Inbox open the [feed](features.md#feed). On a repository or the repository list, `F` lists forks |
| `c` | Dashboard: a popup to choose the [context](features.md#context), everything, your own account, one of your organisations, or a login you type (`↑` `↓` choose, `Enter` shows it, `Esc` closes) |
| `c` | Feed: a popup to choose the source, what you follow, your own activity, then each of your organisations' (`↑` `↓` choose, `Enter` shows it, `Esc` closes) |
| `p` | Repository list (`P` too, except on a repository, where it pushes from the overview and pins issues) |
| `Enter` | Open the item or repository, or confirm a proposal. See [Enter in detail](#enter-in-detail) |
| `Esc` | Close help (clearing its typed word first) or a popup, clear a filter, a proposal or the marks, or go back (from a pull request or an issue, back to its tab, or to the dashboard when it was opened there) |
| `o` | Open the selected pull request, issue, workflow run, release or discussion on GitHub in your browser (among the jobs and steps of a run, the job or the step under the cursor; in a discussion, the comment or the reply under the cursor; on an artifact of a run, its archive; in a log, its job; in the viewer of a file read from GitHub, the file). On the overview: the repository itself. In the repository list: the repository under the cursor |
| `O` | Copy to the clipboard the link `o` would open, without opening it. The status line says it was copied. In a release, the download link of the chosen file instead |
| `y` | A commit, its view or a list of commits (a pull request's, the history of GitHub or of a clone, a comparison): copy the commit's full hash to the clipboard |
| `r` | Refresh the current screen. The status bar shows `⋯ refreshing`, then the time of the read (`✓ 13:04`), or `✗ not updated` when GitHub could not answer |
| `?` | Show or hide help. In the help, `/` filters its shortcuts by a typed word (see above) |
| `!` | Open the doctor over any screen: the token, its scopes, the rate limits, the local tools, the coding agents with what is left of their plans, and the environment. In it, `r` reads them again, `y` copies them as plain text for a bug report, and `Esc` or `!` closes it. See [Doctor](features.md#doctor) |
| `:` | On an open issue or its row, choose [Copilot cloud](features.md#copilot-on-github) with `Enter`, even without a clone. When the repository is not cloned but your fork of it is, a local agent [in the clone of your fork](features.md#in-the-clone-of-your-fork) is offered too. Add optional instructions, then `Ctrl+S` proposes assigning the issue on GitHub, `Enter` confirms and `Esc` cancels. |
| `:` | Hermes uses your active profile for questions about supplied text, with no Write mode or interactive tab. In a clone, ask a local coding agent about the repository from its overview, the row under the cursor of the pull requests and issues tabs, an open issue, PR or its diff, or the log of a failed job, even while other questions run (see [Coding agents](features.md#coding-agents)). The selected CLI must meet the [minimum version](configuration.md#minimum-agent-versions). With several agents installed, use `↑` and `↓` to choose one and `Enter` to continue. In the question, `Esc` returns to the list with your text intact. In Herdr, `Tab` switches between Read-only and Write: an issue is explained or delegated, a PR summed up or delegated, a failed job explained or fixed. `Ctrl+S` sends the question, with the issue's description and comments when you ask from an issue or its row, the PR's description and diff from a PR or its row in Read-only, or the end of the failed step's log from a job; the prompt may stay empty there; when the agent needs you at startup, `t` opens its tab and `x` cancels the waiting message. On the answer, `x` stops it (the conversation and its tab stay), `y` copies it, `Delete` asks to remove just this finished conversation and close its Herdr tab (`Enter` confirms, `Esc` keeps the answer), `R` steers an agent in a Herdr tab or replies after the answer, starting with the message that did not go, if any, `t` moves the focus to the conversation's Herdr tab, opening it again on the conversation if you closed it (in Herdr App, it gives the command to continue it instead, after a confirmation), `n` asks a new question about the same repository, Read-only or Write, `;` shows it on the agents screen and `Esc` hides the popup while the agent goes on. In a filter or an editor, `:` is a colon |
| `Enter` | In the details of a Copilot `cloud` or `task` row in Agents, follow the [log of the session](features.md#copilot-on-github) under the cursor (`↑` `↓`). In the log, `↑` `↓` scroll, `End` follows the newest lines, `o` opens GitHub and `Esc` goes back. |
| `x` | On a queued or running Copilot `cloud` task in Agents or in its details there, stop Copilot on GitHub: `Enter` confirms. The commits pushed, the pull request and the assignment stay. |
| `R` | On a Copilot `cloud` task in Agents or in its details, also those `J` opens over a pull request or an issue, ask for changes on the linked open pull request by Copilot. Add your request after `@copilot`. `Ctrl+S` shows the comment for confirmation, `Esc` returns to editing and `Enter` posts it on GitHub. |
| `;` | Open the agents screen from any screen, over a popup of the repository too: this session’s runs and live Read-only and Write tabs recovered from Herdr (see [Agents screen](features.md#agents-screen)), the agents [you resumed yourself](features.md#agents-you-resumed-yourself) in the worktree of a Write task, where `Enter` goes to the agent in Herdr, and [the Copilot tasks and reviews you started on GitHub](features.md#copilot-on-github). On Copilot's work, `Enter` gives the details, `J` opens the pull request and `Delete` deletes a task on GitHub for good, or hides a review locally. On it, `n` asks a new question: pick the cloned repository (`↑` `↓`, `Enter`), on the one of the run under the cursor at first, then ask as from its overview. `Enter` reads the answer, also while it is written, `g` goes to the run's repository, `x` stops a run and `Space` marks a finished run, Write tasks included (their worktrees stay), `Ctrl+A` toggles all finished runs matching the filter, `Delete` asks to remove marked runs (or the selected finished run) and close their Herdr tabs (`space` in that confirmation ticks the worktrees of Write tasks, to delete them too, asking again before uncommitted work is lost), `y` copies the answer, `/` filters, `S` sorts, `R` steers the selected agent in a Herdr tab or replies after the answer, starting with the message that did not go, if any, `r` checks again for agents, live tabs and GitHub tasks and restarts the three automatic checks for active work and `Esc` goes back to the screen it was opened from. `Tab` goes on to the repositories and `Shift+Tab` to the feed. Not under the help, a dialog, or a popup that can hold something not sent (one over a pull request or an issue, a form or a picker of the repository): only a popup that reads stays under it. `g` asks once before it drops the comments of a review not sent yet. In a filter or an editor, `;` is typed. The [agents tab](features.md#agents-tab-of-a-repository) of a repository has the same keys, but for `g`; there `Tab` and `Shift+Tab` go on to the repository's other tabs, and `Esc` leaves the repository |
| `q` | Quit, after a confirmation: `Enter` or `q` again quits, `Esc` stays |
| `Ctrl+C` | Quit at once, even while typing |
| `Ctrl+O` | In a new question to a coding agent: choose its [model](features.md#the-model-of-an-agent). Type to filter, `Enter` chooses, `Esc` goes back to the question |
| `Ctrl+A` | Inbox (`N`): mark every notification the filter shows, or unmark them when all are marked. Search: the same for every issue and pull request loaded. Worktrees (`Y`): mark every worktree that can be removed, or unmark them when all are marked. Branch picker (`b`): mark every branch the filter shows, or unmark them when all are marked already. Skips what `space` refuses, such as the default branch or one with an agent at work, and keeps the marks made under another filter |

## Lists

| Key | Action |
| --- | --- |
| `/` | Overview, cloned or not: find a file by name, filtered as you type (the letters in order, ignoring case). `Enter` shows it and leaves the tree on it, `Esc` clears, then closes. Elsewhere: filter the list on screen (see [Filtering and sorting](configuration.md#filtering-and-sorting)). `↑` `↓` `PgUp` `PgDn` `Home` `End` move the cursor and stop typing, so the keys act on the filtered list again and `/` types on from the same keyword; `Enter` opens and ends typing, except on a repository's pull requests, issues or discussions tab that holds only part of GitHub's list, where it ends typing and searches GitHub for the keyword (see [Searching GitHub](configuration.md#searching-github)), and on the repository list, where it ends typing and searches every repository on GitHub (see [Repositories of any owner](configuration.md#repositories-of-any-owner)); `Esc` clears |
| `S` | Sort the list on screen (not the feed, always newest first). On a stacked pull request: show its stack, from the top to the bottom, then the base branch, with the place, state, branch, and the review and checks the pull requests tab has read of each; `▸` marks the pull request on screen. It says when the stack needs a rebase (`gh stack rebase`, or **Rebase stack** on GitHub, fixes it) or is complete. `Enter` opens the pull request under the cursor, `Esc` comes back to the stack, then to the pull request; `r` reads the stack again, `o` opens the pull request under the cursor on GitHub |
| `h` | Dashboard tile, pull requests and issues tabs: show or hide [stale items](configuration.md#stale-items) |
| `space` | Dashboard, Search (but for code), pull requests and issues tabs: mark or unmark the item under the cursor for a bulk change. Repository list: mark or unmark the repository, up to 20. In a diff: start a range of lines at the cursor, or drop it |
| `c` | Repository list: change scope (`local` scans the displayed folder and up to three levels below it without asking GitHub; `starred` the repositories you starred, of any owner). Pull requests tab: include closed and merged ones, or not. Issues tab: include closed issues, or not. Discussions tab: include closed discussions, or not. Inbox: list unread threads only, or the read ones too again |

## Pull requests and issues

On a pull request or an issue these act on that item; on the dashboard, Search and the pull requests and issues tabs they act
on the marked items, or the one under the cursor.

| Key | Action |
| --- | --- |
| `a` | Approve pull requests |
| `w` | Pull request, or its diff: write a review. A summary in Markdown, `Tab` picks comment, approve or request changes, `Ctrl+S` proposes it, and `Enter` sends it with the line comments kept for it in the diff |
| `A` | Withdraw your review of pull requests: GitHub dismisses your latest approval or change request. A withdrawn approval asks for your review again, so the pull request is back in *Review requested* |
| `m` | Pull request: open the merge popup (merge commit, squash, rebase, auto-merge with one of them, admin merge, or turning auto-merge off). A stacked pull request: choose a method, then `Enter` asks the question that names every pull request the merge takes and a second `Enter` merges them with GitHub's asynchronous merge (no admin merge or auto-merge: GitHub has neither for a stack); `Esc` goes back. Once merged, a popup offers to delete the branch and the finished agent sessions of the pull request: `space` ticks a row (the worktree of a Write task has its own, not ticked at first), `Enter` deletes what is ticked, `Esc` deletes nothing (see [Clean up after a merge](features.md#pull-requests)). In a list: merge the marked pull requests, or the one under the cursor, never as an admin; a stacked one is refused, to merge from its screen |
| `x` | Close pull requests without merging, or issues as completed. On the proposal, `x` again switches an issue between completed and not planned; on an issue's screen, `x` on not planned asks for the issue it duplicates instead. On a closed issue or a closed, unmerged pull request (or marks that are all closed), reopen instead. On a merged pull request's screen, open a pull request that reverts it |
| `b` | Open pull request: update its branch with the base branch, with a merge commit or by rebasing. Merged pull request: propose deleting its branch on GitHub. `Enter` sends it. Issue: create a branch linked to it: type its name, `Tab` picks the branch it starts from, `Enter` proposes it and `Enter` again creates it, then the clone switches to it. See [Issues](features.md#issues) |
| `B` | Open pull request: move it onto another base branch of its repository. The branches are listed, the most recently committed first; type to filter (or a full name the list lacks), `Enter` proposes the branch under the cursor and names the change (old base → new base), and a second `Enter` sends it. Refused on a closed, merged or stacked pull request, and while line comments wait for your review |
| `s` | Pull request: check it out in the repository's clone, on its own branch when a remote of the clone has it, otherwise on `pr/<number>`. `Enter` confirms; press it again later to bring in new commits. Refused while a tracked file is changed. See [Check out in the clone](features.md#pull-requests) |
| `t` | Mark drafts ready for review, or convert pull requests to drafts. In a list, the marked pull requests must be all drafts or all ready |
| `g` | On the dashboard, Search, inbox, feed or Agents screen, open the selected row’s repository overview. In a code search preview, open the file’s repository. `Esc` returns to the list. Open pull request: ask Copilot for a review at the effort you choose (default, lite, balanced, max or adaptive). Overview of a clone: search the text of the files with git; `Enter` searches the text typed, then shows the file of the match under the cursor at its line (`Esc` comes back to the matches). Overview without a clone: [search the code](features.md#search-code) of the repository on GitHub, `Esc` comes back. Commit history (`l`): hide or show the graph |
| `i` / `u` | Add / remove yourself as an assignee. Other assignees stay |
| `I` | Edit assignees. On an issue or pull request, `/` searches logins and `Enter` on *+ assign* verifies a typed login. `↑` `↓` choose, `space` ticks. In a list, each marked item gets the ticked users and loses the unticked ones; the others stay. Copilot cloud assignments stay unchanged. Use `:` to assign Copilot cloud. In the inbox, `I` marks read. On the overview, `I` opens the commit activity (see below) |
| `Q` | Pull request: choose users and teams to review it. `↑` `↓` choose, `space` ticks (a request is made) or unticks (the request is withdrawn), `/` searches logins or filters teams, `Enter` on *+ ask* checks a typed login or ticks an `org/team`, `Enter` proposes the change. Open pull requests only. Anywhere else, `Q` quits as `q` does |
| `l` | Edit labels: `↑` `↓` choose, `space` ticks. On a pull request or an issue, `/` types a name to find a label, or to create it in the repository when no label has it, and `Delete` deletes the label under the cursor from the repository, each after a confirmation. In a list, each marked item gets the ticked labels and loses the unticked ones; the others stay. Marked items of several repositories offer the labels all of them have. On the overview instead, list the commits of the default branch (without a clone, of the branch whose files the overview shows), newest first, 100 more each time the cursor reaches the last one. `Enter` shows a commit's diff (`Esc` goes back), `o` opens it on GitHub, `b` picks another branch, `c` compares it with a base, `g` hides or shows the graph. In a clone, `Tab` switches between GitHub's history and the commits git has, of every branch and tag; there `b` picks one branch or tag. Select a commit to see why it shows `!` (unsigned and unpushed) or `?` (verification unavailable). `l` opens the clone's commits when GitHub cannot be reached. Conversation of a Write task, or its row in Agents: list [its commits](features.md#the-changes-of-a-write-task); `Enter` shows the diff of one, `Tab` or `v` the diff of the whole task |
| `e` | Edit the title. In the description popup: edit the description (`Enter` breaks the line, `Ctrl+S` proposes it). In the popup of one of your own comments, in the conversation or on the diff: edit it the same way. Overview of a clone, or the file viewer: open the file in your editor (see [Editor](configuration.md#editor)) |
| `c` | Write a new comment (Markdown; `Enter` breaks the line, `Ctrl+P` switches between the source and the comment laid out as the conversation shows it, `Ctrl+S` proposes it, `Esc` asks once before dropping your text). There, in the replies of `R`, in the description and comment editors of `e`, in a review (`w`) and its line comments, and in the description of a new issue or pull request, `@` lists people to mention and `#` issues and pull requests to reference, filtered as you type, an older one looked up on GitHub once you pause: `↑` `↓` choose, `Enter` or `Tab` puts the choice in, `Esc` closes the list. In the same editors, `Ctrl+R` lists your [saved replies](features.md#comments): type to filter, `Enter` or `Tab` inserts one at the cursor |
| `R` | Reply to the description or the comment under the cursor, quoting it and mentioning its author (`Ctrl+P` previews it, as for `c`). In the checks popup: re-run the check under the cursor. On the actions tab or in a run: choose what runs again, the job under the cursor, the failed jobs or all jobs, then confirm. On the overview, cloned or not: move the keys to the README tile and back (see below). Elsewhere, `R` refreshes as `r` does |
| `H` | Hide, unhide or delete the comment under the cursor, as far as GitHub lets you. Elsewhere, `H` does what `h` does |
| `z` | Lock the conversation: choose no reason or one of GitHub's (off-topic, too heated, resolved, spam), `Enter` proposes it. On a locked conversation, propose unlocking it. It works in the description popup too, and the status bar shows it after `R` while the cursor is on the description |
| `W` | Subscribe to the pull request or the issue, or unsubscribe from it when you are subscribed |
| `+` | React to the description or the comment under the cursor: `space` ticks or unticks a reaction, `Enter` proposes the change (or the reaction under the cursor when nothing changed) |
| `v` | Pull request: show the diff, starting with the files that conflict with the base branch when GitHub says some do (`↑` `↓` move a cursor along the lines, `space` starts a range of lines in one hunk and `Esc` drops it, `←` `→` jump between files, `Enter` on a file of the index goes to its patch, `Esc` closes, `o` opens the files tab on GitHub at the line or the range under the cursor). `Tab` there lists the commits, newest first; Enter on one shows its diff, `Esc` goes back to the commits. In either diff, review threads show under their lines, and `c` writes a review comment on the line under the cursor or the range marked (Markdown; `Ctrl+S` proposes it, `Enter` posts it); on one of your own review comments, `e` edits it and `Delete` proposes deleting it. On a review thread, `R` replies in it, `x` proposes resolving it (or unresolving it), and in a clone `a` asks a coding agent about it (see [ask about a review thread](features.md#ask-about-a-review-thread)). In the whole diff, `v` proposes marking the file under the cursor as viewed (or unmarking it), `Tab` in the composer of a new comment keeps it for your review instead of posting it, `e` edits a pending comment and `Delete` drops it, and `w` writes the review. Overview of a clone: show what the clone changes against its last commit, staged or not, with its untracked files, opened at the file under the cursor. Conversation of a Write task, or its row in Agents: show [the changes of its worktree](features.md#the-changes-of-a-write-task), committed or not; `Tab` or `l` lists its commits, `r` reads them again and `Esc` goes back |
| `J` | Repository list: owner profile. Pull request or issue: include mentioned users and open the [agent session](features.md#sessions-issues-and-pull-requests) on it, Copilot's tasks on GitHub included. Pull requests or issues tab: the same for the item under the cursor. Agent session, or its row on the agents screen: open the issue or the pull request it is about. Pull request: open the issue it closes. Issue: open its parent, a sub-issue, an issue it is blocked by or blocks, the issue it duplicates, or the pull request that closes it. On both, also an issue or a pull request that mentions it, or one its description or a comment mentions. With several, or one in another repository, choose from a list (`o` opens one on GitHub). One in another repository opens with its repository. `Esc` comes back. In release notes, an alert's text, a Markdown file, the README tile, a coding agent's answer or the comment popup: list the issues, pull requests and discussions the text links to (see the popups below) On an issue, the list also has its linked branches: `Enter` proposes switching the clone to one |
| `@` | Open the profile of who wrote the description or the comment under the cursor, or the one read in full. `Esc` comes back to it. A bot or a deleted account has none |
| `K` | Issue: list its parent, sub-issues and dependencies. `Delete` proposes removing the one under the cursor, `Enter` opens it. `a` adds one: `Tab` picks the relation (sub-issue, parent, blocked by, blocking, or duplicates, which closes the issue as a duplicate), then type a number, words of a title, or `owner/name#12`, and `Enter` proposes the issue under the cursor. Pull request: list the issues it closes, and link (`a`) or unlink (`Delete`) one by hand. GitHub has no link between two pull requests: mention one instead. Pull requests tab: list the repository's stacks of pull requests, open ones first, newest first: number, base branch, merged pull requests out of all, the top pull request's title and author, and age. `c` shows the merged and closed ones too, `r` reads them again, `o` opens the top pull request on GitHub, and `Enter` opens the stack popup (`S`) over the top pull request; `Esc` comes back to the list |
| `C` | Pull request: list every check of its head commit. `Enter` shows a GitHub Actions job log, `o` opens a check in the browser, `R` proposes to re-run it. Workflow runs awaiting approval are listed first: `a` proposes to approve them, and with no check yet `o` opens the pull request |
| `T` | Open issue: type to filter writable repositories, move with ↑/↓, then Enter to propose the transfer and Enter again to confirm. Esc cancels the proposal, clears the filter or closes the list |
| `P` | Issue: pin it to its repository, or unpin it. Issues tab: pin the marked issues, or the one under the cursor, or unpin them when every one is pinned. GitHub refuses past its limit of pinned issues, and says why |
| `n` | Issues tab: write a new issue from a template. Issue: write a new issue the same way, created as a sub-issue of this one (while a [text search](features.md#find-in-a-text) is set, `n` goes to its next match instead) |

## Inbox

These act on the threads marked with `space` (or `Ctrl+A` for every one listed), or on the one under the cursor, and wait for `Enter` to confirm.

| Key | Action |
| --- | --- |
| `e`, `x` | Mark done: the thread leaves the inbox until something new happens on it |
| `I` (or `i`) | Mark read: the thread stays in the inbox |
| `M` (or `m`) | Unsubscribe: no more notifications from the thread until you comment or are mentioned |

## Repositories and clones

| Key | Action |
| --- | --- |
| `c` | Overview of a repository not yet cloned: clone it into the scanned folder, or beside the clone gh-luna was started in. If the fork's parent is already there, confirm again to add and fetch the fork as a remote |
| `u` | Overview of a clone: pull the branch you are on from its upstream (fast-forward only), to bring in commits pushed there. On a detached commit, switch to the default branch and update it. When the default branch has no remote branch to pull from, set it first |
| `U` | Overview of a clone, on a branch other than the default one: choose between *switch to the default branch and update it* (first, so `U` `Enter` `Enter` does it) and *update the default branch and stay on your branch* (fast-forward only). `Enter` proposes the row, `Esc` closes. On the default branch, as `u`. When the default branch has no remote branch to pull from, set it first. Elsewhere, as `u` |
| `B` | Overview of a clone: as `u`. On a pull request, change its base branch (see [Pull requests and issues](#pull-requests-and-issues)) |
| `z` | Overview of a clone: the stashes, newest first. `Enter` on the first row stashes the changes: type a message (optional), `Tab` takes the untracked files too or leaves them (taken by default). `Enter` on a stash shows its diff, `a` applies it, `p` applies and drops it (pops it), `Delete` drops it. Each change asks first. A conflicting apply or pop keeps the stash and says so |
| `E` | Overview of a clone: the remotes, with their fetch and push addresses and `✗ blocked` on those blocked against pushes, then the remotes worth adding (your fork, the parent of a fork). `a` types a new remote's name and address (`Tab` moves between them), `Enter` on a suggestion fills them in; `e` renames the remote under the cursor (the name starts as `origin` when no remote has it); `x` blocks or unblocks pushes to the remote under the cursor; `Delete` removes it (never the remote that names the repository, nor the only one); `o` opens it on GitHub, `y` copies its address. Each change asks first. Elsewhere, as `e` |
| `Y` | Overview of a clone: the worktrees, the main one first, `●` on the one on screen, with the state of the [agent](features.md#agents-in-the-worktrees-and-branches) in each. `Enter` opens one on the overview; `a` types a branch to add a worktree for (`Tab` completes it, a name no branch has creates one from the checked-out commit), in `<clone>.worktrees/<branch>`; `space` marks one (or unmarks it) and `Ctrl+A` marks every one that can go, or unmarks them when all are marked; `Delete` removes the marked ones, or the one under the cursor (never the main one, one with an agent at work, the one on screen or a locked one), with their uncommitted changes, keeping their branches, and closes the Herdr workspaces open on them. `P` prunes those whose folder is gone; `y` copies the path. Each change asks first, once for all of them. Pull request: the same list over it, the cursor on the worktree that has its branch, to remove it with `Delete`; `Enter` opens none there |
| `b` | File viewer: blame the file, who last changed each line (`↑` `↓` move along the lines, `Enter` shows the commit of the line, `o` opens it on GitHub, `b` or `Esc` goes back to the plain file). Overview of a clone: pick a branch to switch to and update (type to filter: plain words match the name, `remote:<r>` keeps the branches that remote has, `is:gone` those whose remote branch was deleted, `is:local` those the clone has here, `pr:merged`, `pr:open`, `pr:closed` and `pr:none` by the latest pull request from the branch, and a leading `-` excludes, so `-remote:upstream` gives the branches `upstream` lacks, the local-only ones included; `Tab` completes a qualifier, and `space` right after one starts the next word). Refused while a tracked file is changed. Type a name no branch has to create that branch from the current one, with your changes. Overview of a repository that is not cloned, or the commit history (`l`): list the branches on GitHub with how far each is ahead of and behind the default branch (type to filter). Move to a `protected` branch to inspect its classic protection rule. `Enter` shows the files of one on the overview, or lists its commits in the history |
| `space` | Worktrees (`Y`): mark the worktree under the cursor for removal, or unmark it. Branch picker: mark the branch under the cursor for a deletion, or unmark it (right after a qualifier such as `is:gone`, it types a space instead). Never the default branch, nor a worktree or a branch with an agent at work. Marks stay when the filter changes. Tags (`T`) of a clone: mark the tag under the cursor for a deletion, or unmark it |
| `Delete` | Issue relationships (`K`): propose removing the one under the cursor. On a pull request (`K`), propose unlinking the issue under the cursor. Topics (`L` on the overview): propose removing the topic under the cursor. Branch picker: the ways to delete the marked branches, or the one under the cursor (locally, on a remote, or both), each marked `merged` or `unmerged` (work lost). `Enter` proposes one, `Enter` again confirms, `Esc` goes back. Never the default branch nor one with an agent at work, and a branch another worktree holds only on its remote. Tags (`T`) of a clone: the ways to delete the marked tags, or the one under the cursor: locally, or, for a tag the remote has, on the remote or both (the remote first: when it refuses, the local tag stays). `Enter` proposes one, `Enter` again confirms and says when a release on GitHub uses the tag, `Esc` goes back |
| `space` | Overview of a clone: mark the changed file under the cursor for the next commit; on a folder, every changed file in it |
| `Delete` | Overview of a clone: review changes to discard under the cursor, including changed files in a folder. `Enter` confirms permanent loss, `Esc` cancels |
| `C` | Overview of a clone: commit the marked files, or every change when none is marked. Write the message (`Tab` moves to the details), `Ctrl+S` proposes the commit, `Enter` confirms. Git's hooks run |
| `Tab`, `space` | In the commit form, move to *Amend the last commit* and switch it on. With no marks, only the message changes. |
| `P` | Overview of a clone: push the branch, to its upstream, or as a new branch on the repository's remote, which it then tracks. With more than one remote, pick the remote first (its upstream's, or the repository's, is on top); a branch pushed to another remote than its upstream's keeps its upstream. A remote blocked against pushes is refused. After an amend or rebase, review commits the upstream would lose and confirm a push with lease. |
| `T` | Overview: list the tags, newest first (type to filter): a clone's own, with whether the remote has each, or GitHub's without a clone. Type a name no tag has and press `Enter` to create it (a message makes it annotated, none lightweight; `Ctrl+S` proposes it): on the checked-out commit of a clone, or without a clone on GitHub, on the head of the default branch, once GitHub says the name is free. In a clone, press `Enter` on a tag the remote lacks to push it; with more than one remote, pick the remote first. In the commit history (`l`), a new tag goes on the commit under the cursor. Elsewhere, as `t` |
| `n` | Without a clone, press `n` on the pull requests tab and choose the head, then the base with `Enter`. In a clone, the overview and pull requests tab use the pushed branch. A fork's goes to its parent by default (`←` `→` on *Into* switches). The title is the last commit's, the description the pull request template's. `Ctrl+S` proposes it, `Enter` confirms. On the overview, another owner's repository on its default branch is forked instead |
| `w` | Overview of a clone: reset the branch to its upstream, naming what it drops |
| `*` | Overview: star the repository on GitHub, or unstar it when you starred it. `Enter` confirms. Offered once GitHub said whether you starred it. Repository list: unstar the marked repositories (or the one under the cursor) in the `starred` scope, star them in any other, up to 20 at once. `Enter` confirms |
| `W` | Any repository tab: choose how you watch the repository, as GitHub's watch menu does: participating and @mentions, all activity, or ignore. `Enter` proposes the state under the cursor, `o` opens GitHub for a custom watch (releases only, say), which its API cannot set |
| `$` | Any repository tab: the security alerts of the repository, its open Dependabot alerts worst first. `Tab` and `Shift+Tab` move between the kinds of alert (Dependabot, code scanning, secret scanning) and the repository's security advisories (every state), `Enter` reads the one under the cursor in full, `r` reads them again, `o` opens it on GitHub and `O` copies its link, `y` copies its identifier (a Dependabot alert's or an advisory's CVE, else its GHSA, `y` again the other; a code scanning alert's rule; a secret scanning alert's kind of secret, never the secret), `Esc` closes. `$` opens on the kind last shown in the repository during the session, and a kind GitHub refused reads dimmed once read. `/` filters the alerts of the kind shown (see [Filtering and sorting](configuration.md#filtering-and-sorting)): while typed, `Tab` completes a qualifier of that kind instead of switching kinds, a cursor move keeps the keyword and gives the keys back, and `Esc` clears it before it closes the popup. `c` lists the closed alerts of the kind shown too (dismissed, fixed, resolved), or the open ones only again; it does nothing on the advisories, which list every state. `S` opens the orders of the kind shown (`↑` `↓` choose, `Enter` sorts, `Esc` closes unchanged; the cursor stays on its alert). Each kind keeps its own keyword and order while the popup is open. In an alert, `↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll its description, `Enter` opens the pull request that fixes a Dependabot alert, the file of a code scanning alert at its lines, or the first place a secret was found (its file at the line, or the issue or comment on GitHub; `Esc` there comes back to the alert), and does nothing on an advisory, `o` opens it on GitHub, `Esc` goes back to the list. `x` on an open Dependabot, code scanning or secret scanning alert, in the list or on its page, dismisses it: pick the reason with `↑` `↓` and `Enter`, type an optional comment (280 characters at most) and `Enter`, then `Enter` in the confirmation; `Esc` goes back one step at a time. `space` marks the open alert under the cursor and `Ctrl+A` every open one the filter shows (or unmarks them all); `x` with marks dismisses the marked alerts together, with one reason, one comment and one confirmation, then lists any GitHub refused (`Tab` to another kind drops the marks). `x` on a dismissed or resolved alert (listed with `c`) proposes reopening it, and `Enter` in the confirmation reopens it; on a fixed one it says GitHub reopens it itself. An advisory is never dismissed. The secret itself is never shown |
| `R` | Overview, cloned or not, from 100 columns: move the keys from the files to the README tile. `↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll it, `Enter` reads it whole in the file viewer, `Esc` or `R` gives the keys back to the files. Below 100 columns: read the whole README in the file viewer (`e` edits it in a clone, `b` blames it, `o` opens it on GitHub without a clone) |
| `A` | Overview, cloned or not: the repository's activity on the [feed](features.md#feed). `Esc` comes back to the overview. On a pull request, withdraw your review |
| `i` | Overview, cloned or not: show the git details, the number of commits, contributors, branches and tags, the first and the latest commit, the hash algorithm, and the size of a clone. In a clone, `Tab` lists the git config that applies: `/` filters it, `y` copies the setting under the cursor (secrets stay masked). `Esc` closes |
| `I` | Overview, cloned or not: the [commit activity](features.md#commit-activity), a graph of the commits over time and the top committers. `Tab` and `Shift+Tab` change the period (last week, last month, last year, all), `↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll the people, `r` counts again, `Esc` closes |
| `,` | Overview: the repository's [settings](features.md#repositories): its description and how its pull requests merge. `space` changes the one under the cursor, `e` edits the description, `Enter` reviews the changes and `Enter` again sends them |
| `L` | Overview: the repository's topics. Type a name to add it, `Delete` removes the topic under the cursor, each after a confirmation. Elsewhere, as `l` |
| `c` | Commit history (`l`): compare its branch with a base, a branch or a tag picked from GitHub's (type to filter). In the comparison, `c` picks the base again, `b` the head, `s` swaps them, `v` shows the diff of the whole comparison, `Enter` the diff of one commit, `o` opens it on GitHub. In the diff of one commit (from the history, a comparison, or blame without a clone): comment on the line under the cursor, or on the whole commit when the cursor is on no line (Markdown; `Ctrl+S` proposes it, `Enter` posts it); on one of your own comments, `e` edits it and `Delete` proposes deleting it |
| `s` | Overview of a fork: sync the fork's default branch from upstream on GitHub. Repository list: sync the marked forks, or the one under the cursor |
| `f` | Open the upstream of a fork. When the parent and the source of the fork network differ, a popup lets you pick one |
| `F` | List the forks of the repository in a popup, at most 50: yours first, then your organisations' (in the accent colour), then the others. `PgUp` `PgDn` page, `Enter` opens one |
| `n` | Another owner's repository, on the repository list or on its overview (without a clone, or with one on the default branch): fork it into your account or an organisation |
| `x` | Your own forks: delete them on GitHub once you type the full name, or the count for several (`delete 3 forks`). Forks with open pull requests are skipped unless `Tab` includes them. Clones of repositories GitHub no longer has, once every repository their remotes name is gone (a fork's parent too): delete them from the disk the same way (`delete 2 clones`) |
| `a` | Repository list: archive the marked repositories, or the one under the cursor, once you type the name or the count (`archive 3 repositories`). On archived ones, unarchive them (Enter confirms) |
| `v` | Repository list: make private repositories public, or public ones private, once you type the name or the count (`make 2 repositories public`). Not for forks |
| `Tab` | Fork deletion popup: include, or skip again, the forks with open pull requests or that GitHub could not check |

## Actions, releases and discussions

| Key | Action |
| --- | --- |
| `+` | React to the description, comment or reply, including in the reader. Space toggles a reaction, Enter reviews the changes and Enter again confirms |
| `u` | Upvote the selected discussion entry or remove your upvote. Enter confirms |
| `W` | Subscribe to the discussion or unsubscribe. Enter confirms |
| `c` `R` | Comment on a discussion or reply to the selected entry. Ctrl+P previews, Ctrl+S reviews and Enter posts |
| `a` `H` `e` | Mark or unmark an answer, manage the selected comment, or edit your own comment in the reader |
| `n` | On the Discussions tab choose a category and start a discussion. Tab switches fields, Ctrl+P previews and Ctrl+S proposes |
| `x` `e` `w` `l` `z` | Close or reopen, edit title (description in the reader), change category, change labels, lock or unlock |
| `Enter` | Open a discussion notification, feed event or chosen discussion link. Esc returns to the previous screen |
| `J` | In a discussion or its reader, follow mentions and links to issues, pull requests, repositories and discussions |
| `@` | In a discussion or its reader, open the profile of who wrote the entry |
| `Enter` | Discussions tab: open the [discussion](features.md#discussions). In a discussion: read the description, the comment or the reply under the cursor in full, where `Tab` chooses a link |
| `w` | Discussions tab: choose the category to list, or all of them; `Esc` on the tab shows every category again |
| `w` | Actions tab: choose the workflow whose runs are listed (`o` opens it on GitHub); `Esc` on the tab shows every workflow again |
| `/` | Commit history (`l`), on GitHub or in a clone: [search the commits](features.md#commit-search) by message or tag, ignoring case. `Enter` ends typing and searches past the commits read, a cursor move keeps the keyword and gives the keys back, `Esc` clears it, then closes the popup |
| `/` | Workflow popup (`w`): filter the workflows by name or file, ignoring case. While typed, letters go to the filter; `Esc` clears it, then closes the popup |
| `R` | Actions tab or a run: re-run it, as a new attempt on the same commit. A popup offers the job under the cursor (in a run), the failed jobs (when some failed) and all jobs; `Enter` proposes the choice and `Enter` in the confirmation starts it. A run that has not finished is refused |
| `t` | Actions tab or workflow popup: run a workflow by hand. A form asks for the branch and the inputs, `Ctrl+S` proposes the run |
| `a` | Actions tab: approve the run under the cursor when GitHub holds it for a maintainer (`action required`). Its pull request is read first, for the warning |
| `x` | Actions tab or a run's popup, its jobs and steps too: cancel the run while it is queued or runs. Offered only then; `Enter` confirms |
| `←` `→` | In the jobs and steps of a run: hide or show the steps of the job under the cursor. In a job log: jump between steps |
| `y`, `space`, `g`, `e`, `Y` | In a job log, `y` copies the visible cleaned lines, including a whole line if only part is visible. `space` starts a line selection at the top line, the keys that scroll (`↑` `↓`, `PgUp` `PgDn`, `Home` `End`, `←` `→`) extend it and `y` copies it; `space` or `Esc` ends the selection. `g` copies the group containing the selected line, or the top line without a selection, and says so when there is none; `e` copies the first error and two lines of context on either side; `Y` copies the whole retained log. |
| `End` | In the steps of a job that runs (see [features](features.md#github-actions)): follow the step that runs again, after scrolling away from it |

## Enter in detail

`Enter` never starts an operation by itself; it only confirms one that is already proposed. It never opens the
browser either: `o` does.

- **Filter typed on a pull requests or issues tab that holds only part of GitHub's list:** search GitHub for the
  keyword, which reads nothing it can change (see [Searching GitHub](configuration.md#searching-github)). `Enter`
  again opens the item under the cursor.
- **Filter typed on the repository list:** search every repository on GitHub for the keyword, outside the `local`
  scope (see [Repositories of any owner](configuration.md#repositories-of-any-owner)). `Enter` again opens the
  repository under the cursor, without cloning it.
- **Pull request or issue:** show the description or the comment under the cursor in full (`↑` `↓`, `PgUp` `PgDn`,
  `Home` `End` scroll; `e` edits the description or your own comment, `R` replies, `c` comments, `H` hides or deletes,
  `+` reacts; `Esc` or `Enter` closes). `Tab`
  and `Shift+Tab` (or `]` and `[`) choose a link or a reference such as `#12` in the text: `o` opens it in the
  browser, `O` copies it, and `Enter` opens an issue, pull request, GitHub file or commit diff in gh-luna, of this repository or another
  (`Esc` comes back).
- **A link chosen with `]` or `[`** in release notes, an alert's text, a Markdown file, the README tile or a coding
  agent's answer: open an issue or a pull request in gh-luna, in this repository or another, in place of the page;
  `Esc` comes back to the release, the alert, the file, the README or the answer as it was. In repository texts, `Enter` also opens GitHub files and commit diffs. Use `o` for other links. While a
  link is chosen, Enter acts on it rather than on the page (the fixing pull request, the alert's file, closing the
  file viewer, reading the README whole).
- **The links of a text (`J`)** in release notes, an alert's text, a Markdown file, the README tile once `R` gave it
  the keys, a coding agent's answer, or the comment popup: list the issues, pull requests and discussions the text links to (`#12`, `GH-12`,
  `owner/name#12`, or a link to one), each once in reading order, with its state and title. `↑` `↓`, `PgUp` `PgDn`,
  `Home` `End` choose, `Enter` opens the item in gh-luna, in this repository or another (`Esc` then comes back to the
  text, not to the list), `o` opens it in the browser, `O` copies its link, and `Esc` closes the list onto the text,
  at the same scroll and with the link `]` chose. A text linking to one item of this repository opens it at once; one
  linking to none says so.
- **Commit history (`l`):** show the commit under the cursor, its message, people, parents, signature, checks and the
  pull requests that contain it above its diff (`Esc` goes back to the commits).
- **Branches on GitHub (`b`):** list the commits of the branch under the cursor, or of the full name typed (`Esc`
  clears the filter, then goes back).
- **Compare (`c` in the commit history):** in the picker, compare with the branch or tag under the cursor, or the full
  name typed; in the comparison, show the diff of the commit under the cursor (`Esc` goes back to the commits, then to
  the history).
- **Tags (`T`):** on a typed name no tag has, open the new tag form, in a clone or on GitHub. In a clone, on a tag the
  remote lacks, propose its push; among the ways to delete tags (`Delete`), propose the one under the cursor. Each waits for `Enter` in the
  confirmation (`Esc` clears the filter, then goes back).
- **Security alerts (`$`):** read the alert under the cursor in full; in a Dependabot alert, open the pull request
  that fixes it on the pull request screen, in a code scanning alert, its file at its first line in the file viewer,
  and in a secret scanning alert, the first place the secret was found: its file at the line in the file viewer, or
  the issue, pull request or comment on GitHub (`Esc` comes back to the alert). On an advisory, Enter does nothing:
  `o` opens it on GitHub. While an alert is dismissed (`x`), Enter takes the reason under the cursor, then the comment,
  then confirms the dismissal.
- **Topics (`L` on the overview):** on a typed name the repository lacks, propose adding it as a topic. The change
  waits for `Enter` in the confirmation (`Esc` clears the filter, then closes).
- **Settings (`,` on the overview):** review the changes, then send them from the confirmation. While the description is
  typed, keep it for that review.
- **Overview of a clone:** open or close the folder under the cursor, or show the file (`←` `→` shift long lines, `e`
  opens it in your editor). In the diff of the clone (`v`), on a line of a patch: show the file at that line (`Esc`
  goes back to the diff). In the file finder (`/`), show the file under the cursor; in the text search (`g`), search
  the text typed, then show the file of the match under the cursor at its line. The README and any other Markdown file (`.md`, `.MD`, …) show laid out from Markdown, as
  on GitHub; `e` still edits them and `b` blames their source lines.
- **Overview of a repository that is not cloned:** the same on the files of the branch on GitHub. The README and any
  other Markdown file show laid out from Markdown; `o` opens the file on GitHub.
- **Blame (`b` in the file viewer):** show the diff of the commit that last changed the line under the cursor (`Esc`
  goes back to the blame).
- **Actions tab:** list the jobs of the run; on a job, show its log; on a step, show the log at that step.
- **Inbox:** open a pull request or an issue on its screen (`Esc` comes back), or a release over its repository's
  releases tab (`Esc` shows the list of releases, `Esc` again comes back). Any other thread opens with `o` only. The
  thread stays unread.
- **Feed:** open the pull request, issue or release of the event, the commits of a push or a new branch, or the
  repository. `Esc` leads back to the feed. A deleted branch and a wiki say why nothing opens. While a
  filter is typed (`/`), `Enter` ends typing, saves the filter and opens the event under the cursor.
- **Releases tab:** show the release's notes and files (`Tab` moves between them, `O` copies the chosen file's link,
  `o` opens the release on GitHub, `]` and `[` choose a link in the notes).

On Releases, press `v` to use the selected tag as the head. Choose a base with ↑/↓ and press Enter to compare.
Press `v` again for changed files. Esc backs out one step at a time and keeps the release filter.

## Copy and paste

Drag to select text on any screen or popup, then use your terminal's copy shortcut. A selection can include borders
and neighbouring tiles. Wrapped lines copy as separate lines, and a refresh or a running agent can clear a selection
when the terminal redraws it. Use `O` for a link or `y` for the text offered on the current screen.

Your terminal decides whether the wheel sends arrow keys. To scroll the README tile, press `R` and use `↑` `↓` or
`PgUp` `PgDn`. Terminals that paste the primary selection with the middle button can do so directly.

| Key | Paste |
| --- | --- |
| The terminal's paste key | `Ctrl+Shift+V` on most Linux terminals, `Cmd+V` on macOS, `Ctrl+V` in Windows Terminal |
| `Ctrl+V` | Reads the system's clipboard and pastes it, where the terminal does not paste with that key itself. Over SSH there is no clipboard to read: the status line says to use the terminal's key |

A paste goes into the editors and forms (a title, a description, a comment, a commit message), the filter and the
scope dialog. A one-line field, such as a title or the filter, turns its line breaks into spaces. Anywhere else gh-luna
ignores it: pasted text never runs as keys. A name you type to confirm a deletion must be typed, not pasted.

A terminal or a multiplexer without bracketed paste sends pasted text as keys. In an editor that still types it, but
anywhere else each letter runs as a command. Turn bracketed paste on (tmux passes it through with `paste-buffer -p`,
and most terminals have it on), or paste only into an editor.

## Profiles

On the repository list, press `J` for the owner. In the scope dialog (`c`), press Tab for the selected or typed login. Use ↑ and ↓, Page Up and Page Down, Home and End to move, `r` to refresh, `o` to browse, `O` to copy the URL and Esc to return. `q`, `?`, `!` and Ctrl+C work as on every screen.

To select an @mention in the comment reader, use `[` and `]` or Tab and Shift+Tab, then Enter, `o` or `O`. Esc restores the reader. Team names, code and agent conversations stay plain.

Press `@` on a description, a comment or a discussion reply, or while reading it in full, to open the profile of its author. Esc returns to the same entry or reader. Bots and deleted accounts have no profile.

`J` on an issue, pull request or open comment lists linked GitHub repositories, Actions runs, files and commits before mentioned users.
A link to a branch, a commit's tree or a folder (`/tree/...`) opens the overview of its repository; `o` opens the exact page on GitHub.
A run or job link opens the run in Luna, even for older runs. Press `Esc` to see the Actions tab and `Esc` again to return to the source.
Press `Enter` in the list or on a selected reader link to view a file or commit diff. Use `o` for the original GitHub URL, including its fragment.
Press `Esc` to return to the same selection and scroll position. Each mentioned user appears once. A lone mention opens directly. In the list use Enter to open a profile or `o` for GitHub.

On profiles, move to a pin, All repositories or an organisation and press Enter. Existing clones open locally. `o` browses the selected entry and `O` copies its URL. Esc retraces up to 16 profile jumps, restoring the previous repository and scope, and reads them again. Going to another screen, such as the dashboard with `d`, forgets the jumps.

The same mention keys work in release notes, alerts and advisories, Markdown files and the README tile. An unquoted annotation like `@Override` can look like a login.

Press `P` on a profile for GitHub Packages. Move with `↑` and `↓` or Page Up and Page Down. Enter loads versions and tags. Press `r` to refresh, `o` to open the package on GitHub and `O` to copy its URL. Esc returns to the package list, then to the profile.

Press `A` on a profile for its public activity in the feed (up to 300 events from the last 30 days). Esc returns to the profile and restores your usual feed.
