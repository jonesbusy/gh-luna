# Terminal UI

## Screens

- **Every one-line input shares one caret** (`Caret`, held by `AppModel`, in `AppState.caret`), as one input at most takes
  the keys. A new input types with `typedInto`, erases with `erasedFrom` (both on `ModelHost` too), joins
  `AppModel.typedText`, so the arrows find its text, and is drawn with `AppView.typedText` or `filterLine`. An editor
  (`TextEdit`, `PullPopup.Title`) keeps its own cursor.
- **A popup shows its keys inside**, on its last row and Esc last, as well as in the status bar. For an agent popup,
  `AgentView.popupKeys` builds that row from the hints of the status bar, so both say the same.
  Its layout follows the popup list of the `work-on-luna` skill (`.claude/skills/work-on-luna/SKILL.md`, Popups).
- Dashboard (outside a clone, or `d`), inbox (`N`), feed (`F`), agents (`;`), repository list (`p`), and repository tabs (overview, pull
  requests, issues, actions, releases, agents, discussions). `Section.shown` is the tabs a repository has: the discussions one
  only where they are enabled, so never walk `Section.values()` to draw or cycle them.
- `c` on the dashboard opens the context popup (`DashboardContext.Chooser`, keys in `AppModel.contextCommand`). The
  owner chosen goes in `Effect.LoadDashboard` and in GitHub's searches; it is apart from the tiles' `ListFilter` and
  never saved. A row added to a tile locally goes through `Dashboard.placed`, which leaves out another owner's.
- The author's open counts (`AuthorCounts`, `AppState.authorCount`) follow the item on screen, not a key: `GhLunaApp`
  calls `AppModel.followAuthor` after every key and every answer, which returns `Effect.LoadAuthorCount` only for an
  author not known yet. A write that opens, closes or merges an item calls `AppModel.countAuthorsAgain`.
- The inbox (`Screen.INBOX`, state in `Inbox`) takes every key in `AppModel.inboxCommand`, so the dashboard's meaning
  of a letter never leaks into it. `e`/`x`, `I` and `M` propose an `InboxOperation` in `Inbox.Triage`, shown by
  `confirmDialog`; Enter runs it. Enter on a thread opens a pull request or an issue with `home` set to the inbox, so
  Esc comes back there, and never marks it read. Enter on a release thread (`Notification.release`, the id in its
  subject's link) opens the releases tab with `ReleasesTab.target`: `onReleases` puts the cursor on it and opens its
  `RepoPopup.ReleasePage`. Esc closes it onto the tab, Esc again goes back to the inbox. One the list lacks is read
  alone (`Effect.LoadRelease`) and joins the list (`ReleasesTab.including`), so the cursor can stay on it. Enter on a security alert thread (`Notification.alert`, an `AlertLink` of the kind and,
  when the subject's link names one, the alert) runs `AppModel.openAlertThread`: the repository opens with the inbox as
  home and the security popup on that kind, `SecurityPopup.Choices.opened` holding the alert; `openTarget`, from
  `onSecurityAlerts`, opens its page or reads it alone (`Opened.readRequestId`, answered by `onSecurityAlert`). Esc on
  the popup's list then goes back to the inbox (`SecurityPopup.fromInbox`). Enter does nothing on any other thread: `o` opens
  it. The header counts `Inbox.unread()`.
  Enter on a pull request, on the dashboard or in the pull requests tab, opens the pull request screen: link, merge
  status, reviews, checks, the description and the comments. Over it, one popup at a time (`PullPopup`): the diff
  (`v`; Tab there switches to `PullPopup.Commits`, which holds one commit's `PullPopup.Diff` once Enter opens it, as
  the checks popup holds a log), the title editor (`e`), the label picker (`l`: `/` sets `Labels.typing`, a typed name no label has is
  `Labels.newName`, and Enter on it or Delete on a label sets `Labels.proposed`, a `RepoLabel` that `confirmDialog`
  asks; a deletion first counts the items that lose it with `Effect.CountLabelUses`, and Enter runs
  `Effect.CreateLabel` or `Effect.DeleteLabel`), the comment composer (`PullPopup.Compose`: `c` for a new
  comment, `R` for a reply that quotes the row under the cursor; Ctrl+P sets `Compose.preview`, a read-only view of the text laid out by `CommentText`) and the merge popup (`m`, `PullPopup.Merge`). The
  merge popup lists `PullPlan.mergeChoices` (method × merge, auto-merge, admin merge, or auto-merge off) and is its own
  confirmation: Enter starts the row under the cursor. `H` on a comment opens the comment popup (`PullPopup.Moderate`): hide with a
  reason, unhide or delete. `+` opens the reaction popup (`PullPopup.React`) on the description or a comment: it
  reads the reactions (`Effect.LoadReactions`), `space` ticks, and Enter proposes `REACT` with the ticks that changed
  (or the reaction under the cursor when none did); the popup waits behind the confirmation. Once it is made, the
  head and the comments are read again: `AppView.reactionLine` shows each entry's reactions under its text. `g` opens the Copilot popup (`PullPopup.Copilot`): Copilot's earlier reviews, then one
  row per `CopilotEffort`. Enter on a row proposes it, and the popup waits behind the confirmation as an editor does.
  `b` opens the update popup (`PullPopup.Update`): one row per `UpdateMethod`, Enter proposes `UPDATE_BRANCH` and the
  popup waits behind the confirmation, as the Copilot popup does. `PullPlan.updateOffer` puts `b` in the status bar
  only where GitHub says the branch is behind. On a merged pull request, `b` proposes `DELETE_BRANCH` instead;
  `PullRequest.headBranch` (`HeadBranch`, read for a merged pull request only) decides `PullPlan.deleteBranchOffer`.
  `PullPopup.CleanUp` offers that branch, `AgentModel.removableSessions` and their worktree, a row each, right after `m`: only the answer to the head
  read that follows the merge (`AppModel.headAfterMerge`) opens it, and never over something else. It is its own
  confirmation, and `AppModel.CleanedUp` puts both outcomes in one note.
  `Y` opens `RepoPopup.Worktrees` over the pull request: `Worktrees.pull` holds its number, which
  `AppState.repoPopup` matches with the screen, and the branches of `RepoPlan.localBranches`, which place the cursor
  on the first list.
  `B` (`Command.PULL_BRANCH`, `u` on the overview) opens `PullPopup.Base`: the branches read by `Effect.LoadGitHubBranches`
  under the popup's own id (`onGitHubBranches` feeds it too), filtered as typed (`AppState.filtering`). Enter proposes
  `CHANGE_BASE` with a `PullChange.Base` (old and new base, `PullPlan.baseRefusal` first); `readAfter` then reads the
  head, the checks and the linked issues again. `PullPlan.changeBaseRefusal` refuses a closed, merged or stacked one.
  `t` proposes `PullPlan.draftToggle`: ready for review on a draft, convert to draft otherwise.
  `s` (`Command.SYNC_FORK`, which syncs a fork on the overview) proposes `CHECK_OUT`: `RepoPlan.checkOut` picks the
  `PullCheckout` (remote and branch) from `PullRequest.headRepo` and `GitStatus.remotes`, `RepoPlan.checkOutRefusal`
  reads the clone, and Enter runs `Effect.CheckOutPull` (`Git.checkOut`), not `RunPull`, since nothing changes on
  GitHub. `onPullActionDone` then reloads the repository, also after a failure, which may come after the switch.
  `GitStatus.pull` marks the `pr/<number>` branch it made, which `RepoPlan.pushRefusal` and `Git.push` keep from a push.
  `J` follows a link (`DetailScreen.reachable`: the `LINKED` part of either screen, with the items that mention it,
  then the `Mentions` the conversation names, resolved by `Effect.ResolveMentions` once the conversation is in). One in
  the same repository opens at once; otherwise `PullPopup.Links` lists them. The new screen keeps the one it left in
  `back`, and Esc puts that back (`AppModel.show`) and reads it again, since its answers were dropped meanwhile. An
  item of another repository opens through `AppModel.openElsewhere`: its repository replaces the open one, which the
  new screen keeps whole in `left`; once `back` is empty, Esc restores `left` and reloads it (`reloadRepo`). Tab leaves
  the whole trail.
  `Emoji` reads the shortcodes (`:tada:`) from the resource `emoji.txt`, taken from github/gemoji, for `CommentText.marked`.
  `CommentText` marks GitHub's short references (`#12`, `GH-12`, `owner/name#12`, `owner/name@sha`) as links outside
  code, addresses and link text; `CommentText.Links.in` (`OpenRepo.textLinks`) names the repository `#12` belongs to.
  Opening a reference to an issue or pull request of any repository (`AppModel.openLink`, `CommentText.numbered`) anywhere in a
  repository runs `Effect.ResolveReference` (GraphQL `issueOrPullRequest`, read-only), under `ReferenceRead`, which
  keeps `AppModel.referencePlace` (the item, the `LinkedText.place`, or the tab): the answer is dropped once the user
  left it or began a change (`movedOnFromReference`). `onReference` opens it through `openItem` on a detail screen,
  the same way back as `J`, and through `openOverPage` elsewhere: the repository as it is, page and scroll included,
  goes in the new item's `left`, and Esc restores it (`closeDetail`, then `backTo` for what the page still waited for).
  In the comment popup, `AppState.Reader.link` is the link Tab (or `]` `[`) chose among `CommentText.links`: `o` opens
  it, Enter opens it here. Release notes, an alert's text, a Markdown file and the focused README tile are a
  `LinkedText`, laid out the same way by the model and the view; `]` and `[` (`NEXT_LINK`, `PREVIOUS_LINK`) choose one
  of its links into `RepoWork.link` (`ChosenLink`, which holds only in its `place`), through `AppModel.linkCommand`,
  which each page's handler asks first, and `AppView.withTextLinks` adds the hints. A new text with links joins
  `LinkedText.of` and marks its rows with `AppView.markedSpans`.
  `/` in a text is `RepoWork.textSearch` (`TextSearch`), tied to its `place` too: `TextSearch.place` decides which texts
  take it, and returns nothing under a popup or a proposal, whose keys it must not take. `AppModel.textSearchCommand`
  gets the keys before the comment popup and the page; `AppModel.searched` says how each text brings a match in view.
  The current match is an entry's `TextSearch.key` and its number there, so comments that arrive do not move it. The
  view marks rows with `TextSearch.marked` and `AppView.found`. A new text people wrote joins `place` and `searched`.
  A `CodeJump` (a file or a commit opened from a link or the code search) covers every screen, with no repository open
  from Search: it keeps its own `CodeJump.search`, and `AppModel.overJump` gives the search its keys first. The agent
  popups keep theirs too (`AgentPopup.Work.search`, `AgentPopup.Showing.search`), as they open over any screen.
  `J` there (`LINKED` in `linkCommand`, and `readerCommand` for the comment popup) opens `RepoWork.textLinks`
  (`TextLinks`), not `PullPopup.Links`: the text's issues and pull requests, each once, without the item on screen,
  tied to its `place` as `ChosenLink` is (`TextLinks.readerPlace` for the comment popup), so the text underneath stays
  untouched. `TextLinks.shown` decides whether it shows; `AppModel.dispatch` gives it the keys before the comment
  popup, the page and the README, and `AppView.withTextLinksList` draws it over them.
  It asks `Effect.ResolveMentions` under its own id, `IssueClient.MENTIONS_LIMIT` references at a time
  (`TextLinks.wanted`, as the cursor nears the rows not asked); `onMentions` and `onMentionsFailure` match that id
  first, so an answer for a list closed since is dropped, and a failure keeps the rows. Enter opens a row GitHub
  answered through `openItem` or `openOverPage`, any other through `openReference`.
  `C` opens the checks popup (`PullPopup.Checks`): every check of the head commit, read with the pull request. Enter on
  a GitHub Actions check opens its job's log over the popup (`LogView`), Esc goes back to the checks. A job that runs
  shows its steps in the same view, followed by `LogView.live` (`AppModel.onJob`, `onJobDue`) until it finishes, then its log. The workflow
  runs GitHub holds for a maintainer (`PullDetail.Checks.approval`) are listed above the checks; `a` there puts them in
  `PullPopup.Checks.change` and proposes `APPROVE_RUNS`. `R` puts the check under the cursor there as
  `PullChange.RerunCheck` and proposes `RERUN_CHECK`. While either is proposed, `checksCommand` sends Enter and Esc to
  the proposal, and the checks stay open while it runs.
  The description and the comments share one tile, the conversation (`AppView.conversationTiles`): the description,
  then the comments newest first. Each entry is a heading ruled to the tile's edge and at most `AppView.ENTRY_ROWS`
  lines of its text, with a blank line between entries and under each heading once the tile has `AppView.AIRY_ROWS`
  rows. The tile is as tall as its content. Once the comments are read, the rows the conversation leaves free go to the
  description, past `ENTRY_ROWS`, keeping its `… N more lines` hint while it is still cut; a conversation that does
  not fit keeps the cap. The cursor moves by entry and starts on the description, row 0 of
  `DetailScreen.conversation`; `AppView.entryWindow` keeps the cursor's entry whole when the conversation scrolls.
  The timeline's events (`DetailScreen.events`, the `EVENTS` part, read again whenever `HEAD` is: `AppModel.withEvents`)
  are lines between the entries, never rows of the cursor: `TimelineText.above` and `below` find the events of each gap
  by halving, and they show once the comments are in, so they do not move when the comments arrive.
  An edit becomes a proposal on Enter, and its editor waits behind
  the confirmation popup, so Esc goes back to it. Enter on an issue, on the dashboard or in
  the issues tab, opens the issue screen (`IssueScreen`): the issue, its description and comments, `e`, `l`, `i` and
  `u`, `x`. Code that both screens share goes through `DetailScreen`; `RepoWork` holds at most one of them. On the
  description reader, `e` opens the description editor (`PullPopup.Body` over `TextEdit`); on the reader of the user's
  own comment, the same editor with `Body.comment` set, which proposes `EDIT_COMMENT`. The composer and that editor carry a
  `Completion`: `Completion.wordAt` finds the `@` or `#` word under the cursor, `AppState.completionOffer` filters the
  participants and the assignable users (`Effect.LoadAssignees`, answered by `onAssignees` with the completion's own
  id) or the issues and pull requests (`Effect.LoadReferences`, `onReferences`), each read once per editor, and
  `AppModel.completionKey` gives the arrows, Enter, Tab and Esc to the list while it has choices (none while the composer's Ctrl+P preview shows). Ctrl+R
  opens `Completion.replies` (`SavedReplies`) in the same editors: while open it takes every key and what is typed
  (`AppModel.savedRepliesKey`, `paste`), and hides the mentions and references. On the overview of a clone,
  one popup at a time (`RepoPopup`): the branch picker (`b`, which offers a typed name no branch has as
  `CREATE_BRANCH`; `space` there marks branches in `Branches.marked`; `Delete` fills `Branches.deletion`
  with one `Branches.Choice` per way to delete the marked branches or the one under the cursor,
  `Effect.CountLostCommits` checks whether each loses work (shown as merged or unmerged, never as a count), and Enter
  proposes `DELETE_BRANCH`; `RepoPlan.deleteBranchRefusal`
  keeps the default and the checked-out branch; `onBranches` then asks `Effect.LoadBranchPulls`, under its own id in
  `Branches.Pulls`, for the latest pull request of each branch (`BranchClient.branchPulls`), shown as a column, the
  cursor's under the list (`AppView.branchAbout`) and filtered with `pr:`; a deletion keeps them in
  `AppModel.deletedFrom` for the picker that comes back), the read-only file viewer (Enter on a file, coloured by `CodeView` with TamboUI's highlighter in
  the theme's colours), the local diff (`v`, `RepoPopup.Changes`; Enter on a line opens `RepoPopup.File` at `DiffText.Layout.fileLineAt`, with the diff in `File.back`), the file finder (`/`, `RepoPopup.FindFile`, ranked by `FileFinder` over `FileTree.paths`, on a GitHub tree too), the text search (`g`, `RepoPopup.Search`, `Effect.SearchFiles` running `Git.grep`, which stops git past its limit through `Processes.head`; a match opens `File` at its line with the search in `back`, and `FileTree.revealed` leaves the tree on the file), the commit form (`C`, `RepoPopup.Commit`, of the
  files `space` marked in `FileTree.marked`) and the new pull request form (`n`, `RepoPopup.NewPull`, also on the pull
  requests tab). `l` (`Command.HISTORY`, which is `EDIT_LABELS` off the overview) opens `RepoPopup.History` on any
  overview, cloned or not: the default branch's commits in a `PullPopup.Commits`, newest first; a move onto the last
  commit read asks the next page (`Effect.LoadHistory`, `History.reading`), and Enter holds one commit's diff. `CommitGraph`
  works out the lanes, a pure fold over the commits: a new page extends it and never changes a row drawn. The first page
  asks the tags too (`Effect.LoadHistoryTags`, `History.tags`, a page at a time up to `HistoryTags.MAX_PAGES`). `/` opens
  a `CommitSearch` on either side (`RepoPopup.CommitLog`, which `History` and `CloneGraph` share): `CommitLog.shown` is
  the list on screen, while the diff stays in `commits`. Enter runs `Effect.SearchCommits` and `Effect.LoadTaggedCommits`,
  both answered by `onCommitsFound` under their own ids. `g`
  (`Command.COPILOT`) shows or hides it. In a clone, Tab switches to `RepoPopup.CloneGraph`, which reads `Git.log` (every
  branch and tag, or the one `b` picks) and keeps the history in `back`. `i` (`Command.ASSIGN`) opens
  `RepoPopup.GitDetails`: the figures (`Effect.LoadStats`, answered in steps through `onStats`) and, on Tab in a clone,
  `Git.settings`, masked by `GitSetting` before they reach the state. `b`
  there opens `RepoPopup.GitHubBranches` (also `b` on an overview that is not cloned): GitHub's branches with
  `Branch.Gap`, read-only, filtered as typed (`AppState.filtering`); it keeps the history in `back` for Esc, and Enter
  opens a new `History` of the branch chosen, or of the full name typed when no branch read has it. `c` there opens
  the same picker with `GitHubBranches.comparing` (`RepoPopup.Comparing`: the side picked, the ref on the other side,
  the comparison to go back to), which reads GitHub's tags too (`Effect.LoadTags` under the branch read's id, answered
  by `onGitHubTags`) and lists them under the branches. Enter opens `RepoPopup.Compare` (`Effect.LoadCompare`,
  `onComparison`): a `PullPopup.Commits` newest first, keeping the history in `back`; `v` sets its diff to the files
  that came with the comparison, Enter to one commit's (`onDiff`), and the cursor on the last commit read asks the older
  ones (`Effect.LoadCompareCommits`, `Compare.reading`, `Compare.withOlder`). `c` and `b` there open the picker for the
  base or the head, `s` swaps them. Opened on the
  overview of a repository that is not cloned, it carries `GitHubBranches.overview` instead of `back`, and Enter
  sets the branch of `RemoteFiles` (`RepoWork.remote`): `Effect.LoadRemoteFiles` reads that branch's tree into
  `RepoWork.files`, the same `FileTree` a clone fills, then its README. `l` there lists that branch. Enter on a file
  opens `RepoPopup.File` with its `commit` (`Effect.ReadRemoteFile`, at the tree's commit), and with `markdown` for
  any Markdown file (`Readmes.markdown`, whatever its folder and case), laid out by `CommentText`; `o` opens it on GitHub and `e` does nothing. `b` in any `RepoPopup.File`
  sets `File.blaming` (`RepoPopup.Blaming`, `Effect.LoadBlame`): a cursor on a line, a gutter drawn by
  `AppView.blameSpans`, and Enter holds that line's commit as a `PullPopup.Diff` (`Effect.LoadCommitDiff` from
  GitHub, `Effect.LoadLocalCommitDiff` with `git show` in a clone), answered through `onDiff` as the history's is. From `AppView.WIDE`, the
  overview, cloned or not, puts `AppView.readmeTile` beside the files: `RepoWork.readme` (`ReadmeTile`), GitHub's
  through `onReadme`, or the clone's, chosen by `Readmes.choose` and read from disk with the files (`Effect.LoadRepo`),
  through `onLocalReadme`. `R` (`Command.REPLY`) on the overview sets `ReadmeTile.focused` (`AppView.readmeFocused`):
  `AppModel.readmeCommand` then takes the scroll keys, Enter (the whole README in a `RepoPopup.File`, from the text
  held) and Esc, and `KeyMap.README_HINTS` fill the bar. Below `AppView.WIDE`, `R` opens that popup at once. A GitHub
  answer after a clone was made is dropped. Both forms edit a `RepoPopup.Message` and follow the new issue flow: Ctrl+S proposes, Enter in
  `confirmDialog` runs. `RepoPlan.commitRefusal`, `pushRefusal` and `pullRefusal` say why a step must wait. `P`
  proposes `RepoOperation.PUSH` on a repository and shows the list elsewhere. On the issues tab, `n` opens the new issue popup
  (`RepoPopup.NewIssue`): the template chooser, then the editor (`NewIssue.Draft`, a title and a `TextEdit`; Tab moves
  between them, as `Mode.EDIT` turns Tab into `NEXT_TAB`), then the confirmation, which `confirmDialog` asks while the
  popup is `proposed`. `n` on an issue screen opens the same popup with `NewIssue.parent` set: it is the one
  `RepoPopup` that `AppState.repoPopup` lets over an open issue, and `AppModel.onIssueCreated` then keeps the parent on
  screen and reads its `LINKED` part again. `K` on an issue opens `PullPopup.Relations`: its rows are
  `Relations.rows` of the linked items (no closing pull request), `Delete` proposes `RELATE` with a
  `PullChange.Relate`, and `a` opens `Relations.Add` (Tab picks the relation, `DUPLICATE_OF` last since it closes the
  issue; `x` on an issue's proposed close as not planned opens it with that relation; `Add.candidates` filters the issues tab's
  items or takes a typed reference). The popup waits behind the confirmation, stays while the change runs, and its rows
  come back with the `LINKED` part read again. `RelationText` words the question and the result. Esc goes back to the tab, or to the dashboard when
  the pull request was opened from there. Tab and Shift+Tab leave the pull request for the repository tabs, since Esc is
  contextual and can send you home.
- The feed (`Screen.FEED`, state in `Feed`) takes every key in `AppModel.feedCommand`. `F` is `Command.FORKS`, which
  the model turns into the feed on the dashboard and the inbox. A row is a `FeedGroup`: the same verb, repository, actor
  and subject within `FeedGroup.TOGETHER`, or one repository's stars or forks. `openFromFeed` switches on
  `FeedEvent.Subject`; what it opens has `home` set to the feed. A push opens `RepoPopup.History` on the commit it ended
  on, since its branch may be gone. `Effect.LoadFeed` answers twice: `onFeed`, then `onFeedTitles`; or once with
  `onFeedUnchanged` on a `304`, which keeps the rows and their titles (or fills them from the events of that source's
  last read, after `Feed.from` cleared them). Each answer starts `Effect.WaitFeed` for GitHub's `X-Poll-Interval`
  (`Feed.waitId`); `onFeedDue` reads again only while the feed is on screen, and `AppModel.withFeedShown` reads a feed
  shown again once its wait is over. `Feed.fresh` holds the events a read found beyond the groups read (by id: GitHub
  lists some late), marked `●` until the feed stops being home. `/` filters the events read (`Feed.filter`,
  `Feed.QUALIFIERS`, by `FeedEvent.Kind`); `AppModel.withFeedFilterSaved` saves the keyword once typing ends
  (`Effect.SaveFeedFilter`, `FeedFilterFile`), and `restoreFeedFilter` reads it back at start. `Feed.source`
  (`FeedSource`) says whose activity it is: `c` (`Command.CHANGE_SCOPE`) cycles it (`AppModel.nextSource`), and `A`
  (`Command.WITHDRAW_REVIEW`) on the overview shows the repository's with `screen` the feed and `home` unchanged, which
  is how Esc knows to go back to the repository once the note and the filter are cleared. A new source clears the rows
  and the new-event marks (`Feed.from`): they would be someone else's. The filter stays across sources.
- The actions tab (`Section.ACTIONS`, state in `ActionsTab`) is not a `Pane`, and `RepoWork.onItemList()` is false on
  it: it has no marks. It keeps its own filter (`RepoWork.filter()` reaches it, with `ActionsTab.QUALIFIERS`) and its
  own order (`RunSort`). Its read-only popups are `RepoPopup.Workflows` (`w`) and `RepoPopup.Run` (Enter on a run),
  which shows the run, its jobs and its artifacts (`Run.artifacts`, whose `cursor` is set while the cursor is on one),
  then the jobs with their steps once Enter opens one (`Run.stepsShown`), then the log of a job (`Run.log`); Esc closes
  them one at a time (`RepoPopup.readOnly()`). `Run.rows()` lists its jobs and, with `stepsShown`, the steps of the
  `unfolded` ones; `cursor` is the job and `step` the step in it. A log is laid out by `LogText`, as `DiffText` lays out
  a diff, and opens at its first error, or in the step it was opened on. `LogSteps` finds where each step starts in it
  from the steps' times and the runner's own lines, since the log does not name them. A diff's `Layout.anchors` gives
  the line of a patch each row shows (`DiffText.Anchor`: side, number, GitHub's `position`, hunk);
  `PullPopup.Diff.cursor` and `mark` choose rows, and `Layout.lines` turns them into the lines a GitHub comment or link
  takes, or none when a range leaves its hunk. A commit's diff read from GitHub outside a pull request carries
  `PullPopup.CommitComments` (read by `Effect.LoadCommitComments` beside the files, matched by their own request id);
  `DiffText` puts each line comment under its line. `c` there opens `RepoPopup.CommitCompose`, which keeps the popup it
  came from in `back` and returns to it, cursor and all, after Esc or the post. `Layout.notes` names the comment each
  comment row shows; Delete on the user's own (`CommitComments.mine`, by the login read when the diff opened) sets
  `CommitComments.deletion`, which takes the keys of the diff until Enter or Esc. `RepoPopup.Dispatch` (`t`) is the
  run-workflow form: it follows the new-issue flow (form, then Ctrl+S proposes, then Enter in the confirmation sends).
  `RepoPopup.Rerun` (`R` in `RepoPopup.Run`, or on a run of the tab, which opens a `Run` loading as its `back` and
  sets `fromList`) offers `Rerun.choices()`: the job under the cursor, the failed jobs when some failed, every job, and
  nothing until `back` has its jobs (`updateRun` feeds `back`). Enter proposes the choice, as the watch popup does;
  Enter in the confirmation runs `Effect.RerunJob` or `Effect.RerunRun`. Esc goes back to the choices, then to the run
  or the tab. `AppModel.rerunRefusal` refuses a run that has not finished. GitHub's acceptance (`onRerun`) shows `back`
  with `WorkflowRun.queuedAgain` and reads it, its jobs and the runs again after `DISPATCH_DELAY`.
  `RepoPopup.CancelRun` (`x` on a run that `WorkflowRun.cancellable`, on the tab or in `RepoPopup.Run`, `back` holding
  the run popup when it came from one) is proposed until Enter (`KeyMap.CANCEL_RUN_HINTS`: Esc is *keep running*), and
  Esc goes back to `back` or the tab; `updateRun` feeds `back` meanwhile. Once GitHub accepts, the run becomes
  `WorkflowRun.asCancelling`, and `WorkflowRun.after` keeps it so across reads of the same attempt until GitHub says it
  finished: `onRuns` (`runsWhileCancelling`) and `onRun` read it again every `FOLLOW_INTERVAL` while it is cancelling,
  the runs only while the actions tab is shown, and `jobsOnceCancelled` reads the popup's jobs once more, under a new
  request id, when either answer first shows it finished. `RepoPopup.ApproveRun` (`a` on a run that
  `WorkflowRun.awaitsApproval`) reads the run's pull request first, then is proposed until Enter. Both approvals word
  their confirmation with `RunApprovalText`, red when the pull request changes `.github/`.
- `W` (`Command.WATCH`; `w` stays `RESET`) on a pull request or an issue proposes `PullPlan.subscriptionToggle` of
  `DetailScreen.subscription`, and `KeyMap.withSubscription` puts it in the status bar. On any other repository tab it
  opens `RepoPopup.Watch` (`Effect.LoadWatch`): `Watch.CHOICES` in GitHub's order, Enter on another state sets
  `proposed` for `confirmDialog`, and Enter there runs `Effect.Watch`. The popup stays after `onWatched`, with the new
  state marked and the note, since the repository's note line shows only on the overview.
- `$` (`Command.SECURITY`) on any repository tab, never over a pull request or an issue, opens `SecurityPopup`
  (`Effect.LoadSecurityAlerts`, answered by `onSecurityAlerts`), drawn by `SecurityView` with its hints. `SecurityModel`
  (`model.security()`) has its keys and its answers, and reaches the rest of the screen through `ModelHost`: one section per `SecurityKind`, as tabs on its first
  line, the alerts sorted by `SecurityPopup.ORDER` (worst, then newest first), `r` reading the first page again with the list
  kept (`SecurityPopup.rereading`, which marks `Paging.reading` so no later page joins the list it replaces). The next page
  is read on movement (`SecurityModel.moveSecurity`, `SecurityPopup.grown`), as the large-lists skill describes. `/` types the keyword of
  the kind shown (`SecurityPopup.Choices`, one `ListFilter` per kind, kept across `Tab`), matched by `SecurityFilter` over
  `FilterQuery` with each kind's qualifiers; `SecurityPopup.rows()` is the filtered list, memoised, and `cursor` is a place
  in it. While it is typed (`SecurityPopup.typing`, which `AppState.filtering` reads) `securityFilterCommand` takes the keys.
  `has:fix` runs `Effect.LoadAlertFixes` once (`SecurityPopup.Fixes`, `SecurityModel.lookUpFixes`). `S` opens the shared
  `AppState.SortMenu` with `AlertSort.choices(kind)`; `applySort` gives the choice to the popup, kept per kind in
  `Choices.sorts`, and `AppView.render` draws the popup under the menu. `Tab` and `Shift+Tab` (`NEXT_TAB`, `PREVIOUS_TAB`) move round the kinds in the enum's order `y` (`Command.COPY_SHA`) copies an alert's identifier (`SecurityModel.copyIdentifier`,
  alternating through `Choices.copied`). `SecurityModel.securityMemory` keeps, per repository and for the session, the kind
  `$` opens on and the kinds GitHub refused (`Choices.refused`, dimmed by `SecurityView.tabStyle`).
  (`SecurityPopup.switched`), whatever their number, and read the new kind afresh: an answer for the kind left is dropped by
  its id. A code scanning alert's page reads the alert alone first (`Effect.LoadSecurityAlert`, its id in
  `AlertPage.readRequestId`, answered by `onSecurityAlert`), and Enter there opens its file in `RepoPopup.File` at the
  alert's commit and first line (`openAlertFile`), with the popup as its `back`; when Esc comes back while the read is
  still pending, its dropped answer is asked for again (`backTo`). What Enter does on a page is `SecurityView.alertEnter`,
  for both the hint and the key line. Enter opens `SecurityPopup.AlertPage` over the list; for a Dependabot alert it runs
  `Effect.LoadFixingPull` under its own id (`AlertPage.fixRequestId`, matched by `SecurityPopup.waitsFor`). Enter on the page
  opens the fixing pull request as Enter on the pull requests tab does, the popup kept in `RepoWork.popup`: hidden by
  `AppState.repoPopup` while the pull request is open, it shows again when Esc closes it, and `closeDetail` puts back
  the tab the popup was opened over (`SecurityPopup.Choices.over`), not the pull requests tab. The page's description is
  laid out by `CommentText` and scrolled within `SecurityView.alertTextRows`. The list keeps its cursor, ties its order
  and asks a read alone by `SecurityAlert.id()` (`Effect.LoadSecurityAlert.id`), never by a number: an advisory has
  none, and its page's title shows `SecurityAlert.reference()` (`#12`, or the GHSA identifier). The tabs take
  `SecurityKind.label()` when they all fit beside the count, otherwise `shortLabel()` ("Code", "Secrets"), so four
  fit at 60 columns. The advisories tab lists every state (`SecurityKind.openOnly()` false: the count says `in all`,
  the empty list `No security advisories`); Enter shows the advisory from the list (`AlertPage.shown`, no read) and
  does nothing on its page. A new kind of alert adds a `SecurityKind`, a `SecurityAlert` record and a case in each
  `switch` on them (`SecurityClient.alerts` and `alert`,
  `SecurityModel.alertDescription`, `openAlert` and `alertCommand`, `SecurityModel.securityUrl`, `SecurityView.securityDialog`,
  `alertAbout`, `alertDialog` and `alertEnter`). A secret scanning alert is read alone as a code scanning one is, for
  every place its secret was found; its page lists them (`SecurityModel.secretDescription`) and Enter opens the first one
  (`openSecretLocation`): a commit's file through `openFileAt`, as for code scanning, any other place on GitHub.
- `x` (`Command.CLOSE`) in the security popup, on the list or the page, dismisses the alert `SecurityPopup.dismissable()`
  names: a `NumberedAlert` only (an advisory gets a note, never a dismissal) and only an open one. The steps live in
  `SecurityPopup.Dismissal` (`Step.REASON`, `COMMENT`, `CONFIRM`, `RUNNING`): the reasons are `DismissReason.of(kind)`,
  the comment is typed in `FILTER` mode (`AppState.filtering`, `SecurityModel.type` through `typingDismissal`) and capped at
  `DismissReason.MAX_COMMENT`, and `AppView.confirmDialog` asks `dismissalQuestion` (repository, kind, number, reason,
  comment). Enter in the confirmation alone returns `Effect.DismissAlert`; `Esc` goes back one step (confirmation to
  comment to reason to none), and while it runs only `q` answers. `onAlertDismissed` matches the dismissal's own
  request id, puts GitHub's answer on the page with what it leaves out kept (`keptOver`: a secret's places, a rule's
  help), notes `Dismissed #n: reason` and returns a new `LoadSecurityAlerts` (`SecurityPopup.rereading`), so the alert
  leaves the open list; `onAlertDismissFailure` closes the steps and notes `Not dismissed: …`. While a dismissal is
  under way the popup is no longer `readOnly()`. `x` on a dismissed or resolved alert starts `Dismissal.reopening` instead: no reason nor
  comment, straight to `CONFIRM`, where Esc gives it up and Enter returns `Effect.ReopenAlert`; its answer goes through
  the same `onAlertDismissed` steps (`onAlertReopened`), worded `Reopened #n`, and `SecurityView.reopenQuestion` asks it. Marks are
  `SecurityPopup.Choices.marked` (dropped by Tab through `stoppedTyping`); `x` with marks starts `Dismissal.of(list)`, whose
  confirmation returns `Effect.DismissAlerts`, counted by `onAlertDismissStep` and closed by `onAlertsDismissed` (a
  `Step.DONE` lists the refusals).
- **Never show a secret.** A secret scanning alert holds no secret (`SecretScanningAlert` has no field for it), and no
  view, note, hint or message may add one: show the kind of secret (`typeName`, `secretType`) and where it was found,
  never a value, a snippet or a comment that may repeat it. Opening the file at a place is the user's own content.
  `SecretNeverShownTest` renders every security frame with a secret in GitHub's answers and must stay green.
- `T` (`Command.TAGS`, which is `DRAFT` off the overview) opens `RepoPopup.Tags` on any overview, cloned or not, and
  in `RepoPopup.History`, where it keeps the history in `back` and, in a clone, the commit under the cursor in
  `target`. `Effect.LoadTags` reads the clone's tags (`onLocalTags`, with `Tag.Remote` from the push remote) or
  GitHub's (`onGitHubTags`). Letters type the filter while `Tags.typing()`. Enter on `Tags.newName()` opens
  `RepoPopup.NewTag` (its `back` is the tags), which follows the commit form: Ctrl+S proposes, Enter in
  `confirmDialog` runs `Effect.CreateTag`, and `onTagCreated` puts the tags back with `Tags.reading`, which keeps
  the old list on screen and moves the cursor to the new tag once read. Without a clone (`NewTag.onGitHub()`),
  Ctrl+S runs `Effect.CheckGitHubTag` first (`NewTag.checking()`): `onGitHubTagTaken` keeps the form with a note,
  `onGitHubTagFree` stores the commit in `NewTag.commit` and proposes, and Enter runs `Effect.CreateGitHubTag`;
  its refusals come back through `onTagRefused`, as git's do. Enter on a tag `RepoPlan.tagPushRefusal`
  accepts sets `Tags.pushing` for `confirmDialog`; Enter there runs `Effect.PushTag`.
- On the overview of a clone, `z` (`Command.LOCK`, which locks a conversation elsewhere), `E` (`Command.REMOTES`,
  which `AppModel.command` turns into `EDIT_TITLE` wherever `remotesKey()` is false) and `Y` (`Command.WORKTREES`) open
  `RepoPopup.Stashes`, `Remotes` and `Worktrees`. The three share a `RepoPopup.ListState` (the list read with
  `Effect.ReadClone`, the cursor, a `LineInput` being typed, which `AppState.filtering` reads through
  `AppState.lineInput`, the `CloneChange` proposed and the one running) and `AppModel.listCommon` for the keys they
  share. Enter in the confirmation runs `Effect.ChangeClone` (`Git.change`), and `onCloneChanged` keeps the popup
  with git's answer, reads its list again and reloads the repository. `CloneChangeText` words each question.
  `RepoPopup.DefaultBranch` is the `U` choice: Enter proposes its row through `propose`, so the popup waits behind
  the confirmation. `RepoPopup.PushTarget` picks a remote for `P` (`RepoPlan.chosenRemote`, carried in
  `Effect.Run.remote`) or for a tag (`PushTarget.back` holds the tags, and Enter in its own confirmation puts them
  back running `Effect.PushTag`). A remote blocked against pushes (`GitStatus.blocked`, `GitRemote.BLOCKED_URL`) is
  refused by `RepoPlan.pushRefusal`, the tag push and the branch deletion, with `RepoPlan.blockedWords`.
- The commits of the last year are `RepoWork.commits` (`YearCommits`), read by `Effect.LoadYearCommits` only when the
  overview shows (`AppModel.withCommitsShown`), so a pull request opened from the dashboard does not ask for them. The
  read can wait seconds for GitHub: `GhLunaApp.stopUnwantedCounts` interrupts it once `AppModel.wantsCount` says no. `AppView.yearLines` decides from the terminal's size and the facts alone, never from the answer or the note, so
  that nothing moves when they come.
- The `Top` line under them is `RepoWork.committers` (`TopCommitters`), read, kept and stopped with them but with its own
  request id, by the popup's `Effect.LoadCommitActivity`: `onCommitActivity` tells the two apart by id. It keeps only the
  few people the line can name, worked out when the answer comes.
- `I` on the overview (`Command.ASSIGNEES`, which picks assignees elsewhere) opens `RepoPopup.CommitActivity`, read with
  `Effect.LoadCommitActivity` and stopped by `wantsCount` as above. It keeps the whole `Activity`, so Tab only works out
  the `Figures` of another period, in the model and not on every frame. `AppView.activityShares` splits the rows between
  the graph and the people for the view and for the scroll of the model, and gives the popup one height for every period.
- `L` on the overview (`Command.EDIT_LABELS`, which edits labels elsewhere) opens `RepoPopup.Topics`, read with
  `Effect.LoadTopics`. It follows the tags: letters type the filter while `Topics.typing()`, Enter on
  `Topics.newName()` and Delete on `Topics.selected()` set `Topics.proposed` for `confirmDialog`, and Enter there runs
  `Effect.ChangeTopic`. `onTopicChanged` puts GitHub's answer in the popup and in `RepoInfo.Details.topics`, which the
  overview's GitHub tile shows. The overview reads the topics after the repository's facts (`onRepoTopics`); a refresh
  keeps the old ones until then.
  Then the licence, the watch state and the stars, in one GraphQL read (`onRepoLicenceAndWatch`, or
  `onRepoLicenceAndWatchFailed` when it fails): a null watch state is `Watching.UNKNOWN` and keeps the stars and the
  licence; a failed read sets `Details.starsRefused`, which `RepoPlan.starRefusal` reports instead of asking. The licence
  is kept through a refresh, but `reloadRepo` sets `RepoInfo.Watching.ASKING` and `withStarsAsking`, so the tile's top
  right never shows an old state as current. The watch popup's `onWatching` and `onWatched` update it too.
  `RepoPopup.Watch.read` says whether GitHub answered, so a null state offers the three states with none marked.
- `,` on the overview (`Command.SETTINGS`) opens `RepoPopup.Settings`, read with `Effect.LoadSettings`. It holds the
  settings GitHub has (`saved`) and the user's (`draft`); `changes()` is what differs, marked `*`, listed by
  `confirmDialog` and sent by `Effect.ChangeSettings`. `editing` is the description typed in its own row
  (`AppState.editingText`). `onSettingsChanged` puts GitHub's answer in the popup and the description on the overview.
- The discussions tab (`Section.DISCUSSIONS`, state in `DiscussionsTab`) has its keys and answers in `DiscussionModel`,
  behind `ModelHost`, and its layout in `DiscussionView`: `AppModel` and `AppView` only route to them.
  `DiscussionScreen` (`RepoWork.discussion`) is one discussion open over the tab. It is not a `DetailScreen`: none of
  the keys that change a pull request or an issue reaches it, and `detailOpen()` is false. Its answers are matched by its
  own request id, and its cursor follows the id of the comment (`DiscussionScreen.answered`).
- The releases tab (`Section.RELEASES`, state in `ReleasesTab`) follows the actions tab: no marks, its own filter
  (`ReleasesTab.QUALIFIERS`) and order (`ReleaseSort`), read the first time it is shown. Enter opens
  `RepoPopup.ReleasePage`, read-only, from the list already read: the notes (laid out by `CommentText`) and the files.
  Tab moves the arrows between the two; `AppView.releaseNotesRows` is the notes' height, shared by the view and the
  model's scroll bound.
- `O` (`Command.COPY_LINK`) never reaches a screen: `AppModel.command` runs `o` (`OPEN_BROWSER`) instead and turns the
  `Effect.OpenUrl` it gets into an `Effect.Copy`, so every screen where `o` opens a link copies it with no handler of
  its own (`AppModel.copyLink` names a release and picks a release's file). `AppView.hintsFor` adds the `O` hint after
  `o` through `KeyMap.withCopyLink`. `GhLunaApp` tries `Clipboard.commands`, then
  writes `Clipboard.osc52` through the TamboUI backend on the render thread, and reports a `Note` through
  `AppModel.onCopied`, which shows it where the screen on view shows notes. An OSC 52 copy cannot be confirmed, so its note is information, not a success.
- On a header too narrow for the tabs and the repository's name, the tabs take their short labels
  (`Section.shortLabel()`): "Pulls" instead of "Pull requests". Narrower still, the brand drops its name, then only
  the tab on screen keeps its count, and last the repository's name goes: the tabs are never cut.
- On the dashboard, `space` marks pull requests and issues, and `a`, `m` or `x` proposes a bulk change on the marked
  pull requests, or on the one under the cursor when nothing is marked. `i` and `u` assign or unassign the user on the marked items, or on the one under the cursor. The
  repository pull requests and issues tabs do the same, each on its own marks. The bulk proposal waits in the
  confirmation popup until Enter confirms it or Esc cancels it. On a proposed close that names an issue, `x` again switches the reason
  between completed and not planned (`PullOperation.CLOSE` and `CLOSE_NOT_PLANNED`). `x` proposes `REOPEN` instead on
  a closed (not merged) item, or on marks that are all closed; on a pull request or an issue screen it does the same
  from the state read (`PullPlan.reopenRefusal`). On a merged pull request's screen, `x` proposes `REVERT`
  (`PullPlan.revertRefusal`): GraphQL `revertPullRequest` opens a new pull request, and only the pull requests tab is
  read again. `P` (`Command.PUSH`, which pushes only on the overview) proposes
  `PIN`, or `UNPIN` on a pinned issue: on an issue screen from `Issue.pinned` (`IssuePlan.pinToggle`), on the issues
  tab from the marks, or the cursor, unpinning only when every one is pinned. A bulk pin runs one issue at a time. On a
  pull request or an issue screen, `z` (`Command.LOCK`) opens `PullPopup.Lock`, whose row proposes `LOCK` with a
  `PullChange.Lock`, or proposes `UNLOCK` at once on a locked conversation (`DetailScreen.lock`,
  `PullPlan.lockToggle`). `t` proposes `MARK_READY` or
  `CONVERT_TO_DRAFT` from the items' `draft` flag, refused when the marks mix drafts and ready pull requests. `l` opens the bulk label picker
  (`BulkLabels`, held in `Dashboard.Bulk.labels` and shown by `AppState.bulkLabels()`): `chosen` is what every
  item gets and `dropped` what comes off, a label only some have being in neither until chosen; Enter proposes `RELABEL` with a `BulkLabels.Change` in `Proposal.names`, and the picker waits behind the confirmation
  so Esc goes back to it. `I` (`Command.ASSIGNEES`) opens the same picker for the assignees: `BulkLabels` and
  `PullPopup.Labels` carry a `Picking` (labels or assignees), whose `operation()` is `RELABEL` or `REASSIGN`; the
  assignees' logins travel in `Proposal.names` too, and `WorkItem.assignees` says what each item has. On a pull
  request only, `Q` (`Command.REVIEWERS`) opens `PullPopup.Labels` with `Picking.REVIEWERS`: ticked are
  `PullRequest.reviewRequests`, read with the head; `Effect.LoadReviewers` reads the assignable users and the teams
  (`Reviewers` names a team `org/slug`), and Enter proposes `REQUEST_REVIEWS` with a `PullChange.Reviewers`.
  `AppModel.reviewersKey` turns `Q` into `QUIT` wherever the picker cannot open, so `Q` quits as `q` everywhere else.
  Keep the same confirm-first rule for any new change.
- Marked items of several repositories open the label picker on the labels they all have (`Effect.LoadCommonLabels`,
  `BulkLabels.common`); the assignee picker refuses them.
- The results of an issue and pull request search take the same changes: `GlobalSearch.bulk`, whose keys
  `AppModel.searchBulkCommand` takes first. `listBulk`, `setListBulk`, `listMarks` and `listSelected` answer for the
  list on screen, so a new bulk change goes through them. Code search has no marks.
- The Search tab is `GlobalSearch`, on issues and pull requests, or on code while `CodeSearch.shown`; `typed`, `sent` and
  `cleared` act on the one shown. A row of `CodeSearch` is a matching line (`CodeMatches.Hit`). Enter runs
  `Effect.ReadFound`, and `CodeJump.File` finds the line by looking for the hit's excerpt in the file read. `g` on an
  overview without a clone keeps `home`, so `AppState.searchOverRepository` tells Esc to go back there.
- On the repository list, Enter while the filter is typed (`PickerState.wantsSearch`) asks GitHub's repository search
  (`Effect.SearchRepos`, `RepoLister.search`) instead of opening; `PickerState.search` (`PickerSearch`) holds the answer
  for that keyword only, and `PickerState.visible` adds what it found under `PickerSearch.GROUP`. A found repository
  opens as any repository that is not cloned does. The picker's filter is cleared by Esc only on the list itself.
- On the repository list, `space` marks up to `PickerState.MAX_MARKS` repositories. `s`, `x`, `a` and `v` go through
  `ListPlan`, which proposes a `RepoAction.Change` for the marks (or the cursor) or refuses it with the reason; the
  status bar offers a key only where `ListPlan.offer` would not refuse. `RepoAction.Bulk` is the popup: a fork
  deletion first runs `Effect.CheckForks`, then any change hard to take back waits for `Bulk.phrase()` to be typed.
  `Effect.ChangeRepos` runs the targets one after the other and reports each through `onRepoChangeStep`.
- `/` filters the list on screen, `h` shows or hides stale items and `S` opens the sort popup (`AppState.SortMenu`), with one `ListFilter`
  per dashboard tile and per repository tab (the picker keeps its own filter and `RepoSort`). The keyword is parsed by
  `FilterQuery`; a new qualifier goes in the list's matcher, in its `QUALIFIERS` (suggested while typing) and in the table in `docs/configuration.md`. `AppModel.move` ends
  typing (`stopTyping`) and keeps the keyword, so a list key acts on the filtered item after a cursor move. The pull request screen loads
  its parts (`PullScreen.Part`) separately: keep each tile independent, and after a change, read again only the parts
  it changed.
- A pull request's place in a stack (`WorkItem.stack`, `PullRequest.stack`) is `AppView.stackTag` (`⧉ 3/5`) before
  its title in a list row, in the cells of the title, dropped as the sub-issue tag is when the row is short;
  `AppView.stackFact` words it in the selected item's facts, and the pull request screen has a `Stack` line. It comes
  with the list's own read, never a request per row.
- `S` (`Command.SORT`, which sorts a list) on a stacked pull request opens `PullPopup.Stack`; the stack itself is
  `PullScreen.stack` (`StackRead`), read by `Effect.LoadStack` and answered by `onStack` under its own id, so `[` and
  `]` (`NEXT_LINK`, `PREVIOUS_LINK`, which choose a link on the texts that have them) can use it without the popup:
  `StackRead.move` holds a move asked before the stack arrived. `openStacked` keeps the screen left in `back`, with
  the popup when Enter opened from it, and carries the stack over; Esc back to a screen that had read its stack reads
  it again (`closeDetail`). `AppView.backName` names the stack in the Esc hint.
- `m` on a stacked pull request opens `PullPopup.StackMerge` instead of `PullPopup.Merge`: the methods only, then
  `confirming` asks the question naming `Stack.mergedWith`, read again on `m`. Enter runs `Effect.MergeStack`; a
  pending answer returns `Effect.PollStackMerge` (`STACK_POLL`, then `STACK_POLL_LATER`), which `GhLunaApp` waits for
  on its own thread. The merge lives in `AppModel.stackMerge`, outside the screens, so its answer is matched by its id
  wherever the user is; `AppModel.state()` hands it to the view, which draws `StackMerge.summary` above the status bar
  until the next key. Never send a stacked pull request to `RunPull`'s merge: `PullPlan.refusal` refuses every merge
  operation for one.
- `K` (`Command.RELATIONS`, which has no use on a list) on the pull requests tab opens `RepoPopup.Stacks`
  (`Effect.LoadStacks`, `onStacks`). Enter opens the top pull request with `PullPopup.Stack` and its `StackRead`
  already asked (`openStackOf`), before the head says which stack it is in: `stackRead` and the popup accept the
  stack read until the head arrives. The stacks popup stays in `RepoWork.popup`, hidden while the pull request is
  open, so Esc comes back to it.
- The layout is designed for 80×24 and must still work at 60×16. From 100 columns, the overview places its tiles side
  by side. Check both sizes when you change a layout.
- Every proposal (pull request, issue, overview, bulk) is asked in one confirmation popup (`AppView.confirmDialog`).
  There is no "next step" tile: the screens do not list their keys in the body.
- `e` on a clone's file returns `Effect.EditFile`. TamboUI cannot lend the terminal, so `GhLunaApp.run` stops the
  screen, runs `Editor` (`process`), and starts a new screen on the same model, which `AppModel.onEdited` refreshes.
  Results that arrive meanwhile wait in `GhLunaApp.held`. On the JVM, `GhLunaApp` makes JLine use its exec terminal
  (the native image has no other): JLine's FFM terminal leaves a thread reading the keys that takes the editor's first one.
- The status bar lists the keys that work on the current screen, most relevant first. On the overview of a clone,
  `RepoPlan.gitSteps` puts the git step allowed now (commit, push, new pull request) right after Esc. On a narrow terminal, "back to
  …" shortens to "back", then the least useful hints go first. Never drop `? help` or `q quit`. What runs and what the
  last change reported take one line above the status bar, only while there is something to say.
- `!` (`Command.DOCTOR`) opens the doctor popup (`AppState.doctor`, a `Doctor`) over any screen, even the help:
  `AppModel.dispatch` gives it every key first, and only the quit question goes over it. `Effect.Diagnose` runs
  `DoctorClient.diagnose` (read-only: `GET /user` for the login and `X-OAuth-Scopes`, `GET /rate_limit`, and
  `--version` of the tools and the coding agents on the `PATH`), and `DoctorText` lays the `Diagnosis` out (its `Security` row from
  `SignedIn.securityScope`: `repo` or `security_events`, never added to the required `Scope.USED`) for the popup and for the plain
  text `y` copies. The status bar never offers `!`: only the help lists it.
- `:` (`Command.AGENT`) opens the agent popup (`AgentPopup`, held with the runs in `AgentState`, which the model keeps
  outside the screens as it does `stackMerge`, and `AppModel.state()` hands to the view). `AppModel.dispatch` gives it
  every key after the doctor's; `act` sends it typed and pasted text. `AgentTarget.on` alone says what
  `:` asks about, for `AgentModel.openAgent` and for the hint of every status bar: where it is empty, the key does nothing
  and is not shown. Add a place to ask from there, never in one of the two. On the overview of a clone it
  starts `Effect.FindAgents` (`AgentPopup.Looking`, answered by `onAgentsFound` with an `AgentLookup`): a refusal shows
  as `AgentPopup.Refused`, a folder git may not run in as `AgentPopup.TrustingGit`, a folder not trusted for agents as
  `AgentPopup.Trusting`, whose Enter returns
  `Effect.TrustAgentFolder` with the `AgentTrust.Inspection` shown (never a fresh one), then, with
  several agents installed, `AgentPopup.Choosing`: the list of them, whose Enter keeps the agent for the session
  (`AgentState.chosen`) and which holds the `Asking` it goes on to, so Esc on the question comes back to it with the text
  kept. Then `AgentPopup.Asking`: the editor, whose Ctrl+S returns
  `Effect.AskAgent` with a new run id. A run is an `AgentQuestion`, matched by that id alone: `onAgentEvents` folds the
  events in, and a run that ended (stopped by `x` at once in the model) or was replaced takes nothing more.
  A follow-up (`R`) keeps the run and its `id` but gets a new `turn`: events, `AskAgent` and `StopAgent` carry the turn, so
  what a stopped question still says is never taken for the reply's answer. It passes `Looking`, `Trusting` and `Asking`
  again with `follows` set.
  Ctrl+O there (`Command.AGENT_MODEL`) opens `AgentPopup.Models`, which holds the `Asking` to go back to and is typed in as a
  filter (`AgentState.filtering`). `AgentState.models` (`AgentModels`) keeps each agent's list, read once by
  `Effect.ListModels` (`onAgentModels`, matched by the listing's own id), and the model chosen. The run takes it at Ctrl+S
  (`AgentQuestion.model`), and every effect that starts its agent again carries the run's, never the one chosen since.
  `AgentState.quotas` (`AgentQuotas`) holds what is left of each plan: opening `AgentPopup.Choosing` returns
  `Effect.ReadQuotas`, answered per agent by `onAgentQuota`. `Agents.quota` keeps an answer for a minute, for the doctor too.
  Trust is checked again whenever an agent starts or gets a message. A new effect that starts one must report a
  `TrustNeeded` (`TrustNeeded.of` its failure) to `onUntrusted` with the effect to run again, never as a plain failure:
  the popup's `Resume` then runs it, or fails it on Esc.
  In Herdr, Tab switches a new question to Write and back (`Asking.switchable()`). `Delegation.of` picks the first mode: Write on
  an issue in Herdr, else Read-only. `Asking.verb` names what each mode does (ask, explain, delegate, fix). Sending in Write prepares a worktree from `HEAD` under `WorktreeFolders`, which inherits the clone's trust
  (`AgentTrust.inherit`) and launches at once; `onPrepared` asks only when it could not.
  `Herdr.start` opens the worktree as a workspace, creates the agent's tab there with its variables, then closes the
  first tab: `worktree open` takes no `--env`, so never start an agent in that one.
  Removing the task keeps its worktree for `Y`, unless `space` (`Command.MARK`) ticked the `WorktreeChoice` of the
  confirmation: `Effect.RemoveTask` then runs `AgentTasks.remove`, whose `Removal.Uncommitted` comes back to
  `onTaskRemoved` and asks again (`Mode.DISCARD`), for one task only. A worktree removed elsewhere is said by
  `onWorktreeGone`, from the tab's watch or `Effect.CheckAgents`. A Herdr workspace is matched by its `checkout_path`, never by its id.
  A question opened on an issue carries it (`IssueBrief`, built on Ctrl+S and for the popup from the `IssueScreen` on
  view, matched by `Delegation.context()`). One opened on a row (`AgentTarget.row`) has nothing to build it from: `:` also
  returns `Effect.LoadAgentIssue`, or `Effect.LoadAgentPullHead` beside the files, whose answers fill
  `AgentState.item`, a `DetailScreen` that is never on view, matched by request id and dropped with the popup.
  The brief goes after the question and `IssueBrief.MARK`: `AgentQuestion.question` cuts the
  message there. One opened on the log of a failed job carries a `JobBrief` the same way, from the `LogView` on screen
  (`JobBrief.shown`, which `AgentTarget` reads too). A read-only one
  opened on a pull request or its diff (`Asking.sumsUp`) carries a `PullBrief`: `:` also returns `Effect.LoadAgentPull`,
  whose files wait in `AgentState.pull` until the popup closes, unless the open diff has them. All are cut there, so the
  run shows only what was typed. `a` on a review thread of a diff (`AgentTarget.thread`, `AgentModel.openThread`) carries a
  `ThreadBrief`, always read-only: `Effect.LoadAgentThread` reads the thread again into `AgentState.thread`, and the popup
  previews `ThreadBrief.content` as it is sent. It goes as an argument to Herdr: keep it under `IssueBrief.MAX`.
  In Herdr (`Asking.inTab()`), unless the agent only reads hidden (`AgentKind.readsInTab`, false for Copilot CLI: its
  interface runs what the repository configures), sending a read-only question returns
  `Effect.TabAgent` instead: the run is `AgentQuestion.inTab` and its `InTab` holds the `Tab` Herdr named (pane and
  terminal id, never a position), the messages `pending` until their matching turns appear (one turn each), those given
  up in `kept`, which `R` offers again, and the agent's record.
  `onTabSubmitted` allows `R` to steer the same run from the list or popup while the transcript catches up. Its
  `AgentWork.TabWatch` opens the tab (`Agents.openTab`, `--no-focus`, the agent's `AgentKind.interactive` arguments),
  sends a message once (`Agents.send` keeps it from being a command of the agent's interface with `TabMessage`, and
  `AgentQuestion.shown` takes that off again), only while Herdr says the agent is ready, and reads the record (`agent/RecordReader`, one
  `AgentRecord` per agent) every `FAST` or `SLOW`. OpenCode's is a process each time (`AgentKind.exportsRecord`): it is
  read when `Tab.Look.changes`, Herdr's counter, moved, no closer than `EXPORT_GAP` and at least every `BACKSTOP`; `onAgentRecorded` rebuilds the question, the answer and the state from
  it (`AgentQuestion.fromTab`), so the messages typed in the tab show too. Herdr's state only sets `blocked`
  (`Status.NEEDS_YOU`) or a tab `GONE`: never resend because of it.
  Only the last `RecordReader.MAX_BYTES` of a record are read. When no question is left in them, `AgentRecord` goes on
  with the turn of the question known last, so a very long answer still ends.
  Once the agent is idle for `SETTLED` after a message, `onTabSettled`
  fails a run with a message still `pending`: its delivery is unknown, until its turn shows. Anything that ends a wait goes
  through `InTab.givenUp`, so no text is lost. `Terminal.prompt` throws only when nothing was typed, else it answers
  `Sent.UNCERTAIN`. A follow-up, `t` (focus, or the tab opened again on
  the conversation) and the effects of `x` (`Effect.StopTab`) and `Delete` (`Effect.CloseTab`, the row kept until
  `onTabClosed`) are matched by run id. Outside Herdr, `t` proposes `Effect.OpenAgent` (`Showing.Opening`), and
  `Agents.open` gives the command to run in Herdr App.
  Codex names its own threads and its interface has no option to ignore the user's settings: `CodexTab` has its arguments
  and reads the thread from the terminal title (`Herdr.shown`), which is also what says that it is past its first
  screens. `Tab.thread` keeps it: a tab whose title shows another thread counts as `GONE`, and is never written to nor
  closed.
  A child agent must start in a process group of its own (`Agents.ofItsOwn`): Herdr names a pane after an agent it finds
  in the foreground group, and would show gh-luna's pane as that agent.
  Its links are not a `LinkedText`, since the popup is not tied to the open repository: `Showing.links`
  (`ConversationLinks`) holds the chosen one, known by its target since the rows change while the agent answers, J's
  `TextLinks` and the item being resolved. `openFromConversation` keeps the screen, the open repository and the popup in
  `RepoWork.conversation` (`ConversationBack`), which goes with the open item, and `closeDetail` restores them.
  `AgentPopup.Showing` follows a run; Esc closes it while the run goes on, and `AgentState.reported` puts its line above
  the status bar of every screen until its end was seen. `GhLunaApp` runs the effects through `AgentWork`, off the
  screen's thread: it groups a run's events (`AgentWork.GROUPED`), ticks the screen while a run says nothing, and stops a
  run asked to stop before it finished starting. `AgentAnswerText` lays out the answer's whole paragraphs once and the
  last one again, so a long answer is not laid out whole per word. Never start an agent elsewhere: `Agents` is the only
  way, through `AgentWork.of`.
- A run knows what it is about by `RunKind.context` (`AgentQuestion.item`), which `AgentSubject` keeps in the pane's
  identity. `AgentState.sessions` finds the runs of an item and `AgentState.working` the one that marks its row: both
  run at each frame, so they never read answers. `AgentState.naming` does, for `J` only. `PullPopup.Links` holds run ids,
  never runs, so their state stays live.
- `AgentState.checkouts` holds the real folder and the branch git last gave for each run (`Effect.ReadCheckouts`, run by
  `AgentCheckouts`): `AgentTask.branch()` is only the first branch. `AgentModel.readCheckouts` keeps one read at a time,
  so its effect must reach `GhLunaApp`: a dropped one stops every later read. `AgentState.in` (a worktree) and
  `onBranches` (the branch picker) give the run a row shows, and `AgentState.keeps` why it blocks a removal.
  `AgentCheckouts.keepsWorktree` and `keepsBranch` ask again just before git removes anything.
- `;` (`Command.SHOW_AGENTS`) opens `Screen.AGENTS` from any screen that `AgentModel.agentsReachable` allows, and
  `AppModel.cycleTab` stops on it between the feed and the repository list, with the page it left as `Back`; `:` never
  opens it. `n` there opens `AgentPopup.Picking`, the clones of `ModelHost.clones`, then goes on as `:` on the overview. Its state is `AgentState.list` (`AgentList`): the cursor is a run id, never a row number, and
  `AgentList.marked` keeps run ids. `AgentList.Proposal` names the run to stop or snapshots the finished runs to
  remove. Recheck each snapshot on Enter and the live tab state before closing. `AgentList.Back`
  is where Esc goes: a repository screen comes back only while it is still the open repository, and `showAgents` never
  makes the agents screen its own way back. `g` opens a run's repository with `Screen.AGENTS` as its home, so Esc on it
  returns to the list. `agentsReachable` refuses under any popup that may hold a draft (a detail popup, a repository
  popup that is not `readOnly()`, the bulk labels), and `goToRun` asks once (`droppedComments`) before it drops a
  review's comments not sent. `AgentModel` keeps the runs, the popup and the list outside `AppState`, with their transitions and
  their answers (`model.agents()`), and reaches the rest of the screen through `ModelHost` alone, the interface it shares with `SecurityModel`: keep that small. Code in
  `AppModel` reads `agents.state()`, never `state.agents()`, and asks `filtering()` rather than `state.filtering()`. A run is an `AgentQuestion` with a
  `RunKind`; a session (#470) is a new kind in the same list, and `Status.NEEDS_YOU` is its waiting state.
  `AgentState.MAX_RUNNING` (4) and `MAX_KEPT` (20) refuse a new question with the reason, checked again on `Enter`;
  nothing is queued and no answer is dropped. `Effect.CheckAgents` (`AgentWork.check`) tells the screen why none can
  start. The status bar counts the runs that go (`AppView.agentCount`, not on the agents screen, whose title counts
  them); the row above it (`AgentView.agentLine`) announces only an end not seen yet.
- The agents tab of a repository (`Section.AGENTS`) is the same screen over fewer runs: `AgentRuns` is the runs one list
  shows, `AgentState.within` gives it for a repository, or for the agents screen when empty, and `AppState.agentRuns` for
  the list on screen. Both draw through `AgentView.agentsScreen` and take their keys in `AgentModel.agentsCommand`; what
  that leaves goes on to the repository only when `AppModel.leftToRepository` says so. Each repository has its own
  `AgentList` (`AgentState.repoLists`). In `AgentModel`, `list()` and `setAgentList` are the list on screen, while
  `agents.list()` is always the agents screen's: only that one has a `Back`, a `checkId` and `unavailable`. An answer that comes
  later says so through `say`, which never tells the tab of another repository, and what takes rows away goes through
  `eachList`. Test `AppState.onAgents`, not the screen, for what both do.
- `q` never quits at once: `AppModel.command` turns any `Effect.Quit` a screen returns into `AppState.quitAsked`, the
  quit popup, where Enter or `q` quits and Esc stays. `Ctrl+C` (`Command.EXIT`) quits at once from any mode.

## Keys

- `KeyMap` is the only place that turns a key into an `Action`. Do not match keys elsewhere.
- `GhLunaApp` unbinds TamboUI's focus bindings, so Tab reaches `KeyMap`. Keep that when you change the app loop.
- TamboUI offers a terminal paste to the focused element only, never to the global handlers. `PasteTarget` wraps the
  whole screen and holds the focus to take it: keep it the root element, and give no other element the focus.
- `Enter` confirms or navigates. It never starts a write by itself. Writes need a proposal, then `Enter` to confirm.
  `Enter` never opens the browser either: that is `o` only.
- Tab in `Mode.FILTER` completes a qualifier (`Command.COMPLETE`), so a filter never loses the keyboard to it.
- Text goes to the filter (`Mode.FILTER`), the scope dialog (`Mode.CONTEXT`) or an editor (`Mode.EDIT`: the title,
  the description or a comment). In
  these modes letters are text, never commands, so `q` is typed and only Ctrl+C quits.
- When you add or change a key, update `docs/keys.md` (and the quick start table in `README.md` if it lists the key) and the `KeyMapTest` cases.
- Bracketed paste is on: a paste is one `PasteEvent`. Outside `Mode.BROWSE` it becomes `Action.Paste`; in browse
  mode it is dropped, so pasted text never runs as keys. `AppModel.paste` types it into a filter or the scope, never
  into the name that confirms a deletion.

## Colour and monochrome

- Colour follows the terminal: 24-bit with `COLORTERM=truecolor` or `24bit`, 256 colours with `TERM` containing
  `256color`, otherwise the 16 ANSI colours. `Theme` decides this.
- Colours live in a `Palette`, one 24-bit value per role (accent, statuses, chrome, file viewer tokens). `Theme` draws
  it at the terminal's depth: the nearest of the 256 colours, or one ANSI colour per role. Never write a colour in a
  view: use a `Theme` method, and add a role to `Palette` when none fits.
- Colour carries meaning, never decoration: `reference` for a name the user acts on (a branch, a repository), the
  status roles for a state, `label()` for secondary text and for a neutral fact such as "not a fork". A label keeps
  GitHub's colour through `Theme.labelColor`, which lightens one too dark for a dark screen.
- A new palette is a `Palette.builder(...)` constant added to `Palette.ALL`, then listed in `docs/configuration.md`.
  `GH_LUNA_THEME` picks it by name.
- With `NO_COLOR` or `TERM=dumb`, the screen is monochrome. Key chips and the selection are reversed.
- What `space` marked is an `*` on a main screen (`AppView.marker(selected, marked)`) and a `[x]` in a popup
  (`AppView.checkbox`), never another symbol. See Marks and checkboxes in the `work-on-luna` skill.
- Every status also carries a symbol (`✓`, `!`, `✗`), so the meaning survives without colour. Keep that rule for any
  new status.

## Rendering and tests

- Text from outside (API answers, git output, file contents, names, error messages) can hold control characters.
  `AppView.render` wraps the screen in `Scrubbed`, which runs `TerminalText.scrub` over every cell, so none reaches the
  terminal. Content that is laid out (logs, comments, files, diff patches) is also cleaned with `TerminalText.clean`
  before it is wrapped, so the widths are right; a log first loses its escape sequences whole
  (`TerminalText.withoutEscapes`). Do not draw a screen outside `AppView.render`.
- Render with `Frames.render` into a buffer. Compare the plain text with a golden file in
  `src/test/resources/golden/`, at 80×24 and 120×24 where the layout differs.
- Update golden files only after a deliberate change: `./mvnw test -Dgolden.update=true`, then review the diff.
  A golden diff you did not expect is a regression until shown otherwise.
- Use `ScreensGoldenTest` and `AppViewTest` as the models for a new screen. Test the state transitions in
  `AppModelTest` or `WorkNavigationTest`, not through the render.

## Native image

- TamboUI loads its key bindings and backends from resources. A new resource or provider must be listed in
  `quarkus.native.resources.includes` (see [release and native](release-and-native.md)).

## Profiles

On the repository list, press `J` for the owner. In the scope dialog (`c`), press Tab for the selected or typed login. Use ↑ and ↓ to move, `r` to refresh, `o` to browse, `O` to copy the URL and Esc to return.

`@` opens the author of an entry of a conversation (`AppModel.openAuthor`), from the row or the reader. `ProfileModel.profiled` says who has a profile, for the key and for its hint. `J` stays for what the text links to, so a lone link opens at once.
