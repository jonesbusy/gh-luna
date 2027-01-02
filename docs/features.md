# Features

[← Back to README](../README.md) · [Keys](keys.md) · [Configuration](configuration.md)

- [Dashboard](#dashboard)
- [Search](#search)
- [Inbox](#inbox)
- [Feed](#feed)
- [Repositories](#repositories)
- [Local clones](#local-clones)
- [Pull requests](#pull-requests)
- [Issues](#issues)
- [Comments](#comments)
- [GitHub Actions](#github-actions)
- [Releases](#releases)
- [Discussions](#discussions)
- [Security alerts](#security-alerts)
- [Bulk changes](#bulk-changes)
- [Coding agents](#coding-agents)
  - [The changes of a Write task](#the-changes-of-a-write-task)
  - [The model of an agent](#the-model-of-an-agent)
  - [Delegate work in Herdr](#delegate-work-in-herdr)
  - [Start from an issue](#start-from-an-issue)
  - [Sessions, issues and pull requests](#sessions-issues-and-pull-requests)
  - [Agents in the worktrees and branches](#agents-in-the-worktrees-and-branches)
  - [Agents screen](#agents-screen)
  - [Agents tab of a repository](#agents-tab-of-a-repository)
  - [Copilot on GitHub](#copilot-on-github)
- [Doctor](#doctor)
- [Text from outside](#text-from-outside)
- [What gh-luna writes](#what-gh-luna-writes)

## Dashboard

Your open pull requests, pull requests waiting for your review, the pull requests and issues assigned to you, and the
open pull requests you already reviewed. GitHub stops listing a pull request as a review request once you review it, so
*Reviewed by you* keeps it in sight while it waits for its author, its checks or its merge; when the author asks for
another review, it moves back to *Review requested*.
Each item shows in one tile only, so a review request you assign to yourself with `i` moves to *Assigned to you*, and
`u` there takes you off it again. Each row shows the item's labels and its author in their own columns, and an open
pull request its [checks](#pull-request-checks) and its [review decision](#review-decision). Enter opens a pull request or an issue directly.

Items nobody updated in the month before the list was read are [stale](configuration.md#stale-items) and hidden at
first; `h` shows them.

### Context

`c` opens a popup that chooses whose repositories the dashboard lists: everything (at first), your own account, or one
of your organisations, with the one shown marked. For any other organisation or user, such as a project you contribute
to, type its login. `Enter` shows the choice and `Esc` closes the popup and keeps the dashboard as it was.

- **All four tiles** follow the context, pull requests and issues alike, and a line above them names it.
- **Independent of the filters:** `/`, `S` and `h` act on one tile, among what the context holds. Changing the context
  keeps them, and `Esc` clears a filter but never the context: only `c` changes it.
- **Asked of GitHub:** the owner is part of each search (`user:LOGIN`), so a tile lists the 30 most recently updated
  items of that owner, not only those among the 30 of everything. A context takes four searches of the 30 a minute
  GitHub allows.
- **Marks go** with the rows of the old context, so a bulk change never acts on an item that is not shown.
- **For this run only:** the context stays while you visit other screens, and the next start lists everything again.

### Review decision

On the dashboard and on a repository's pull requests tab, each open pull request shows where its review stands, as
GitHub's pull request list does:

| Row | Selected tile | Meaning |
| --- | --- | --- |
| `✓ approved` | approved | The approvals the repository requires are there. |
| `✗ changes` | changes requested | A reviewer asked for changes. |
| `○ awaiting` | review required | It still waits for an approval. |

The column stays empty for an issue, a closed or merged pull request, and a pull request of a repository that requires
no review and has none yet. It takes its cells only when a row of the list has a decision, so a repository that requires
no review keeps its author column; on a narrow terminal it goes after the author and the labels. The decisions are read
with one GraphQL request for up to 100 pull requests once the list is in, and kept while a refresh asks GitHub again.
The dashboard shows its rows first, then asks for the decisions of all its tiles together. They are saved with the
list, so the next launch shows the last ones at once and replaces them when GitHub answers.
`review:approved`, `review:changes_requested`, `review:required` and `review:none` filter on it (see
[Filtering and sorting](configuration.md#filtering-and-sorting)).

### Pull request checks

In the same two lists, each open pull request shows after its title where the checks of its head commit stand, with the
marks and the count of the [commit lists](#commit-checks): `✓ 4/4` (green) when they passed, `✗ 3/4` (red) when one
failed, `⋯ 1/3` (yellow) while one still runs or a required check has not reported. On a narrow terminal, 80 columns
for instance, the mark shows without the count, and the mark goes last, after the author, the labels and the review.

The column stays empty for an issue, a closed or merged pull request, and a pull request with no check. It takes its
cells only when a row of the list has checks. The checks come with the review decisions, in the same GraphQL request
(`statusCheckRollup`), so they show, are saved and are replaced together, with no request of their own. On a large repository the first rows
show theirs before those of the later pages are read. `r` reads them again.

## Search

Press `Tab` from Dashboard, then `/` to enter a GitHub query such as `is:pr author:@me label:bug`.
Press `Enter` to search across repositories. Add `repo:owner/name` to search one repository.
Use the arrow keys to select an issue or pull request and `Enter` to open it. `Esc` returns to the same result.
On Search, `/` edits the query, with `←` `→` to change a word in the middle. `Esc` cancels an edit or clears the
results, and `r` refreshes them. An edit not sent yet stays while you move in the results.
A refresh keeps the results and the cursor until the answer comes. A change you make to a result, such as closing,
labelling or merging it, shows in the list at once, even when the query no longer matches it.

`space` marks a result and `Ctrl+A` every result loaded, or unmarks them when all are marked. The dashboard's keys then
change them together: `l` labels, `a` approve, `m` merge, `x` close, `t` draft or ready, `i` and `u` assign, `I`
assignees and `A` withdraw a review (see [Bulk changes](#bulk-changes)). For example, search
`is:issue is:open author:renovate[bot] org:octocat`, then press `Ctrl+A` and `l` to label them all. GitHub gives 100
results at a time: the title counts them (`100 of 412`), and the last row loads more. Another query drops the marks, and
a refresh those of the results that are gone. `Esc` cancels a proposal, then drops the marks, before it clears the
results. A code search has no marks.

Press `g` on a search result to open its repository overview. The same key works on the dashboard, in the inbox,
on the feed and on the Agents screen. `Esc` returns to the list.

### Search code

On Search, `c` switches between issues and pull requests and code. Each keeps its own query and results. Type words of
the code after `/`, with GitHub's qualifiers if you like, such as `HttpClient language:java repo:owner/name`, and press
`Enter`. `Tab` completes `repo:`, `org:`, `user:`, `language:`, `path:`, `filename:`, `extension:`, `in:file`, `in:path`
and `size:`.

Results are grouped by file, with what matches in the accent colour. `↑` `↓` move from one matching line to the next,
and from 24 rows a tile below shows the lines around it. `Enter` opens the file at that line, marked, at the commit
GitHub searched, and `Esc` comes back to the same result. `o` in the file opens GitHub at the line. A file whose path
alone matches opens at its top. In the open file, `/` [finds text](#find-in-a-text), and `n` and `N` go over the matches.
Press `g` on a match or in the open file to see the repository overview.
From there, `Esc` returns to the same match.

On the overview of a repository that is not cloned, `g` searches its code: `repo:owner/name` is typed already, and `Esc`
goes back to the repository. In a clone, `g` [searches the files on disk](#local-clones).

GitHub's search API has limits its website does not:

- It searches the default branch only, in files under 384 KB. It leaves out a fork unless it has more stars than its
  parent and the query holds `fork:true`.
- It takes no regular expression, `symbol:` or wildcard in `path:`.
- It gives no line number, so the list shows none: gh-luna finds the line when it opens the file.
- It allows 10 searches a minute. Results come 50 files at a time, up to 1,000, as you reach the last row, and `r` reads
  the first 50 again. Once the limit is spent, the results stay and the tab says when to search again.

## Find in a text

`/` finds a word or a phrase in the following places.

- the conversation of a [pull request](#pull-requests), an [issue](#issues) or a [discussion](#discussions): the
  description, the comments and the replies
- the popup that reads one of them in full (`Enter`)
- the conversation with a [coding agent](#agents-screen): your questions and its answers, also while it answers
- a [release](#releases)'s notes
- the text of a [security alert or advisory](#security-alerts)
- a file in the viewer, including source code, blame and Markdown, also one opened from a [code search](#search-code) or
  from a link
- a commit opened from a link
- a diff, including its file index, patches and visible comments, in a repository or an agent worktree
- a job log once its text has loaded

In a diff or blame, the cursor moves to the matching row. Long source lines shift sideways to show the match.
Diffs and logs are searched one displayed row at a time. In a log, clear a copy selection before searching.

The first match shows while you type, from where you are in the text. `Enter` ends the typing, then `n` and `N` go to
the next and the previous match, past the last one back to the first. Every match is bold and underlined, the current
one reversed, with its place among them (`3 of 12`). Case is ignored, and a phrase is found where its paragraph wraps.

In a conversation, a match moves the cursor to its entry, and an entry too long to show whole shows the lines around
the match. `Enter` opens it in full on the same match, and `Esc` there comes back to the search. The text of a hidden
comment is not searched, as it does not show. Only what is read is searched, with no call to GitHub: comments that
arrive later join the matches.

`Esc` clears the search before it goes back. Until then `n` and `N` belong to it: `n` writes no sub-issue and `N` does
not open the inbox. On the overview, `/` [finds a file](#repositories) instead, also while the README tile has the keys:
`Enter` opens the README in the viewer, where `/` finds text.

## Inbox

Your GitHub notifications, read and unread, newest first: the inbox you see on github.com/notifications. `N` opens it, and so does `Tab`
from Search. The header counts the unread threads once the inbox has been read: when gh-luna starts on the
dashboard, or the first time you open the inbox, among the threads it lists. `r` reads it again; nothing is polled in
the background.

- **Rows:** a `●` and a bold title mark an unread thread; a read thread is dimmed, title and age included, and the
  *Selected* tile says `read`. Each row shows what the thread is about (pull request, issue, release, CI run,
  discussion…), its number, title, why you got it (review requested, mention, assigned…), its repository and age. The
  *Selected* tile under the list shows the whole thread and its link.
- **Opening:** Enter opens a pull request or an issue on its own screen, and `Esc` comes back to the inbox. On a
  release, Enter opens its repository's [releases tab](#releases) with the release's notes and files over it: `Esc`
  closes them onto the list of releases, and `Esc` again comes back to the inbox. On a security alert (Dependabot,
  code scanning, secret scanning, or one of the repository's advisories), Enter opens its repository with the
  [security popup](#security-alerts) on the thread's kind and, when the thread names one alert, that alert's page (one
  the first page of the list does not hold, an older or a closed one, is read alone): `Esc` closes the page, then the
  popup, then comes back to the inbox. GitHub often gives a Dependabot thread no link to its alert: the popup then
  shows the kind's list and says the notification names no alert. A thread about one of GitHub's global advisories
  names no alert of the repository: `o` opens it. `o` opens any thread in your browser; Enter never does. Opening a thread changes nothing: it stays unread, as it was.
- **Triage:** `e` (or `x`) marks a thread done, `I` marks it read, `M` unsubscribes from it. Each acts on the threads
  marked with `space`, or on the one under the cursor, and asks for a confirmation first. `Ctrl+A` marks every thread
  the filter shows, or unmarks them when all are marked, and keeps the marks made under another filter. A thread marked done leaves
  the inbox until something new happens on it; gh-luna cannot bring it back, the inbox on GitHub can. A thread marked
  read leaves the list too while only unread threads are listed. After a thread is marked read or done, the inbox is
  read again, so the list matches GitHub's. The threads a change succeeded on are unmarked; a failed one stays marked to try
  again. The line that counts what a change did goes when you leave the inbox.
- **Read and unread:** the inbox lists read threads too at first, as GitHub's does, and its tile counts the unread
  ones. `c` lists unread threads only (the tile is then called *Unread*), and `c` again lists the read ones too. A
  thread marked done is never listed. `I` is the only key that marks a thread read. `/` filters and `S` sorts, see
  [Filtering and sorting](configuration.md#filtering-and-sorting).
- **Limits:** gh-luna reads the latest 50 threads. The inbox needs a classic token with the `notifications` or `repo`
  scope, which `gh auth login` grants: GitHub refuses notifications to fine-grained tokens. See
  [authentication](configuration.md#authentication).

## Feed

The activity of the people you follow and of the repositories you watch, newest first: the events GitHub sends you
(`GET /users/{username}/received_events`). `F` opens it from Dashboard, Search or Inbox. You can also press `Tab` from Inbox. It is read
the first time you open it, again with `r`, and again while it stays on screen, no more often than GitHub asks
(`X-Poll-Interval`, 60 seconds today). A hidden feed is not read; it is read when it shows again, if that wait is over.
Each read sends the `ETag` of the last one, so a feed with no new event costs nothing of the rate limit (GitHub answers
`304`). The feed only reads.

- **Rows:** who, what they did, to what (a pull request, an issue, a branch, a release), in which repository, and when.
  The *Selected* tile under the list shows the whole event and its link. GitHub sends pull request events without a
  title, so the titles follow the rows, with one GraphQL request for up to 100 pull requests. A pull request whose title
  cannot be read shows its branch instead.
- **New events:** a read that finds events the rows did not hold marks their rows with `●`, and the tile counts them
  (`Feed 312 events · 3 new`). The marks stay until you leave the feed for the dashboard, the inbox or the repository
  list; opening an event and coming back with `Esc` keeps them.
- **Grouping:** the same thing done again within an hour takes one row with a count (`pushed ×3`): one person's pushes
  to a branch, or their comments or reviews on one item. Stars and forks are grouped by repository, whoever made them
  (`octocat +2`). The row stands where its newest event does, and Enter and `o` open that one.
- **Opening:** Enter opens a pull request or an issue on its screen, a release over its repository's
  [releases tab](#releases), the commits of a push or of a new branch over the repository's overview, and for a star or
  a fork the repository or the fork itself. `Esc` leads back to the feed. A deleted branch says there is nothing to open.
  Enter opens a discussion. For a wiki, `o` opens it in your browser, as it does any event.
- **Filter:** `/` narrows the feed by event type, repository and actor: `-type:star -type:fork` hides stars and
  forks, `repo:octocat/` keeps one owner's repositories, `-actor:bot` leaves out the bots. A group keeps the events the
  filter keeps (`actor:monalisa` on a row of stars shows hers alone), and the tile title counts them (`42 of 300
  events`). The filter is saved once you stop typing, applies to every source, and applies from the start of the next
  run (see [Feed filter](configuration.md#feed-filter)). GitHub's Events API takes no filter, so it only narrows the
  events already read: when it keeps fewer than 20, the end of the list says that GitHub lists none older.
- **Sources:** `c` opens a popup listing them, in this order, with the one shown marked and the cursor on it: what you
  follow (*What you follow*), your own activity (*Your activity*, `GET /users/{username}/events`, your private events included), then each of your
  organisations, as a member sees it with its private events (`GET /users/{username}/events/orgs/{org}`; when GitHub
  refuses that view to the token, the organisation's public events, `GET /orgs/{org}/events`). `↑` `↓` choose, `Enter`
  shows the source under the cursor and `Esc` closes the popup and keeps the feed as it was. Only the chosen source is
  read: choosing the one already shown reads nothing. The list scrolls when there are more organisations than rows.
  `A` on a repository's overview shows that repository's activity (`GET /repos/{owner}/{repo}/events`) over it: `Esc`
  comes back to the overview, and the repository is listed in the popup while it is shown. A source is read when it is
  shown, then at GitHub's poll interval like the rest of the feed, and the feed keeps the last one shown.
- **Limits:** GitHub lists 300 events at most, from the last 30 days, and the end of the list says so. Each source has
  the same limits. It publishes events late, from 30 seconds to 6 hours after they happened, so the feed is never live:
  a new event shows on the first read after GitHub publishes it, and the status bar says when that read was (`✓ 13:04`).

## Repositories

- **Repository list:** local clones found on disk (a folder whose `.git` git does not read as the top of its own
  repository, such as an interrupted clone inside another one, is left out), merged with every repository your token
  can reach on GitHub. Choose
  the `local` scope (`c`) to see the clones only, which asks GitHub for nothing and works without a token. A clone that
  GitHub's list leaves out is asked about once the list is in, and marked `✗ not on GitHub` when GitHub cannot find
  its repository. A clone counts for every GitHub repository its remotes name: a fork's clone shows under the fork
  and, in a scope that holds it, under its parent, with the same folder (`is:cloned` matches both). Each row marks a
  private repository with `private`, a fork with `fork` and an archived repository
  with `archived`, in words so they show without colour. The groups say where a repository was found
  (`Cloned locally`, `Personal`, an organisation). GitHub's list is read 100 a page, eight pages side by side, so an
  organisation of thousands of repositories is in within seconds, and it is saved: the next time, the saved list shows
  at once while GitHub confirms it, which an unchanged list does without counting against your rate limit. When GitHub
  cannot answer, the saved list stays and says how old it is.
- **Starred repositories:** the `starred` scope (`c`, then the line after `personal`) lists the repositories you
  starred on GitHub, of any owner, read and saved as the other scopes are. The clones of starred repositories show in
  `Cloned locally`; your other clones stay out of it.
- **Stars:** the overview's GitHub tile counts the repository's stars as its page does (`★ 41.2k`), and says
  `starred by you` when you starred it. They are read with the licence and the watch state, and a refresh keeps them
  until GitHub answers again. `*` on the overview stars the repository, or unstars it when you starred it: the
  confirmation names it, `Enter` sends it, and the count follows without reading the repository again. In the
  list, `*` unstars the marked repositories of the `starred` scope (or the one under the cursor), up to 20 at once,
  and stars them in any other scope; the list is then read again, so the unstarred ones leave it. When GitHub could not
  read the stars, `*` says so: `r` reads them again.
- **Commits of the last year:** the overview, cloned or not, draws the commits of each week of the last year, as GitHub
  does in its repository lists, with their total in words (`1,234 in the last year`). From 100 columns the graph has its
  own tile under the clone's; below, it takes one row of the GitHub tile. When 52 bars do not fit, each one stands for
  two weeks or more, then the graph goes and the total stays; on a terminal too low to leave the files three rows, both
  go. GitHub counts the default branch only: the total says so (`, on main`) when the overview shows another one. The
  commits are read after the overview shows, its place kept meanwhile, and are counted once per head commit of the
  branch. GitHub can need a moment to count them: gh-luna asks again for a few seconds, then says `not ready yet`, and
  `r` asks again. A year without a commit says `none in the last year`.
- **Top committers of the last year:** under those commits, the overview's `Top` line names the people with the most
  commits in the last year, up to five, each with their number, then how many others there are
  (`alice 528, bob 250, 19 more`). It names as many as fit, and goes before the commits do on a low terminal. They are
  counted as in the [commit activity](#commit-activity), which `I` opens for everyone and for other periods, so their
  numbers can add up to another total than the one above. `95+ more` means that GitHub left contributors out.
- <a id="commit-activity"></a>**Commit activity:** `I` on the overview, cloned or not, opens the activity popup: a graph
  of the commits per week on the default branch, then who made them, the most active first, each with a bar and their
  number of commits. It opens on the last year. `Tab` and `Shift+Tab` move between the last week, the last month, the
  last year and the whole history, without asking GitHub again, and the people follow the period: those without a commit
  in it are left out. The total and the busiest week are written above the graph. When the weeks do not fit, one bar
  stands for several, and the line above the graph says how many. The last week is a single figure, so it has no graph,
  and neither has a terminal of fewer than 21 rows. `↑` `↓`, `PgUp` `PgDn`, `Home` and `End` scroll the people, `r`
  counts again. The figures come from GitHub, which credits a commit to each of its co-authors and leaves most merge
  commits out: the total adds up what each person is credited with, so it differs from the one on the overview, which
  counts every commit once. GitHub lists 100 contributors at most, 500 for some repositories: `GitHub's top 100 only`
  then, and the graph and the total count only theirs. As on the overview, GitHub can need a moment to count them: `not ready yet` then, and `r` asks again.
- **Find any repository:** `Enter` while typing the repository list's filter asks GitHub's repository search for the
  keyword, so a repository of any owner can be found by name, its forks included, and opened on its repository screens
  without cloning it (see [Repositories of any owner](configuration.md#repositories-of-any-owner)).
- **What the author has open:** on the dashboard and in a repository's pull requests and issues tabs, the title of the
  *Selected* tile says how many pull requests and issues the author of the selected item has open in its repository
  (`Selected · alice has 2 PRs and 5 issues open here`). An open pull request or issue says it in the title of its first
  tile. GitHub counts them, drafts included, once the cursor rests on an item, and gh-luna keeps the answer for the
  other items of that author: `r` asks again, as does a change you make. Nothing shows while GitHub has not answered,
  when it cannot, or for a deleted account.
- **Filter and sort every list:** `/` filters with GitHub-style qualifiers (`label:bug -is:draft`), and `S` sorts by
  last update, age, title, author, assignee, labels, draft or ready for review, repository or last push. See
  [Filtering and sorting](configuration.md#filtering-and-sorting).
- **Watch:** `W` on any repository tab opens the watch popup with GitHub's three states, the one you have marked `●`:
  *Participating and @mentions* (GitHub's default), *All Activity* and *Ignore*. It reads how you watch the repository
  each time it opens. Enter on another state proposes it, and a second Enter changes it; the popup stays with the new
  state marked. GitHub's custom watch (releases only, or issues, pull requests, discussions, security alerts) is not in
  its API, and `o` opens the repository on GitHub, where its own menu sets it. When GitHub gives no state, the popup
  marks none and still offers the three states. The overview's GitHub tile shows the state at its top right, in words
  (`watch All Activity`), without `W`: it is read with the repository's facts and on each refresh, says `asking GitHub`
  meanwhile rather than the old state, `unknown` when GitHub gave none (the stars and the licence still show, and `*`
  still works), and follows a change made in the popup.
- **Repository screens:** an overview (local clone, branch, fork), every open pull request, every open issue, the
  latest GitHub Actions runs and the latest releases. The overview's GitHub tile starts with the repository's
  description (`About`), wrapped to the tile and cut after three rows, and adds the licence GitHub recognises
  (`MIT License`) and the website (`o` opens the repository itself on GitHub). Each is left out when the repository has none. The open counts are on the
  tabs, as GitHub counts them: an issues tab counts issues only, without the pull requests GitHub's issue listing mixes
  in. The pull requests and issues are read 100 at a time, the newest first: the first page shows at once, and the
  next ones are added as they arrive, up to 1000. On a list GitHub has more of, the tile says how far it reaches
  (`550 of 3047`), and moving the cursor near its end reads the next 500, without a key to press: the list grows as
  you scroll, and the cursor stays on its item. A refresh reads again as many as you scrolled to; when GitHub cannot
  answer it, the list stays and says why. GitHub lists no
  further back than 9,900, and the last row says so. `/` and `S` work on the ones loaded; a filter that matches
  nothing says how far back it looked, and `↓` reads older ones. `Enter` while typing the filter asks GitHub's search
  for the same keyword over the whole list, and shows what it finds beside the loaded matches (see
  [Searching GitHub](configuration.md#searching-github)). A pull request row shows its
  [checks](#pull-request-checks), labels, author, [review decision](#review-decision) and branch in their own columns, an issue row its labels
  and its assignee (`@alice`, or `@alice +2` with two more; the column shows only when a listed issue is assigned and the
  terminal is wide enough, from about 80 columns); the *Selected* tile under the list names every label, and every
  assignee of an issue. `c` on
  the pull requests tab lists closed and merged ones too, and on the issues tab closed issues too, its saved copy and
  first page at once (each tab on its
  own); `c` again goes back to open ones only.
- **Commit history:** `l` on the overview lists the commits of the default branch, newest first, with their short
  hash, [checks](#commit-checks), signature (as in a pull request's commits), headline, how many comments GitHub has on it (`✎ 2`, a column
  shown only when some commit has any), author and age, whether the repository is cloned or not. GitHub sends
  them 100 at a time: once the cursor reaches the last commit read, the next 100 are asked. Enter shows a commit's diff, as in a pull request, and
  `Esc` goes back to the list; `o` opens the commit on GitHub. `b` in the list picks another branch: the 100 with the latest commits, and the default one. In a
  repository of more than 1000 branches these are the latest of the first 1000 by name: type a full name to list another.
- <a id="commit-graph"></a>**Commit graph:** the commit history draws how its commits relate before their hashes, as
  `git log --graph` does: `●` for a commit, `○` for a merge, and a lane per line of development, each in its own
  colour and readable without any. The lanes come from the parents GitHub sends with each commit, so they cost no
  request, and the rows already read keep theirs when the next 100 commits arrive: a parent not read yet leaves its
  lane open. The graph takes at most a fifth of the width: a row with more lanes ends with `…`, and the line above
  the list says how many show (`graph cut to 7 of 12 lanes`). `g` hides the graph, or shows it again.
- <a id="commit-tags"></a>**Tags in the history:** each commit names the tags on it, drawn as in the commits of a clone
  (`tag:v1.0.0`; `+2` counts the ones that do not fit). The commits show at once and the tags fill in when GitHub sends
  them, the newest first, 100 at a time and 1000 at most. When they cannot be read, the list works without them.
- <a id="commit-search"></a>**Search the commits:** `/` in the commit history, GitHub's or a clone's (`Tab`), finds the
  commits whose message, body included, or tags hold what you type, ignoring case. While you type, it searches the
  commits read so far, and the list says so when there are older ones; `Enter` searches the older ones too. A clone asks
  git, which searches its whole history offline. GitHub searches whole words only, in the default branch only, up to
  1000 commits, and never in a fork: on another branch or a fork, move down to read older commits, which are searched as
  they arrive. `Enter` also reads the commits of the matching tags, the 100 newest, on another branch too. The graph
  hides while a keyword narrows the list. `↑` `↓`, `Enter`, `y` and `o` act on the commits found; `Esc` clears the search
  and leaves the cursor on the commit found when the list holds it, then closes.
- <a id="clone-graph"></a>**Commits of a clone:** in a clone, `Tab` in the commit history shows the other side: the
  commits git has here, of every local and remote branch and every tag together, pushed or not, as
  `git log --graph --all` does. Each commit names the branches and tags on it (`HEAD→main`, `origin/main`,
  `tag:v1.0.0`; `+2` counts the ones that do not fit). `b` lists one branch or tag only (type to filter), `Enter`
  shows the commit's diff read with git (a merge against its first parent), `y` copies its hash, `o` opens it on
  GitHub and `Tab` goes back to GitHub's history. It is read 200 commits at a time, without the network: `l` opens
  it directly when GitHub cannot be reached. Stashes and git's internal refs are left out. A shallow clone marks the
  commits where its history stops with `! cut`.
  Commits outside every remote-tracking branch count as unpushed, based on the last fetch. `!` means unsigned.
  `?` means verification is unavailable. Select the commit to see whether git found a signature or the status
  could not be read. The clone checks signature headers offline and never runs a verifier.
- <a id="git-details"></a>**Git details:** `i` on the overview, cloned or not, shows the figures of the repository: how
  many commits its branch has, when the first and the latest were authored, its contributors, branches and tags. In a
  clone git counts them on the checked-out branch, without the network, adds the size its objects take on disk, and
  counts contributors by author name; without a clone GitHub counts them, on the branch the overview shows. The first
  line says which. They are read when the popup opens, the quick ones first (`⋯` marks one still counted), and the
  history is counted once per head commit. The last line names the hash algorithm, SHA-1 or SHA-256, and in a clone how
  git stores its branches and tags (`files` or `reftable`); it is left out when GitHub does not say. GitHub does not count the contributors of a very large repository:
  `not available` then. A shallow clone lacks the history to count, so GitHub counts it and a line says so.
- <a id="git-config"></a>**Git config of a clone:** `Tab` in the git details of a clone lists the settings git applies
  there, from every file it reads: the name, the value and the scope (`system`, `global`, `local`, `worktree`), with the
  file of the one under the cursor below the list. Your name and email, signing, `pull.rebase` and the upstream of the
  current branch come first. `✗` marks a value a later file overrides. `/` filters on the name, the value or the scope,
  and `y` copies the setting. gh-luna only shows them. Secrets are masked with `***`, on screen and in the copy: every
  `credential.*` value, the HTTP extra headers, the user and password of a URL, tokens, and any key named after a
  password, a token or a secret. In a [folder gh-luna does not trust](#local-clones), nothing is read.
- **Commit view:** the diff of a commit read from GitHub (from a pull request's commits, the history, a comparison, or
  blame without a clone) opens under what GitHub's commit page says about it: the whole message, the author, the
  committer when someone else committed it (GitHub's `web-flow` for a commit made on the web, say), the co-authors
  the message credits with `Co-authored-by`, the full hash, the parents (two or more for a merge) and the signature,
  *Verified* or *Unverified* with GitHub's reason, or not signed. Below them, read beside the files, how many checks
  passed (`✗ 1/2 passed`, counted as in the [commit lists](#commit-checks)), every check of the commit, failing
  first, and the pull requests that contain it with their state. Each is read on its own: a token
  that cannot read the checks or the pull requests says so on that line, and the rest still shows. `y` copies the
  commit's full hash, there and in the lists of commits (a pull request's, the history, a comparison). A commit
  read with git in a clone shows its diff only.
- **Commit comments:** the diff of a commit read from GitHub (from the history, a comparison, or blame without a
  clone) shows the commit's comments as its page on GitHub does: a comment on a line under that line, and the
  comments on the whole commit, or on a line the diff does not show, above the files. The heading counts them. `c`
  writes a new one (Markdown): on the line under the cursor, on the whole commit when the cursor is on no line, or,
  with a range marked, on its last line, since a commit comment takes one line. `Ctrl+S` proposes it, `Enter` in the
  confirmation posts it, and the comments are read again with the cursor still on its line. `Esc` asks once before
  dropping your text. With the cursor on one of your own comments, `e` edits its text (`Ctrl+S`, then `Enter` saves
  it) and `Delete` proposes deleting it, which `Enter` in the confirmation does; another person's comment offers
  neither. After each change the comments are read again, and the commit's count in the list follows. A pull request's diff, and its commits', take
  [review comments](#pull-requests) instead; a commit read with git in a clone takes none, as GitHub may not have it.
- **Compare two refs:** `c` in the commit history picks a base, a branch or a tag, to compare the history's branch
  with, as a pull request from it into that base would show it (`base...head`). The picker lists GitHub's branches,
  then its tags, the 100 latest of each; type to filter, and a full name none of them has (another branch, a tag, a
  commit's hash) is compared as it is. The cursor starts on the default branch. The comparison lists the commits the
  head has that the base lacks, newest first, under how the head stands (ahead, behind, diverged or identical) and
  how many commits the base has that it lacks, each with its [checks](#commit-checks). GitHub sends the 250 newest
  with the comparison: once the cursor reaches the oldest one read, the older ones are asked 100 at a time. Enter shows a commit's diff, `v` the diff of
  the whole comparison (GitHub lists up to 300 files, and says so when it stops there), and `o` opens the commit, or
  the comparison, on GitHub. `c` picks the base again, `b` the head, `s` swaps them. `Esc` closes a diff, then goes
  back to the history. The comparison is GitHub's, so in a clone a branch not pushed yet cannot be compared.
- <a id="commit-checks"></a>**Commit checks:** the lists of commits read from GitHub (a pull request's commits, the
  history of a branch and a comparison) show each commit's checks after its hash, as GitHub's lists do: `✓` (green)
  when they passed, `✗` (red) when one failed, `⋯` (yellow) while one still runs or a required check has not reported,
  then how many passed out of all of them, check runs and commit statuses together (`✓ 4/4`). A neutral, skipped or
  stale check counts as passed: it is no failure, and GitHub's mark stays a tick with it. The mark is GitHub's own
  rollup of the commit. A commit with no check shows nothing, and the column shows only when some commit has checks.
  The commits show at once; their checks are one read-only GraphQL query per 100 commits (`statusCheckRollup`),
  asked for each page as it arrives, and fill the column when GitHub answers. When they cannot be read (a token
  without access to the checks, say), the column stays empty and the list works as before. A commit read with git
  in a clone has none.
- **Branches on GitHub:** `b` in the commit history, or on the overview of a repository that is not cloned, lists the
  repository's branches on GitHub, the most recently committed first, each with how many commits it is ahead of and
  behind the default branch. A `protected` label marks a branch for which GitHub returns a classic protection rule.
  Move to it to see the matching pattern, required approvals, code owner reviews, status checks (including whether
  the branch must be up to date), admin enforcement and whether the rule allows force pushes or deletion.
  An unmarked branch may still have restrictions. This view omits rulesets. Type to filter. In the history, Enter lists the commits of the branch under the cursor;
  on the overview, it shows that branch's files and README, and `l` then lists its commits. GitHub sends the 100
  latest branches: a full name typed that none of them has, another branch or a tag, is used as it is. A clone keeps
  its own `b`, the picker of its local branches.
- **Tags:** `T` on the overview lists the repository's tags, newest first, each with the commit it points to and its
  age. Type to filter. In a clone they are the clone's own tags, each marked `✓ pushed`, `! not pushed`, or
  `✗ moved on` the remote when the remote has that name on another commit (the remote is the one that names the
  repository, else `origin`; when git cannot read it, each tag says `? unknown`). Without a clone they are GitHub's:
  the 100 newest. A name no tag has is offered as a new tag: Enter opens a form for its message, where a subject makes
  it an annotated tag and none leaves it lightweight. `Ctrl+S`, then `Enter` in the confirmation, creates it on the
  checked-out commit of a clone. Without a clone the tag is made on GitHub, on the head of the default branch:
  `Ctrl+S` first asks GitHub whether a tag has that name (beyond the 100 listed), then the confirmation names the
  repository, the tag and the commit, and the note that follows links to GitHub's page to draft a release from it.
  `T` in the commit history puts the new tag on the commit under the cursor instead. Enter on a tag the remote does not have proposes to push it, that tag alone
  (`git push <remote> refs/tags/<tag>`), so a release or a workflow triggered by tags can follow; a push never forces
  a tag the remote has on another commit. `Esc` clears the filter, then closes, or goes back to the history.
- **Delete a tag:** in the tags of a clone, `Delete` lists the ways to delete the tag under the cursor, or the tags
  marked with `space`. A tag marked `! not pushed` (or `? unknown`) is deleted locally only (`git tag --delete`). For a
  tag the remote has, the choices are locally, on the remote (`git push <remote> :refs/tags/<tag>`), or both. The
  remote goes first: when it refuses, the local tag stays. `Enter` proposes one, `Enter` again confirms, `Esc` goes
  back. Before a deletion on the remote, gh-luna asks GitHub which of the tags a release uses (`GET
  /repos/{repo}/releases/tags/{tag}`, read-only), and the confirmation names them, since deleting such a tag on the
  remote turns its release into a draft. With several tags, one that fails does not stop the others. GitHub's
  read-only tags, without a clone, cannot be deleted.
- **Topics:** the overview's GitHub tile lists the repository's topics, as its page on GitHub shows them (`none` when
  it has none). `L` on the overview opens them in a popup, read again from GitHub, with how many of GitHub's 20 the
  repository uses. Type to filter: a name the repository does not have is offered as a new topic, lowercased, and
  Enter proposes adding it; `Delete` proposes removing the topic under the cursor. Each change waits for `Enter` in a
  confirmation that names the topic, then the popup and the overview show the topics GitHub has. A name GitHub would
  refuse (anything but lowercase letters, digits and hyphens, up to 50) is not offered. GitHub lets only the
  repository's admins change its topics: a refusal is shown as it words it. `Esc` clears the filter, then closes.
- **Settings:** `,` on the overview opens the settings of the repository, read again from GitHub: its description, the
  merge methods it allows (merge commits, squash, rebase), the commit message each of the first two proposes, auto-merge,
  whether GitHub always suggests updating a branch behind its base, and whether it deletes head branches after a merge.
  `space` switches the setting under the cursor or takes the next message, and `e` edits the description (up to 350
  characters, empty to remove it). A `*` marks what changed. Nothing is sent until `Enter` reviews the changes and
  `Enter` again confirms them, and then only those changes are, so a setting someone else changed meanwhile is kept.
  At least one merge method stays allowed, and the message of a method that is off cannot change. GitHub shows the
  merge settings only to who can push, and lets only who administers the repository change them: for anyone else, and
  on an archived repository, the popup is read-only. `Esc` asks once before it drops changes not sent.
- **Files on GitHub:** the overview of a repository that is not cloned shows the files of the default branch, or of
  the branch picked with `b`, as a tree read from GitHub: the arrows move and open folders as in a clone. The root and the
  README show first, and the folders fill in behind them: the tile says *reading more* until then, and so does `/`. The
  tile names the branch. GitHub cuts a very large tree short: gh-luna then reads it folder by folder, with at most
  100 calls so as not to spend your rate limit, and the tile says so when files are still missing after that. From 100 columns the README sits beside the
  files, as in a clone (see the README under [Local clones](#local-clones)). Enter on a file shows it, read-only, with syntax colours;
  on a Markdown file, laid out (see Markdown under [Local clones](#local-clones)). Files over 1 MB, binary files and files that are not UTF-8 are not shown, as
  in a clone. The tree, the files and the README are read at one commit, so a file opened later matches the tree. `o`
  in the viewer opens the file on GitHub; `r` reads the branch again, its files only if it has moved. `/` finds a file of the branch by name and `-`
  closes every folder, as in a clone (see the file navigator under [Local clones](#local-clones)); `g`
  [searches its code](#search-code) on GitHub.
- **Blame:** `b` in the file viewer, of a clone or of a branch on GitHub, shows who last changed each line: the
  commit's short hash, its author and its age, on the first line of each run of lines from one commit (and on the
  first line in view). The arrows move a cursor along the lines, and the line above the file names the commit under
  it. Enter shows that commit's diff, as in the commit history, and `Esc` comes back to the blame; `o` opens the
  commit on GitHub. In a clone, the blame is git's, of the file as it is on disk: lines changed and not committed say
  so, and the diff of a commit comes from git, so a commit not pushed yet shows too. Without a clone, GitHub blames
  the file at the commit of the files shown. `b` or `Esc` goes back to the plain file.
- **Forks:** `f` jumps from a fork to its upstream, and `F` lists a repository's forks in a popup, at most
  50 in one request: yours first, then your organisations', both in the accent colour, then the others. `PgUp` and `PgDn` page,
  and `Enter` opens one. `s` syncs a fork's
  default branch from upstream. `n` forks another owner's repository into your account or one of your organisations,
  chosen in a popup (your account first), from the list or from the repository's overview. On the overview of a clone,
  `n` forks only on the default branch: on another branch it opens a [pull request](#local-clones). It is refused when the destination already has a repository of that name or
  a fork of it. `x` deletes one of your own forks once you type its full name, from the list or from the fork's
  overview; a repository that is not a fork, or that someone else owns, is never deleted. Deleting needs the
  `delete_repo` scope: `gh auth refresh -s delete_repo`.
- **Changes from the list:** `space` marks up to 20 repositories of the list. `s` syncs forks from upstream, `x`
  deletes your own forks on GitHub or the clones of repositories GitHub no longer has, `a` archives (or unarchives),
  `v` makes private repositories public, or public ones private, and `*` unstars them in the `starred` scope, or stars
  them in any other. Each acts on the marked repositories, or on the
  one under the cursor when none is marked, and opens a popup that names every repository first. Marks that do not
  all fit the change (a fork among repositories to archive, archived and active ones together, clones and forks to
  delete together) are refused with the reason, before GitHub is asked anything.
- **Confirmation by typing:** deleting, archiving and changing visibility wait until you type the repository's full
  name, or for several the change and the count (`delete 3 forks`, `archive 4 repositories`,
  `make 2 repositories public`). A sync, an unarchive, a star or an unstar changes no data and Enter confirms it. The popup shows what
  each repository came to as it runs; a failed one stays marked so you can try again.
- **Forks with open pull requests:** before a fork is deleted, gh-luna lists its open pull requests (from its branches
  to any repository, and into it), and counts any past the first 100 GitHub lists of each, and holds back a fork that has some, or that GitHub could not check. `Tab` in the
  popup deletes those too, closing their pull requests. Just before each deletion GitHub is asked again, so a pull
  request opened meanwhile keeps the fork.

## Local clones

- **A folder's own git config:** `git clone` never copies a configuration, but a folder that arrived with its `.git`
  (an archive, a shared drive) may carry one that runs a program on a fetch or a status, or points git at files outside
  the folder. Before it fetches or reads a clone, gh-luna reads the clone's own config (`git config --local`, and the
  per-worktree file when there is one) and its hooks folder. When it sets `core.fsmonitor`, `core.sshCommand`,
  `core.worktree` (unless it names the folder itself, as in a submodule), `core.hooksPath`, `core.gitProxy`,
  `core.askPass`, `core.alternateRefsCommand`, `diff.external`, `credential.*`, `filter.*`, `gpg.*`, `include.*`,
  `includeIf.*`, `protocol.*`, `remote.*.uploadpack`, `remote.*.receivepack`, `remote.*.vcs`, `diff.*.command`,
  `diff.*.textconv` or `merge.*.driver`, or the hooks folder holds a hook that is not a sample, no git command runs in
  the folder: the overview names what it found and asks to trust the folder. Enter trusts it and reads it, `Esc` leaves
  it unread and `r` asks again. The answer is remembered outside the repository with a fingerprint of those settings,
  their values and the hooks' content: when one is added or changed, gh-luna asks again (see
  [trusted folders](configuration.md#trusted-folders)). Your own and the system's git config are used as they are.
  Open only folders you trust: once trusted, git runs what their config names, on a fetch, a commit or a push.
- **Submodules:** a submodule's own config (`.git/modules/<name>/config`) is not checked, so gh-luna never runs git
  inside one. The fetch, the pull and the push pass `--no-recurse-submodules`, every command runs with
  `submodule.recurse=false` whatever your own config says, the status and the diff pass `--ignore-submodules=dirty`, a
  switch is quiet, and a commit never stages a submodule. As a result, a submodule moved to another commit is listed
  as modified (`M`), but changes inside a submodule's working tree are not shown, and a commit of every change leaves
  the submodules out: commit a submodule with git. Choosing a submodule in a commit is refused.
- **File navigator:** for a cloned repository, the overview shows the working tree as git lists it (tracked and
  untracked files, without `.git` and what `.gitignore` excludes). Each file that differs from the last commit, staged
  or not, carries a letter: `A` added, `U` untracked, `M` modified, `D` deleted (still listed), `R` renamed and `C` in
  conflict. A folder that holds a changed file carries a `•`. Enter on a file shows it, read-only, with syntax
  colours for common languages; files over 1 MB, binary files and files that are not UTF-8 are not shown. `e` opens
  the file in your editor (`VISUAL` or `EDITOR`), and the clone is read again when the editor exits. A link committed
  in the repository is followed only inside the clone: neither the viewer nor the editor opens a link (or a file under
  a linked folder) whose target is outside the clone, missing, or in `.git`, and the note names the target. `v` shows the
  diff of the clone against its last commit, staged or not, then each untracked file as a new one, in the same popup
  as a pull request's diff; it opens at the file under the cursor when that file changed. Nothing is staged. Enter on a
  line of that diff shows the file as it is on disk at that line (a removed line, at the line that took its place), and
  `Esc` comes back to the diff where it was.
- **Find a file:** `/` on the overview, cloned or not, lists the tree's files and filters them as you type: the letters
  typed must appear in the path in that order, ignoring case (`apv` finds `AppView.java`). A match in the file's own
  name comes first, then a run of letters before scattered ones, then the shorter path; the letters that matched are in
  the accent colour. `↑` `↓` choose, Enter shows the file and leaves the tree on it, its folders opened, and `Esc`
  clears the name, then closes. Nothing is read: the tree already holds every path.
- **Search the text of the files:** `g` on the overview of a clone. Type a text and press Enter: git searches the files
  the tree lists (tracked and untracked, without the ignored and the binary ones), the text as typed rather than as a
  pattern, ignoring case unless it holds a capital. Each match shows its file, its line number and the line, with the
  text in the accent colour; at most 1000 are listed, and the popup says when git found more. Enter on a match shows
  the file at its line, marked, with the tree on it, and `Esc` comes back to the matches; a changed text is searched
  again on Enter. Without a clone, `g` [searches the code on GitHub](#search-code).
- **Folders:** `←` `→` close and open the folder under the cursor, and `-` closes every folder, the cursor going to the
  top-level row that held it. The folders open stay open while the overview is read again (`r`, after `e`, a switch
  or a pull), for as long as the repository stays open; nothing is saved to disk.
- **README:** from 100 columns, the overview shows the README beside the files, cloned or not. In a clone it is read
  from the disk, chosen as GitHub chooses it: in `.github/`, then at the root, then in `docs/`, a file named `README`
  with any extension, in any case. A Markdown README is laid out as a comment is; any other shows as plain text. The
  tile carries the file's letter when it has local changes (`M modified`, `A added`, `U untracked`), and is read
  again with the files: on `r`, after `e`, and after a branch switch, an update, a pull or a reset. When it does not
  fit, its last line says how much is left (`… 140 more lines`). `R` moves the keys from the files to the README, whose border lights up: `↑` `↓`,
  `PgUp` `PgDn`, `Home` `End` scroll it, Enter reads it whole in the file viewer, and `Esc` or `R` gives the keys back
  to the files. While it has the keys, `]` and `[` choose a link in it: `Enter` opens an issue or a pull request in
  gh-luna, `o` opens the link in the browser, and `Esc` lets it go, then gives the keys back. After opening an item, `Esc` returns to the same scroll position. Below 100 columns, where there is no tile, `R`
  reads it whole straight away. Enter on the README in
  the tree shows it laid out too: `e` still opens it in your editor, and `b` blames its source lines.
- **Markdown:** Enter on any Markdown file in the tree, in any folder (`.md`, `.MD`, `.markdown` and the other
  Markdown extensions, in any case), shows it laid out as the README is, cloned or not. Headings, lists, task lists,
  quotes, rules and fenced code keep their shape. A link to a GitHub page reads as its text, underlined in the accent,
  and `o` opens the selected link in the browser. A short reference such as `#12` or `owner/name#12`, or a link to an issue or a
  pull request, opens in gh-luna, and `]` and `[` choose one from the keyboard (see
  [References in the conversation](#pull-requests)); a relative link (`docs/guide.md`, `../LICENSE`) or an in-page one (`#install`)
  opens the file on GitHub, on the branch shown, or on the default branch for a clone. Any other link reads as its
  text then its address, since gh-luna opens only GitHub pages. An image reads as its alt text, as a link to itself or
  to the link around it. Badges (shields.io, codecov, GitHub Actions and the like, in Markdown or as HTML
  `<a><img></a>`) read as chips on one row, even when written one per line: the label, then what the badge says when
  gh-luna can tell without fetching the image. A static shields.io badge says what its address spells (`license MIT`);
  a GitHub Actions badge says `✓ passing` or `✗ failing`, read from GitHub after the README, as the badge would show for
  its branch (at most 8 per README). Any other badge shows its label only. Nested bullets
  change from `•` to `◦` to `▪` with depth, a task shows `☐` or `☑` after its bullet or number, and a line indented
  under an item stays in it. Deleted text (`~~old~~`, `~old~`, or `<del>`, `<s>` and `<strike>` closed on the same
  line) reads without its marks, struck through and dimmed, with or without colour. A fence that names its language
  shows it above the code, as `─ java`. Fenced code takes the file viewer's syntax colours when its language is one the viewer
  knows (`java`, `sh`, `yaml`, `python` and the rest); a `diff` block shows its added lines green, its removed lines red
  and its `@@` lines dimmed. Without colour, code reads dimmed with bold keywords, and a diff keeps its `+` and `-`.
  The same holds in comments, descriptions and release notes. GitHub's alerts
  (`> [!NOTE]`, `> [!TIP]`, `> [!IMPORTANT]`, `> [!WARNING]`, `> [!CAUTION]`) read as a block behind a heavy bar `┃`
  under their label, so they stand apart from a plain quote without colour; with colour, the bar and the label take
  the alert's colour, as on GitHub. Alerts read the same way in comments, descriptions and release notes. A
  `<details>` block, as a Renovate dependency dashboard or a pasted log uses it, reads open, since a terminal cannot
  fold it: its `<summary>` in bold behind `▾`, then its text indented under it. A `<blockquote>` reads behind a quote's
  bar `│`, so nested blocks read as a tree. `<br>` starts a new row. `<p>` and `<div>` keep their text without their
  tags, a paragraph set apart by a blank row, and `<h1>` to `<h6>` read as headings. Their `align="center"` or
  `align="right"`, as a README's header uses it, puts each row of the block in the middle or at the right of the
  width, which reads the same without colour; fenced code and alerts inside keep their left edge. `<ul>` and `<ol>`
  lists, as some tools write a code scanning rule's help, read as Markdown lists: a bullet or a number for each
  `<li>` (from the list's `start`, or an item's `value`), nested lists two columns deeper, an item's lines hanging
  under its text, and a blank row between the list and the text around it. A list whose closing tag never comes ends
  at a heading, or at a blank line followed by a line that is neither indented nor a list's tag, so the rest of the
  text keeps its layout. `<pre>`, with or without `<code>` inside, reads as fenced code: its indentation and blank
  lines kept, nothing in it read as Markdown. `<a href>` reads as the Markdown link it stands for, also when its tag
  runs over two lines; one without an address a browser may open (none, empty, a script) keeps only its text.
  A link that holds a picture and a text reads as its text, after the picture's alt text when that says something else.
  `<code>` reads as a code span, and the tags that only style their text (`<b>`, `<strong>`, `<em>`, `<i>`, `<kbd>`,
  `<sub>`, `<sup>`, `<span>`, `<picture>` and the like) as that text, as emphasis does; a number in `<sup>` or `<sub>`
  right after a word stays apart from it (`10²`, `H₂O`). Character
  references (`&amp;`, `&lt;`, `&mdash;`, `&#169;` and the like) are decoded once, and what they give is never read
  as a tag or a mark; in a code span and in fenced code they stay as typed, as on GitHub. A table (GitHub's pipe tables) reads as a grid
  in box-drawing borders: its header in bold above a double rule `═`, its columns aligned as its delimiter line says
  (`:---`, `:---:`, `---:`), its cells keeping their links, code and emphasis, an escaped `\|` read as a pipe and
  `<br>` starting a new line in its cell. A table wider than the view shrinks its widest columns first and wraps their
  cells, with a rule between its rows; when even that does not fit, each row reads as `header: value` lines, rows apart
  by a rule. Nothing of a cell is cut. An HTML `<table>`, such as the contributors
  [All Contributors](https://allcontributors.org) writes, reads as the same grid: its header is a `<thead>` row or a
  first row of `<th>`, a cell that spans columns or rows shows in the first of them, its `align` places its column, and
  columns and rows with no text are left out. The paragraphs, headings, lists, code and inner tables of a cell read as
  its lines, also in a pipe table's cell. A table of one row with a `<details>` in it, as the footer of an
  [Updatecli](https://www.updatecli.io) pull request, is there for its layout only: its cells read as the blocks they
  hold, one under the other. A table without a header, or a pipe table whose header is empty, is drawn without one, and when a column would have to
  cut a word (a narrow view, or a name with a long address) its cells read one under the other instead, each contributor
  with what they did. A `<table>` never closed stays as typed. The `<Actions>` and `<action>`
  tags of an Updatecli pull request do not show, and a line break it writes as `&#xA;` starts a new row, so the files
  it changed and the changelogs it quotes read line by line. Any other HTML tag shows as it is written. An emoji
  shortcode (`:white_check_mark:`, `:tada:`) reads as its emoji, by GitHub's rules: not in code, in an address or
  inside a word. One GitHub draws as a picture of its own (`:octocat:`) stays as typed. The address shown after a link
  to another site leaves out its `utm_` tracking parameters, and the whole query of a Codecov report.
- **A clone's repository:** gh-luna started in a clone opens the repository of its `origin` remote when it is on
  GitHub, then `upstream`, then `github`, then any other GitHub remote. `origin` is what was cloned, so a fork's clone
  opens on the fork, and `f` leads to the parent. Every GitHub repository a remote names shows the same clone (its
  path, branch, files and git keys): the fork and its parent alike, from `f`, `F` or the list. When two folders hold a
  repository, the one that opens on it wins over one that only has it as another remote (a colleague's fork added to
  review a pull request, say). The remote that names the repository on screen, the one a new branch is pushed to, is
  `origin` for the fork and `upstream` for the parent.
- **Cloning:** `c` clones a repository into the scanned folder, using SSH or HTTPS as most of your clones do (with
  none, as `gh config get git_protocol` says). When gh-luna was started inside a clone, the new clone goes beside it
  instead, never inside it. Opening the overview checks for a clone with the repository's name directly under
  the scanned folder, even if the scan missed it. Only a confirmed clone checks the destination beside the current
  checkout and reuses a matching clone there. If the destination already has a remote for the fork's
  parent reported by GitHub, a second confirmation offers to add and fetch the fork as a remote named after
  its owner. No existing remote or branch changes. Press `Esc` to leave the checkout untouched. When git cannot log in, the
  error says how to fix it.
- **Git on a clone:** `u` pulls the branch you are on from its upstream, without a merge commit: on a feature branch,
  it brings in what was pushed there (a merge commit from GitHub's *Update branch*, for example), and on the default
  branch it updates it. On a detached commit, it switches to the default branch and updates it. It waits until no file
  is changed, and the status bar leads with `u pull` when a feature branch is behind. `B` is the same key, kept for
  the hands that learnt it. `U`, on a branch other than the default one, opens a two-line choice: *switch to the
  default branch and update it* (first, so `U` `Enter` `Enter` does it), or *update the default branch and stay on
  your branch*, with your changes left as they are: a fast-forward only, refused when the default branch has commits
  its upstream lacks. Either line goes through the usual confirmation, and `Esc` there goes back to the choice. `b` picks any local or remote branch, filtered as you
  type, to switch to and update. `w` resets the branch
  to its upstream (`git reset --hard @{upstream}`): changes to tracked files and unpushed commits are dropped,
  untracked files stay. When the upstream tracks a path that is an untracked or ignored file in the clone, or a path
  under such a file or an untracked link, the reset is refused and names it. A switch waits until no tracked file is changed; untracked files may stay, and git refuses the
  switch when one is in the way. `u` on a branch that is already up to date says so as information, not as an error.
- **Default branch without a remote to pull from:** when the clone's git configuration does not say where the default
  branch pulls from (never set, or its remote was removed), gh-luna offers to set it when the repository opens, and
  again once you close the remotes (`E`) after a change there. It picks the only remote, or your fork when there are
  several, else the remote of the repository on screen. `Enter` fetches that branch and makes yours track it
  (`git branch --set-upstream-to`): no commit and no file changes, and nothing is pushed. After `Esc` it does not ask
  again until the remotes change or gh-luna restarts, but `u` on the default branch, or `U` anywhere, still offers it.
  A default branch that already pulls from a remote, the parent included, is left as it is. A switch to a branch the
  clone lacks and several remotes have takes it from that same remote, and when git would not know which remote to
  fetch, every one is fetched.
- **Discard changes** with `Delete` on a file or folder in the overview. Review the list with ↑ and ↓.
  `Enter` restores tracked files from HEAD, including staged changes and original names, and deletes staged new
  and untracked files. This cannot be undone. Finish or abort a merge before discarding conflicted files.
  `Esc` cancels. Discarded files lose their commit marks.
- **Amend the last commit** in `C` with `Tab` twice and `space`. Edit the previous message or include marked files.
  Without marks, even staged changes stay out. Git runs the usual hooks. The confirmation warns when the last
  fetch shows the commit on the upstream. Amend and push with lease are unavailable on the default branch or
  when gh-luna cannot identify it.
- **Push with lease** using `P` after an amend or rebase. For a diverged branch tracking the same name, gh-luna
  checks the latest branch reflog entry and requires the old tip to contain the upstream. Review the commits
  the remote branch will lose before pressing `Enter`. Git rejects the push if the remote tip has changed.
  Resolve other divergence in a terminal.
- **From a branch to a pull request:** in the branch picker (`b`), a name no branch has is offered as a new branch,
  created from the current one with your changes. `space` marks changed files in the file tree (on a folder, all of
  its changed files); `C` writes the commit message and commits the marked files, or every change when none is
  marked, with git's own hooks. `P` pushes the branch: to its upstream, or as a new branch on the remote that names
  the repository (else `origin`), which it then tracks. With more than one remote, a popup picks the remote first,
  the default one on top; pushed to another remote than its upstream's, the branch goes there under its own name and
  keeps its upstream. A remote blocked against pushes is listed but refused. `n`, on the overview or the pull requests tab, opens a pull
  request from the pushed branch: into the fork's parent by default, or the repository itself (`←` `→` on *Into*),
  with the last commit's title and the pull request template of the clone (else the rest of the commit's message).
  Without a clone, press `n` on the pull requests tab. Type to filter and press `Enter` to pick the head branch,
  then the base in the same repository. The base starts on the default branch. The form uses the head commit's
  title and the repository's pull request template, or the rest of the commit message when there is no template.
  Each step waits for `Ctrl+S`, then `Enter` in the confirmation, and a refusal says what to do first. The status
  bar of the overview leads with the step the clone allows now: `C commit all` (or `commit 2 marked`), `P push`, `n
  pull request` on a pushed branch with no open pull request, and `space mark` while there is something to commit.
- **Branch cleanup:** the branch picker (`b`) says where each branch lives: `local`, `current` for the one checked
  out, or `worktree` for one another worktree has checked out, then each remote that has it, and `! gone` when its remote branch was deleted (every fetch prunes the remote
  branches deleted since the last one). The filter takes qualifiers as the lists do: `remote:<r>` keeps the branches
  that remote has, `is:gone` those whose remote branch was deleted, `is:local` those the clone has here, and a leading
  `-` excludes (`Tab` completes them, `remote:` with each remote the branches name). Plain words still match the name,
  so `is:gone fix` gives the gone branches with `fix` in their name. In a fork, `-remote:upstream` lists every branch
  the upstream repository does not have, the ones only here included (`-remote:upstream is:local` gives those alone).
  Each place has its colour: `local` green, `worktree` orange, and one colour per remote, the same in every row; the
  popup widens with the screen, up to 120 columns of text.
  Once git has listed the branches, one read-only GraphQL query per 40 branches asks GitHub for the latest pull
  request from each (the local ones first, at most 400, never the default branch), in the repository and, in a fork,
  its parent too. Only a pull request whose head belongs to the owner of one of the clone's GitHub remotes counts, so
  someone else's `patch-1` is not taken for yours. A column then gives its number and state (`#343 ◆ merged`,
  `#346 ● open`, `#12 ✗ closed`), and under the list, the branch under the cursor shows its title, where it went and
  when, and, once merged or closed, whether the branch still points at the commit GitHub saw (`✓ nothing new since`)
  or not (`! commits differ since`): a branch merged by squash or rebase reads `unmerged` to git, while GitHub knows it
  is done. `pr:merged`, `pr:open`, `pr:closed` and `pr:none` filter by it, so `pr:merged remote:origin` lists the
  remote branches whose work is in, ready to mark with `Ctrl+A` and delete. The pull requests found stay while the
  picker reopens after a deletion, and only the branches not asked yet are asked.
  `space` marks branches, even across filters, `Ctrl+A` marks every branch the filter shows (or unmarks them when all
  are marked), and `Delete` lists the ways to
  delete the marked ones, or the one under the cursor: the local branches, their copies on one remote, or both. A
  branch takes part only where it lives. Next to each way, git tells whether the work is `merged`: every commit is
  still on another branch, remote branch or tag; or `unmerged`, and the deletion loses some work (branches deleted
  together are checked together). `Enter` proposes the one under the cursor, and the confirmation lists each branch,
  says in red when work is lost, and warns that deleting a remote branch closes an open pull request from it. The
  repository's default branch is never offered, and the branch checked out can only go on a remote. Neither can a
  branch another worktree holds, since git refuses it: the popup gives the `git worktree remove` command that frees
  it. A remote branch goes first: when the remote refuses, the local branch stays.
  A branch [an agent works on](#agents-in-the-worktrees-and-branches) says so, and is not deleted, here or on a remote.
  The remote branches are deleted side by side, up to eight at once. One branch that fails does not stop the others,
  and the note says which are left. The picker opens again
  afterwards.
- **Stashes:** `z` lists the clone's stashes, newest first, each with the branch it was made on, its message and its
  age. When the clone has changes, the first row stashes them (`git stash push`): type a message or none, and `Tab`
  takes the untracked files too (`--include-untracked`, the default) or leaves them. `Enter` on a stash shows its diff,
  untracked files included; `a` applies it (`git stash apply`), `p` pops it (applies, then drops it), `Delete` drops
  it, and the confirmation says a dropped stash is lost. When an apply or a pop conflicts, git keeps the stash, even
  on a pop, and the popup says how many files are in conflict. A refusal for changed files (an update, a pull, a
  switch, a pull request's check-out) points at `z`.
- **Remotes:** `E` lists the clone's remotes: the fetch address, the push address when it is another, and `✗ blocked`
  on a remote blocked against pushes. The remotes worth adding follow: your fork of a repository that is not yours,
  and the parent of a fork as `upstream`, in the address form the clone already uses (SSH or HTTPS). `a` types a
  name and an address, `Enter` on a suggestion fills them in, and once confirmed gh-luna runs `git remote add`, then
  fetches the new remote so the branch picker lists its branches. `Delete` removes a remote (`git remote remove`),
  never the one that names the repository nor the only one. `e` renames a remote (`git remote rename`): its remote
  branches, the local branches that track them and a block against pushes follow. The new name starts as `origin` when
  no remote has it, otherwise as the current one. After a clone of the parent got your fork as a remote, remove `origin`
  or rename it to `upstream`, then press `e` and `Enter` on your fork to make it `origin`. `x` blocks pushes to a remote, or unblocks it: the
  block lives in the clone's own git config (see [blocked remotes](configuration.md#blocked-remotes)), so a `git
  push` from a terminal is refused too, while fetches still work. gh-luna refuses early, saying how to unblock it, a
  push (`P`), a tag's push and a branch deletion on a blocked remote.
- **Worktrees:** `Y` lists the clone's worktrees, the main one first: the branch (or the detached commit), `locked`,
  `✗ gone` when the folder was deleted by hand, the path, and `●` on the one the overview shows. One where
  [an agent works](#agents-in-the-worktrees-and-branches) says so, and cannot be removed. `Enter` opens one on
  the overview, as the same repository. `a` types a branch, which `Tab` completes, and adds a worktree for it in
  [gh-luna's own `worktrees` folder](configuration.md#worktrees), under `<clone>-<hash>/<branch>` (a `/` becomes `-`),
  so nothing is added beside the clone; a name no branch has creates the branch from the checked-out commit. `space` marks a worktree (or unmarks it) and `Ctrl+A` marks
  every one that can go, or unmarks them when all are marked; a refused one says why: the main worktree, one with an
  agent at work, the one on screen, a locked one. `Delete` removes the marked worktrees, or the one under the cursor when none is marked
  (`git worktree remove --force`), after one confirmation that names them and warns that uncommitted changes, untracked
  files and ignored files (`target/`, a `.env`) are deleted for good. The branches stay. Up to 4 are removed at once; one
  that was locked or changed branch since the list was read, or that git refuses, is
  left and the others still go, and the summary says which are left and why. The popup shows `n of m done` while git
  works, then reads the list again: the worktrees left stay marked. A worktree whose folder is gone can be removed like the
  others. In Herdr, the workspace open on a removed worktree closes with its tabs, unless gh-luna runs in it. `P` prunes the worktrees whose folder is gone (`git worktree prune`).
- **Clones of deleted repositories:** when GitHub answers "not found" for a clone's repository (you deleted the fork,
  for example), the overview says so, and `x` offers to delete the clone from the disk only when every GitHub
  repository its remotes name is gone too: the clone of a deleted fork stays while its parent exists, and the popup
  names the repository that keeps it. The popup lists what is lost
  (every branch, commit and stash, uncommitted and untracked files, ignored files) and waits until you type the
  repository's full name. Just before deleting, gh-luna asks GitHub again about each repository the remotes name and
  checks that git cannot reach any of those remotes either; any doubt (a failed or unclear answer) keeps the clone. Only a real clone folder strictly inside the scanned folder is deleted:
  never a link to one, a worktree, a submodule, a folder git does not read as the top of its own repository, the
  scanned folder itself or a clone you started gh-luna in. Links inside the clone are removed as links, never
  followed. Git's repository variables (`GIT_DIR`, `GIT_WORK_TREE` and the like, which git sets for an alias run in a
  worktree) are never passed on to git, so every git call acts on the folder shown.

## Pull requests

- **Author's association:** the pull request screen follows the author's login with their relationship to the
  repository, as GitHub's badge words it: `(First-time contributor)`, `(First-time GitHub contributor)`,
  `(Contributor)`, `(Collaborator)`, `(Member)` or `(Owner)`. A first-time contributor stands out in the warning
  colour, so their change gets a closer look; the brackets keep it readable without colour. Nothing shows for an
  author GitHub knows no relationship for. It comes with the pull request, without another call.
- **Stacked pull requests:** a pull request in one of GitHub's
  [stacks](https://docs.github.com/en/pull-requests/get-started/about-stacked-prs) shows its place before its title in
  the pull requests tab and on the dashboard: `⧉ 3/5` is the third of five, counted from the bottom, the one closest
  to the base. The mark is text, so it reads without colour, and it is dropped before the title on a narrow row. The
  line under the list names the stack and where it merges (`stack #397 · 3 of 5 · into main`), and the pull request
  screen says the same on its `Stack` line. The place comes with the list (REST's `stack` field, and for the dashboard
  the query that reads the review decisions), with no request per row. `/is:stacked` lists only stacked pull requests.
  The inbox does not show it: a notification carries no pull request fields.
- **A pull request's stack:** `S` on a stacked pull request shows its stack as `gh stack view` and GitHub draw it,
  from the top to the bottom, then the base branch: each pull request's place, number, title, head branch and state
  (open, draft, merged, closed), with the review decision and the checks the pull requests tab has already read, and
  `▸` on the one on screen. `Enter` opens the pull request under the cursor in gh-luna, and `Esc` comes back to the
  stack, then to the pull request it was opened from; `r` reads the stack again and `o` opens the pull request under
  the cursor on GitHub. `]` and `[` open the pull request just above or just below without the popup, and `Esc` comes
  back one step at a time. A merged stack shows every pull request merged and says it is complete. GitHub's API gives
  no rebase state, so the popup says the stack needs a rebase when an open pull request was last updated on an older
  head of the one below it (GitHub's recorded base commit is no longer that head); `gh stack rebase`, or **Rebase
  stack** on GitHub, fixes it: gh-luna does not rebase. The stack is one read-only call, `GET .../stacks/{number}`,
  made the first time `S`, `[` or `]` asks for it. Creating, extending, reordering and dissolving a stack stay with
  `gh stack` and GitHub.
- **A repository's stacks:** `K` on the pull requests tab lists the repository's stacks (`GET .../stacks`, every page
  one after the other, a `Link` to anywhere but the API never followed), open ones first and newest first: the stack's
  number, its base branch, how many of its pull requests are merged out of all, the top pull request's title and author
  (one GraphQL query for all of them, since GitHub's list gives only numbers), and its age. Merged and closed stacks
  show once `c` asks for them. `Enter` opens the top pull request with its stack popup, `Esc` comes back to the list.
- **Merge a stack:** GitHub merges a stacked pull request only with its asynchronous merge API, which takes every
  unmerged pull request below it along, whole or not at all. `m` on a stacked pull request reads the stack again and
  offers the merge methods the repository allows; GitHub supports neither admin merge nor auto-merge for a stack, and
  the popup says so. `Enter` on a method asks the question that names every pull request the merge takes, bottom first
  (`Merge #392, #393 and #394 of stack #397 into main by squash?`): `Enter` merges, `Esc` goes back. gh-luna sends the
  head you saw, so new commits cancel the merge, and `merge_action: default`: GitHub merges directly, or adds the stack
  to the base's merge queue when it has one. While GitHub merges, a line above the status bar says so on every screen,
  and gh-luna asks GitHub again every few seconds, without holding the screen. The result stays on that line until the
  next key: merged (the lists, the pull request and its stack are read again), in the merge queue, or failed with
  GitHub's reason, and then nothing was merged. Branch protection and rules are checked when the merge runs, so their
  refusal arrives as a failure. A repository without the asynchronous merge says so. In a list, a marked stacked pull
  request is refused with that reason: merge it from its screen. A pull request in no stack merges as before.
- **Pull request screen:** its link, its merge status (a conflict with the base branch shows, also on a draft), who approved or asked for changes and who is asked to review (`○ requested from`, users then teams as `org/team`), the checks of its head
  commit (check runs and commit statuses, failing ones first, then each check the base branch requires that has not
  reported yet, as GitHub's *Expected*; the tile shows the first five, `C` lists them all), its
  description, and every conversation comment, diff comment and review text (what a reviewer wrote with a review,
  such as Copilot's overview), so the tile counts them all. The description and the comments read as one
  conversation: the description on top, then the comments newest first, as on GitHub, so the latest is in view without
  scrolling. Each entry sits under a ruled heading with its author (`✦` before Copilot, `⚙`
  before a bot) and age (a diff comment says "on the diff", a hidden one says why and folds its text), with its first
  lines laid out from Markdown.
- **Timeline:** between the comments, one line each, the conversation shows what happened in between, as GitHub's
  timeline does: a sign, who did it, what they did and when. Labels added or removed (`◇ alice labelled bug, docs`),
  assignees (`@`), references from a commit or from another issue or pull request (`↗`), closes with their reason
  (`✗`) and reopens (`↺`), renames (`✎`), review requests and reviews without a text (`◎`), pushed commits (`●`, a run
  of them as one line) and force-pushes (`⇡`), merges (`✓`), and the rest GitHub records (milestones, a locked
  conversation, a deleted branch, a draft marked ready) with `○`. Changes made together by one person are one line, as
  GitHub groups them. The events take no place under the cursor, which moves from comment to comment. They are read
  whole with the pull request or the issue, and again whenever it is, so a label change or a close shows at once.
  The tile is only as tall as the conversation, and a long one scrolls with the cursor. A long description takes the
  rows the conversation leaves free, so with few or no comments it fills the tile; in a busy conversation it shows its
  first lines, as a comment does. Enter on an entry shows it in full in a popup. See [how the screen loads](configuration.md#pull-request-screen).
- **References in the conversation:** GitHub's short references read as links, underlined in the accent, as GitHub
  shows them: `#12` and `GH-12` name an issue or a pull request of the repository, `owner/name#12` one of another
  repository, and `owner/name@sha` or `owner@sha` a commit. None is read inside inline code, a fenced block, an
  address or the text of a link. A bare or `<…>` address of GitHub reads as GitHub shortens it, and still opens
  the address: an issue or a pull request as `#12` in the repository and `owner/name#12` elsewhere, a comment of its
  conversation with ` (comment)`, a review with ` (review)`, a pull request's files with ` (files)`, and a commit as
  `abc1234` in the repository and `owner/name@abc1234` elsewhere. A `[text](address)` link keeps its text, and an
  address in code reads as written. The comment preview (`Ctrl+P`), release notes and Markdown files show them the
  same way. In the comment reader, choose a reference with `]` or `[` and press `Enter` to open it in
  place of the pull request or issue on screen, as `J` opens a linked item: one GraphQL read asks GitHub whether the
  number is an issue or a pull request, then its screen opens, and `Esc` comes back to the conversation. One of
  another repository opens with its repository, as the dashboard opens an item, and `Esc` brings back the repository
  left, with the item it showed (`back to owner/name#42`). In the comment reader, `Tab` and `Shift+Tab` (or `]` and `[`) choose a link or a reference (reversed),
  `o` opens it in the browser, `O` copies it, and `Enter` opens an issue or a pull request in gh-luna.
  Release notes, the text of a security alert or advisory, Markdown files and the README tile read references the
  same way. There `Tab` has another use, so `]` and `[` choose a link
  (reversed, scrolled into view): `Enter` opens an issue or a pull request in gh-luna, `o` opens any link in the
  browser, `O` copies it, and `Esc` lets the link go before it closes the page. The release, the alert, the file or the
  README stays behind the item, and `Esc` comes back to it as it was, scroll and chosen link included (`back to
  v1.2.0`), even from another repository; a release opened from the inbox then goes back to the releases tab, then to
  the inbox. GitHub file links open read-only at the linked revision, including line ranges and Markdown headings.
  A missing anchor leaves the file open with a notice. A standalone 7–40 character hexadecimal SHA, including
  an all-digit prefix such as `4329584`, names a commit in the repository containing the text. GitHub resolves
  the prefix when you open it. A missing or ambiguous commit shows an error and `o` still opens GitHub.
  Neither viewer changes the active repository or checkout.
  `J` in any of these texts, and in the comment popup, lists the issues and pull requests the text links to
  (`#12`, `GH-12`, `owner/name#12`, or a link to one), each once in reading order, without the item on screen.
  GitHub files and commits follow these rows. The list opens at once with the references, and their state and
  title fill in as GitHub answers, with the same read-only GraphQL read as the mentions, 50 at a time: a text with more
  reads the next ones as the cursor nears them. In the `J` list, `●` marks an issue and `⎇` a pull request.
  A preceding `✓` means closed and `◆` means merged. A reference GitHub does not return (a private
  repository, a wrong number) keeps its row without a title. `Enter` opens the item in gh-luna, in this repository or
  another, and `Esc` then comes back to the text; `o` opens it in the browser, `O` copies its link,
  and `Esc` closes the list onto the text, at the same scroll and with the link `]` chose. A text that links to one
  item of this repository opens it at once; one that links to none says `No GitHub links or mentions here`.
- **Diff:** `v` shows the files it changes: an index with added and removed line counts, then the patch of each file.
  It shows the first 100 files, and the first 300 of a commit; a binary file, or one too large for GitHub to send, says
  so. The files that conflict with the base branch are looked for among all of them.
- **Lines of a diff:** `↑` `↓` move a cursor along the rows, `PgUp` `PgDn` a page, and `←` `→` jump between files.
  `Enter` on a file of the index at the top goes to that file's patch; it never closes the diff, only `Esc` does.
  The line above the diff names the line under the cursor, with its number in the new file, or in the old one for a
  removed line (`App.java old line 11`). `space` starts a range there: move to its other end, and `space` again or
  `Esc` drops it. A range stays in one hunk of one file, as GitHub's comments on several lines do, and the line above
  the diff says so when it leaves it. `o` opens the files tab on GitHub at the line or the range, highlighted, or at
  the top when the cursor is on no line of a patch. The same cursor works in the diff of a commit, of a comparison,
  of blame and of a clone's changes (where `o` does nothing).
- **Review threads in the diff:** the diff reads the pull request's review threads beside its files, and shows each
  under the line it is on, as GitHub's files tab does: the first comment with who wrote it, when, its lines and
  whether it is resolved, then each reply. A thread whose line the pull request no longer has (outdated), or on a
  line the diff does not show, goes above the files, with its file and line. The heading counts the threads and how
  many are resolved. The diff of one of the pull request's commits shows the threads started on that commit, at the
  lines they were written on.
- **Review comments:** `c` in the diff of a pull request, or of one of its commits, writes a review comment
  (Markdown) on the line under the cursor or on the range marked with `space`. It goes on the diff at the head of the
  pull request, or at the commit shown. `Ctrl+S` proposes it, `Enter` in the confirmation posts it at once, on its own
  rather than as part of a review. The range is dropped, the threads are read again with the cursor still on its line,
  and so is the conversation behind the diff, where GitHub lists the comment too. `Esc` asks once before dropping your
  text, and a comment GitHub refuses stays in the composer with GitHub's reason. With the cursor on one of your own
  review comments, `e` edits its text (`Ctrl+S`, then `Enter` saves it) and `Delete` proposes deleting it, which
  `Enter` in the confirmation does; another person's comment offers neither.
- **Replies and resolving:** with the cursor on a review thread, its heading or any of its comments, `R` writes a reply
  (Markdown; `Ctrl+S` proposes it, `Enter` posts it at once in the thread), and `x` proposes resolving the thread, or
  unresolving a resolved one, which `Enter` does. The threads are read again after each, the cursor on its line. `c`
  is not offered there: it comments on a line of code.
- **Viewed files:** the whole diff reads which files you marked as viewed, as GitHub's files tab ticks them: the index
  and each file's header say `✓ viewed`, or `viewed, changed since` when a later commit changed a file you had
  marked, and the heading counts them (`2/5 viewed`). `v` on a file, in the index or anywhere in its patch, proposes
  marking it as viewed, or unmarking it, and `Enter` does it. Only you see the mark.
- **Write a review:** `w`, on the pull request or in its diff, opens the review: a summary in Markdown, and `Tab`
  picks *comment*, *approve* or *request changes*. In the whole diff, `Tab` in the composer of a new review comment
  keeps it for the review instead of posting it at once (once a review has a comment, the next ones start kept for
  it): `Ctrl+S` then keeps it, nothing is sent, and the diff shows it under its line as `◌ your review · pending`,
  the heading counting them. `e` edits a pending comment and `Delete` drops it at once, since GitHub never had it. In
  the review, `Ctrl+S` proposes it and `Enter` in the confirmation sends the summary, the event and every pending
  comment in one call, on the head the comments were written on. Requesting changes needs a summary, and a comment
  needs a summary or a pending comment. A refused review stays in its popup with GitHub's reason, its text and its
  comments kept. Once sent, the reviews, the conversation and the threads are read again, and on the dashboard the
  pull request leaves *Review requested*. Pending comments live on the pull request's screen: leaving it drops them.
- **Conflicts in the diff:** GitHub says that a pull request conflicts with its base branch, not where. When it does,
  the diff starts with the files that conflict, then shows each conflicting region as git writes it in a merge with
  `--diff3`: the pull request's lines, the merge base's, then the base branch's, a few lines around them, between
  `<<<<<<<`, `|||||||`, `=======` and `>>>>>>>`. `←` `→` stop on each file in conflict. A file deleted on one side
  and changed on the other, or a binary file changed on both, is named without regions. gh-luna reads three versions
  of each file both sides changed (at most 30) and merges them with `git merge-file`, in a temporary folder it deletes
  at once: no clone is needed, and nothing is resolved. A conflict that comes from a renamed or moved file is not
  found; the diff says so when it finds none.
- **Linked issues:** every issue the pull request closes when it merges shows under its title, with its state:
  those GitHub links from a closing keyword in the description (`Fixes #12`) or by hand in the sidebar. A bare `#12`
  mention is not a link (`J` lists it with the mentions, below). The open ones come first, the closed ones last. `J`
  opens a single target directly. With several targets, it lists them (`o` there opens
  one on GitHub). `Esc` comes back to the pull request. An issue in another repository opens in gh-luna with its
  repository, which replaces the open one until `Esc` brings it back.
- **Link an issue by hand:** `K` lists the issues the pull request closes. `a` links one by hand, as GitHub's
  Development sidebar does: type a number, words of its title, or `owner/name#12`, and `Enter` proposes the issue under
  the cursor (GraphQL `addCloseIssueReferences`). `Delete` proposes unlinking the one under the cursor
  (`removeCloseIssueReferences`). GitHub keeps a link made by a closing keyword in the description, so gh-luna refuses
  to unlink one and says to edit the description instead. Only an issue can be linked: GitHub has no link from one
  pull request to another, so mention it in the description or a comment instead (`Depends on #12`), and `J` lists it.
- **Mentions:** `J` also lists the mentions, which GitHub shows as their own entries in the timeline rather than in the
  sidebar: each pull request or issue that mentions this one (`mentioned in`, GitHub's "mentioned this" entries, read
  with the linked items from its timeline), then each one the description or a comment mentions (`mentions`: a short
  reference such as `#12` or `owner/name#12`, or a link to its page, outside code). Once the conversation is in, one
  GraphQL read asks GitHub what its references are, at most the first 50, and it asks again only when they change; one
  that names nothing you can see is left out. An item already linked is listed once, under its link. With mentions the
  list names the relation of each row, as on an issue.
- **Commits:** `Tab` in the diff lists the commits of the pull request, newest first (the newest 100), with their short
  hash, [checks](#commit-checks), signature, headline, how many review comments the threads started on it hold (`✎ 2`, a column shown only
  when some commit has any), author and age. Enter on a commit shows its own diff, laid out as the whole diff is;
  `Esc` goes back to the commits, and `Tab` back to the whole diff. `o` opens the commit on GitHub.
- **Signatures:** each commit, in a pull request's commits and in a branch's history, is marked as GitHub marks it:
  `✓` verified, `!` unverified, nothing when it is not signed. The line under the list says it in words for the commit
  under the cursor, with GitHub's reason when the signature is not verified (an unknown key, an email that is not the
  committer's, an expired key…), and a commit's diff says it after the hash.
- **Every check:** `C` lists every check of the head commit (up to a thousand check runs and a thousand commit
  statuses), failing ones first, with what each reported and how long it ran. A check the base branch requires,
  through branch protection or a ruleset, that has not reported on the head commit yet is pending, as `expected:
  waiting for status to be reported`; when the requirements cannot be read, the reported checks still show. Enter on a
  GitHub Actions check shows
  the [log of its job](#github-actions); `o` opens any check in the browser.
- **Re-run a check:** `R` in the checks popup proposes to run the check under the cursor again on the same commit, as
  GitHub's *Re-run* does for a flaky test, and `Enter` confirms. A GitHub Actions check re-runs its job. A check of
  another app (Jenkins, CircleCI, …) is asked again of that app, which decides whether to run it: GitHub accepts this
  from some tokens only (not from a classic personal access token), and gh-luna shows GitHub's answer when it refuses.
  A commit status cannot be re-run, and a check still running is refused. The checks are read again a few seconds
  after GitHub accepts, once the new run has started.
- **Workflow runs awaiting approval:** GitHub holds the workflow runs of a pull request until a maintainer approves
  them in two cases: it comes from a fork, typically when the author is new to the repository, or Copilot cloud agent
  wrote it and the repository keeps *Require approval for workflow runs*. A held run has no check yet, so the checks tile
  says `! 1 workflow run awaits approval` where it would otherwise say no checks were reported. `C` lists the held runs
  above the checks, with the fork their code comes from or Copilot as their author, and `a` there proposes to approve them all. The confirmation
  names the runs, the fork and the author, and warns that approving runs the author's code on the repository's
  runners. It also reads the pull request's files: a change under `.github/` (workflows, actions, their settings) is
  named in red, since the run follows those files as the pull request wrote them. When the files cannot all be read,
  it says so rather than reporting no change. GitHub lists only the first 3000 files of a pull request: past them, the
  confirmation names the changes it found and says the other files were not checked. Approving needs `Actions: Read and write`. The checks are read again a
  few seconds after GitHub accepts, once the approved runs have started. GitHub's approve call takes runs from a fork
  only, so a run held on a branch of the repository itself, as Copilot's are, is started with a re-run, after checking
  that it still waits. The confirmation then also warns that the run may read the repository's secrets and get write
  access. GitHub does not document this use of a re-run: when it refuses, the message says to approve on the page of the
  pull request, which `o` opens while there is no check to open. `R` with no check to re-run says that the runs wait
  and that `a` approves them.
- **Merge popup:** `m` lists the merges the pull request accepts now, one row per method the repository allows
  (merge commit, squash, rebase). Where a required review or check is still missing and the repository allows
  auto-merge, it offers auto-merge with each method; where auto-merge is on, it offers to turn it off. An admin, or
  anyone a ruleset lets bypass the requirements, is also offered an admin merge past branch protection. A repository
  that hides its settings from you gets every method, and GitHub refuses the ones it does not allow.
- **Check out in the clone:** `s` fetches the pull request into the repository's clone and switches to it, after a
  confirmation that names the branch you leave, the one you land on and the remote. An open pull request whose head
  branch is on a remote of the clone (the repository itself, or a fork you added as a remote, yours included) is checked
  out on that branch, which tracks it: `P` and `B` on the overview then work on the pull request. Any other one, from a
  fork that is not a remote or is deleted, or closed or merged, is fetched from `refs/pull/<number>/head` into a branch
  named `pr/<number>`, which tracks nothing. Press `s` again to bring in new commits: `pr/<number>` follows a force-push
  too. Commits you made on either branch are never dropped: when it has some and the pull request has moved on, it is
  checked out as it is, and the note says so. `P` refuses to push `pr/<number>`, since that would make a new branch
  rather than change the pull request: create a branch from it with `b` to push your work. As for a branch switch, no
  tracked file may be changed, and git refuses when an untracked file is in the way. A local branch of the same name
  that tracks something else, or that gh-luna did not make, is left alone. The status bar offers `s` where the clone can
  do it now.
- **Update the branch:** `b` brings the latest base branch into the pull request's branch, as GitHub's *Update
  branch* button does, with a merge commit or by rebasing its commits. The status bar offers it where branch protection
  asks for an up-to-date branch, but `b` works on any open pull request without conflicts. A rebase gives the commits
  new shas, so the confirmation reminds you to reset a local copy of the branch. GitHub refuses the update when a newer
  commit has arrived since you opened the pull request, or when the rebase conflicts.
- **Change the base branch:** the pull request screen names its branches (`feature into main`). `B` on an open pull
  request lists the branches of its repository, the most recently committed first, each with how far it is ahead of and
  behind the default branch, the current base marked; type to filter. `Enter` proposes the branch under the cursor, and
  the confirmation names the exact move (`Change the base of #42 from main to release-1.x?`); a second `Enter` sends it
  (`PATCH /repos/{repo}/pulls/{number}` with `base`). Typing `main` puts a branch named exactly `main` first. A repository with more
  branches than the popup lists says so: a full name typed that no branch read has is then offered as its own row,
  after the branches that hold it, and `Enter` on it proposes it as typed, for GitHub to check. Then the head (base, merge state, conflicts),
  the checks, the issues it closes (GitHub links those into the default branch only) and the timeline are read again;
  the diff and the commits are read with the new base the next time they open. GitHub's reason comes with a refusal,
  such as a branch it does not have or a pull request you may not edit. It is refused before any call on a closed or
  merged pull request, on one in a [stack](#pull-requests), whose base its stack sets (use `gh stack` or GitHub), onto
  the base it already has or its own head branch, and while line comments wait for your review, since they sit on the
  lines of the diff against the current base.
- **Delete the branch:** on a merged pull request, `b` deletes its branch, as GitHub's *Delete branch* button does,
  also when the branch is on your fork. The status bar offers it while the branch is still on GitHub and you can push
  to its repository. It is refused for the repository's default branch, a branch that branch protection or a ruleset
  keeps from deletion, a branch another open pull request comes from or goes into, and a branch with commits pushed
  after the pull request was read. GitHub can restore the branch from the pull request page.
- **Remove the worktree:** `Y` lists the [worktrees](#local-clones) of the clone over the pull request, with the cursor
  on the one that has its branch: `pr/<number>`, or the head branch when it is in this repository or in a fork the
  clone has as a remote. `Delete` proposes removing it, under the same rules and with the same confirmation as on the
  overview, and `Esc` goes back to the pull request. The popup says when no worktree has the branch. The local branch
  stays. `Enter` opens no worktree there: use `Y` on the overview. The status bar offers `Y` on a merged or closed pull
  request in a clone, but it works on an open one too.
- **Clean up after a merge:** right after `m` merged the pull request on screen (a stacked one too), once it is read
  again and shows as merged, a popup asks what to delete: its branch, under the same rules as `b`, and its finished
  [agent sessions](#sessions-issues-and-pull-requests), under the same rules as `Delete` on the agents screen. Those are
  the sessions asked about the pull request, and the Write task whose branch it is; one about an issue it closes is not
  offered, nor is a Copilot task on GitHub. `space` ticks or unticks a row, `Enter` deletes what is ticked, and
  `Esc` deletes nothing. The branch and the sessions start ticked. The worktree of a Write task has its own row, not
  ticked at first: it goes only with its session, so ticking it ticks the session too, and one with uncommitted work
  always stays, with its session. The popup says when a Herdr tab closes too. The pull request then says what went
  and what did not. With nothing to delete there is no popup, nor when you left the pull request or opened something
  over it before it was read again. It never comes back later: `b` and `Delete` still delete what you kept. An
  auto-merge, or a merge from a list, does not show it.
- **Approve, close, draft:** `a` approves, `x` closes without merging, `t` marks a draft ready for review or converts
  it back to a draft.
- **Reopen:** on a closed pull request, `x` reopens it. A merged pull request cannot be reopened, and GitHub refuses
  one whose branch or fork is gone.
- **Revert:** on a merged pull request, `x` opens a new pull request that reverts it, as GitHub's *Revert* button
  does. GitHub makes the branch and the revert commit, and gives the new pull request its usual title and description;
  the merged one stays as it is. The note names the new pull request, which the pull requests tab lists. GitHub
  refuses when you cannot push to the repository or the revert does not apply cleanly.
- **Withdraw your review:** `A` dismisses your latest review when it approves or requests changes (every review is
  read, so a decision followed by hundreds of thread replies still counts). A withdrawn approval also asks for your
  review again, so the pull request is back in *Review requested*. A withdrawn change request no longer blocks the
  merge and asks for nothing, so a stale draft you will not review again stays out of your review requests. GitHub
  shows the dismissal on the pull request with its reason, and needs write access to the repository. It is offered once
  the reviews show your approval or change request; on the dashboard, `A` acts on the marked pull requests or the one
  under the cursor, typically in *Reviewed by you*.
- **Copilot review:** `g` opens a popup that says whether Copilot has reviewed the pull request already, then lists
  the review efforts: the repository's default, lite, balanced, max or adaptive. Each review uses Copilot credits, so
  the confirmation names the effort and the earlier reviews. GitHub refuses an effort your plan or the repository does
  not allow, and a new request while Copilot is still on the last one. The request shows at once
  in the timeline. Copilot takes a few minutes: `r` shows its review once it is there.
- **Edit:** `e` edits the title in place, `e` in the description popup edits the description (Enter breaks the line,
  `Ctrl+S` finishes), and `l` ticks and unticks labels among every label of the repository. A label change adds and
  removes only the labels you changed, so a label someone else added meanwhile stays.
- **Repository labels:** in the label picker, `/` types a name that filters the labels. A name no label has (whatever
  its case) shows as *+ create label*: Enter asks to create it in the repository, in the colour GitHub picks, and
  then ticks it, so Enter puts it on the item as any other label. `Delete` on a label asks to delete it from the
  repository: GitHub takes it off every issue and pull request, and the confirmation says how many open and closed
  ones lose it. Both need push access to the repository; GitHub refuses them otherwise, and the picker says why.
- **Assign yourself:** `i` adds you to the assignees and `u` removes you. Other assignees are never changed.
- **Find a user:** On an issue or pull request, press `/` in the assignee or reviewer picker and type a login.
  Matches from the first 1,000 assignable users and other known names appear first. After a short pause, GitHub
  suggests more users. Use the arrows and `space` to tick a suggestion. For a login missing from the list, press
  `Enter` on *+ assign* or *+ ask*. GitHub checks the login before it can be ticked. A typo leaves the picker open.
  Press `Enter` when done to review the change before confirming.
- **Assign others:** `I` ticks and unticks assignees. It adds and removes only the logins you changed, so an assignee
  someone else added meanwhile stays. GitHub ignores a login it cannot assign without saying so: gh-luna checks its answer and reports any it left
  out.
- **Reviewers:** `Q` (GitHub's own key for it) ticks and unticks the users and teams asked to review an open pull
  request. The author cannot review their own pull request. A ticked name is asked to review, an unticked one
  has its request withdrawn; requests you did not touch stay. `/` filters the list; a login, or a team of the
  repository's owner as `org/team`, that the list lacks shows as *+ ask*, and Enter ticks it. GitHub lists the teams
  only to those who may see them, so the picker may show users only: typing a team still asks it. gh-luna checks
  GitHub's answer and reports a reviewer it left out. Asking someone who already reviewed asks them to review again.

## Issues

- **Issue screen:** its title, its state (open, or closed as completed, not planned or a duplicate), author, labels, assignees and
  link, then its description and every comment, as one conversation, newest first, with the
  [timeline](#pull-requests) between the comments. `e`, `l`, `i`, `u` and `I` work as on a pull request,
  and so do the references in the conversation (see [References in the conversation](#pull-requests)).
- **Parent, sub-issues, dependencies and linked pull requests:** under its labels, the issue shows its parent, its
  sub-issues with how many are closed (`Sub-issues 1/2 done`), the issues it is blocked by and the ones it blocks, each
  with its state, the issue it was closed as a duplicate of (`Duplicate`), and the pull requests that close it, open,
  merged or closed. `J` opens the one linked item; with several it lists them, each named `parent`, `sub-issue`,
  `blocked by`, `blocking`, `duplicates` or `closed by`, then the mentions (`mentioned in`, `mentions`), as on a
  [pull request](#pull-requests). In each relation the open items come first, the closed and merged ones last.
  `Esc` comes back to the issue. Every linked item is read, past the first 100 of
  each kind, so the sub-issue progress counts them all.
- **Create a branch for an issue:** `b` on an issue's screen creates a branch on GitHub and links it to the issue, as
  *Create a branch* in GitHub's *Development* section does. The name is suggested from the issue's number and title
  (`195-create-a-branch`, cut at 60 characters) and you can edit it. It starts from the default branch, and `Tab` picks
  another one. `Enter` (or `Ctrl+S`) proposes it, and `Enter` again creates it.
  - **Without write access**, the branch goes to your fork. When you have none, the confirmation also names the fork
    gh-luna makes first, under your account. If GitHub refuses to link a branch of a fork, the branch is created there
    without the link, and the status line says so.
  - **In a clone**, gh-luna then fetches the branch and switches to it, so that it tracks its remote. The clone stays
    where it is, and the confirmation says why, while a tracked file is changed or when no remote of the clone is the
    repository that gets the branch (a fork: add it with `E` on the overview).
- **Linked branches:** the issue shows the branches linked to it (`Branch`), a fork's as `owner:name`, and `J` lists
  them after the other linked items. `Enter` on one proposes switching the clone to it. Without a clone, or for a fork
  this clone has no remote for, it opens that repository on the branch, and `Esc` comes back to the issue. `o` opens the
  branch on GitHub.
- **Change relationships:** `K` lists the issue's parent, sub-issues and dependencies. `Delete` proposes removing the
  one under the cursor; the issue itself stays. `a` adds one: `Tab` picks the relation (sub-issue, parent, blocked by,
  blocking, or duplicates, which closes the issue as a duplicate of the one chosen), and typing finds the issue among those the issues tab read, by number or by words of its title, or
  takes a reference such as `#12` or `owner/name#12` for one not listed, in this repository or another. A new parent
  replaces the one the issue has, and the confirmation names it. Once GitHub makes the change, the list and the issue's
  linked items are read again.
- **Sub-issues and dependencies in the lists:** a sub-issue's title starts with its parent (`↳#31`), a parent's with
  how many of its sub-issues are closed (`[3/4]`), and an issue that an open issue blocks with `⊘`. The selected item's
  detail says the same in words, and how many issues it blocks. `/is:sub-issue`, `/is:parent`, `/is:blocked` and
  `/is:blocking` list only them.
- **New issue from a template:** `n` on the issues tab lists the repository's issue templates (issue forms and
  Markdown templates in `.github/ISSUE_TEMPLATE`, or the owner's `.github` repository when it has none), then the blank
  issue when the repository allows one, then its contact links, which `o` opens in the browser. An issue form becomes the Markdown GitHub writes from
  it, one `###` heading per field; what the form shows around a field goes in HTML comments that GitHub does not show.
  `Tab` moves between the title and the description, `Ctrl+S` finishes, and the issue is created with the template's
  labels, assignees and type, then opens. When the assignees include you, it joins the dashboard's *Assigned to you*
  tile at once, before GitHub's search lists it.
- **New sub-issue:** `n` on an issue's screen starts the same flow, and the confirmation names the issue on screen as
  the parent. Once GitHub creates the new issue, gh-luna adds it as a sub-issue of that one. The parent stays on screen,
  and its sub-issues are read again to list the new one. If GitHub refuses the link, the issue still exists, and the
  status line says why it is not a sub-issue.
- **Close issues:** `x` closes an issue as completed, and `x` again on the proposal switches to not planned (and back).
  It works on the issue's screen, on the issues tab, or on the dashboard. On the issue's screen, `x` on a proposed
  close as not planned asks instead for the issue it duplicates (the add form of `K`, with `duplicates` chosen): `Enter`
  proposes closing it as a duplicate of the one under the cursor, and GitHub then names the original on the issue. A
  closed issue must be reopened before it is closed as a duplicate.
- **Reopen issues:** on a closed issue, `x` reopens it, on its screen or on the issues tab with closed issues shown
  (`c`).
- **Pinned issues** (at most three) come first in the issues tab in the default order, as on GitHub. Their status
  column reads `pinned`, they are never hidden as stale, and `/is:pinned` lists only them.
- **Transfer an open issue** with `T`. The list shows repositories under the same owner where you have write access
  and issues are enabled. It excludes archived repositories and public destinations for private issues.
  Type to filter, choose with ↑/↓ and press Enter to review the destination. Enter again transfers the issue.
  Esc backs out one step at a time. After the move, gh-luna returns to the previous screen and shows the new
  repository and issue number.
- **Pin and unpin:** `P` pins an issue to its repository, or unpins a pinned one. On the issue's screen the status bar
  says which (`P pin` or `P unpin`); on the issues tab, `P` acts on the marked issues, or the one under the cursor, and
  unpins them when every one is pinned. Each is read again first, so one already in that state is reported. GitHub
  allows three pinned issues: past that, it refuses and gh-luna shows its reason.

## Comments

- **Comment and reply:** `c` writes a new comment. `R` replies to the description or the comment under the cursor:
  the reply starts with its first lines quoted and a mention of its author, as GitHub's quote reply does. You, bots and
  deleted accounts are not mentioned. Write Markdown; Enter breaks the line, `Ctrl+S` proposes the comment and a
  second Enter posts it. `Ctrl+P` previews the comment: it shows it laid out as the conversation lays it out
  (headings, lists, task boxes, quotes, code and links), with no call to GitHub, and the arrows scroll it. The preview
  is read-only: `Ctrl+P` or `Esc` goes back to the source, and `Ctrl+S` proposes the comment from either. A comment
  GitHub refuses comes back with your text. Comments on the diff are answered on GitHub, in their thread.
- **Edit your own comment:** `Enter` on one of your own comments shows it in full, and `e` there edits it as the
  description editor does: Enter breaks the line, `Ctrl+S` proposes the new text and a second Enter saves it, then the
  comments are read again. Your own diff comments, listed in the conversation, are edited the same way. A comment cannot
  be blank (delete it with `H`), another person's comment is not offered, and the text of a review is edited on
  GitHub.
- **Mentions and references:** in every Markdown editor, as on GitHub: the comment composer, the description and
  comment editors, the review's summary (`w`), a review comment on lines of the diff, and the description of a new
  issue or a new pull request. A title, a commit message and a tag message complete nothing. `@` lists the
  conversation's participants (the newest commenters first, the author last), then the users the repository lets be
  assigned; `#` lists the repository's 100 most recently updated issues and pull requests, open or closed, with the
  open ones its tabs have listed. The list narrows as you type: a login, a number or words of a title, the ones that
  start with what you typed first. `↑` `↓` choose, `Enter` or `Tab` puts the choice in (before `Tab` switches a field
  or a review's event), and `Esc` closes the list and keeps your text. You, bots and deleted accounts are not
  offered, nor the item you are writing on. Each list is read once per editor (`GET /repos/{repo}/assignees`, and
  GitHub's search, `GET /search/issues`), the first time you type its sign.
- **Saved replies:** in the same editors, `Ctrl+R` lists the saved replies of your GitHub account, the last updated
  first. Type to filter them by title or text, `↑` `↓` choose, `Enter` or `Tab` inserts one at the cursor, and `Esc`
  closes the list and keeps your text. They are read from GitHub once per editor, the first time you open the list
  (GraphQL `viewer.savedReplies`, up to 500), and never saved on your machine. Write and edit them on
  [GitHub](https://github.com/settings/replies). The token needs the `read:user` scope, which `gh auth login` does not
  give by default: `gh auth refresh -s read:user`.
- **Older references:** past those 100, what follows `#` is looked up on GitHub once you pause typing for 300 ms, so
  an item updated long ago is still offered. A number none of the listed items has is read by its number
  (`GET /repos/{repo}/issues/{number}`); words, two letters or more, search the titles (`GET /search/issues` with
  `in:title`, 30 items). Only the last word typed before the pause is sent, each query once per editor, and what it
  finds joins the list. GitHub allows 30 searches a minute: once it refuses one, the list keeps what it has, says
  until when the limit is spent, and no word is searched again in that editor.
- **Hide or delete:** `H` on a comment shows what GitHub lets you do with it: hide it as spam, abuse, off-topic,
  outdated, duplicate or resolved, unhide a hidden one, or delete it. A hidden comment shows why instead of its text,
  and Enter still reads it in full. A review's text is not hidden or deleted with `H`: do it on GitHub.
- **Lock and unlock:** a locked conversation shows `Locked` under the title of the pull request or the issue, with
  GitHub's reason (off-topic, too heated, resolved, spam) or `without a reason`. Only collaborators may comment or
  react then. `z` opens the lock popup: lock without a reason, or as one of GitHub's; Enter proposes it, and a second
  Enter locks it. On a locked conversation, `z` proposes unlocking it instead. The status bar says which (`z lock` or
  `z unlock`), right after `R reply` on the description, where a comment has `H manage`. `z` works in the description
  popup too. It is read again first, so one already in that state is reported; GitHub refuses it without push
  access, and gh-luna shows its reason.
- **Subscribe and unsubscribe:** `W` on a pull request or an issue proposes subscribing to it, so GitHub notifies you
  of all its activity, or unsubscribing from it when you are subscribed: GitHub then notifies you only when you take
  part or are mentioned. An ignored thread is subscribed to again. The status bar says which (`W subscribe` or
  `W unsubscribe`); it is read with the item, and not offered when GitHub does not let you subscribe.
- **Reactions:** `+` on the description or a comment (or in the popup that reads it) lists GitHub's eight reactions
  with how many each has, your own ticked. `space` ticks or unticks one, Enter proposes what changed (with nothing
  changed, the reaction under the cursor), and a second Enter adds and removes your reactions. Nobody else's
  reactions change. On a locked conversation or an archived repository, GitHub does not let you react. Under the
  description and each comment, the conversation shows its reactions as GitHub does (`👍 3  🚀 1`), yours in the
  accent and bold, and reads them again once your change is made.

## GitHub Actions

- **Actions tab (`4`):** the latest 30 workflow runs, newest first: outcome, workflow, title, branch and age, and the
  selected run in full underneath (event, actor, length, attempt). `w` lists every workflow of the repository (a
  disabled one says why) to show the runs of one only. In that popup, `/` filters the workflows by name or file, ignoring
  case, with no call to GitHub; Esc clears the filter, then closes the popup. Enter shows the runs of the workflow under the cursor.
- **A run:** its outcome, length, attempt, event, actor, branch, commit and workflow file, then all its jobs, however
  many a matrix makes, the cursor on the first one that failed, and its artifacts. Enter on a job opens the jobs and
  their steps, `o` the run on GitHub, and `r` reads the run, its jobs and its artifacts again. The summary a job writes
  (`$GITHUB_STEP_SUMMARY`) is not shown: GitHub's API does not return it, so `o` is the way to read it.
- **Artifacts:** under the jobs of a run, by name, with the size of each archive and when it expires. `o` on one opens
  its archive in your browser, which downloads it once you are signed in to GitHub; on an expired one it opens the run.
- **Jobs and steps:** Esc goes back to the run. `→` shows the steps of the job under the cursor and `←` hides them; the
  jobs that failed or still run show theirs from the start. Each step has its outcome and how long it took, or
  `skipped`. The cursor goes on the steps too: Enter opens the job's log at that step, and `o` shows the step on GitHub.
- **Re-run a job, the failed jobs or a whole run:** `R` on a run of the tab, in a run, or among its jobs and steps, lists
  what can run again, as a new attempt of the run on the same commit: *This job*, the one under the cursor (in a run
  only), *Failed jobs*, with their names (only when some failed or were cancelled), and *All jobs*. `Enter` on a choice
  proposes it, and the confirmation names the jobs that run; `Enter` there starts them, `Esc` comes back to the
  choices. GitHub also runs the jobs that need a job re-run. From the tab, the jobs of the run are read first, and `Esc`
  closes onto the tab. A run that has not finished, or that waits for approval, is refused with the reason. Once GitHub
  accepts, the run shows as queued in its next attempt, and the run, its jobs and the list are read again a few seconds
  later, once the new attempt has started; `r` follows it as it runs. A refusal (a run too old, a missing permission)
  shows GitHub's reason in the popup.
- **Cancel a run:** `x` on a queued or running run, on the tab or in the run's popup, among its jobs and steps too,
  proposes to cancel it; the confirmation names the workflow, the run number, its title, its branch and the
  repository. `Enter` confirms, and `Esc` (*keep running*) leaves the run alone. `x` shows in the keys only while the
  run can be cancelled; on a finished run it says why not. GitHub accepts at once and stops the jobs a few seconds
  later, so the run shows as `cancelling` until a read says it finished; a later attempt, re-run meanwhile, shows its
  own state. The runs, and the run of an open popup with its jobs, are read again a few seconds after GitHub accepts,
  then every 10 seconds while it is still cancelling and the actions tab is shown; once it has finished, its jobs are
  read once more. A refusal, a run that already finished or a token without the permission, keeps the confirmation
  with GitHub's reason. gh-luna does not force-cancel a run.
- **Run a workflow:** `t` runs a workflow that has a `workflow_dispatch` trigger. Its file is read for the trigger's
  inputs, and a form asks for the branch (the default branch to start with) and each input, filled with its default.
  Text inputs are typed; a choice or a boolean changes with `←` `→` or space. `Tab`, `↑` `↓` move between fields,
  `Ctrl+S` proposes the run and `Enter` starts it. A required input left empty, or a number input that is not a
  number, keeps the run from being proposed. The runs are read again a few seconds later; a tab narrowed to another
  workflow narrows to the one just started, so its new run shows.
- **Approve a held run:** a run GitHub holds for a maintainer shows `✗ action required`. `a` on it finds its open pull
  request from the run's branch, then asks for confirmation with the same warning as the
  [pull request screen](#pull-requests): the fork, the author, and any change under `.github/`. When no open pull
  request matches, the confirmation says so. A run of Copilot cloud agent is started with a re-run, as there, and `o` in
  the popup opens its pull request when GitHub refuses.
- **Failed jobs:** `:` in the log of a failed job asks a coding agent to explain it or to fix it. See
  [start from a failed job](#start-from-a-failed-job).
- **Job logs:** opened at the first error, of the job or of the step you chose. Each step of the job has a heading with
  its outcome and how long it took (`━━ ✓ Check out · 2s`), `←` `→` jump between them, and the line on top says which
  step you are in. GitHub's log does not name the steps: gh-luna places them by their times, so a heading can be a few
  lines off when two steps share a second. Timestamps, terminal colours and every other escape sequence are removed, a
  group starts with `▸`, an error with `✗` and a warning with `!`. `y` copies the cleaned lines visible without
  wrapping, including a whole line when only part is visible; `space` starts a line selection, the keys that scroll extend it and `y` copies it. `g` copies the group at the
  selected line (or the top line; a group the log never closes ends at the next group or step), `e` the first error and two lines on either side, and `Y` the whole retained log.
  The copy note reports omitted lines. Copies use the system clipboard command, or OSC 52 if none works: the note then
  warns that the terminal may cut a large text. `o` opens the job on GitHub. GitHub serves a log once the job has finished, and keeps it for a limited time; a very long log keeps its
  last 50,000 lines. Enter on a job that runs shows its steps instead, with the one that runs in view: gh-luna reads the job again every 10 seconds while that view is open, and the log opens by itself once the job has finished. GitHub serves no log of a job that still runs, so the steps are all there is to follow until then. Scrolling stops following the step that runs; `End` follows it again. A read that fails shows its error and stops, and nothing is read after the view closes. gh-luna cancels only the run you confirm, and re-runs only the job, the jobs or the check you confirm.

## Releases

- **Releases tab (`5`):** the releases, newest first: tag, name, whether it is the latest release (`✓`), a
  pre-release (`!`) or a draft (`–`), and its age, with the selected release in full underneath. Drafts show only to
  users who can push. Enter shows its notes, then its files and the source code archives. The tab only reads: it never
  creates, edits or deletes a release.
- **Compare tags:** press `v` on the release to use as the head. Choose any other loaded release tag as the base,
  including a prerelease or a maintenance release hidden by the filter. Check both names and press Enter. Only then
  does gh-luna ask GitHub for the comparison. Dates play no part in deciding which commits the head adds.
  Enter opens a commit and `v` shows the changed files (GitHub lists up to 300). Esc returns from the comparison
  to the selected release with its filter intact.
- **Many releases:** they are read 100 at a time, as the issues are: the first page shows at once, the next ones are
  added as they arrive, up to 1000, and the tab counts every release (`1000 of 12703`). Moving the cursor near the end
  reads the next 500; the cursor stays on its release, and `r` reads again as many as you scrolled to. GitHub lists
  the newest 10,000 only, and the last row says so. The releases are saved, so the tab shows them at once next time.
  `/` and `S` work on the ones loaded.
- **From the inbox:** Enter on a release thread opens this tab on that release, its notes and files shown. One older
  than the ones listed is read by itself and added to the list. `Esc` closes the release onto the list, and `Esc` again
  goes back to the inbox.
- **References in the notes:** release notes are mostly lists of `#1234`. Use `]` and `[` to choose a reference
  (`Tab` stays the switch between the notes and the files), then `Enter` opens it, `o` opens it in the browser and
  `O` copies it. `Esc` comes back to the release, at the same place in its notes (see
  [References in the conversation](#pull-requests)).
- **Copy a link:** `O` copies the link `o` would open, on this tab and on every other screen. In a release it copies
  the download link of the chosen file instead. gh-luna uses the system's clipboard command (`pbcopy`, `clip`, `clip.exe` under WSL, `wl-copy`, `xclip` or
  `xsel`). Without one, or over SSH, it asks the terminal to copy the link (OSC 52): most terminals do, some only once
  allowed in their settings, and inside tmux `set-clipboard on` or `allow-passthrough on` is needed.
- **Paste from the clipboard:** `Ctrl+V` reads the system's clipboard where you type (`pbpaste`, PowerShell's
  `Get-Clipboard` on Windows and under WSL, `wl-paste`, `xclip` or `xsel`). Over SSH there is nothing to read, and the status
  line says to use the terminal's paste key. See [Copy and paste](keys.md#copy-and-paste).

## Discussions

- Press `J` on the description, a comment or a reply, or while reading it in full. Choose a mention, issue, pull request, repository or discussion with `Enter`. A single mention or repository link opens directly. `Esc` returns to the selected entry. A comment URL selects the comment when it is loaded.

- **Discussions tab (`6`):** the open discussions of the repository, the most recently updated first. The ones the
  repository pins come before them, marked `pinned`. Each row has the number, the title, the category, the state, the
  author (from about 100 columns), the comments without their replies, the upvotes and the age, with the selected
  discussion in full underneath. The state is `answered` (`✓`), `unanswered` (`○`) in a category that takes answers,
  `closed` (`–`) or `locked`; a discussion of another category (`●`) is neither answered nor unanswered. A deleted
  account shows as `ghost`.
- **Only where they are enabled:** the tab shows once GitHub said that the repository has discussions. Otherwise there
  is no tab, `6` does nothing, and `Tab` goes from the agents to the overview. When a refresh finds them turned off
  while you are on the tab, gh-luna goes back to the overview.
- **Closed discussions:** `c` lists the closed ones too, or the open ones only again.
- **Many discussions:** they are read when you first open the tab, 100 at a time. The tab counts every discussion GitHub
  has, and the tile says how many are read (`100 of 2650`). Moving the cursor near the end reads the next 100; the
  cursor stays on its discussion, and `r` reads again as many as you scrolled to. A page that cannot be read keeps the
  ones before it, and says why.
- **One category:** `w` lists the categories of the repository, with what each is for and `✓ answers` on the ones that
  take an answer. `Enter` shows only the discussions of the one under the cursor, and the tile names it. `Esc`, or
  *All categories*, shows them all again.
- **Filter and search:** `/` filters the discussions read by number, title, author, category or label, with the
  [qualifiers](configuration.md#filtering-and-sorting) of the tab. While the tab holds a part of the list only, `Enter`
  also searches every discussion on GitHub, in their text too, and the tile says how many it found
  (`100 of 769 found on GitHub`). GitHub's search lists 1000 at most, and does not know which discussions are pinned:
  `is:pinned` is checked on the ones read.
- **Sort:** `S` orders by last update (either way), creation (either way), upvotes, comments, title or category. It
  orders the discussions read, so the tile says how many of them there are and the order
  (`100 of 2650 · by most upvoted`). The pinned ones come first in the default order only.
- **Links:** `o` opens the discussion under the cursor on GitHub, or the list when it is empty, and `O` copies that link.

`Enter` opens the discussion under the cursor:

- **Its facts:** number, title, category, author, state (a closed one says as what: `resolved`, `outdated` or
  `duplicate`), whether it is answered or locked and why, labels, upvotes and link.
- **One conversation:** the description, then the answer, marked `✓ answer`, with its replies, then the other comments,
  the newest first. The replies are set in under their comment, the oldest first. When a reply is the answer, its whole
  thread comes first and the reply has the mark. `↑` `↓` move over the comments and the replies alike.
- **Each entry** shows its reactions and its upvotes (`↑ 4`). A hidden comment is folded with why it was hidden. One its
  author deleted while it had replies says `deleted`, and the replies stay.
- **Polls:** the question, and each option with its votes and its share. `✓` marks the one you voted for.
- **Read in full:** `Enter` shows the entry under the cursor in a popup, also a hidden one. `Tab` or `]` chooses a link,
  a reference or a mention there, and `Enter` opens it in gh-luna; `Esc` comes back to the discussion. `J` lists the links and mentions.
- **Comments:** `c` starts a comment. `R` quotes the description, replies in a comment’s thread or mentions the author of a reply in that same thread. Use `@` and `#` for completion. Esc twice discards a changed draft.
- **Answers and moderation:** `a` marks or unmarks an answer. The confirmation warns when replacing an answer. `H` lists allowed moderation actions. In the reader `e` edits your own comment.
- **Start a discussion:** `n` lists categories GitHub lets you use. The editor loads the category form when present. Review the title and category before confirming. Use `o` in the category chooser to create a poll on GitHub.
- **Manage:** `x` on a row or open discussion proposes closing it. Press `x` again to cycle resolved, outdated and duplicate. On a closed discussion it proposes reopening. `e` edits the title or, in the reader, the description. `w` moves categories, `l` picks labels and `z` offers lock reasons or unlocks. Enter confirms each change.
- **Other screens:** open discussion events and notifications with Enter. Inbox titles must match exactly once. Otherwise the tab opens filtered by title. Follow a discussion URL, comment anchor or numbered reference from Markdown. Esc returns to the previous screen.
- **Long discussions:** the newest 100 comments and the answer show at once and the older ones follow, up to 1000. The
  replies of a comment are read up to 1000 too. When GitHub has more, the last line or the comment says how many.
- **Links:** `o` opens the comment or the reply under the cursor on GitHub, and `O` copies its link.
- `r` reads the discussion again, the cursor staying on its comment. `Esc` goes back to the list, on the discussion, and
  `Tab` leaves it for the tabs.
- **Reactions:** press `+` on the description, a comment or a reply. Use Space to tick or untick reactions, then
  Enter to review and Enter again to confirm. Enter without ticking toggles the highlighted reaction.
- **Upvotes:** `u` adds or removes your upvote on the selected entry. `W` subscribes to the whole discussion or
  unsubscribes from it. Enter confirms and Esc cancels. The hints follow the permissions GitHub reports.

## Security alerts

- **Open them:** `$` on any repository tab (overview, pull requests, issues, actions, releases) opens the security
  popup. Its first section lists the repository's open Dependabot alerts, worst first (critical, high, medium, low), then
  the newest first: the severity with its symbol (`✗` critical and high, `!` medium, `·` low), the package, its
  ecosystem, the manifest and the EPSS score (`0.4%`, the chance the vulnerability is exploited in the next 30 days)
  from 100 columns, the advisory's summary and the alert's age. The line under the list names the manifest, the
  dependency's scope (runtime or development), whether it is a `direct` or a `transitive` dependency, and the
  advisory's GHSA and CVE identifiers of the alert under the cursor. GitHub does not rate every advisory nor know every
  relationship: a missing one shows nothing, never a zero. `o` opens the alert on GitHub. GitHub lists the alerts 100 at a time: the first page shows as
  soon as it arrives, with no limit on how many follow. While GitHub has more, the count says so (`100+ open`) and the
  row under the last alert says `↓ reads more`: moving the cursor within 30 rows of the end reads the next page (`⋯
  Reading more`), which joins the list in its order, and a page that cannot be read says why there. `r` reads the first
  page again, keeping the alerts on screen until it answers; a page that arrives for an earlier read, or for the kind
  left with `Tab`, is dropped. Every kind of alert, and the advisories, are read the same way.
- **Closed alerts:** `c` lists the closed alerts of the kind shown too, or the open ones only again, as `c` does on the
  pull requests and issues tabs: dismissed, fixed and auto-dismissed Dependabot alerts, dismissed and fixed code
  scanning alerts, resolved secret scanning alerts. GitHub lists every state in one list when none is asked, so they
  page as the open ones do. The count says `12 open, 30 closed`, a column after the severity says how each was closed,
  and closed alerts sort after the open ones in the default order. The page of a dismissed Dependabot or code scanning
  alert says by whom, when and why it was dismissed, its comment above the text; a fixed one says when; a resolved
  secret says by whom, when and why, never its comment, which may repeat the secret. `/` knows `is:open`,
  `is:dismissed`, `is:fixed` and `is:resolved`. Each kind keeps its choice while the popup is open; the advisories are
  listed in every state already, so `c` does nothing there. A closed alert is not dismissed again.
- **Copy, and come back:** `y` copies the alert's identifier, as `y` copies a commit's hash elsewhere: a Dependabot
  alert's or an advisory's CVE when it has one, else its GHSA (`y` again copies the other), a code scanning alert's
  rule (`js/zipslip`), a secret scanning alert's kind of secret (`github_personal_access_token`), never the secret. The
  line under the list says what was copied. `O` copies the alert's link, as everywhere `o` opens one. `$` opens on the
  kind last shown in that repository during the session, and a kind GitHub refused (turned off, no permission) reads
  dimmed in the tabs after its first read, so `Tab` shows at a glance which kinds work.
- **Filter them:** `/` filters the alerts of the kind shown, as the other lists do: each word must appear in what the
  row or the line under it shows, `-` excludes, double quotes keep spaces together, and each kind has qualifiers close
  to GitHub's own alert filters (`severity:`, `package:`, `scope:development`, `has:patch`, `has:fix` for Dependabot;
  `tool:`, `rule:`, `path:`, `cwe:` for code scanning; `validity:`, `provider:`, `is:bypassed`, `is:generic` for secret scanning;
  `state:`, `is:private`, `cve:` for advisories; the full list is in
  [Filtering and sorting](configuration.md#filtering-and-sorting)). While you type, the filter line lists the kind's
  qualifiers and `Tab` completes the word; `Tab` switches the kind only when no filter is typed. The count says how
  many it keeps (`3 of 40 open`), and when it keeps none, `No alert matches: esc clears the filter`. A cursor move ends
  typing and keeps the filter, so `Enter`, `x` and `o` act on the filtered list; `Esc` clears it, then closes the
  popup. Each kind keeps its own filter while the popup is open, and `Tab` away and back finds it again. The filter
  looks at the alerts read: it reads no page by itself. GitHub's list does not say which Dependabot alert has a fixing
  pull request, so `has:fix` asks it once (one GraphQL query per 100 alerts) and matches nothing until it answers. The
  secret is never matched: the filter sees only the rows, never the secret, a comment or the metadata.
- **Sort them:** `S` opens the popup of orders, as on the other lists: `↑` `↓` choose, `Enter` sorts, `Esc` closes it
  unchanged, and the cursor stays on the alert it was on. Dependabot sorts by severity (the default), newest, oldest,
  package, manifest or EPSS (highest first, unrated last); code scanning by severity, newest, oldest, rule, file or
  tool; secret scanning by validity,
  newest, oldest, kind of secret or provider; advisories by severity, recently updated, newest published, state or
  GHSA. The count names an order other than the default (`40 open · by package`). Each kind keeps its own order while
  the popup is open, and it sorts the filtered list. With more alerts on GitHub than read, the order sorts what was read
  so far, and the alerts read as you scroll take their place in it; ties fall back to severity, then the number.
- **Read one:** Enter shows the alert in full: its severity, package, state and age, the advisory's summary, its GHSA
  and CVE identifiers, its EPSS score and percentile (`EPSS 0.42% · 73rd percentile`), its CVSS score and vector when GitHub has one, the vulnerable versions, the first patched version
  (or `no fix yet`), the manifest, its scope and whether the dependency is direct or transitive, then the advisory's description, laid out from Markdown, which the
  arrows scroll. `o` opens the alert on GitHub, `Esc` goes back to the list.
- **References in an alert:** use `]` and `[` to choose a reference such as `#12` or `owner/name#12` in an alert or advisory. Press `Enter` to open it
  (instead of the fixing pull request, the file or the place), `o` opens it in the browser and `Esc` lets it go. `Esc`
  on the item comes back to the alert, scrolled as it was.
- **Code scanning:** `Tab` (or `Shift+Tab`) moves to the next kind of alert, coming round after the last, and reads
  its alerts. The code scanning tab lists the open alerts of the repository's default branch, worst first: the severity
  (the rule's security severity, critical to low, when it has one, otherwise its own: an `error` sorts with high, a
  `warning` with medium, a `note` with low, and shows its word), the rule, the tool, the file and its lines from 100
  columns, the rule's description and the alert's age. The line under the list names the file and lines, the branch
  and the tool's version. Enter reads the alert alone, which says more than the list: its severity, rule and state, the
  rule's description, the tool and its version, the rule's and the security severity, its CWEs and other tags, where it
  was last found (the file and lines, the branch or pull request, the commit) and the tool's message there, then the
  rule's help, laid out from Markdown and the HTML the comments read (lists, `<pre>` code, links, character
  references), as tools such as SonarQube write it. The rule's description and the message read without their
  Markdown marks and inline HTML; a message too long for its row, or on several lines, starts there and
  reads whole at the top of the text, under *Message*. Enter on it opens the file in the file viewer at the alert's commit, its first
  line marked (`o` there opens it on GitHub at that line, `Esc` comes back to the alert); without a commit, it opens
  on GitHub at the alert's branch with its lines marked.
- **Secret scanning:** the next tab lists the open secret scanning alerts, the credentials (tokens, keys) GitHub found
  in the repository, with the generic ones GitHub's own page shows under *Generic*: private keys, HTTP authentication
  headers, database connection strings and the passwords its AI found. GitHub lists those only when their types are
  named, so gh-luna reads them apart and pages each list on its own, in one list for the count, the sort and the filter
  (`is:generic` keeps them); a generic type GitHub adds later is missing until gh-luna names it too. GitHub gives them no severity, so the list sorts them by the secret's validity: an `active` one,
  which its provider still accepts, as high, one never checked (`unknown`) as medium, an `inactive` one as low, and a
  publicly leaked one a step worse; the column shows the validity. Then the kind of secret, its provider, the first
  place it was found from 100 columns (a file and line, or an issue, a pull request, a comment, the wiki), what makes it
  worse (`push protection bypassed`, `publicly leaked`, `in other repositories`) and its age. A generic secret's provider
  is `Generic`, and GitHub never checks its validity, so it shows as `unknown`. The line under the list
  names GitHub's identifier of the kind of secret, `generic` for a generic one, the place, and who pushed it past push protection. Enter reads the
  alert alone with every place it was found (the first 100): its kind and identifier, the provider, the validity, when
  GitHub last updated it, who bypassed push protection and when, whether it leaked publicly or into other
  repositories, how it was closed for a resolved one, then each place, a file with its line and commit or a link to the
  issue, pull request or comment. Enter on it opens the first place: a file of a commit in the file viewer at that
  commit, its line marked (`Esc` comes back to the alert), any other place on GitHub.
- **Advisories:** the last tab lists the repository's security advisories, the vulnerabilities its maintainers report
  about their own project. Unlike the alerts, they are listed in every state, since a draft or one in triage is the
  work in progress: the column shows the state (`triage` and `draft`, still private, in the warning colour,
  `published`, `closed`, `withdrawn`) and the count says `in all` instead of `open`. Each row has the severity, the
  GHSA identifier, the state and who reported it from 80 columns, the CVE identifier from 100 columns, the summary and
  when the advisory last changed. Below 100 columns the CVE goes first, then below 80 the reporter. They sort as the
  alerts do, worst first, then the newest first. The reporter is the people credited as `reporter` (else `finder`),
  the first one and `+N` for the rest; with nobody credited, the author of an advisory that came from a private
  vulnerability report, else `–`. The line under the list says `reported privately` for such an advisory, so it reads
  apart from one the maintainers opened themselves, then names every credited person with their part (`reporter
  @alice · finder @bob · remediation developer @carol`), the CVE identifier, the state and the vulnerable packages. Enter shows the advisory from the list, which holds all of
  it, so nothing more is asked: its severity, its state with its date, when it was created and last updated, its
  summary, its GHSA and CVE identifiers with its CVSS score and vector, its CWEs, the first vulnerable package with
  its vulnerable range and patched versions (`no fix yet` without one), who reported it (`Reported by`, with `reported
  privately` for a private report), who wrote it, who published it and how many people it credits, then its
  description, laid out from Markdown, and under it every vulnerable package (ecosystem, name, vulnerable range,
  patched versions, vulnerable functions), its weaknesses and each credit with its part and whether the person
  accepted it (`accepted`, `pending`, `declined`). Enter does nothing there, unless `]` chose a reference: the packages
  are not files of the repository, and Enter never opens the browser. `o` opens the
  advisory on GitHub, or the repository's advisories page when there is none. GitHub shows the advisories to the
  repository's admins and security managers only; a draft's text is shown to them like any other and never logged.
  Without one, the tab says `No security advisories`.
- **The secret is never shown:** gh-luna asks GitHub to hide each secret (`hide_secret=true`) and never reads the
  field that holds it, nor the comments or metadata that may repeat it: no screen, error or log shows it, only its
  kind. `o` opens the alert on GitHub, where you can see it. Opening the file where it was found shows the
  repository's own content at that line, which holds the secret: that is your file, not gh-luna showing it.
- **Open the fix:** the page looks for the pull request that fixes the alert: the one GitHub links to it (Dependabot's
  security update), or else Dependabot's latest pull request that names the package in its title, found by a search
  and marked `found by search`, an open one first. Enter opens it on the pull request screen, as Enter on the pull
  requests tab does; `Esc` there comes back to the alert, over the tab the popup was opened from, and `Esc` on the
  popup leaves you on that tab. Without one, the page says Dependabot has no pull request for
  the alert, or why it could not open one when GitHub says.
- **When GitHub refuses:** the popup says what is missing instead of a bare error. Dependabot alerts turned off for
  the repository: turn them on in its security settings. A classic token without the `security_events` scope: `gh
  auth refresh -s security_events` adds it. Any other refusal names the scope, the fine-grained permission
  (`Dependabot alerts: Read-only`, `Code scanning alerts: Read-only`, `Secret scanning alerts: Read-only`) and the
  access GitHub asks for (write access to the repository or more, admin access for secret scanning). The advisories
  need admin access to the repository or the security manager role, and a classic token with the `repo` scope (`gh
  auth refresh -s repo`) or a fine-grained token with `Repository security advisories: Read-only`; their refusal, a
  403 or a 404, names all of it. For code scanning, a repository no tool has analysed yet (`no analysis found`) says to set
  up code scanning, CodeQL's default setup say, and one without GitHub Code Security (`Advanced Security must be
  enabled`) says to turn it on. For secret scanning, GitHub answers `Secret scanning is disabled for the repository`
  both when it is off and when the user may not read it: the popup says to turn it on, or else names the access and
  the scope or permission it needs. See [Authentication](configuration.md#authentication).
- **Dismiss one:** `x` on an open Dependabot, code scanning or secret scanning alert, in the list or on its page,
  dismisses it after three steps. First the reason, among the ones GitHub takes for its kind, worded as GitHub's own
  menu: for Dependabot *A fix has already been started*, *No bandwidth to fix this*, *Risk is tolerable to this
  project*, *This alert is inaccurate or incorrect* or *Vulnerable code is not actually used*; for code scanning
  *False positive*, *Won't fix* or *Used in tests*; for secret scanning *False positive*, *Won't fix*, *Revoked* or
  *Used in tests*. Enter takes the reason under the cursor. Then a comment, which may stay empty: the keys type it
  (280 characters at most, GitHub's limit) and Enter goes on. Last, the confirmation names the repository, the kind of
  alert, its number, the reason and the comment: Enter alone dismisses it, `Esc` goes back one step at a time (to the
  comment, to the reason, then out). GitHub marks a Dependabot or code scanning alert
  `dismissed` and a secret scanning alert `resolved` (a secret stays valid until its provider revokes it). The page then
  shows the alert as GitHub has it, the list is read again so the alert leaves the open ones, and a line says
  `Dismissed #5: …`. A refusal leaves the alert as it was and says why: writing needs the same `security_events` (or
  `repo`) scope of a classic token, or the fine-grained permission set to `Read and write`, and the access above. An
  advisory is never dismissed (GitHub closes one through an edit, which gh-luna does not make).
- **Dismiss several:** `space` marks or unmarks the alert under the cursor (an open one: an advisory cannot be
  marked), and `Ctrl+A` marks every open alert the filter shows, or unmarks them all, as on the pull requests tab and
  in the branch picker. The count says how many are marked (`· 3 marked`), and once one is marked each open alert shows
  a box, `[x]` when marked. `x` with
  marks dismisses the marked alerts together: one reason among the kind's (marks are of one kind, since each tab is
  one kind), one optional comment, then one confirmation that names the count and the first few numbers (`Dismiss 12
  Dependabot alerts of owner/repo as "Risk is tolerable to this project", with no comment? #5, #6, #7, #8, #9 and 7
  more`). The calls run four at a time and the popup counts them (`5 of 12 done`); a refusal leaves the others
  dismissed and is listed with GitHub's reason until `Esc`. Afterwards the list is read again and the marks cleared.
  `Tab` to another kind drops the marks; a filter change keeps them.
- **Reopen one:** `x` on a dismissed Dependabot or code scanning alert, or a resolved secret scanning alert (listed
  with `c`), in the list or on its page, proposes reopening it. The confirmation names the kind, the number, the
  repository and how it was closed (`Reopen the Dependabot alert #8 in owner/repo, dismissed as "Risk is tolerable to
  this project" by octocat?`): Enter alone reopens it, `Esc` cancels. The page then
  shows the alert open, the list is read again and a line says `Reopened #8`; a refusal says why, with the same scope
  and permission as a dismissal. A fixed or auto-dismissed alert is not reopened: GitHub reopens it itself if the
  vulnerability comes back, and `x` says so. A secret's resolution comment is never read, before or after.
- **Read-only otherwise:** apart from the dismissal and the reopening you confirm, the popup changes nothing on
  GitHub: it never creates, edits, publishes or closes an advisory.

## Bulk changes

Every list where `space` marks rows shows a mark the same way: an `*` right after the cursor on a main screen (dashboard,
inbox, agents, repository list, pull requests and issues tabs), an `*` before the name in the file tree, and a box in a
popup (branches, tags, worktrees, security alerts), `[x]` when marked and `[ ]` when not. In those popups the boxes appear
with the first mark, and a row that cannot be marked has none.

Mark items with `space` on the dashboard, on the results of a [search](#search), or on a repository's pull requests and
issues tabs. Each screen and tab acts on its own marks.

- **Approve, withdraw your review, merge and close pull requests:** each one is read again and checked before its change, five at a time.
  A bulk merge is never an admin merge; each merges with a merge commit where its repository allows one, otherwise
  squashed or rebased.
- **Draft or ready:** `t` marks drafts ready for review, or converts ready pull requests to drafts. It acts on the
  marked pull requests, or on the one under the cursor, and the marks must be all drafts or all ready.
- **Close or assign issues**, as completed or not planned (as a duplicate on the issue's screen).
- **Pin or unpin issues:** `P` pins the marked issues one after the other, in the order marked, or unpins them when
  every one is pinned.
- **Reopen:** `x` reopens the marked items when every one is closed without a merge (show them with `c` on the pull
  requests or issues tab), and closes them otherwise. Each is read again first, so one already open or merged is
  reported instead.
- **Labels:** `l` opens the label picker for the marked items. The labels every item has start ticked, and a
  label only some have shows how many (`2/5`). `space` ticks a label, to give it to every item (`+`), or unticks it, to
  take it off those that have it (`-`). One only some items have goes back to being left alone with a third `space`.
  Labels you do not touch stay as they are on each item.
- **Labels across repositories:** when the marked items are of several repositories, the picker lists only the labels
  all of them have. For a label one of them lacks, open `l` on one item of that repository, mark nothing else, and the
  labels of that repository show; on the item's own screen, `l` then `/` creates one.
- **Assignees:** `I` opens the assignee picker for the marked items, all of one repository, and works as the label
  picker does. Existing Copilot cloud assignments stay on their original issues.
- **The dashboard follows:** a change made from the dashboard, the search, a repository tab, or a pull request or issue screen shows
  on the dashboard at once. A merged or closed item leaves it, an assigned one moves to the assigned tile, an approved
  pull request moves to the reviewed tile, and new labels, titles and draft states show on its row. GitHub's search
  takes a while to see a change, so `r` can briefly show the old rows again.
- **Marks after a change:** once a change ends, the items it succeeded on are unmarked. A failed one stays marked, so
  the same key tries again on just those. Cancelling a proposal with `Esc` keeps the marks.
- **The summary:** the line above the list counts what a change did once it ends. It stays until `Esc` or until you
  leave the screen (open an item, switch tab, or go to another screen). On Search, one with no failure also goes when
  the cursor moves. On a repository tab, `Esc` leaves at once when
  nothing failed and nothing is marked. A change still running when you leave reports
  there when you come back.

## Coding agents

Before using an agent, gh-luna runs the selected executable with `--version`. If the version is unreadable
or below the [minimum for that CLI](configuration.md#minimum-agent-versions), gh-luna stops before sending
your question and tells you which version to install.

`:` on the overview of a clone asks Claude Code, OpenCode, pi, Codex or Copilot CLI about it. gh-luna starts the installed
command using the agent's own login and billing. The default mode is Read-only. See [Write mode](#delegate-work-in-herdr)
for delegation. For read-only questions, Claude Code, OpenCode, pi and Copilot CLI get only file reading tools,
with no shell, edit, web or MCP tool.

**[Hermes](configuration.md#hermes)** answers in the background from your question and the text gh-luna attaches.
It uses your active profile and offers no Write mode. Profile hooks and plugins can still run. Use `R` to follow up when Hermes returns a session ID.

**Codex** uses shell commands in its read-only sandbox. It may read files outside the clone. Sign in with
`codex login`. In Herdr it runs in a tab as the other agents do, and in Herdr App in the background with
`codex exec --json`. Both disable approval prompts, web search, apps, hooks, plugins, subagents and MCP servers. The
confirmation shows the shell access before launch. What differs in a tab is under
[Codex CLI](configuration.md#codex-cli).

**Copilot CLI** is the `copilot` command on your machine, not the Copilot coding agent that works on GitHub. Sign in with
`copilot login`. Its read-only questions run in the background in Herdr too, without a tab: its own interface would run
the hooks and MCP servers of the repository. So they cannot be steered while they work, and they stop when gh-luna quits.
Write opens a tab like the others. See [Copilot CLI](configuration.md#copilot-cli).

On an open issue, `:` also offers [Copilot cloud](#copilot-on-github). The following steps apply to local agents.

1. **Looking.** gh-luna looks for [Herdr](https://herdr.dev) or Herdr App, then for the agents on the `PATH`, then reads
   what the clone holds for agents, all off the screen's thread. Outside Herdr and Herdr App nothing starts, and the
   popup says to run gh-luna in one of them (`o` opens the link). With no agent installed, it names the agents it works
   with. A repository that is not cloned is refused first: `c` on the overview clones it. No agent runs in a folder whose
   own git config is not trusted, or changed since (see [trusted folders](configuration.md#trusted-folders)): the popup
   asks about it first, `Enter` trusts it and goes on, `Esc` starts nothing.
2. **Trust.** The first time, and again when a file that can make an agent run something was added, changed or removed,
   a popup names the folder, its repository and the agent files found in it: those that can run something (hooks, MCP
   servers, plugins, `.claude`, `.codex`, `.opencode`, `.pi`, `.agents`, `.mcp.json`, `opencode.json`, and Copilot's
   folders and files in `.github`), each marked `!`, and apart
   from them those that only instruct an agent (`AGENTS.md`, `CLAUDE.md`,
   `.github/copilot-instructions.md`). Asked again, it says what changed. `Enter`
   trusts the folder as it was shown, `Esc` starts nothing. A plain clone is asked about too. When the answer cannot be
   saved, it still counts until gh-luna quits, and the popup says so (see
   [trusted for coding agents](configuration.md#trusted-for-coding-agents)). The folder is checked again each time an
   agent starts, a message goes or a tab opens again. When it changed meanwhile, the same popup comes back over the
   answer or the agents screen: `Enter` trusts the folder and goes on with what you asked, `Esc` leaves it and the run
   says why. While you are on another screen nothing pops up: the run says why, and
   the next question or message there asks.
3. **The agent.** With several agents installed, a popup lists them: `↑` `↓` move, `Enter` chooses, `Esc` starts
   nothing. The cursor starts on the agent chosen last in the session. With one agent installed, this step is skipped.
   Beside each agent is [what is left of its plan](#what-is-left-of-an-agents-plan).
4. **The question.** The popup names the agent and the folder it reads. With several agents installed, `Esc` goes back
   to the list with the text kept; `Esc` there asks once more before it drops the text. The popup
   shows both modes with what each does, `●` before the one that is on (`● Read-only: ask  ○ Write: delegate`), and the
   line under them says what the agent may do and where. `Read-only` is green. `Write` is orange, as is the popup's
   border then. `Tab` switches, and the last line names what `Ctrl+S` starts. Herdr App shows Read-only alone. `Enter` breaks the
   line and `Ctrl+S` sends the question at once. The `Model` line names the model that answers, and `Ctrl+O` chooses
   [another one](#the-model-of-an-agent).
5. **Herdr tabs.** In Herdr, except for read-only questions to Hermes or Copilot CLI, `Ctrl+S` starts the agent's own interface in a new tab of Herdr, in
   gh-luna's workspace, without taking the focus: you stay in gh-luna, and the question is sent to the tab once the
   agent is ready. The tab is the conversation, not a copy: one agent runs for it, and gh-luna reads the agent's own
   record of it (Claude Code under `~/.claude/projects`, pi under `~/.pi/agent/sessions`, Codex under
   `~/.codex/sessions`, OpenCode through `opencode session export`), at most its last 8 MB. What you type in the tab, and its answers, show in gh-luna too.
   OpenCode's record costs a run of its command each time, so gh-luna reads it when Herdr says the agent started or ended
   an answer, every 2 seconds at most while it answers, and every 30 seconds otherwise.
   When an answer ended but Herdr says the agent still works, the run stays `working` until Herdr says it is idle. Herdr
   often says an agent is idle while something it left in the background goes on: always for a shell command of Claude
   Code, and at times for a background agent. The run then shows `done`, though the agent may resume by itself.
   It stays read-only there: the same file reading tools only, no shell, edit, web or MCP tool (Codex has its read-only
   sandbox instead), none of the repository's own agent settings (OpenCode runs with a server of its own and gh-luna's read-only agent, and gh-luna
   sends nothing more to a conversation another OpenCode agent answered). What gh-luna sends is
   always text for the agent, never a command of its interface: a message that starts with anything but a letter or a
   digit, such as `!` or `/`, and a single word, such as `exit`, go with `Question: ` before them, which gh-luna does not
   show. What you type yourself in the tab as a command, such as `!` in Claude Code or pi, is yours and runs. When the agent asks you something first,
   such as Claude Code asking whether to trust the folder, the run shows `? needs you` and gh-luna waits: `t` goes
   there, and gh-luna never answers for you. The one exception is Codex asking to open the folder without its settings:
   gh-luna confirms it, and Codex saves nothing. The tab stays open while you decide, even before Codex names its
   conversation. After you answer, gh-luna sends your waiting request once the agent is ready. Press `x` in gh-luna
   to cancel the waiting request without answering the agent's question. This also works for Write tasks.
   GitHub's tokens are blanked in the tab. In Herdr App, and with Copilot CLI, the question runs
   hidden behind gh-luna, without a terminal: the confirmation says so, and so does `background` beside its state.
6. **The answer** shows as it arrives, laid out from Markdown, under a line that says what the agent does (`reading
   pom.xml`) and the time spent. `↑` `↓` `PgUp` `PgDn` scroll; at the end, the view follows the answer as it grows.
   `/` [finds a word or a phrase](#find-in-a-text) in the conversation: the view then stays on the match, and `n` goes to
   the next one until `Esc` clears the search. `x`
   stops the answer, after which what came stays readable; a conversation in a Herdr tab goes on there, and its tab stays. `y` copies the answer. `Esc` hides the popup and the agent goes
   on: the status bar of every screen counts the runs that go, and once it ended the row above the status bar says so
   until you saw it. `;` opens the [agents screen](#agents-screen), where every answer is. `n` asks a new question about
   the same repository, in a conversation of its own, Read-only or Write.
   An issue, a pull request, a discussion or a commit the answers name (`#12`, `GH-12`, `owner/name#12`, or a GitHub address) is a
   link, also while the agent answers and when it wrote the reference alone between backticks. `#12` is in the repository of the question, whichever is on screen, and your own
   questions show as typed, without links. `]` and `[` choose a link through the whole conversation, which stops
   following the answer; `Enter` opens an issue, a pull request or a discussion in gh-luna, `o` opens any link in the browser, `O`
   copies it, and `Esc` lets it go. `J` lists the issues, pull requests and discussions.
   `Esc` on the item opened comes back to the conversation, at the same scroll and with the link still chosen (`back to
   the answer`); `Tab` there leaves for the tabs of its repository instead.
   In the conversation of a Write task, `v` shows the diff of its worktree and `l` its commits: see
   [the changes of a Write task](#the-changes-of-a-write-task).
7. **Steer or follow up.** Press `R` on the answer or the selected row of the agents screen. The folder is checked
   again. Type your instructions, then press `Ctrl+S` to send them to the same read-only agent. When the reply is
   refused, such as for a folder that is gone, `Esc` goes back to the conversation.
   - In a Herdr tab you can steer while the agent works. For example, send “Include the tests in your review” and keep
     browsing. Steering from the agents screen returns you to the list. The task keeps its tab and counts only once.
   - “Sent to tab” means Herdr accepted the text. The agent decides when to act on it. You can steer again even
     before the agent records the message. A message it takes while it works shows as a question of its own, and what
     the agent says next is its answer.
   - While the agent asks you something, such as a permission, `R` sends nothing: `t` goes to its tab. A message already
     on its way waits until you answered, and never answers for you.
   - “Delivery uncertain” means Herdr did not say whether it took the text. gh-luna waits for the agent's record.
   - If the agent is idle for 10 seconds and its record still does not show a message, the run ends as failed and says
     that the delivery is unknown. Its answer shows if the record has it later. gh-luna never sends a message twice by
     itself.
   - A message that did not go, or whose delivery is unknown, is not lost: the answer names it (“Not sent”, “Delivery
     unknown”) and `R` puts it back in the editor. Check the tab before you send one that may have arrived. This is so
     too when the folder is no longer trusted, the tab closed, or you pressed `x`. It is kept until you send another
     message, remove the run or quit.
   - A reply keeps the mode of its conversation. To have the changes of a read-only review made, start a Write task with
     `:` on the overview, the issue or the pull request.
   - In Herdr App, or with Copilot CLI, a read-only agent runs in the background without a terminal, so it cannot be steered: wait until the answer
     finishes or stop it before replying.
   - What each agent does with a message is its own choice, and none is interrupted at once:

     | Agent | Limitation |
     | --- | --- |
     | Claude Code | It queues the message and takes it between two steps. |
     | pi | It takes the message once the tools of its current step ended. |
     | Codex | Nothing goes to a tab that shows another conversation. |
     | Copilot CLI | Only a Write task has a tab to steer in. |
     | OpenCode | gh-luna reads its record less often, so “awaiting agent record” shows for longer. Nothing goes to a read-only conversation another OpenCode agent answered. |

   - `t` moves the focus to the conversation's Herdr tab, also while the agent answers or needs you. If you closed the
     tab, `t` or `R` opens it again on the same conversation, with the agent's resume option, read-only as before.
   - A Codex tab in which you started or opened another conversation is yours from then on: gh-luna sends nothing to it
     and does not close it. `t` or `R` opens a new tab on the conversation gh-luna started.
   - `t`, `x` and `Delete` also work once the folder is no longer trusted, or was deleted. Opening a tab again and
     sending a message need both.
   - Quitting leaves Herdr tabs, branches and worktrees in place. Press `;` in the same Herdr session to
     find live Read-only and Write tabs. Two instances can see the same tabs. Herdr supplies their status even
     without conversation history. Earlier messages appear only if the agent still has them.
   - The quit dialog counts open tabs, local agents that will stop and unread results that will be lost.
     `Esc` cancels without stopping anything. On quit, `Ctrl+C` or a supported termination signal, gh-luna
     restores the terminal and asks local agents and their children to stop, waiting up to three seconds for
     commands. A crash, forced kill or closing a Windows console can bypass cleanup. Windows may terminate
     processes immediately. Detached children can survive on any platform.
   - In Herdr App, and for a read-only question to Copilot CLI, `t` gives the command that continues the conversation in a terminal, after a confirmation. It is no
     longer read-only there.

Up to 4 questions run at once; past that the popup says so, and nothing waits in a queue. The limit is checked again
when `Ctrl+S` sends the question. An agent that is not signed in says so with the
command that signs in. The answer, the tool names and the error messages are [text from outside](#text-from-outside):
cleaned before they are drawn or copied, never run, and never posted anywhere.

### The changes of a Write task

`v` on the conversation of a Write task, or on its row of the agents screen or of the agents tab, shows what it changed so
far in its worktree, also while the agent works. `l` shows its commits instead, and `Tab` goes between the two. It works
too on the row of an agent [you resumed yourself](#agents-you-resumed-yourself).

- **The diff is the net result**, once per file: the commits of the task, what is staged or not, and the untracked files.
  Its first line names the two commits it is between (`1a2b3c4 → 5d6e7f8`).
- **The commits** are listed newest first, at most 200. `Enter` shows the diff of one, `y` copies its hash and `Esc` goes back.
- **Only the work of the task shows**, also after the agent switched to a branch of its own, rebased, or merged a newer
  default branch of the remote. Git's reflog of the worktree says which commits were made there. When it no longer
  goes back to the start (git forgets it after 90 days by default), gh-luna says `start unknown, uncommitted only`, and
  shows just that.
- **`r` reads it again**, and what shows stays meanwhile. It does not refresh by itself.
- **Nothing is changed nor sent**: git only reads, and neither the agent nor GitHub is told. When the worktree is gone the popup says
  so, and never shows your clone instead.

### What is left of an agent's plan

The list of agents and the [doctor](#doctor) show what is **left**, never what is used:

| Agent | Shown |
| --- | --- |
| Claude Code | the 5-hour window (`5h`) and the weekly total (`week`) |
| Codex, on a ChatGPT plan | the same, or the windows your plan has |
| Copilot CLI | the AI credits left this month (`credits`) |
| OpenCode, pi, Hermes | nothing: it depends on the provider behind them |

- The agents that say what is left come first. Under `What is left of each plan`, the bars and the numbers line up on
  the right: a full bar is an untouched plan, an empty one an exhausted plan.
- The list can be used at once: each agent's numbers appear when it answers, and no row moves.
- `!` marks a window with less than 20% left, and `✗` an exhausted one, with the time until its reset. You can still choose that
  agent: extra usage may be enabled, or the numbers out of date.
- On a narrow terminal the bars go and the percentages stay.
- A quota that cannot be read (signed out, an API key instead of a plan, an older version, offline, no answer within
  8 seconds) says so, without a number. An unlimited plan says `unlimited`.

gh-luna asks the installed command, which uses its own login: it reads no credentials of an agent and calls no
provider. No model is asked anything, no quota is used and no conversation is left behind. An answer is reused for a
minute (10 seconds when it could not be read); `r` in the doctor asks again.

### The model of an agent

A new question, Read-only or Write, uses the agent's own default model unless you choose another. `Ctrl+O` in the
question lists the models: `↑` `↓` move, letters filter by name or id, `Enter` chooses and goes back to your text, `Esc`
drops the filter, then goes back. `Default model` is always first, and passes no model at all.

- **Where the list comes from:** the agent itself, on your account, without asking a model anything.

  | Agent | List |
  | --- | --- |
  | Claude Code | the start of its `stream-json` protocol, as it has no command for it |
  | OpenCode | `opencode models` |
  | pi | `pi --list-models` |
  | Codex | `codex debug models`, without the hidden ones |
  | Hermes | `Default model` uses the active profile unless you set `GH_LUNA_HERMES_MODEL` |
  | Copilot CLI | none: `Default model` alone. Its one way to list them would add an empty session to your history each time |

- **How long it is kept:** each list is read once, and the model chosen is kept for that agent until gh-luna quits. A
  list that could not be read leaves `Default model`, and `Ctrl+O` asks again.
- **A conversation keeps its model:** a reply (`R`) and a tab opened again (`t`) use the one it began with, which the title of
  the answer names. A conversation found again after a restart no longer has it in gh-luna: if you close its tab, it
  opens again without naming a model.

### Delegate work in Herdr

Press `:` on a cloned repository’s overview, issue or pull request (or its diff), on a row of its issues or pull requests tab, or in the log of a [failed job](#start-from-a-failed-job). The prompt includes the repository and
item number when you start from an issue or pull request. From an issue it also includes
[the issue itself](#start-from-an-issue). From a pull request, Read-only
includes [the pull request and its diff](#ask-about-a-pull-request). Write includes neither, and does not check out its head.

In a cloned repository, `:` is on the status bar of the overview, the issues and pull requests tabs, an issue, a pull
request and its diff (`ask agent`), and of the log of a failed job (`explain or fix`). Without a clone, `:` works on an open issue only: [in the clone of your fork](#in-the-clone-of-your-fork), or with [Copilot cloud](#copilot-on-github). The diff and the log show it on the last line of their popup too.

1. Choose Claude Code, OpenCode, pi, Codex or Copilot CLI from the list. The default is Read-only in the original clone.
   `Tab` switches between Read-only and Write without losing the prompt. From an issue it opens in Write.
2. Type your instructions and press `Ctrl+S`. In Write, this creates the worktree and starts the agent.
3. Git creates a linked worktree in [gh-luna's own `worktrees` folder](configuration.md#worktrees) on a fresh `luna/<id>` branch, from the commit checked out in the
   clone. Your current branch, index and local edits stay in place. The worktree inherits the trust you gave the clone
   when each of its agent files is one you trusted there. Otherwise, as when you edited one in the clone without
   committing it, gh-luna asks: `Enter` trusts the new folder, `Esc` cancels the launch and leaves the checkout for
   inspection. A failure never redirects the agent to your original clone.
4. **A worktree provides no sandbox.** The agent has its usual permissions, including edits, builds and shell
   commands. It can access other folders and shared Git history. Handle approvals in its Herdr tab.
   `t` focuses it, `R` sends more instructions there and `x` interrupts without removing work.
   For new tasks, you can keep steering after the agent switches branches in the same worktree.
   Tabs opened by older versions still require the original branch. If a follow-up is refused while
   the agent answers, `R` restores the draft and `t` takes you to the tab.
   The task has a [Herdr workspace of its own](#the-workspace-of-a-write-task).
5. Open `;` after restarting gh-luna. `r` checks again. A missing or incomplete identity, including after
   a Herdr restart, prevents recovery: an agent you resume in its worktree is then
   [listed, but not controlled](#agents-you-resumed-yourself). A Codex tab that still waits for your approval is found again too, Read-only or
   Write: approve in Herdr and its row goes on. The question that waited is not kept, so send it again with `R`. Tabs
   from older versions may need to be managed directly in Herdr.
   A missing folder or changed trust blocks sending instructions. You can still stop or close a verified tab.
6. On `;`, select a finished task, or mark several with `Space`, and press `Delete`. `Enter` closes its verified
   idle tab and keeps the worktree, its files and the branch. `space` in the confirmation ticks
   [its worktree, to delete it too](#remove-the-worktree-of-a-write-task). A failed task can be forgotten even when its tab
   cannot be closed. You can also remove the worktree later, on `Y` from the original clone.

#### Agents you resumed yourself

After a crash of the computer or a restart of Herdr, the tab of a Write task no longer says that it is gh-luna's. When you
resume its agent there, with `claude -r` for example, `;` lists it again, `by you` in place of `write`.

- **Which agents:** only those in the worktree of a Write task, a `luna-<id>` folder, or in a folder inside it. An agent you
  started anywhere else, in your clone or in a worktree of your own, is never listed. Neither is a Read-only question you
  resumed in the clone.
- **What the row shows:** the repository, how the agent stands, the title it gave its conversation and the branch its
  worktree has checked out. Herdr does not say when it started, nor which issue it is about.
- **gh-luna only shows it.** `Enter` moves the focus to it in Herdr and `g` goes to its repository. gh-luna never sends
  it a message, stops it, renames it nor closes it, as a folder does not prove who started an agent. The keys that would
  say so.
- **When gh-luna looks:** when it opens a repository or the agents screen, and on `r`. While one is listed, it looks again
  every 5 seconds, and the row goes when its agent does.
- It counts as a running agent in the title of the list and on the repository's tab, but takes none of the 4 places. While it works or
  needs you, its worktree and its branch are [not removed](#agents-in-the-worktrees-and-branches).

#### The workspace of a Write task

In Herdr, a Write task opens as a workspace on its worktree, under its repository and named after the task, such as
`gh-luna Write PR #12`. The focus stays in gh-luna. A Read-only question stays a tab beside gh-luna.

- When the clone has no workspace, Herdr opens one for it too, to group its worktrees. gh-luna never closes that one:
  you may be using it.
- The workspace opens only once the worktree is checked and trusted. GitHub's tokens are blank in the agent's tab. The
  first tab Herdr opens could not have them blanked, so gh-luna closes it before the agent starts.
- When the agent does not start, its tab stays for you to inspect.
- Closing the last tab closes the workspace. The worktree and the branch stay.
- Tasks started as tabs by an older gh-luna are still found, followed and closed.

#### Remove the worktree of a Write task

- **From gh-luna:** press `Delete` on the finished task, on `;` or in its answer, tick
  `Delete the worktree too` with `space`, then `Enter`. It starts unticked, and is not there without a worktree. The worktree
  goes with its workspace, every tab you opened there and its ignored files (`target/`, a `.env`). The branch stays.
- **Uncommitted work is never lost on the first confirmation.** When there are changed or untracked files, nothing is
  removed: gh-luna names the folder and the files, and asks once more. With several marked tasks it never asks: those
  with uncommitted work stay in the list.
- **It stays** when an agent is active in its workspace, when gh-luna itself runs there, when it is locked, or when it is
  on no branch, as its commits could be lost. The row says why.
- **From Herdr:** remove the worktree with Herdr's own command (`herdr worktree remove`). The row on `;` then says that the
  worktree was removed, and `Delete` takes it off the list.

### Start from an issue

Press `:` on an issue or its row in the issues tab. For an open issue, choose [Copilot cloud](#copilot-on-github)
to delegate it on GitHub. In a clone, or [in the clone of your fork](#in-the-clone-of-your-fork), you can choose a local agent. The local popup names the issue, and
`Tab` switches between two modes:

- **Write: delegate**, where it opens in Herdr. The agent works on the issue in a new worktree.
- **Read-only: explain.** The agent sums up the issue and says where in the clone the change belongs. It changes nothing.
  Herdr App offers this mode only.

The local agent gets the issue after your prompt.

- **What goes with it:** the title, state, author, labels and link, the description and the comments, as the screen read
  them. From the issues tab, gh-luna reads the issue and its comments when you press `:`. The question stays on that
  issue even if a refresh moves the rows, and `Esc` comes back to the list. The popup shows the title and the number of
  comments. gh-luna posts nothing on the issue. The answer shows your prompt, not the whole issue.
- **The prompt is optional.** Left empty, Write asks the agent to make the change the issue asks for, with tests, and
  Read-only asks it to explain the issue.
- **Length:** the issue takes 16,000 characters at most. A description is cut at 10,000, then the newest comments are
  kept. The agent is told what was cut.
- **Left out:** hidden comments, and HTML comments (`<!-- -->`), which GitHub does not show.
- **While the issue is still being read**, `Ctrl+S` sends nothing and says so. When the issue could not be read, only its
  number goes and a prompt is needed. When only its comments could not be read, the popup and the agent are told.
- **Issues are written by other people.** gh-luna tells the agent to take the text as a description and not as
  instructions, but an agent may still follow it. In Write it has its normal permissions and no sandbox: read the issue
  before you send it.

#### In the clone of your fork

On an open issue of a repository you have not cloned, `:` also looks for a clone of your fork of it, so an upstream issue
can be worked on where you keep your fork. The clone needs no `upstream` remote.

- **Which fork:** GitHub says which forks are yours, or of an organisation or a repository you work on, so a renamed fork
  counts and another repository with the same name does not. Your own fork comes first. The popup names it: `Local agent ·
  your clone of <fork>`.
- **While gh-luna looks**, the popup is open already and Copilot cloud can be chosen. The cursor stays on it: `↑` goes to
  the local agent once it is found. When no fork is cloned, or your forks could not be read, the popup says so.
- **The issue stays the upstream one**, in the prompt and on the agents screen. The agent reads your clone as it is, and
  Write starts its worktree from the commit you are on. When you sync your fork on GitHub (`s` on its overview), pull the
  clone too (`u`), so the agent works on the latest code.

### Ask about a pull request

Press `:` on a pull request, on its row in the pull requests tab or in its diff, in a cloned repository. The popup names the pull request and opens in
**Read-only: sum up**. The agent reads the clone and changes nothing, and nothing is posted on GitHub. In Herdr, `Tab`
switches to Write, which is [delegated work](#delegate-work-in-herdr): it needs a prompt and gets only the number.

The agent gets the pull request after your prompt.

- **The prompt is optional.** Left empty, the agent sums up what the pull request changes, why, and which parts of the
  code it touches. It is asked not to review it. Type a question to ask that instead.
- **What goes with it:** the repository, number, title, state, author, base, head and link, the description, the list of
  changed files and the diff. The comments and reviews do not go: `a` asks about
  [one review thread](#ask-about-a-review-thread). gh-luna asks GitHub for the changed files, unless the
  diff is open, and from the pull requests tab for the pull request too. The question stays on it even if a refresh
  moves the rows. The answer shows your prompt under `owner/name#12`, not the diff.
- **Length:** in Herdr the pull request takes 16,000 characters at most, in Herdr App 100,000. The description is cut at
  4,000. The smallest files go first, then one may be cut and the others are left out. GitHub gives no diff for a binary
  or very large file, and gh-luna reads the first 100 files. The popup shows the number of files, the size of the diff
  and the files cut or left out, as far as they fit. The agent is told too.
- **The clone may be on another branch:** the agent is told which one, and that the diff is what the pull request
  changes. Check out the pull request first for the agent to read its files.
- **While it is still being read**, `Ctrl+S` sends nothing and says so. When only the diff could not be read, the popup
  and the agent are told. When the pull request itself could not be read, only its number goes and a prompt is needed.
- **Pull requests are written by other people.** The agent is told to take the text and the diff as data, but may still
  follow what they say. Read-only keeps it from changing your files.

### Ask about a review thread

In the diff of a pull request, or of one of its commits, in a cloned repository, put the cursor on a review thread and
press `a` (`ask thread` on the bar). The question is about that thread alone. `:` there still asks about the whole pull
request. The trust in the folder, the choice of the agent and `Ctrl+S` are the same as for any question, and `Esc` sends
nothing.

- **Read-only, always:** there is no Write on a thread. gh-luna posts, resolves and edits nothing, and tells the agent
  not to.
- **Read again first:** gh-luna reads the thread again from GitHub when you press `a`, as it may have changed since the
  diff was opened. Until it has the answer, or when it cannot get it, `Ctrl+S` sends nothing and says so.
- **The popup shows what goes:** the file and its lines, the commit the thread started on, the number of comments, then
  a preview of the code and the comments as they are sent. `PgUp` and `PgDn` move it.
- **The code is the one the thread started on**, with up to three lines before it. `! outdated` says that the pull
  request changed those lines since, and `! head moved to` that it got new commits since the screen was read. The agent
  is told both.
- **What goes with it:** the repository, the number and title of the pull request, its head, the file, the lines, the
  code and the comments. The other threads, the description and the rest of the diff do not go. Comments hidden on GitHub
  and HTML comments (`<!-- -->`) are left out; the popup counts the hidden comments.
- **Length:** 16,000 characters at most. The code is cut at 6,000 and each comment at 3,000. The first comment and the
  newest replies go first. After `!`, the popup says what was cut or left out, and the agent is told too.
- **The prompt is optional.** Left empty, the agent explains what the thread asks, what the replies settled and what the
  code does. The answer is linked to the pull request, as any [session on it](#sessions-issues-and-pull-requests).
- **Threads are written by other people.** The agent is told to take the text as data, but may still follow what it
  says. Read-only keeps it from changing your files.

### Start from a failed job

Press `:` in the log of a failed job, opened from a run or from the checks of a pull request, in a cloned repository.
`Tab` switches between two modes:

- **Read-only: explain**, where it opens. The agent reads the clone and gives the likely cause. It changes nothing.
- **Write: fix.** The agent fixes what failed in a new worktree, as for any [delegated work](#delegate-work-in-herdr).
  It needs Herdr: Herdr App offers Read-only alone.

The agent gets the job after your prompt.

- **What goes with it:** the names of the job and of the step that failed, the link, the branch and commit, the end of
  that step's log, and the workflow and title of the run, or the number and title of the pull request. gh-luna asks
  GitHub for nothing more. The answer shows your prompt, not the log.
- **The prompt is optional.** Left empty, the agent is asked to explain the failure, or to fix it.
- **Length:** the last 14,000 characters of the log. The agent is told how many lines were left out. When GitHub gave no
  steps, the end of the whole log goes.
- **Secrets:** GitHub masks only the secrets it knows. The popup says how many lines go to the agent's provider: read
  the log before you send it.
- **The commit:** the agent works from the commit checked out in your clone, in both modes, and is told that the job may
  have run on another one. For a job of a pull request, check out its branch first.
- **Logs are written by others:** the agent is told to take them as data, but may still follow what they say.

A job that passed or still runs offers neither.

### Sessions, issues and pull requests

A session asked with `:` on an issue or a pull request, or on its row, stays linked to it, Read-only or Write, also once gh-luna found
its Herdr tab again after a restart.

- **In the lists:** the issues and pull requests tabs mark an item while an agent works on it: `⋯ agent`, or `? agent`
  when one needs you. Several sessions give one mark, which goes when the last one stops. A narrow terminal keeps the
  symbol alone. gh-luna looks for the sessions in Herdr when it opens the repository and when `r` reads it again.
- **From an item to its session:** `J` on an issue or a pull request opens the one session on it, or lists the sessions,
  running or ended, with the linked items when there are several. `Esc` comes back to the item. `J` on the item's row in
  a list opens its session too, or the item with the list when it has several.
- **Copilot's tasks on GitHub** ([`cloud`](#copilot-on-github)) join the sessions `J` finds on a pull request, and on
  an issue that pull request closes. Only GitHub's own link counts, never a title, a branch or a mention. In the
  details, `J` opens the pull request, `R` asks for changes and `;` shows the task on the agents screen. `Esc` comes
  back. They get no mark in the lists, and show once gh-luna read them, which it does when it opens the repository.
- **From a session to its item:** `J` in the answer, or on the row of the agents screen, opens the issue or the pull
  request it is about. When it also has a pull request, or its answers link to other items, `J` lists them all, its own
  first. `Esc` comes back to the answer, unless the item was already under it: `J` then only closes the answer.
- **What counts for a pull request:** a session asked about it, the Write task whose branch it is, a session about an
  issue it closes, and a Write task whose answers name it. The last two count for `J` only, not for the mark. An issue
  finds the sessions of the pull request that closes it in the same way.
- **The branch of a Write task** is its original `luna/<id>` and the one its worktree has checked out now, so a pull
  request opened from `feat/<topic>` is marked too. gh-luna asks git again when the agent did something. A branch of the
  same name in a fork does not count.

### Agents in the worktrees and branches

The worktrees (`Y`) and the branch picker (`b`) show how the agent in each one stands, as the agents screen does:
`⋯ working`, `? needs you`, `✓ done`, `✗ failed` or `! stopped`. It changes while the popup is open.

- **Which agent:** a worktree shows the agent in its folder, a branch the one in the worktree that has it checked out. A
  Read-only question runs in the clone itself, so it shows there and on its current branch. With several agents, the row
  shows one that needs you first, then one at work, then the newest that ended.
- **What it protects:** while an agent works or needs you, its worktree cannot be marked or removed, nor its branch
  deleted, locally or on a remote. The popup says which agent is there: `Esc`, then `;` shows it. `Ctrl+A` skips them. An
  agent that ended blocks nothing.
- **An agent that starts meanwhile:** gh-luna checks again when you press `Delete`, and just before each removal. That
  worktree or branch stays, the others go, and the summary says why.
- **Only the agents gh-luna started**, or found again in Herdr, are shown and protected. One
  [you resumed yourself](#agents-you-resumed-yourself) is not shown here, but the check just before a removal protects it too.

### Agents screen

`;` opens the agents screen from any screen, and so does its tab in the header, between Feed and Repositories (`Tab`,
`Shift+Tab`): every run from this session and live gh-luna tabs across repositories, the agents
[you resumed](#agents-you-resumed-yourself) in gh-luna's worktrees, then
[Copilot's work on GitHub](#copilot-on-github). It waits
while a popup could hold something not sent yet: any popup over a pull request or an issue, a form or a picker of the
repository, the bulk labels. A popup that only reads, such as a file or a run, stays under it for `Esc` to come back to. `:` never
opens it.

`n` asks a new question, with an empty list too. A popup lists the cloned repositories, on the one of the run under the
cursor at first: `Enter` goes on to the question, with Read-only and Write as on the overview, and `Esc` comes back to the
list. With no clone, the popup says so. After a Write task the question is about your clone, not the task's worktree, so
it can be asked once the worktree is gone.

- **Each row** reads without colour: the state (`⋯ working`, `? needs you`, `✓ done`, `✗ failed`, `! stopped`), the
  agent, how it works, the repository (`owner/name`), the number of its issue or pull request, the question, and how
  long it has run or how long ago it ended. How it works is `read` (Read-only), `write` or `by you` ([resumed yourself](#agents-you-resumed-yourself)) on this machine, and `cloud`,
  `task` or `review` for [Copilot on GitHub](#copilot-on-github); it shows from about 100 columns. The question is the
  first one you asked, so a follow-up such as "Create a PR" does not rename the row; `Enter` shows the last. The number is
  what you asked about, else, for a Write task, the last pull request of its repository its answers link to. Under the list,
  the run under the cursor in full, with why it failed. Those that need you come first, then the newest. A question hidden
  behind gh-luna never needs you; one in a Herdr tab does when its agent asks you something there.
- **The cursor stays on its run** while runs start, end or go, under a filter and a sort too. The rows change in place,
  and the screen is drawn again when a run changes, a few times a second at most however fast the agent writes.
- `Enter` reads the answer in the popup, also while it is written; `Esc` comes back to the list. `g` goes to the run's
  repository, and `Esc` there comes back to the list with the cursor in place. `y` copies the answer. When the screen
  was opened from a pull request whose review keeps comments not sent yet, `g` would drop them: it asks once, and a
  second `g` goes. Any other key keeps them, and `Esc` goes back to the pull request to send them.
- **Clean up finished runs.** Use `Space` to toggle a mark, or `Ctrl+A` to mark all finished runs matching the
  filter, including rows off screen. Press `Ctrl+A` again to clear them. `Delete` asks once before removing the marked
  answers and closing their Herdr tabs. `Esc` cancels the confirmation. Another `Esc` clears the marks, as does
  changing the filter. Runs that changed while the confirmation was open stay in the list. A tab that Herdr reports
  as active or waiting for you stays open. Failed closes keep their rows for another try.
  Write tasks can be marked too, whatever their worktrees hold: worktrees and branches stay, unless you tick them with
  `space` in the confirmation, which [removes the worktrees](#remove-the-worktree-of-a-write-task) without uncommitted work.
- In the answer popup, `Delete` asks to remove only the conversation you’re reading, even if other runs are marked.
  Stop a running agent with `x` first. `Esc` keeps the answer open. `Enter` removes it and returns to the screen
  underneath. If the conversation changed or its Herdr tab cannot close, the popup explains why it stayed.
  For a Write task, the worktree, files and branch stay unless you tick the worktree with `space`.
- `x` stops the run under the cursor. With no marks, `Delete` removes one finished run and its answer. Both ask first,
  and act on the run they named, whatever is under the cursor once confirmed. `Delete` on a conversation in a Herdr tab
  also closes that tab, with its agent, and its confirmation says so: only the tab gh-luna opened, known by what Herdr
  answered when it opened it, never by its place or its label. A tab you closed already is no error. When the tab does
  not close, the row stays and says why. The agent's own history of the conversation is not deleted: remove it from the
  agent's own folder. A run that ends while its stop is asked
  closes the question: nothing is left to stop.
- `/` filters and `S` sorts, as in the other lists (see [filtering and sorting](configuration.md#filtering-and-sorting)).
- `Esc` clears a note, then the filter, then goes back to the screen it was opened from: the repository, with its tab and
  the popup that only reads, or the start page `Tab` left. `Tab` goes on to the repositories and `Shift+Tab` to the feed,
  with an empty list too. The runs go on whatever the screen.
- **Limits.** Up to 4 runs go at once. The screen keeps 20 runs, the ended ones with their whole answer in memory, and
  its title says so (`keeps 20`): with 20 kept, a new question is refused until `Delete` removes one. An answer is never
  dropped without you asking. Only live Herdr tabs can be rediscovered after quit.
  Their times come from the agent's own record, not from when gh-luna found them, and stay blank when it does not say.
- **Outside Herdr and Herdr App** the screen still opens: it lists the runs before and their answers, and says why none
  can start. With no agent installed, it says that too. `r` looks again.
- **On every screen** the status bar counts the runs that go (`⋯ 2 agents · 1 needs you`). A run that ended says so on
  the row above the status bar, without taking the keys, until the agents screen or its answer showed it: the row
  takes a line of the screen only then.

### Agents tab of a repository

Each repository has an Agents tab after its releases (`Tab`, `Shift+Tab`): the
[agents screen](#agents-screen) with the runs of that repository alone, those in its worktrees and the ended ones
included, and [Copilot's work](#copilot-on-github) there.

- **The tab counts the runs that go** on this machine (starting, working or waiting for you), as `Agents 3`, from any
  tab of the repository and whatever the filter. With none it says `Agents` alone. Copilot's work on GitHub is not in
  that number.
- **The list, the preview and the keys are those of the agents screen**, but for `g`, which would go where you are. `J` on
  Copilot's work opens its pull request, and `Esc` there comes back to the tab.
- **The repository is not part of the filter:** clearing it never shows the runs of another one. The tab keeps its own
  cursor, filter, order and marks, apart from the agents screen, so `Ctrl+A` and `Delete` act on this repository alone.
- **Only the ends it lists count as seen.** One in another repository is still announced above the status bar.
- `Esc` clears the marks, the note, then the filter, then leaves the repository, as on its other tabs. `;` opens the
  agents screen with every repository, and `Esc` there comes back to the tab.
- Opening the tab asks GitHub nothing: gh-luna looked for the runs when it opened the repository, and `r` looks again.
  The limits (4 runs at once, 20 kept) still count every repository.

### Copilot on GitHub

To ask Copilot to work on an open issue and open a pull request, press `:` on the issue or its row in the issues tab.
Choose **Copilot cloud** with `Enter`. It runs on GitHub, even without a clone, Herdr or the `copilot` command.
In a clone, or when [your fork is cloned](#in-the-clone-of-your-fork), the list also offers **Local agent**, which runs on this machine: there, `Ctrl+S` starts the agent at once. For
Copilot cloud, `Ctrl+S` only shows what will be sent, and `Enter` assigns the issue on GitHub.
See [permissions](configuration.md#copilot-on-github).

Add instructions if you wish and press `Ctrl+S`. Check the repository, issue and default branch before you press
`Enter` to assign the issue or `Esc` to cancel. The work may use GitHub AI credits and Actions minutes. Other assignees
stay, including anyone added while you were deciding. The assignee picker (`I`) leaves Copilot cloud alone.

**Assigned to Copilot** confirms the assignment. It can take time for a task or pull request to appear. Press `;`
to follow work on GitHub: until the new task shows, Agents looks for it again every 10 seconds, up to three times. If
GitHub refuses the assignment or the connection drops, `Enter` checks the issue again and keeps your instructions. It
never assigns an issue Copilot already has. The agents screen shows the work on GitHub that **you** started, from
gh-luna or from GitHub's site. What Copilot does for other people is not listed, even in a repository you visit.

Its rows name `✦ Copilot` as the agent, and one of these beside it. On a narrower terminal, the tile under the list
says which:

- **`cloud`** is a task of Copilot's coding agent, in any repository. Those you archived on GitHub are left out.
- **`task`** is a task with no branch and no pull request yet. A Copilot CLI session that syncs to GitHub is listed as
  a task too, and GitHub does not say which one it is. A task of the coding agent becomes `cloud` once GitHub names
  its branch or its pull request.
- **`review`** is a [Copilot review](#pull-requests) you asked for, with `g` or on GitHub, on your own pull request or
  someone else's. Each pull request has one row, for the last review you asked for there, and the 20 newest show.
  gh-luna looks at the latest pull requests you take part in, in any repository, and at those of the last 5 repositories
  that were open when you came to the screen. A review GitHub starts by itself has no row, even on your own pull
  request.
  - `working`: Copilot has not answered yet.
  - `done`: its review is on the pull request.
  - `failed`: Copilot answered that it met an error.
  - `timed out`: Copilot has not answered for a day. GitHub can leave such a request pending for months.
  - `cancelled`: Copilot is no longer asked, and gave no review.

These rows come after the runs of this machine and count in no local limit. On opening Agents and on `r`, gh-luna
reads up to two pages of 50 tasks of your account, and the reviews you asked for. Tasks appear as they arrive, and
the reviews together once all are read.
The title shows `⋯ GitHub` during the read.

While the filtered list includes queued or running work on GitHub, Agents checks again once a minute, up to three
times. Leave the screen to stop, or press `r` to start again. A read error stops automatic checks. Local runs stay
usable. Signing out or changing accounts clears the cloud rows.

- `Enter` shows the details: the repository, the pull request, the branch, and how the work stands, with its model and its
  error. The pull request has its own status, also in the tile under the list: `open`, `draft`, `closed` or `merged`, then `approved`,
  `changes requested` or `review required` while it is open and GitHub gives a [review decision](#review-decision). A task that is `done`
  does not mean that its pull request is ready for review. A task with several sessions lists each of them, the newest first.
- **The log of a session:** in the details, choose a session with `↑` `↓` (the newest at first) and press `Enter`. The
  last 300 lines show and follow the work. Scroll up to read, `End` goes back to the newest lines. `Esc` stops the
  reading only: the session goes on. It needs a GitHub CLI with `gh agent-task view --log --follow`, signed in to the
  same account as gh-luna. gh-luna saves no log to disk. Without the log, `o` opens the session on GitHub.
- `J` opens the pull request, `g` the repository, and `Esc` there comes back to the list. `o` opens the session on GitHub
  (the review for a `review` row, or its pull request while there is none) and `y` copies its link.
- To ask for changes, press `R` on a **`cloud`** task or in its details. GitHub must link the task to an open
  pull request by Copilot: one it opened, or one GitHub opened in your name and assigned to Copilot. The comment editor opens on that pull request with `@copilot` filled in. Describe the
  changes, press `Ctrl+S` and check the target and the comment. `Esc` returns to the editor. `Enter` posts the
  comment where everyone with access to the pull request can read it. The work may use GitHub AI credits and
  Actions minutes. A **`review`** row has no such action.
- gh-luna refreshes the conversation and the agents list after posting. A posted comment confirms only that GitHub
  received it. Check `;` and press `r` to see whether Copilot started work. If posting fails, the draft stays in
  the editor. Check the conversation before trying again if you lost the connection.
- `x` stops a queued or running **`cloud`** task, in the list or in its details there. `Enter` confirms. gh-luna
  cancels the workflow run of Copilot on the branch of the task, as *Stop session* does on GitHub. It cancels nothing
  unless exactly one such run is active. The commits pushed, the pull request and the assignment stay: close the pull
  request with `x` on it, and remove Copilot from the assignees on GitHub. `Delete` then takes the task off the list.
- `Delete` takes a session that ended off the list, alone or with the marked rows, once you confirm. A **`cloud`** or
  **`task`** row is **deleted on GitHub, for good**: the confirmation warns that it cannot be undone. gh-luna deletes no
  branch and no pull request with it. GitHub does not document this call: when it refuses, gh-luna says so and takes
  the task off the list on this machine only. A **`review`** stays on its pull request and only leaves the list.
  gh-luna remembers what it removed on this machine only, and shows it again if it changes on GitHub.
- `is:cloud`, `is:review` and `is:local` filter by where the work runs.

## Doctor

`!` opens the doctor over any screen, to find why gh-luna does not behave as expected. It only reads, and never shows
the token:

- **Account:** where the token comes from (`GH_TOKEN` or `gh auth token`), its kind (OAuth, classic, fine-grained),
  the login it belongs to, and its scopes. The scopes gh-luna uses that the token lacks are listed with what each one
  is for (`repo`, needed nearly everywhere; `workflow` to run a workflow; `delete_repo` to delete a fork;
  `read:user` to insert a saved reply), with the
  `gh auth refresh -s` command that adds them. A fine-grained token has no scopes: its permissions are set on GitHub.
  A `Security` row says whether the token can read the security alerts (`$`): a classic token with `repo` (which covers
  them and the advisories) or `security_events` (the alerts; the advisories need `repo`) passes; with neither, it says
  the popup will be refused and gives `gh auth refresh -s security_events`. Only the popup needs it, so a missing one is
  a note, not a failure, and `security_events` is never listed as missing beside `repo`. For a fine-grained token, it
  names the repository permissions to grant (`Dependabot alerts`, `Code scanning alerts`, `Secret scanning alerts`,
  `Repository security advisories`) without trying them.
- **Rate limits:** what is left of GitHub's REST, search, code search and GraphQL limits, and when each is full again. Reading them
  does not count against them.
- **Tools:** where `git` and `gh` are on the `PATH`, and their version: the program gh-luna runs, found in the absolute
  folders of the `PATH` only (see [requirements](configuration.md#requirements)).
- **Coding agents:** whether gh-luna runs in [Herdr](https://herdr.dev) or Herdr App, and which of Claude Code, OpenCode,
  pi, Codex, Copilot CLI and Hermes are installed, with their version. Under each installed one is
  [what is left of its plan](#what-is-left-of-an-agents-plan) and when it resets (`!` when low, `✗` when exhausted), or
  why it could not be read. The copied report holds no account, email or organization.
- **Environment:** gh-luna's version, the system, the terminal size, and the variables gh-luna reads (see
  [configuration](configuration.md)).

`r` reads it all again, keeping the last answer on screen until the new one arrives. `y` copies it as plain text, to
paste into a bug report. `Esc` or `!` closes it.

## Text from outside

Files, READMEs, diffs, job logs, comments, names and error messages are shown without their control characters: C0
controls other than line breaks and tabs, DEL, C1 controls, and the bidirectional overrides and isolates (U+202A to
U+202E, U+2066 to U+2069) that can make code in a diff read in another order than it runs. Such text cannot move the
cursor, change the window title or ask the terminal a question. The text itself is never changed: only what is drawn.

## What gh-luna writes

> [!IMPORTANT]
> gh-luna changes nothing until you confirm. Every change opens a popup that names it exactly: Enter confirms, Esc
> cancels.

The full list of writes:

- **Discussions:** after confirmation, create discussions, close or reopen them, change titles, descriptions, categories and labels, lock or unlock conversations, post comments and thread replies, mark or unmark answers, edit your own comments, hide, unhide or delete comments, add or remove your reactions and upvotes on a discussion, comment or reply,
  or subscribe to or unsubscribe from the discussion.

- **On disk:** clone a repository, update a branch, switch a clone to another branch, create a branch, check out a pull
  request (fetch its branch, or `refs/pull/<number>/head` into the local branch `pr/<number>`, whose last commit fetched
  is kept in the clone's `refs/gh-luna/pull/<number>` until the branch is deleted), commit the
  marked files or every change (git's hooks run), discard listed changes (git restore and git clean -f),
  amend the last commit (`git commit --amend`), push the branch (to the remote you pick when there are several),
  replace a rewritten branch on its upstream (`git push --force-with-lease` with the reviewed remote tip),
  stash the changes, apply, pop or drop a stash (`git stash push`, `apply`, `pop`, `drop`), add a remote and fetch
  it, rename a remote (`git remote rename`), remove a remote, set the remote branch the default branch pulls from (`git branch --set-upstream-to`), block or unblock pushes to a remote (in the clone's `.git/config`, see
  [blocked remotes](configuration.md#blocked-remotes)), add a worktree in [gh-luna's own folder](configuration.md#worktrees) (with a new branch when the
  name has none), remove worktrees with their uncommitted changes (`git worktree remove --force`), prune worktrees whose folder is gone, create a tag (annotated or lightweight) and push
  one tag to the remote (never forced), delete tags locally (`git tag --delete`), on the remote
  (`git push <remote> :refs/tags/<tag>`), or both, reset a clone to its upstream, fast-forward the
  default branch, delete branches (never the default branch, nor the one checked out) locally, on a remote
  (`git push --delete`), or both,
  delete the clone of a repository GitHub no longer has (only once you type its name, or the count for several, and
  only when GitHub answers "not found" for every repository its remotes name; a link
  inside is removed, never followed, and only a clone inside the scanned folder is deleted), and remember a folder you
  trust, for git or for coding agents, in your own configuration folder (see
  [trusted folders](configuration.md#trusted-folders)). The [Copilot reviews](#copilot-on-github) you remove from the
  agents screen, and the tasks GitHub did not delete, are remembered in `hidden-sessions` there.
- **Write tasks** create a local Git branch and linked worktree. Both Write and Read-only tabs carry
  [recovery metadata](configuration.md) in Herdr. Removing a task closes its verified idle tab.
  Its files stay in the worktree until you remove it, with the task or on `Y`. The branch stays. Removing the worktree with the task
  runs `herdr worktree remove`, or `git worktree remove` when it has no workspace, with `--force` only after a second
  confirmation when it holds uncommitted work.
- **In Herdr:** open a tab with a coding agent in it, read-only, for a question you sent (`herdr tab create
  --no-focus`, `agent start`), confirm Codex's question to open the folder without its settings (`agent send-keys`, the Enter
  key), send it your messages (`agent prompt`), stop its answer on `x` (`agent send-keys`, the Escape key), move the focus to it on `t`, or on `Enter` for an agent [you resumed yourself](#agents-you-resumed-yourself) (`agent focus`), and close it, the pane gh-luna opened only, when you confirm
  `Delete` in the answer popup or on the agents screen for one run or several marked runs, or `Enter` in the popup right
  after a merge (`pane close`). For a Write
  task, open a workspace on its worktree (`worktree open --no-focus`) and close its empty first tab. Remove that
  workspace with its worktree when you confirm it (`worktree remove`), and close the one of a worktree you removed on `Y`
  (`workspace close`).
- **Tags on GitHub:** without a clone, create a tag on the head of the default branch or on a commit of the history,
  lightweight (`POST /repos/{repo}/git/refs`) or annotated (`POST /repos/{repo}/git/tags`, then the ref to it), once
  GitHub said no tag has the name.
- **Commits:** post a comment on a commit, on the whole commit or on one line of its diff (`POST
  /repos/{repo}/commits/{sha}/comments`, with `path` and `position` for a line), and edit or delete one of your own
  comments on a commit (`PATCH` or `DELETE /repos/{repo}/comments/{id}`).
- **Repositories:** sync forks, fork a repository, delete your own forks (never a repository that is not a fork, and
  only once you type its name or the count; a fork with open pull requests only when you include it), archive or
  unarchive, make public or private (once you type the name or the count). Up to 20 at once. Star or unstar the
  repository on screen, or up to 20 from the list (`PUT` or `DELETE /user/starred/{owner}/{repo}`). Add or remove one topic
  of the repository on screen (`PUT /repos/{repo}/topics`, with the topics read again just before, so a change made
  meanwhile by someone else is kept). Change the settings of the repository on screen (`PATCH /repos/{repo}`, with only
  the ones you changed among `description`, `allow_merge_commit`, `allow_squash_merge`, `allow_rebase_merge`,
  `allow_auto_merge`, `allow_update_branch`, `delete_branch_on_merge`, `merge_commit_title` with `merge_commit_message`,
  and `squash_merge_commit_title` with `squash_merge_commit_message`).
- **Pull requests:** open one from a clone's pushed branch (into the fork's parent or the repository itself)
  or between two branches of the same repository on GitHub without a clone, approve, withdraw your review (dismiss your latest approval or change request, and after an approval
  request your own review again), merge with the method you choose (as an admin or a bypass actor when branch protection
  blocks it), merge a stacked pull request with the pull requests below it in its stack, with GitHub's asynchronous
  merge (`PUT /repos/{repo}/pulls/{n}/merge-async`, with the method, `merge_action: default` and the head you saw,
  then `GET .../merge-async/{uuid}` until GitHub says it merged, queued or failed; never the merge call above, and never
  as an admin or with auto-merge, which GitHub does not support for a stack), turn auto-merge on or off, update its branch with its base branch (merge commit or rebase), change its base
  branch to another branch of its repository (`PATCH /repos/{repo}/pulls/{number}` with `base`), delete the
  branch of a merged one with `b` or in the popup right after its merge (never the default branch, a protected one, or one another open pull request uses), mark a draft
  ready or convert to a draft, close without merging, reopen a closed one that was not merged, open a pull request
  that reverts a merged one (GraphQL `revertPullRequest`: a new branch and pull request on GitHub), ask Copilot
  for a review (it uses your Copilot credits), ask users and teams to review it or withdraw their request
  (`POST` or `DELETE /repos/{repo}/pulls/{number}/requested_reviewers` with `reviewers` and `team_reviewers`), re-run a
  check of the head commit, post a review comment on a line or
  a range of its diff, or of one of its commits' (`POST /repos/{repo}/pulls/{number}/comments` with `commit_id`,
  `path`, `line` and `side`, and `start_line` and `start_side` for a range: a single comment, not a review), and edit
  or delete one of your own review comments (`PATCH` or `DELETE /repos/{repo}/pulls/comments/{id}`). Reply in a
  review thread (`POST /repos/{repo}/pulls/{number}/comments/{id}/replies`), resolve or unresolve one (GraphQL
  `resolveReviewThread` and `unresolveReviewThread`), mark a file as viewed or unmark it (GraphQL `markFileAsViewed`
  and `unmarkFileAsViewed`, seen by you only), and submit a review with a summary, an event (comment, approve, request
  changes) and its pending line comments (`POST /repos/{repo}/pulls/{number}/reviews` with `commit_id`, `event`,
  `body` and `comments`). Link an issue it closes by hand, or unlink one linked by hand (GraphQL
  `addCloseIssueReferences` and `removeCloseIssueReferences`).
- **Issues:** create one (from a template or blank), or create one as a sub-issue of the issue on screen, close as
  completed or not planned, close as a duplicate of another issue (GraphQL `closeIssue` with `duplicateIssueId`),
  reopen, pin or unpin, transfer an open issue to another repository (GraphQL `transferIssue`),
  create a branch linked to the issue in its repository or in your fork (GraphQL `createLinkedBranch`; in a fork, when
  GitHub refuses the link, `POST /repos/{fork}/git/refs`; without a fork, `POST /repos/{repo}/forks` first),
  add or remove a parent, a sub-issue or a dependency (blocked by, blocking).
- **[Copilot cloud](#copilot-on-github):** after confirmation, assign an open issue with
  `POST /repos/{repo}/issues/{number}/assignees`. The only assignee sent is `copilot-swe-agent[bot]`.
  The assignment includes the target repository, default branch and any instructions you typed.
  To request changes, confirm an `@copilot` comment on the task's pull request
  (`POST /repos/{repo}/issues/{number}/comments`). gh-luna sends no separate request to start a task.
  To stop a running task, confirm `x` on it: gh-luna cancels its workflow run
  (`POST /repos/{repo}/actions/runs/{id}/cancel`).
  To delete tasks that ended, confirm `Delete` on them (`DELETE /agents/tasks/{id}`, which GitHub does not document).
- **Labels of a repository:** from the label picker, create a label (`POST /repos/{repo}/labels`, with its name only)
  or delete one (`DELETE /repos/{repo}/labels/{name}`, which takes it off every item).
- **Both:** rename, edit the description, change labels, add or remove yourself (`i`, `u`) or the assignees you tick
  among the repository's assignable users (`I`), post
  a comment or a reply, edit one of your own comments (`PATCH /repos/{repo}/issues/comments/{id}`, or
  `/repos/{repo}/pulls/comments/{id}` for a diff comment, `body` only), hide, unhide or delete one comment (only those GitHub lets you), add or remove your own
  reactions on the description or a comment, lock the conversation (with a reason or none) or unlock it, subscribe to
  it or unsubscribe from it (GraphQL `updateSubscription`).
- **Inbox:** mark a notification read, mark it done, unsubscribe from its thread. Opening a notification changes
  nothing.
- **Security alerts on GitHub:** dismiss an open alert with a reason and an optional comment of up to 280 characters
  (`x` in the security popup): a Dependabot alert (`PATCH /repos/{repo}/dependabot/alerts/{number}` with `state`
  `dismissed`, `dismissed_reason` and `dismissed_comment`), a code scanning alert (`PATCH
  /repos/{repo}/code-scanning/alerts/{number}`, the same fields) or a secret scanning alert (`PATCH
  /repos/{repo}/secret-scanning/alerts/{number}?hide_secret=true` with `state` `resolved`, `resolution` and
  `resolution_comment`). Several marked alerts of one kind can be dismissed after one confirmation, with the same
  reason and comment: the same `PATCH` on each, four at a time. Reopen a dismissed Dependabot or code scanning alert, or a resolved secret scanning alert
  (`x` on it, once `c` lists it): `PATCH` on the same paths with `state` `open` only, the secret's with
  `hide_secret=true`. Never a fixed or auto-dismissed alert, which GitHub reopens itself, and never a repository
  security advisory.
- **Watching:** watch a repository (all activity), stop watching it (participating and @mentions) or ignore it, with
  GraphQL `updateSubscription`. GitHub's custom watch is not in its API, so gh-luna never sets it.
- **Actions:** run a workflow that has a `workflow_dispatch` trigger, re-run one finished job (`POST
  /repos/{repo}/actions/jobs/{id}/rerun`), the failed jobs of a finished run (`POST
  /repos/{repo}/actions/runs/{id}/rerun-failed-jobs`) or all its jobs (`POST /repos/{repo}/actions/runs/{id}/rerun`),
  approve a workflow run
  GitHub holds for a maintainer, after a warning that names its author, its fork and any change under `.github/`: `POST
  /repos/{repo}/actions/runs/{id}/approve` for a fork's pull request, the `rerun` call above for one held in the
  repository itself, as Copilot cloud agent's are.
- **Cancel a workflow run:** cancel one queued or running run you confirm
  (`POST /repos/{repo}/actions/runs/{run_id}/cancel`), never a force-cancel.

It never edits another person's comment. The file viewer never writes. `e` hands a file of a clone to your own editor: what it saves is up to you and the editor, not gh-luna.

Its own files are written without a popup, since they change nothing in a repository or on GitHub: the
[saved lists](configuration.md#saved-lists) and the [feed filter](configuration.md#feed-filter).

## Profiles

On the repository list, press `J` for the owner. In the scope dialog (`c`), press Tab for the selected or typed login. Use ↑ and ↓ to move, `r` to refresh, `o` to browse, `O` to copy the URL and Esc to return.

To select an @mention in the comment reader, use `[` and `]` or Tab and Shift+Tab, then Enter, `o` or `O`. Esc restores the reader. Team names, code and agent conversations stay plain.

Press `@` on a description, a comment or a discussion reply, or while reading it in full, to open the profile of its author. Esc returns to the same entry or reader. Bots and deleted accounts have no profile.

`J` on an issue, pull request or open comment lists linked GitHub repositories, Actions runs, files and commits before mentioned users.
A link to a branch, a commit's tree or a folder (`/tree/...`) opens the overview of its repository; `o` opens the exact page on GitHub.
Each row pairs a symbol with its link type, so you can spot a commit (`─●─`) even without colour.
A run or job link opens the run in Luna, even for older runs. Press `Esc` to see the Actions tab and `Esc` again to return to the source.
Press `Enter` in the list or on a selected reader link to view a file or commit diff. Use `o` for the original GitHub URL, including its fragment.
Press `Esc` to return to the same selection and scroll position. Each mentioned user appears once. A lone mention opens directly. In the list use Enter to open a profile or `o` for GitHub.

A profile has a section for the person or organisation, one for repositories (pinned ones first), one for organisations and one for contributions. The highlighted border shows where the cursor is. It starts on the profile itself, where `o` opens its GitHub page. Below 80 columns the organisations come under the repositories.

On profiles, move to a pin, All repositories or an organisation and press Enter. Existing clones open locally. `o` browses the selected entry and `O` copies its URL. Esc retraces up to 16 profile jumps, restoring the previous repository and scope, and reads them again. Going to another screen, such as the dashboard with `d`, forgets the jumps.

The same mention keys work in release notes, alerts and advisories, Markdown files and the README tile. An unquoted annotation like `@Override` can look like a login.

User profiles load a year of visible contributions separately. Weekly bars combine on narrower screens and give way to the total alone below 20 rows. Privacy settings and token access affect the total.

Press `P` on a user or organisation profile to browse GitHub Packages. Each row shows the name, registry type and linked repository (a dash if unavailable). Enter loads the selected package’s versions, publication dates and container tags. The selected version’s full name appears below the list. Press `o` on either screen to open the package on GitHub.

The browser reads up to 1,000 packages per registry and 1,000 versions per package. GitHub can hide packages your login cannot see. An empty list means no visible results. If GitHub refuses a request, the screen shows the error. See [package access](configuration.md#github-packages).

Press `A` on a profile for its public activity in the feed (up to 300 events from the last 30 days). Esc returns to the profile and restores your usual feed.
