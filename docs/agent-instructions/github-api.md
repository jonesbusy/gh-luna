# GitHub access

## Read-only by design

- Every call goes through `GitHubHttp` (`java.net.http.HttpClient`, REST and GraphQL): one HTTP client, one place for
  the headers, a timeout on each call (`GitHubHttp.TIMEOUT`, on the whole answer, not only on its headers), gzip (Java's client neither asks for it nor unpacks
  it), a 401 as `RejectedTokenException`, GitHub's own `message` in the error, and a redirect back to the API (a renamed repository) followed once. There is no GitHub
  client library: do not add one. A GraphQL call goes through `GitHubHttp.graphql`, which refuses an answer with
  `errors`, or `GitHubHttp.partialGraphql` when a part may fail alone. Reads that run side by side are joined with
  `GitHubHttp.joinAll`, which gives up the others once one fails. Local clones go through the `git` command (`Git`, `Processes`), never a Java git
  library. Reviews, which GitHub
  lists oldest first, are read whole, pages side by side (`GitHubHttp.newest`, up to `PullClient.REVIEW_PAGES`, the
  newest pages kept past it): each thread reply is a review, and a decision older than the last pages must still count. Comments, of an issue and of a pull
  request's conversation and diff, are read whole (`GitHubHttp.every`: 100 a page, the pages after the first side by
  side, at most `GitHubHttp.MAX_CONCURRENT` at once, up to `PullClient.COMMENTS_PAGES`), so the conversation tile
  counts them all. Their GraphQL moderation batches are bound the same way. The timeline of a pull request or an
  issue (`GET .../issues/{n}/timeline`, `PullClient.timeline`) is read whole the same way, and `Timeline.events` keeps
  the events worth showing between comments, worded and grouped (one person's label changes within
  `Timeline.TOGETHER`, a run of commits), newest first.
  Do not build another HTTP client.
- A repository's data has one client per area: `PullClient` (a pull request, and what an issue shares with it: comments,
  reactions, labels on the item, assignees, lock, subscription), `CommitClient`, `BranchClient` (branches and tags),
  `IssueClient` (issues, templates, linked items), `LabelClient` (the repository's labels), `CloudAgentClient` (Copilot's tasks and reviews), `ActionsClient`,
  `ReleasesClient`, `DiscussionClient`, `SecurityClient` and `StackClient`. What several of them need is shared, never copied: calls in
  `GitHubHttp` (`graphql`, `posted`, `write`, `patch`), readers in `Json`, and the checks of a commit in `CheckReader`.
- A missing token is `SignInRequired`, thrown before any request: the screens show how to sign in instead of an error.
- The GitHub writes are fork sync (a `POST` to `/repos/{fork}/merge-upstream` in `RepoInfoClient.syncFork`), fork
  creation (`POST /repos/{repo}/forks`, with `organization` for an organisation, in `RepoInfoClient.createFork`, after
  checking the destination has no repository of that name and no fork of it), deleting one of the user's own forks
  (`DELETE /repos/{fork}` in `RepoInfoClient.deleteFork`, after GitHub confirms it is a fork owned by the user: never
  another repository; `RepoInfoClient.openPulls` lists its open pull requests first, over GraphQL, the first 100 of each connection
  named and the rest counted from `totalCount` into `OpenPulls.total`), archiving and
  unarchiving (`PATCH /repos/{repo}` with `archived`, `RepoInfoClient.setArchived`), changing visibility (`PATCH
  /repos/{repo}` with `visibility`, `RepoInfoClient.setVisibility`), adding or removing one topic (`PUT
  /repos/{repo}/topics` in `RepoInfoClient.changeTopic`, after it reads the topics again with `GET .../topics`: GitHub
  only replaces the whole list, so a topic changed meanwhile is kept), changing the settings (`PATCH /repos/{repo}` in
  `RepoInfoClient.changeSettings`, with `RepoSettings.since` only: the fields that differ from what was read, a commit
  title always with its message, and never the message of a method that is off, which GitHub refuses), starring and unstarring (`PUT` or `DELETE
  /user/starred/{owner}/{repo}` in `RepoInfoClient.star`, the `*` proposal on the overview, or the list's bulk
  `RepoAction.Change.STAR` and `UNSTAR`), and on a
  pull request, approve (`POST .../pulls/{n}/reviews`), withdraw the user's review (`PUT
  .../pulls/{n}/reviews/{id}/dismissals` on their latest approval or change request, then, after an approval only,
  `POST .../pulls/{n}/requested_reviewers` with their own login, in `PullClient.withdrawReview`), merge (`PUT
  .../pulls/{n}/merge`, with the `merge_method`
  chosen in the merge popup, never for a stacked pull request: `PullPlan.refusal` refuses it, in a list too), the merge
  of a stacked pull request (`PUT .../pulls/{n}/merge-async` in `PullClient.mergeAsync`, with `merge_method`,
  `merge_action: default` and the `sha` the user saw; GitHub takes the open pull requests below it along; 200, 202 and
  409 carry `{status, details}`, a 400 is final, a 404 says the repository has no asynchronous merge; then `GET
  .../merge-async/{uuid}`, `PullClient.asyncMergeResult`, read into `AsyncMerge`, until it is no longer `pending`: a
  result is kept 24 hours, past them a 404 is `EXPIRED`), auto-merge on and off (GraphQL `enablePullRequestAutoMerge` with `expectedHeadOid`, and
  `disablePullRequestAutoMerge`, in `PullClient`: REST has no call for them), branch update (GraphQL
  `updatePullRequestBranch` with `expectedHeadOid` and the `UpdateMethod`, in `PullClient.updateBranch`: REST's
  `update-branch` cannot rebase), deleting the head branch of a merged pull request (GraphQL `deleteRef` in
  `PullClient.deleteHeadBranch`, after it reads the branch again with `PullClient.headBranch` and finds it still at the
  head the user saw, deletable, not the default branch, not protected and used by no open pull request), ready for
  review and back to draft
  (GraphQL `markPullRequestReadyForReview` and `convertPullRequestToDraft`, in `PullClient.markReady` and
  `convertToDraft`), close (`PATCH
  .../pulls/{n}`, state `closed`), reopen (`PATCH .../pulls/{n}`, state `open`, in `PullClient.reopen`), rename (`PATCH .../pulls/{n}`, `title` only) and label changes (`POST
  .../issues/{n}/labels` for the added ones, `DELETE .../issues/{n}/labels/{name}` for each removed one, never the `PUT`
  that replaces them all; a bulk label change makes the same calls on each item, from the labels the list showed) and description edits (`PATCH .../pulls/{n}`, `body` only) in `PullClient`; on an issue,
  rename and description edits (`PATCH .../issues/{n}`, `title` or `body` only), close as completed or as not planned
  (`PATCH .../issues/{n}`, `state` and `state_reason`), close as a duplicate of another issue (GraphQL `closeIssue`
  with `stateReason: DUPLICATE` and `duplicateIssueId`, in `IssueClient.closeAsDuplicate`, after it reads both issues'
  `node_id` and refuses a pull request: REST cannot name the original), reopen (`PATCH .../issues/{n}`, `state` `open` only, in
  `IssueClient.reopenIssue`), pin and unpin (GraphQL `pinIssue` and `unpinIssue` in `IssueClient.pin`, after it reads
  the issue's `id` and `isPinned` again; GitHub's refusal past its limit of pinned issues is shown as it words it),
  create a linked branch (GraphQL `createLinkedBranch` in `IssueClient.createBranch`, after it reads the base's head and
  checks that the name is free; only in a fork, and only when GitHub answered with a refusal, `POST
  /repos/{fork}/git/refs` creates it without the link) and
  the same label changes, and on a pull request or an issue, adding or removing the signed-in
  user as an assignee (`POST` or `DELETE .../issues/{n}/assignees`, with the login from one `GET /user` per token),
  the assignees ticked in the assignee picker (`PullClient.reassign`: one `POST` with the added logins and one
  `DELETE` with the removed ones on the same endpoint, each answer checked, since GitHub ignores a login it cannot
  assign; the choice is read with `GET /repos/{repo}/assignees`, `PullClient.assignable`, up to `ASSIGNEE_PAGES`),
  locking the conversation (`PUT .../issues/{n}/lock`, with `lock_reason` only when one was chosen, in
  `PullClient.lock`) and unlocking it (`DELETE .../issues/{n}/lock`, `PullClient.unlock`), each after it reads the
  issue's `locked` again,
  and a new comment in the conversation (`POST .../issues/{n}/comments` in `PullClient.comment`, for both). A
  commit's comments are read whole beside its diff (`GET .../commits/{sha}/comments`, `CommitClient.commitComments`), and
  a new one is `POST` on the same path (`CommitClient.commentOnCommit`): with `path` and `position`, the line's place in
  the file's patch, for a line comment, since GitHub has deprecated `line` there. The user's own is edited with `PATCH
  .../comments/{id}` (`CommitClient.editCommitComment`, `body` only) and deleted with `DELETE .../comments/{id}`
  (`CommitClient.deleteCommitComment`); the author is compared with the signed-in login, so another person's comment is
  never proposed. The commit lists count each commit's comments from REST's `commit.comment_count` (`Commit.comments`),
  with no extra request. A pull request's review threads are read with GraphQL `reviewThreads` (100 a page, 100
  comments each, `PullClient.reviewThreads`) beside its diff, and one of them again by its id, with its code, its hidden
  comments counted and the head (`PullClient.threadDetail`), for a question to a coding agent; a review comment is `POST .../pulls/{n}/comments`
  (`PullClient.reviewComment`) with `commit_id`, `path`, `line` and `side`, plus `start_line` and `start_side` for a
  range: a single comment, never a pending review. The user's own is edited with `PATCH .../pulls/comments/{id}`
  (`PullClient.editReviewComment`) and deleted with `DELETE .../pulls/comments/{id}`
  (`PullClient.deleteReviewComment`), the author compared with the signed-in login as for commit comments. After each
  change the threads are read again, and the conversation's comments and reviews too. A reply in a thread is `POST
  .../pulls/{n}/comments/{id}/replies` on its first comment (`PullClient.replyToReviewComment`); a thread is resolved
  or unresolved with GraphQL `resolveReviewThread` and `unresolveReviewThread` (`PullClient.resolveReviewThread`), and
  only the threads are read again. Which files the user marked as viewed is GraphQL `files { viewerViewedState }`
  with the pull request's node id (`PullClient.viewedFiles`, 100 a page, read beside the whole diff); a file is marked
  with `markFileAsViewed` or `unmarkFileAsViewed` (`PullClient.markFileViewed`), and the diff updates locally, since
  nothing else changes. A review is one `POST .../pulls/{n}/reviews` (`PullClient.submitReview`) with `commit_id`,
  `event`, `body` and the pending line comments in `comments`: those wait in `PullScreen.pending`, never on GitHub, so
  no pending review is ever left behind. A comment
  can be hidden or shown again (GraphQL `minimizeComment` with a `ReportedContentClassifiers` reason, and
  `unminimizeComment`, by its `node_id`) or deleted (`DELETE .../issues/comments/{id}`, or `.../pulls/comments/{id}` for
  a diff comment). The user's own comment is edited with `PATCH .../issues/comments/{id}`, or `.../pulls/comments/{id}`
  for a diff comment (`PullClient.editComment`, `body` only); the author is compared with the signed-in login, and a
  review's text, which has no REST id there, is never offered. The user's own reactions on a description or a comment are added and removed with GraphQL
  `addReaction` and `removeReaction` (`PullClient.react`, by the subject's `node_id`), after `PullClient.reactions`
  reads the counts and the user's own (`reactionGroups`, `viewerCanReact`) as the reaction popup opens. The
  conversation shows the counts too (`ReactionTally`): REST's `reactions` summary on each comment and on an issue,
  with the user's own from `reactionGroups` in the query that reads the comments' moderation, and
  `PullClient.reactions` for the description, read beside the head (`GhLunaApp.descriptionReactions`, never a
  failure). On an open
  pull request, a Copilot review is requested with `POST .../pulls/{n}/copilot-code-review`
  (`PullClient.requestCopilotReview`, with `review_effort` unless the default is chosen, and the API version that has
  the endpoint): it uses the user's Copilot credits, so its popup proposes and the confirmation names the cost.
  `CloudAgentClient.delete` sends `DELETE /agents/tasks/{id}`, which GitHub's documentation does not list: a
  refusal must leave the task hidden on this machine, never fail the removal.
  Agents lists only the reviews the user asked for (`CloudAgentClient.reviews`), from the `REVIEW_REQUESTED_EVENT` of
  the pull requests: the workflow run of a review names `Copilot` as its actor, whoever asked. GitHub's search and
  `reviews(author:)` need the login with its `[bot]` suffix, while the answers come without it.
  Whether Copilot has reviewed before comes from the reviews already read (`Review.copilot`). Whether a comment is hidden, and whether the user may hide or delete it, comes from a GraphQL
  `nodes` query per hundred comments after they are read (`PullClient.moderated`); when it fails the comments still show. Comments
  are never edited, and none is posted on a pull request's diff. A new issue is `POST /repos/{repo}/issues` (`IssueClient.createIssue`)
  with the title, the description and what its template sets (labels, assignees, type); a type GitHub refuses with 422
  is dropped and the issue sent once more without it. The templates are read with the contents API from
  `.github/ISSUE_TEMPLATE` (`IssueClient.issueTemplates`), then from the owner's `.github` repository when the
  repository has none. `IssueTemplates` parses them (YAML through `jackson-dataformat-yaml`) and `IssueForm` writes an
  issue form as the Markdown GitHub makes of it. A new sub-issue is that same call, then `POST
  .../issues/{parent}/sub_issues` with the new issue's `id` (`IssueClient.addSubIssue`); a refused link leaves the issue
  created and says why. The relationships popup adds or removes one with `IssueClient.relate`: it reads both issues'
  ids (`GET .../issues/{n}`, refusing a pull request), then `POST .../issues/{parent}/sub_issues` (with
  `replace_parent` for a new parent) or `DELETE .../issues/{parent}/sub_issue`, and `POST
  .../issues/{blocked}/dependencies/blocked_by` or `DELETE .../dependencies/blocked_by/{blocker id}`, always on the
  parent or on the blocked issue. A security alert is dismissed or reopened (`SecurityClient.dismiss` and `reopen`, below): `PATCH`
  on a Dependabot, code scanning or secret scanning alert, never on an advisory.
  Each is
  reached only after the user confirms it on a screen. The bulk change of the dashboard, the search and the repository tabs calls the same endpoints,
  once per marked item, after its confirmation popup. Clone, branch update, branch switch, checking out a pull request, reset, and creating and pushing a tag in a clone are local `git` commands,
  not API writes. Without a clone, a tag is made on GitHub (`BranchClient.createTag`): `POST .../git/refs` with
  `refs/tags/<name>` for a lightweight one, or `POST .../git/tags` (no `tagger`: GitHub signs it with the token's
  user) then `POST .../git/refs` to the tag object for an annotated one. Before the confirmation,
  `BranchClient.tagExists` asks `GET .../git/ref/tags/{name}` (404 when free), since only 100 tags are listed, and
  `BranchClient.headCommit` (`GET .../commits/{branch}`) names the commit the confirmation shows. A new write needs a user confirmation on a repository screen and an update to the scope in `docs/features.md#what-gh-luna-writes`.
- Admin merge has no separate API call: it is the merge call, and GitHub accepts it past branch protection from an
  admin or a ruleset bypass actor. The screen offers it only when the merge is blocked and the token's user can
  bypass: `permissions.admin` of the base repository when the pull request carries it, otherwise the rulesets of the
  base branch (`GET .../rules/branches/{base}`, then `GET .../rulesets/{id}` for each): every one must give
  `current_user_can_bypass` as `always`, `pull_requests_only` or `exempt`. GraphQL's `viewerCanMergeAsAdmin` is the
  last resort, for classic branch protection: it is false for a bypass limited to pull requests. All of it is asked by
  `PullClient.pull` only for an open, blocked pull request.
- Whether a conversation is locked is REST's `locked` and `active_lock_reason`, on the issue and on the pull request
  alike (`PullClient.lock(JsonNode)`, into `Lock` on `Issue` and `PullRequest`).
- Whether an issue is pinned is GraphQL's `isPinned`, read beside the issue head (`IssueClient.pinned`, never a
  failure: unread, `Issue.pinned` is empty and `P` is not offered). The issues tab knows it from the pinned issues it
  lists first (`WorkItem.pinned`).
- Linked items are read with GraphQL, which alone has them: `closingIssuesReferences` of a pull request
  (`IssueClient.closingIssues`), and of an issue its `parent`, its `subIssues`, its `blockedBy` and `blocking`
  dependencies, its `duplicateOf` and its `closedByPullRequestsReferences`, closed pull requests included, in one query
  (`IssueClient.issueLinks`). Each connection asks `pageInfo`, and one with more than `LINKED_LIMIT` (100) is read on with
  its cursor (`PullClient.connection`), so none is cut short. Each `Linked` carries its `Relation`. The lists read an issue's parent, sub-issue counts
  and dependency counts from the REST fields `parent_issue_url`, `sub_issues_summary` and `issue_dependencies_summary`
  (`WorkItem.family`: `blocked_by` counts the open blockers only). They are what GitHub links from a closing keyword or by hand, never a parse of the
  description. Read-only.
- Stacks of pull requests are read only, in `StackClient`. A pull request's place (`StackPlace`: stack number,
  position from the bottom, size, the stack's base branch) is REST's `stack` field (`{number, position, size, base}`),
  on `GET .../pulls/{n}` and on each row of `GET .../pulls`, and GraphQL's `stack { number size baseRefName }` and
  `stackEntry { position }`, asked in the query of the review decisions (`WorkClient.readReviewChunk`), since a search
  result has no `stack` field: no request per row. A null field is no stack, never an error. A whole `Stack`, its pull
  requests from the bottom to the top as GitHub lists them, is `GET .../stacks/{number}` (`StackClient.stack`); the
  stack of a pull request known by its number alone is `GET .../stacks?pull_request={n}`, then that stack
  (`StackClient.stackOf`). The repository's stacks are `GET .../stacks?per_page=100` (`StackClient.stacks`), the
  pages one after the other from `Link` up to `StackClient.MAX_PAGES`, a next page elsewhere than the endpoint never
  followed; the list gives each pull request's number, state and head only, so the top ones' titles and authors are
  one aliased GraphQL query per `TITLES_PER_QUERY`, whose failure leaves them empty. GitHub's `state` filter is
  ignored: open and merged stacks come together. GitHub gives no rebase state: `Stack.needsRebase` lists the open pull requests whose
  recorded `base.sha` is no longer the head of the open one below them. A refusal (`StackClient.refused`) keeps GitHub's message and names the fine-grained "Pull
  requests" read permission. Creating, extending, reordering and dissolving a stack stay with `gh stack` and GitHub.
- The merge popup reads the repository's merge settings with `GET /repos/{repo}` (`PullClient.mergeSettings`), next to
  the pull request. GitHub shows `allow_*` only to a user who can push: without them, every method is offered.
- No API returns the summary a job writes to `$GITHUB_STEP_SUMMARY`: a check run's `output.summary` is null for an
  Actions job, and its log shows the commands that wrote it, not the result.
- GitHub Actions is read only, in `ActionsClient`: the workflows (`GET /repos/{repo}/actions/workflows`), the latest
  runs (`.../actions/runs`, or `.../actions/workflows/{id}/runs` for one workflow), one run read again
  (`.../actions/runs/{id}`), its artifacts (`.../actions/runs/{id}/artifacts`), the jobs of a run with their steps
  (`.../actions/runs/{id}/jobs?filter=latest`) and the log of a job (`.../actions/jobs/{id}/logs`), with its steps
  (`.../actions/jobs/{id}`) when the run did not give them, as from the checks popup. A job that runs has no log yet:
  `ActionsClient.job` reads it again on a timer while its log view is open (`Effect.ReadJob`, `Effect.WaitJob`,
  `FOLLOW_INTERVAL`), and asks the log once it has finished. The workflows and the jobs are read whole, the pages after
  the first side by side (`GitHubHttp.every` with the list's field). One write runs a workflow by hand (`POST
  .../actions/workflows/{id}/dispatches`), only from Enter on the confirmation of the dispatch form. The form comes from
  the workflow file (`GET .../contents/{path}`), parsed by `WorkflowDispatch`. The other approves a run GitHub holds for
  a maintainer (`POST .../actions/runs/{id}/approve`, `ActionsClient.approve`; for a run whose
  `WorkflowRun.origin` is the repository itself, as Copilot cloud agent's, `POST .../actions/runs/{id}/rerun` after
  reading that it still waits, since GitHub approves forks only), from the checks popup of a pull request
  or the actions tab, only after a confirmation built by `RunApprovalText`. The held runs of a pull request are read
  with its checks (`.../actions/runs?head_sha={sha}&status=action_required`, in `ActionsClient.approval`, silently
  dropped when unreadable), and with them its files (`.../pulls/{n}/files`, every page side by side; GitHub lists the
  first 3000 only, so past them `RunApproval.allFilesRead` is false) to warn about a change under `.github/`; unreadable
  files are unknown, never "no change". A run from a fork lists no pull request, so the actions tab finds it with `GET
  .../pulls?head={fork owner}:{branch}`. A finished job is re-run with `POST .../actions/jobs/{id}/rerun`
  (`ActionsClient.rerunJob`), from the run popup or the checks popup of a pull request, only after a confirmation; a
  finished run's failed jobs with `POST .../actions/runs/{id}/rerun-failed-jobs` (`ActionsClient.rerunFailedJobs`)
  and all its jobs with `POST .../actions/runs/{id}/rerun` (`ActionsClient.rerunRun`), from the run popup or the tab. A
  check run of another app is asked again with `POST .../check-runs/{id}/rerequest` (`PullClient.rerequestCheck`):
  GitHub refuses it to OAuth apps and classic tokens, and the refusal is shown as GitHub words it. A queued or running
  run is cancelled with `POST .../actions/runs/{id}/cancel` (`ActionsClient.cancelRun`), only after a confirmation:
  GitHub answers 202 and stops it later, and a 409 (finished) or 403 keeps GitHub's message. No force-cancel: adding it,
  or any other write, means updating the scope in `docs/features.md#what-gh-luna-writes` first.
- Subscriptions are GraphQL's `SubscriptionState` (`Subscription`: subscribed, unsubscribed, ignored), the only states
  `updateSubscription` sets: GitHub's custom watch (releases only, say) is not in its API, so never fake one. A pull
  request's or an issue's is read beside its head (`PullClient.subscription`, `issueOrPullRequest { viewerSubscription
  viewerCanSubscribe }`, never a failure: unread, `W` is not offered) and changed with `PullClient.subscribe`. A
  repository's is read when the watch popup opens (`RepoInfoClient.watching`) and changed with
  `RepoInfoClient.watch`. Each write reads the state again first and reports one already set. GitHub's schema allows a
  null `viewerSubscription`: it is read as no state (`Optional.empty()`), never as one of the three, and it must not fail
  the licence and stars read that comes with it.
- The inbox is in `NotificationsClient`: `GET /notifications` (one page of 50, unread only until the user asks for
  the read ones with `all=true`), and three writes on a thread, each after its confirmation: mark read (`PATCH
  /notifications/threads/{id}`), mark done (`DELETE /notifications/threads/{id}`) and unsubscribe (`DELETE
  .../threads/{id}/subscription`). A thread id must be digits before it goes in a path. A 403 or 404 on the list is
  `InboxRefused`, which says that fine-grained tokens cannot read notifications. There is no "mark unread" and no undo
  of "done" in the API: do not fake one.
- The commit activity is read only, in `ActivityClient`: the last year from `GET /repos/{repo}/stats/participation` (the
  52 weekly totals of `all`, oldest first) and the whole history from `GET /repos/{repo}/stats/contributors` (one entry
  per contributor, at most 100, or about 500 for some repositories: `Activity.contributorsCut` says so), two separate
  calls. GitHub answers `202` with `{}`
  while it computes them: the read is asked again after 1, 3 and 5 seconds, up to `ActivityClient.TRIES`, then
  `Read.NotReady`, which is neither an error nor an empty activity. A `204`, or an empty list, is an empty repository.
  The wait blocks, so the caller runs it off the UI thread and cancels it by interrupting. `stats/contributors` credits
  a commit to each co-author and leaves out most merge commits, so its totals differ from the participation's. Both reads first ask for the
  default branch's head (`GET /repos/{repo}/commits?per_page=1`) and keeps each count in memory by path, head and week
  (`ActivityClient.once`): a `NotReady` is never kept, and a head that cannot be read only means that nothing is.
- The feed is read only, in `FeedClient`: `GET /users/{login}/received_events` (or, by `FeedSource`, the user's
  `/events`, `/repos/{repo}/events`, and `/users/{login}/events/orgs/{org}` falling back to `/orgs/{org}/events` on a
  403 or 404), 100 events a page, `FeedClient.PAGES`
  pages (GitHub answers 422 to a fourth), sorted again by `created_at` since GitHub's order is only roughly that. The
  payloads are trimmed: a pull request comes with its number and branch, no title. `FeedClient.titles` reads those with
  one aliased GraphQL query per `TITLE_CHUNK` pull requests, and keeps what GitHub answers beside its errors.
  `FeedClient.poll` sends the first page's `ETag` with `If-None-Match`: a `304` costs no rate limit and keeps the last
  events, with no title query. The next read waits `X-Poll-Interval` (`GitHubHttp.Response.pollInterval`, 60 s when
  absent). Do not poll faster, and do not word the screen as live: GitHub publishes events 30 s to 6 h late.
- The commit history's search is `GET /search/commits` (`CommitClient.searchCommits`), the words quoted so that nothing
  typed is a qualifier. GitHub searches the default branch only, whole words only, 1000 results at most, and finds nothing
  in a fork: `History.searchable` says where it may be asked. The commits of the matching tags are one GraphQL query
  (`CommitClient.commitsBySha`).
- `addDiscussionComment` takes the discussion node and, for a reply, the top-level comment node. Follow the returned id on refresh.
- Discussion comments use `markDiscussionCommentAsAnswer`, `unmarkDiscussionCommentAsAnswer`, `updateDiscussionComment`, `deleteDiscussionComment` and the shared minimize mutations. Only edit where both viewerDidAuthor and viewerCanUpdate are true.
- `discussionCategories(filterByAssignable: true)` supplies the creation menu. `createDiscussion` takes repository and category node IDs, a title and a body.
- Discussion management uses `closeDiscussion`, `reopenDiscussion`, `updateDiscussion`, `addLabelsToLabelable`, `removeLabelsFromLabelable`, `lockLockable` and `unlockLockable`. Only send changed fields or label IDs.
- Resolve discussion numbers alongside issueOrPullRequest with partial GraphQL. A discussion notification requires an exact, unambiguous title search.
- Discussions use GraphQL. After confirmation, `PullClient.react` and `PullClient.subscribe` use the node id,
  and `DiscussionClient.upvote` reads the vote back from the mutation. Check viewer permissions on the selected
  entry and subscription permission on the discussion. The list uses GraphQL: REST's `/repos/{repo}/discussions` ignores its order,
  state and category. Whether a repository has any comes with `GET /repos/{repo}` (`has_discussions`,
  `RepoInfo.Details.discussions`), so the tab costs no request of its own; unknown counts as none. `isAnswered` is null in
  a category that takes no answer, which is not "unanswered", and `author` is null for a deleted account. Pages of 100
  follow each other by cursor (`DiscussionsTab.wantsMore`), and the pinned ones come with the first page alone
  (`pinnedDiscussions`). `DiscussionClient.search` ignores `sort:`, so the tab orders what it holds; it wants the whole
  name of a category, quoted, and knows no `is:pinned` (`DiscussionSearch`).
- One discussion is `DiscussionClient.discussion`: the head, the thread of the answer and `comments(last: 100)` in one
  query, reported at once, then the older pages by `before`, then the replies past the first 100 through the comment's
  node. The answer is asked apart because it can be older than the first page, or a reply (`replyTo` gives its thread).
  Its comments are not issue comments: they have GraphQL ids and `isMinimized`, and `deletedAt` for one deleted while it
  had replies. A discussion that is gone answers `NOT_FOUND` with 200.
- Releases are read only, in `ReleasesClient`: pages of 100 (`GET /repos/{repo}/releases`, read as the issues are,
  below), and beside them one GraphQL query for `latestRelease { databaseId }`, the one GitHub marks as the latest
  (none: no release is marked), and `releases { totalCount }`. The source archive
  links are built from the tag (`https://github.com/{repo}/archive/refs/tags/{tag}.zip`), as GitHub's release page
  links them, and left out for a draft. There is no write: creating, editing or deleting a release needs an update to
  the scope in `docs/features.md#what-gh-luna-writes` first.
- Security alerts are read in `SecurityClient`, one `SecurityKind` at a time (`SecurityClient.alerts`, a
  `switch` on the kind). Dependabot's are `GET /repos/{repo}/dependabot/alerts?state=open`, 100 a page: GitHub pages
  them with a cursor (`after`), so a page can only be asked once the one before it named it. `SecurityClient.alerts`
  reads the first page alone (with `closed`, every state: the `state` parameter left out, which GitHub reads as all of them, so open and closed alerts page as one list; a dismissed or fixed alert carries its `AlertClosure`) and returns it with the `Link` header's `rel="next"` (`Listed.next`), so it shows at
  once; `SecurityClient.more` reads the page it names when the popup's cursor nears the end (`SecurityPopup.wantsMore`,
  `Effect.LoadMoreSecurityAlerts`, matched by `SecurityPopup.Paging.growing`), with no cap: GitHub sets none. Only a next
  link on the endpoint itself is kept (`nextPage`), and `more` reads nothing but a path on it, so the token never
  leaves the API; a secret's next page is asked with `hide_secret=true` whatever the link kept. A refusal goes through `SecurityClient.refused`, which says what to fix (alerts turned off, a classic
  token without `security_events`, the fine-grained permission, the access) and keeps GitHub's message, never the
  token. Each alert is a record of the sealed `SecurityAlert` (`DependabotAlert`), with its `AlertSeverity`, its EPSS from
  `security_advisory.epss[]` (`percentage` and `percentile`, a number or text; empty when missing, never a zero) and
  `dependency.relationship`. The pull
  request that fixes a Dependabot alert (`SecurityClient.fixingPull`) is GraphQL's `vulnerabilityAlert(number:) {
  dependabotUpdate { pullRequest error } }`, which REST does not give; failing that, a search of Dependabot's pull
  requests that name the package in their title (`FixingPull.searched`). Whether each alert of the list has a fixing pull request
  (`SecurityClient.fixes`, for the popup's `has:fix`) is one GraphQL query of `vulnerabilityAlert(number:)` aliases per
  `FIXES_PER_QUERY` alerts, asked only once a filter names it; an alias GitHub does not answer stays unknown. Code scanning's are `GET
  /repos/{repo}/code-scanning/alerts?state=open`, paged the same way, as `CodeScanningAlert`:
  its severity is the rule's `security_severity_level` when it has one, otherwise the rule's `severity` (`error`,
  `warning`, `note`), mapped by `AlertSeverity.ofCodeScanning` while `severityLabel` keeps GitHub's word. The list
  leaves out the rule's `help`, so the page reads the alert alone (`SecurityClient.alert`, `GET
  .../code-scanning/alerts/{number}`). A repository without an analysis answers `no analysis found` (404) and one
  without Code Security `Advanced Security must be enabled` (403): `refused` says what to set up for each. The
  fine-grained permission a refusal names is `SecurityKind.permission`, the access `SecurityKind.access`. Secret
  scanning's are `GET /repos/{repo}/secret-scanning/alerts?state=open&hide_secret=true`, paged the same way, as
  `SecretScanningAlert`. That gives the default patterns only: `secret_type` narrows the list to the types it names, and
  the generic ones (`SecretScanningAlert.GENERIC_TYPES`, which has no catch-all value) come only when named, so
  `secretScanningAlerts` makes a second read with `&secret_type=` and every generic type. The two lists join in one
  `Listed` (`Listed.and`), and `Listed.next` holds the next page of each list that has more: `more` reads each in turn,
  and the popup's `Paging.next` and `Effect.LoadMoreSecurityAlerts` carry them all. A generic type GitHub adds later is
  missing until it is added to `GENERIC_TYPES`; GitHub gives no severity, so `AlertSeverity.ofSecretScanning` maps the `validity` (a public
  leak one step worse) and `severityLabel` shows the validity. The page reads the alert alone (`GET
  .../secret-scanning/alerts/{number}?hide_secret=true`) and the first page of its places (`GET
  .../alerts/{number}/locations?per_page=100`, `SecurityClient.location`); the list's `first_location_detected` has no
  `type`, so it is told by its fields. An issue's or a pull request's API address becomes its page on GitHub; any
  other place without `html_url` opens the alert. GitHub answers `Secret scanning is disabled for the repository` (404)
  both when it is off and when the user lacks access, so `refused` says both. **Never read the secret:** always send
  `hide_secret=true`, and never parse `secret`, the bypass request or resolution comments, `metadata`, or anything of a
  place but where it is: none of them may reach a record, a message, a log or a screen. `SecretNeverShownTest` feeds
  a secret in each of them through the client, the model and every frame. Repository security advisories are `GET
  /repos/{repo}/security-advisories?per_page=100`, every state (triage, draft, published, closed, withdrawn: no
  `state` filter, so the work in progress shows), paged the same way, as `SecurityAdvisory`: severity by
  `AlertSeverity.of`, CVSS by the same `cvss(...)` as Dependabot, CWEs from `cwes` (else `cwe_ids`), credits from
  `credits_detailed` with their `state` (else `credits`), `submission` (an object only for a private vulnerability
  report: `SecurityAdvisory.reportedPrivately`, whose author is then the reporter when nobody is credited), the CVE from `cve_id` (else `identifiers`). The list holds all of an advisory,
  so the page reads nothing more; `SecurityClient.alert` can still read one (`GET .../security-advisories/{ghsa_id}`).
  An alert is known by `SecurityAlert.id()`: its number for the three kinds of `NumberedAlert`, the GHSA identifier
  for an advisory; `alert` checks it (digits, or `GHSA-xxxx-xxxx-xxxx`) before it goes in a path. The advisories need
  admin access or the security manager role, and a classic token with `repo` (or `repository_advisories:read`), not
  `security_events`: `SecurityKind.scope()` names it in `refused`. A draft's description may be private: show it,
  never log it. The one write is `SecurityClient.dismiss`, after the user confirmed it in the popup: it takes a
  `NumberedAlert` (so an advisory cannot be passed) and a `DismissReason` of the same kind (`DismissReason.value()` is
  GitHub's word), and sends `PATCH .../dependabot/alerts/{n}` or `.../code-scanning/alerts/{n}` with `state`
  `dismissed`, `dismissed_reason` and `dismissed_comment`, or `PATCH .../secret-scanning/alerts/{n}?hide_secret=true`
  with `state` `resolved`, `resolution` and `resolution_comment`; the comment is left out when empty and refused past
  `DismissReason.MAX_COMMENT` (280) before any request. The answer is read by the same parsers as a read
  (`secretScanningAlert` for a secret, which never reads `secret` or the comment GitHub echoes). A refusal goes through
  `refused(kind, answer, path, true)`, which names the same scope (`security_events`, or `repo`), the fine-grained
  permission set to `Read and write` and the access; any other is GitHub's message. Advisories are not dismissed:
  GitHub closes them through an edit, which gh-luna does not make. `SecurityClient.dismissAll` makes the same dismissal on several alerts confirmed together,
  `DISMISS_PARALLEL` (4) at a time, reporting each answer or refusal as it comes. The other write is `SecurityClient.reopen`, also
  after a confirmation: `PATCH` on the same paths with `state` `open` only (`?hide_secret=true` for a secret), on a
  dismissed or resolved alert only (`SecurityClient.reopenable`: a fixed or auto-dismissed one is refused before any
  request), its answer read by the same parsers and its refusal through `refused(kind, answer, path, "reopen")`.
- A job's log is a redirect to GitHub's storage. `GitHubHttp.download` sends the token to GitHub only, follows the
  link only over HTTPS (or back to the endpoint itself, for tests), never puts the signed link in a message, and keeps
  the last lines of a long log. Use it for any other download GitHub hands out through a redirect.
- The checks of a pull request are paged (`CheckReader.checks`, up to `CHECKS_PAGES` pages of check runs and of commit
  statuses). A check run from GitHub Actions carries its job id (the check run's own id), which `C` uses to read its log.
  Beside them, a pull request's checks read the base branch's required checks (`CheckReader.requiredChecks`: `GET
  .../branches/{base}` for `protection.required_status_checks` and `GET .../rules/branches/{base}` for the
  `required_status_checks` rules, both readable without admin rights). Each one no check run or status names is a
  pending `Check.expected`, as GitHub's "Expected" row; an unread source adds nothing and is never a failure. A commit's
  checks outside a pull request ask for none.
- Before you change auth, read [auth and feature gaps](../research/auth-and-feature-gaps.md). It records the decision
  to keep `GH_TOKEN` and `gh auth token`, and to postpone a GitHub App login. A GitHub App only reaches repositories
  where it is installed, which is why it was postponed.

## Tokens

- Lookup order: `GH_TOKEN`, then `gh auth token` run as a subprocess (`TokenSource`). Keep that order.
- The token from `gh` is reused for `TokenSource.GH_REUSE`, so every request does not start `gh`. `GitHubHttp` drops it
  when GitHub rejects it. A missing token is never reused.
- A token is a `Token(value, source)`. Log or print only the `source`, never the value.
- When GitHub answers 401, show the source so the user knows which token to fix.

## Scope and loading

- Load the signed-in user's own repositories by default. Other owners load only when the user asks.
- Repositories arrive 100 per request (`RepoLister.list`, REST through `PagedList`, `RepoLister.PARALLEL` pages side
  by side, as the whole list is needed for the picker's filter). Show local clones and the saved list at once, then add
  the GitHub list as pages arrive. An owner scope tries `GET /orgs/{login}` then `/users/{login}` once; a saved list
  says which it is. `GET /user` names the user beside the pages, and is saved so the saved list shows before it
  answers. The organisations for the scope dialog are read beside the list, not before it.
- The commit history of the overview reads a branch's commits a page of 100 at a time (`GET
  .../commits?sha={branch}`, `CommitClient.branchCommits`), the next page only when the cursor reaches the last commit
  read; `more` is the `rel="next"` of the `Link` header. A commit's diff is `CommitClient.commit` (`GET .../commits/{sha}`,
  one read for the files and the `CommitDetail`: message, author, committer, parents, verification; co-authors are
  the message's `Co-authored-by` trailers). Its checks and the pull requests that contain it are
  `CommitClient.commitChecks`, read beside it (`Effect.LoadCommitChecks`, its own id in `PullPopup.About`): the same
  check runs and statuses as a pull request's head, and `GET .../commits/{sha}/pulls` (the first 100), each failure
  kept in the answer, never thrown.
- Two refs are compared with `GET .../compare/{base}...{head}` (`CommitClient.compare`): asked without a page, GitHub
  sends the newest `Comparison.COMMIT_LIMIT` commits, oldest first (reversed for the popup), `total_commits`, and up to
  `Comparison.FILE_LIMIT` files. Older commits are pages of 100 of `{base sha}...{newest sha}`
  (`CommitClient.compareCommits`), which GitHub numbers from the oldest commit: `Compare.olderPage` picks the page that
  holds the newest unread one, and `Compare.withOlder` keeps only those older than the ones read.
- The checks of each commit in a commit list (a pull request's commits, the history, a comparison) are one aliased
  GraphQL query per `CommitClient.ROLLUP_CHUNK` commits (`CommitClient.checkRollups`: `c0: object(oid: $c0) { ... on
  Commit { statusCheckRollup { state contexts { totalCount checkRunCountsByState statusContextCountsByState } } } }`),
  never two REST calls per commit. Each page's answer (`onHistory`, `onComparison`, `onCompareCommits`, `onCommits`)
  returns `Effect.LoadCheckRollups` for its own commits, under the list's `PullPopup.Commits.Rollups` id, so the list
  shows first; `onCheckRollups` merges the answer by hash, and a failed read is not reported. The mark is GitHub's
  `state`; `n/m` counts as passed what `Check.Outcome.passed` does (success, neutral, skipped, stale), and the
  commit view counts its checks with the same rule (`CheckRollup.of`).
- The checks of the pull requests in a list come in the query of their review decisions (`WorkClient.readReviewChunk`),
  as each pull request's own `statusCheckRollup`, with the same fields and parsing (`CommitClient.ROLLUP_FIELDS`,
  `CommitClient.rollup`). Do not read them through `commits(last: 1)`: measured on 100 pull requests of a large
  repository, it takes about 3 to 7 s, against 1 to 3 s.
  A repository's list is reported again as each query answers, the first rows first, so they never wait for the last
  pages.
- The files of a repository that is not cloned are in `ContentClient`, read-only: the branch's last commit (`GET
  .../commits?per_page=1&sha={branch}`, a query because a branch name may hold a `/`), then side by side
  its root (`GET .../git/trees/{tree sha}`, shown first), its whole tree (the same with `?recursive=1`, blobs only) and
  the README (`GET .../readme?ref={sha}`, a 404 when there is none). A tree GitHub answers `truncated` is completed
  folder by folder, `ContentClient.FOLDER_CALLS` calls at most: do not raise it lightly, nor guess the missing folders
  from the order of the entries, which GitHub does not document. A reload whose last commit is the one on screen does
  not read the tree again. A file is `GET .../contents/{path}?ref={sha}`, at that
  same commit, and is refused past `CloneFiles.MAX_BYTES`, as binary or as not UTF-8 by `CloneFiles.text`, the check a
  clone's file goes through. The blame of a file is GraphQL `blame(path:)` on the commit (`ContentClient.blame`): REST
  has none. In a clone it is `git blame --porcelain` (`Git.blame`, parsed by `GitBlame`), and a commit's diff `git
  show` (`Git.show`, a full sha only).
- The branches on GitHub are one GraphQL query (`BranchClient.branches`): the first 100 `refs` under `refs/heads/`, the
  most recently committed first, each with `compare(headRef: default)`. The branch is the comparison's base, so
  `aheadBy` is what it is behind by. REST's `/branches` has no counts and would need one `/compare` per branch. Only
  that page is read: a typed name stands in for the others.
- The tags on GitHub are one GraphQL query too (`BranchClient.tags`): the first 100 `refs` under `refs/tags/`, ordered by
  `TAG_COMMIT_DATE`, each with the commit it points to through its annotation. REST's `/tags` has no order by date.
  In a clone they are git's (`Git.tags`: `for-each-ref --sort=-creatordate`, then `ls-remote --tags` on the push
  remote for `Tag.Remote`; an unreadable remote leaves them `UNKNOWN`). `Git.createTag` and `Git.pushTag` are the
  writes, each after its confirmation; a push names the one ref and never forces.
- The pull requests, issues and releases tabs read their list 100 items a page (`PagedList.read`, shared with the
  repository list): the first page alone and reported at once, then `PagedList.PARALLEL` pages side by side, each
  batch reported as it arrives, up to
  `WorkClient.FIRST_PAGES`. The `Link` header of a changed first page bounds the batches; a 304 has none, and a very
  large list names only its next page, so those are read until a page is not full. With a saved copy, the saved pages
  after the ones read fill the end of the list, so it never shrinks while it is read. Each page is saved and asked
  with its own ETag, the pages read later too (`PagedList.more`). A list cut there carries `more`; moving the cursor
  within `Pane.LOOKAHEAD` rows of its end asks `WorkClient.morePages` for the next `WorkClient.MORE_PAGES`
  (`AppModel.growList`, `Effect.LoadMoreWork`; `growReleases`, `Effect.LoadMoreReleases`), up to
  `WorkClient.LAST_PAGE`: GitHub answers 422 past page 99 and wants cursors, read one after the other. Releases go to
  page 100 (`ReleasesClient.LAST_PAGE`: the first 10,000), and so do repositories. A refresh reads as many pages as
  the list holds (`LoadWork.issuePages`, `LoadReleases.pages`), and marks the lists as read again
  (`Pane.rereading`) so they do not grow before its first answer; `c` on a tab reads with the saved copy shown. The tab count is GraphQL's `totalCount`, asked beside the
  list (with the pinned issues for the issues tab) and saved, so it shows at once. The dashboard searches read one page of 30, and `more` comes from `total_count`. The actions tab shows
  the latest 30 runs. Do not add paging to another list without asking for it. The actions and releases tabs read their lists the first time they are
  shown, not with the repository.
- The references offered after `#` in an editor are one search, `GET /search/issues?q=repo:{repo}` sorted by update,
  100 items, not saved (`WorkClient.references`); the mentions after `@` reuse `PullClient.assignable`.
- Code search is `GET /search/code` (`ContentClient.searchCode`), 50 files a page, with a rate limit of its own of 10
  requests a minute: a refresh reads the first page alone. The `text-match` media type gives excerpts, with no line
  number, and its `indices` count bytes of UTF-8, which GitHub does not document. The commit searched is the `ref` of
  each item's `url`.
- The saved replies of `Ctrl+R` are GraphQL `viewer.savedReplies` (`ProfileClient.savedReplies`), read once per editor and
  never saved. A classic token needs `read:user`: `INSUFFICIENT_SCOPES` becomes the `gh auth refresh` command.
- Rate and abuse limits fail fast: `GitHubHttp` neither waits for them nor retries. Do not add a retry loop that blocks
  the UI.
- Saved lists: `ListCache` keeps the response body of each list per account, in the user's cache folder. `PagedList`
  reports the saved copy first, then GitHub's answer. Repository, pull request, issue and release lists send
  `If-None-Match`, because a 304 reuses the body. Search has no ETag: a search read within `WorkClient.SEARCH_WINDOW` is reused, and `r` always
  asks. `WorkClient.dashboard` runs the four searches, reports their rows, then asks the review decisions and the
  checks of all of them in one read, reused searches included. The decisions are saved per list, and once for the dashboard
  (`WorkClient.saveReviews`). The account folder is a hash of the token: never write the token, or a URL with a token
  in it, to the cache.

## Tests

- Test a client against a local endpoint with the package-private constructor, as `GitHubViewerClientTest` does. Do not
  call the real API in tests.
- A test must never need a real token. `TokenSource` takes the environment lookup and the `gh` command as
  arguments, so tests pass a map and a fake command, as `TokenSourceTest` does.
