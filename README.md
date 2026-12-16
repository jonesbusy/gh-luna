# gh-luna

[![CI](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml/badge.svg)](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A terminal UI for GitHub pull requests and issues. See your own work across every repository, then open a
repository's overview, pull requests, issues, GitHub Actions runs and releases without leaving the terminal. It reads freely and changes GitHub only
when you confirm a change.

```text
 ◆ gh-luna    Dashboard   Repositories                                   v1.2.3
╭ Your pull requests 3 ────────────────────────────────────────────────────────╮
│ › ● #42    Change 42                                 octocat/gh-luna      3h │
│   ● #43    Change 43                                 octocat/gh-luna      3h │
│   ● #5     Change 5                                  octocat/dotfiles     3h │
│                                                                              │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Review requested 0 ──────────────────────────────────────────────────────────╮
│ None                                                                         │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Assigned to you 4 ───────────────────────────────────────────────────────────╮
│   ● #7     Problem 7                                 octocat/dotfiles     1d │
│   ● #8     Problem 8                                 octocat/gh-luna      1d │
│   … 1 more                                                                   │
╰──────────────────────────────────────────────────────────────────────────────╯
  ↑↓  move  space  mark  i  assign me  enter  open  ?  help  q  quit
```

<sup>Excerpt of a dashboard snapshot from the test suite (sample data).</sup>

## Features

- **Dashboard:** your open pull requests, pull requests waiting for your review, and the pull requests and issues
  assigned to you. Each item shows in one tile only, so a review request you assign to yourself with `i` moves to
  Assigned to you, and `u` there takes you off it again. Each row shows the item's labels and its author in their own
  columns.
- **Repository list:** local clones found on disk, merged with every repository your token can reach on GitHub. Choose
  the `local` scope to see the clones only, which asks GitHub for nothing and works without a token. A clone that
  GitHub's list leaves out is asked about once the list is in, and marked `✗ not on GitHub` when GitHub cannot find
  its repository: open it and press `x` to delete the clone.
  Each row marks a private repository with `private`, a fork with `fork` and an archived repository with `archived`, in
  words so they show without colour.
  The groups say where a repository was found (`Cloned locally`, `Personal`, an organisation), so the rows do not.
- **Filter and sort every list:** `/` filters with GitHub-style qualifiers (`label:bug -is:draft`), and `S` sorts by
  date, number, title, author, labels, repository or last push. See [Filtering and sorting](#filtering-and-sorting).
- **Fork and clean up from the list:** `n` forks another owner's repository into your account or one of your
  organisations, chosen in a popup (your account first). It is refused when the destination already has a repository
  of that name or a fork of it. `x` deletes one of your own forks once you type its full name, from the list or from
  the fork's overview; a repository that is not
  a fork, or that someone else owns, is never deleted. Deleting needs the `delete_repo` scope:
  `gh auth refresh -s delete_repo`.
- **Repository screens:** an overview (local clone, branch, fork), the first 30 open pull requests, the first 30
  open issues, the latest GitHub Actions runs and the latest releases (see below). A pull request row shows its labels, author and branch in their own columns, an issue row its labels; the
  Selected tile under the list names every label. `c` on the pull requests tab lists closed and merged ones too, and on the
  issues tab closed issues too (off at first, each tab on its own); `c` again goes back to open ones only. `f` jumps from a fork to its upstream, and `F` from a repository to your fork of it. For a cloned
  repository, the overview also shows a file navigator: the working tree as git lists it (tracked and untracked files,
  without `.git` and what `.gitignore` excludes). Enter on a file shows it, read-only, with syntax colours for common
  languages; files over 1 MB, binary files and files that are not UTF-8 are not shown.
- **Cloning:** `c` clones a repository into the scanned folder, using SSH or HTTPS as most of your clones do. A clone
  already in the scanned folder under the repository's name is found when you open the repository and used as it is,
  even when the scan missed it. When git cannot log in, the error says how to fix it.
- **Git on a clone:** besides `u` (update the branch, or switch to the default branch and update it), `b` picks any
  local or remote branch, filtered as you type, to switch to and update, and `w` resets the branch to its upstream
  (`git reset --hard @{upstream}`): changes to tracked files and unpushed commits are dropped, untracked files stay.
  When the upstream tracks a path that is an untracked or ignored file in the clone, the reset is refused and names
  it, since git would overwrite it. A switch waits until no tracked file is changed; untracked files may stay, and git
  refuses the switch when one is in the way of the branch. `u` on a branch that is already up to date says so as
  information, not as an error.
- **Clones of deleted repositories:** when GitHub answers "not found" for a clone's repository (you deleted the fork,
  for example), the overview says so and `x` offers to delete the clone from the disk. The popup
  lists what is lost (every branch, commit and stash, uncommitted and untracked files, ignored files) and waits until
  you type the repository's full name. Just before deleting, gh-luna asks GitHub again and checks that git cannot reach
  the clone's remote either; any doubt keeps the clone. Only a real clone folder strictly inside the scanned folder is
  deleted: never a link to one, a worktree, a submodule, the scanned folder itself or a clone you started gh-luna in.
  Links inside the clone are removed as links, never followed. The repository list marks these clones
  `✗ not on GitHub`.
- **Saved lists:** pull requests, issues and dashboard searches are kept on disk. A list shows at once when you open
  it, and a saved copy stays on screen, with a notice, when GitHub cannot be reached.
- **Pull request screen:** open a pull request to see its link, its merge status, who approved or asked for
  changes, the checks of its head commit (check runs and commit statuses, failing ones first; the tile shows the
  first five, `C` lists them all), its description, and
  the latest 30 or more conversation comments and the latest 30 diff comments, newest first. The description has its own tile above the comments, with
  its first lines (on a terminal too short for both tiles, it is the first row of the comments). The cursor starts on
  it and moves down into the comments. Enter on it, or on a comment, shows it in full in a popup, wrapped to the terminal, with basic Markdown laid out
  (headings, lists, quotes, code blocks, links as text and address); the arrows scroll it and Esc closes it. From the
  dashboard, Enter opens the pull request directly. The keys that work now are on the status bar; what runs and what
  the last change reported show on one line above it.
- **Comment and reply:** on a pull request or an issue, `c` writes a new comment in its conversation. `R` replies to the
  description or the comment under the cursor (or the one open in full): the reply starts with its first lines quoted
  and a mention of its author, the cursor after it, as GitHub's quote reply does. You, bots and deleted accounts are
  not mentioned. Write Markdown; Enter breaks the line, `Ctrl+S` proposes the comment and a second Enter posts it. A
  comment GitHub refuses comes back with your text, and a posted one shows at the top of the comments. Comments on the
  diff are answered on GitHub, in their thread; gh-luna never edits a comment.
- **Hide or delete a comment:** `H` on a comment (or on the one open in full) opens a popup with what GitHub lets you
  do with it: hide it as spam, abuse, off-topic, outdated, duplicate or resolved, unhide a hidden one, or delete it.
  Hiding is GitHub's own: the comment folds for everyone, and can be shown again. Enter on a row asks in the
  confirmation popup, and a second Enter makes the change. A hidden comment shows why instead of its text, and Enter
  still reads it in full.
- **Copilot review:** `g` on an open pull request opens a popup that says whether Copilot has reviewed it already
  (how many times, and when last), then lists the review efforts: the repository's default, lite, balanced, max or
  adaptive. Each review uses Copilot credits, so Enter on a row only asks in the confirmation popup, which names the
  effort and the earlier reviews, and a second Enter sends the request. GitHub refuses an effort your plan or the
  repository does not allow, and a new request while Copilot is still on the last one. Copilot takes a few minutes:
  `r` shows its review once it is there.
- **Draft or ready:** `t` on an open pull request proposes marking a draft ready for review, or converting a pull
  request back to a draft. Enter in the confirmation popup makes the change.
- **Merge popup:** `m` on a pull request opens a popup with the merges it accepts now, one row per method the
  repository allows: create a merge commit, squash and merge, rebase and merge. Where a required review or check is
  still missing and the repository allows auto-merge, the popup offers auto-merge with each method, so GitHub merges
  once the requirements pass; where auto-merge is on, it offers to turn it off. An admin, or anyone a ruleset lets
  bypass the requirements, is also offered an admin merge past branch protection. The popup names the exact change for the row under the cursor, and Enter confirms
  it. A repository that hides its settings from you (you cannot push to it) gets every method, and GitHub refuses the
  ones it does not allow.
- **Confirmation popup:** every other change (approve, close, assign, rename, labels, description, comment, the overview's
  operations and the bulk changes) asks in a popup that names it exactly. Enter confirms, Esc cancels.
- **Issue screen:** Enter on an issue, in the issues tab or on the dashboard, opens it: its title, its state (open,
  or closed as completed or not planned), author, labels, assignees and link, then its description and the latest 30
  comments, newest first. Enter on a row shows it in full, as on a pull request. `e` and `l` edit the title and the
  labels, and `i` and `u` assign or unassign you, each confirmed with a second Enter. `c` and `R` comment and reply, as on
  a pull request.
- **Every check, and the log of a job:** `C` on a pull request lists every check of its head commit (up to a thousand
  check runs and a thousand commit statuses), failing ones first, with what each reported and how long it ran. Enter on
  a GitHub Actions check shows the log of its job; Enter on a check of another app (Jenkins, CircleCI, …) opens it in
  the browser.
- **Actions tab:** the fourth repository tab (`4`) lists the latest 30 workflow runs, newest first: outcome, workflow,
  title, branch and age, and the selected run in full underneath (event, actor, length, attempt). The runs are read the
  first time you open the tab, and again with `r`. `w` lists the repository's workflows (a disabled one says why) to
  show the runs of one only; Esc shows every workflow again. `/` filters the runs and `S` sorts them (see
  [Filtering and sorting](#filtering-and-sorting)). Enter on a run lists its jobs, the cursor on the first one that
  failed, with the steps of the job under the cursor.
- **Run a workflow:** `t` on the actions tab runs a workflow by hand: the chosen one, or the workflow of the run under
  the cursor (`t` in the `w` popup runs the one under its cursor). Only a workflow with a `workflow_dispatch` trigger
  can be run; for another, the popup says so. Its file is read for the trigger's inputs, and a form asks for the
  branch (the default branch to start with) and each input, filled with its default. Text inputs are typed; a choice
  or a boolean changes with `←` `→` or space. `Tab`, `↑` `↓` move between the fields, `Ctrl+S` (or `Enter` on the
  last field) proposes the run, naming the branch and the inputs, and `Enter` starts it. A required input left empty,
  or a number input that is not a number, keeps the run from being proposed. The runs are read again a few seconds
  later, once GitHub has started it.
- **Job logs:** Enter on a job, in a run or among a pull request's checks, shows its log, opened at its first error.
  Timestamps and terminal colours are removed, a group (usually a step) starts with `▸`, an error with `✗` and a
  warning with `!`. `←` `→` jump between groups, and `o` opens the job on GitHub. GitHub serves a log once the job has
  finished, and keeps it for a limited time; a very long log keeps its last 50,000 lines. gh-luna only reads: it never
  re-runs or cancels a workflow.
- **Releases tab:** the fifth repository tab (`5`) lists the latest 30 releases, newest first: tag, name, whether it is
  the latest release (`✓`), a pre-release (`!`) or a draft (`–`), and its age, with the selected release in full
  underneath (author, number of files, downloads). Drafts show only to users who can push. The releases are read the
  first time you open the tab, and again with `r`. `/` filters them and `S` sorts them (see
  [Filtering and sorting](#filtering-and-sorting)). Enter on a release shows its notes, then its files (name, size,
  downloads) and the source code archives, with the link of the chosen file underneath. `↑` `↓` scroll the notes, and
  `Tab` moves them to the files to choose one. The releases tab only reads: it never creates, edits or deletes a
  release.
- **Copy a download link:** `y` copies the link of the file chosen in a release, or on the releases tab the link of the
  release under the cursor. gh-luna uses the system's clipboard command (`pbcopy`, `clip`, `clip.exe` under WSL,
  `wl-copy`, `xclip` or `xsel`). Without one, or over SSH, it asks the terminal to copy the link (OSC 52): most
  terminals do, some only once allowed in their settings, and inside tmux `set-clipboard on` or `allow-passthrough on`
  is needed. The line under the release says which way the link went.
- **Diff:** `v` on a pull request shows the files it changes: an index of the files with their added and removed line
  counts, then the patch of each file, with every line marked `+` or `-`. `←` `→` jump between files, and `o` opens the
  files tab on GitHub. It shows the first 100 files; a binary file, or one too large for GitHub to send, says so.
- **Edit the title, the description and the labels:** `e` edits the title of a pull request or an issue in place, `e`
  in the popup that shows its description edits the description, and `l` ticks and unticks its labels among the first
  100 of the repository. In the description editor, Enter breaks the line and `Ctrl+S` finishes. Enter turns the edit into a proposal that names the change, and a
  second Enter sends it. A label change adds and removes only the labels you changed, so a label someone else added
  meanwhile stays.
- **New issue from a template:** `n` on the issues tab lists the repository's issue templates (issue forms and
  Markdown templates in `.github/ISSUE_TEMPLATE`, or the owner's `.github` repository when it has none), then the
  blank issue when the repository allows one, then its contact links. The chosen template fills the title and the
  description: an issue form becomes the Markdown GitHub writes from it, one `###` heading per field, and what the form
  shows around a field (its description, placeholder, options, whether it is required) goes in HTML comments that GitHub
  does not show. `Tab` moves between the title and the description, `Ctrl+S` finishes, and Enter on the proposal creates
  the issue with the template's labels, assignees and type, then opens it.
- **Close issues:** `x` closes an issue as completed, and `x` again on the proposal switches to not planned (and back),
  as GitHub offers. It works on the issue's screen, on the issues tab, or on the dashboard, for the marked items or the
  one under the cursor.
- **Bulk approve, merge and close:** on the dashboard or the repository pull requests tab, mark pull requests with `space`, then approve, merge or close
  all of them at once. Each one is read again and checked before its change, five at a time, and a merge is never an admin merge.
  Each merges with a merge commit where its repository allows one, otherwise squashed or rebased.
  On the issues tab, mark issues with `space`, then close them (as completed or not planned) or assign them. Each tab
  acts on its own marks.
- **Bulk labels:** `l` on the dashboard or on the pull requests and issues tabs opens the label picker for the marked
  items (or the one under the cursor), all of one repository. The labels every item has start ticked, and a label only
  some have shows how many (`2/5`). Each item then ends with exactly the ticked labels: it gets the ticked ones it lacks
  and loses the unticked ones it has. The proposal names each label added or removed and how many items it changes;
  Enter sends it, as adds and removes per item, so a label added on GitHub since the list was read stays.
- **Assign and unassign yourself:** `i` adds you to the assignees and `u` removes you, on a pull request or an issue,
  or on the dashboard and the pull requests and issues tabs for the marked items or the one under the cursor. Other
  assignees are never changed.
- **Confirmed actions only:** clone a repository, update a branch without merge commits, switch a clone to another
  branch, reset a clone to its upstream, delete the clone of a repository GitHub no longer has, sync a fork, fork a
  repository, delete one of your own forks, approve a pull request, merge one with the method you choose (as an
  admin or a bypass actor when branch protection blocks it), turn auto-merge on or off, mark a draft ready for review or convert one to a draft, close one without merging, create an issue, close an issue as completed or not planned, rename a pull request or an issue, edit its
  description, change its labels, add or remove yourself as an assignee of a pull request or an issue, post a comment
  in its conversation, hide, unhide or delete a comment, or ask Copilot to review a pull request. Each runs after you
  confirm it.
- **Runs anywhere:** a native executable for Linux, macOS and Windows, or a runner JAR. Colours follow the terminal,
  `GH_LUNA_THEME` picks a palette, and `NO_COLOR` gives a monochrome screen.

> [!IMPORTANT]
> gh-luna only writes what you confirm: clone, update a branch, switch a clone to another branch, reset a clone to its
> upstream (dropping local changes to tracked files and unpushed commits), delete from the disk the clone of a
> repository GitHub no longer has (only once you type its name), sync a fork, fork a repository into your
> account or one of your organisations, delete one of your own forks (never a repository that is not a fork, and only
> once you type its name), approve a pull request, merge a
> pull request, turn auto-merge on or off for a pull request, mark a draft pull request ready for review or convert one back to a draft, close a pull request without merging it, create an issue (from a template or blank), close an issue as completed or as not planned, rename or edit the description of
> a pull request or an issue, add or remove labels on a pull request or an issue, add or remove yourself (only
> yourself) as an assignee of a pull request or an issue, post a comment (or a reply that quotes one) in the
> conversation of a pull request or an issue, hide, unhide or delete one comment (only those GitHub lets you), run a
> workflow that has a `workflow_dispatch` trigger, and ask
> Copilot to review a pull request at the effort you choose (it uses your Copilot credits). The file viewer never writes. Approvals, merges, closes, assignments and label changes can also be done in bulk for the items you marked on
> the dashboard or on a repository's pull requests and issues tabs, and so can label changes, on items of one repository. A bulk merge never goes past branch protection; admin merge is the same merge, which GitHub accepts
> only from an admin or a ruleset bypass actor, and it stays on the pull request screen. It never edits a comment, comments on the
> diff, reopens or re-runs anything.

## Install

**Homebrew** (macOS and Linux):

```sh
brew install jonesbusy/tap/gh-luna
```

**Nix** (flake):

```sh
nix run github:jonesbusy/gh-luna
```

**Release archives:** download the zip for your platform from the
[latest release](https://github.com/jonesbusy/gh-luna/releases/latest), unzip it, and run `bin/gh-luna`
(`bin/gh-luna.exe` on Windows). The runner JAR, `gh-luna-X.Y.Z.jar`, needs Java 25.

## Quick start

```sh
gh auth login              # or: export GH_TOKEN=<token>
gh-luna                    # inside a clone: that repository; elsewhere: the dashboard
```

## Usage

| Command | What it does |
| --- | --- |
| `gh-luna` | Start the TUI: the repository inside a clone, the dashboard elsewhere |
| `gh-luna --pick` | Start on the repository list, even inside a clone |
| `gh-luna --root ~/git` | Scan this folder for clones (default: the current folder) |
| `gh-luna --repo owner/name` | Open one repository |
| `gh-luna whoami` | Print your GitHub login as plain text (exit code 1 when no token works) |
| `gh-luna smoke` | Render the first screen offline, for CI (no terminal, network or token needed) |
| `gh-luna --version` | Print the version |

Without a terminal (pipes, CI), `gh-luna` prints a hint and exits with code 2.

### Authentication

gh-luna reads a token from `GH_TOKEN`, then from `gh auth token` (the GitHub CLI login). Without a token, the
repository list shows local clones only.

With a fine-grained token, the releases tab needs the repository permission `Contents: Read-only`, the actions tab and
the job logs need `Actions: Read-only`, and
running a workflow needs `Actions: Read and write` (and `Contents: Read-only`, to read the workflow file). A classic
token needs the `workflow` scope to run a workflow.

> [!WARNING]
> Both sources give the token's full access, not read-only access. The GitHub CLI login grants `repo` by default,
> which includes write access to every private repository you can reach. gh-luna never prints the token.

### Saved lists

gh-luna keeps each list it reads (the pull requests and issues of a repository, and the dashboard searches) in one
file, in these folders:

- Linux: `$XDG_CACHE_HOME/gh-luna`, or `~/.cache/gh-luna` when `XDG_CACHE_HOME` is not set
- macOS: `~/Library/Caches/gh-luna`
- Windows: `%LOCALAPPDATA%\gh-luna\cache`

Each signed-in account has its own folder, named after a hash of the token. The token itself is never saved. On Linux
and macOS each account folder is readable by you only. The files hold the titles and authors of the items you saw, so delete
the folder to clear them.

When you open a list, the saved copy shows first and GitHub's answer replaces it. Pressing `r` on the dashboard keeps what is on screen until GitHub answers, so a pull request you merged does not come back from the saved copy. The three dashboard searches run side by side. GitHub confirms an unchanged pull
request or issue list without counting it against your rate limit. Dashboard searches have no such confirmation, so
gh-luna reuses a search for five minutes after reading it, and asks again when you start it or press `r`. The search
limit is 30 requests a minute. If GitHub cannot answer, the saved copy stays on
screen with a notice that gives the time it was saved and the reason.

### Stale items

A pull request or issue is stale when nobody updated it in the month before its list was read. Each dashboard tile,
and the pull requests and issues tabs of a repository, hide stale items at first. The tile title counts them, for
example `3 · 2 stale hidden`, and `h` shows or hides them for that tile or tab. Staleness is measured from the moment
the list was read, so rows do not move while you look at them; `r` reads the list again.

### Filtering and sorting

`/` takes a filter in the manner of GitHub's search box. Each word must appear somewhere in the item, `-` in front of
a word or qualifier excludes what it matches, and double quotes keep spaces together (`label:"good first issue"`). A
qualifier gh-luna does not know is matched as plain text. While you type, the filter line lists the qualifiers the list knows,
and narrows them to the ones the word you are typing could become (`is:` shows `is:fork is:archived …`). `Tab`
completes the word as far as those qualifiers agree (`is:f` becomes `is:fork`). A qualifier with no value yet, such as
`label:` half typed, is left out, so the list does not empty while you type.

| List | Qualifiers |
| --- | --- |
| Dashboard tiles, pull requests and issues tabs | `label:`, `author:`, `repo:`, `branch:`, `no:label`, `is:pr`, `is:issue`, `is:open`, `is:closed`, `is:merged`, `is:draft`, `is:stale` |
| Repository list | `owner:`, `is:fork`, `is:archived`, `is:private`, `is:public`, `is:cloned`, `is:gone` |
| Actions tab | `workflow:`, `branch:`, `event:`, `actor:`, `is:failing`, `is:pending`, `is:passing`, `is:neutral` |
| Releases tab | `tag:`, `author:`, `is:latest`, `is:prerelease`, `is:draft`, `is:release` (neither a draft nor a pre-release) |

For example, `-is:draft label:bug` keeps the pull requests and issues labelled bug that are not drafts.

`S` opens a popup with the orders of the list, the cursor on the current one: `↑` `↓` choose, `Enter` sorts and `Esc`
closes it unchanged. The tile title names an order other than the default, for example `5 · by title`. The cursor stays
on the item it was on. Pull requests and issues sort by most recently updated (GitHub's order, the default), least recently updated,
number (newest first), title, author, and labels (unlabelled items last). On the dashboard, a last order groups the
items by repository. In the default order, a repository's open pinned issues come first in its issues tab, as on
GitHub, even when they were not updated recently. The repository list sorts each group by name (the default) or by most recent push; local clones
stay on top. The runs of the actions tab sort newest first (the default), oldest first, failing first, by workflow, by
branch, or longest first. The releases sort newest first (the default), oldest first, by tag, or most downloaded first.

### Pull request screen

The pull request, its reviews, its comments and its checks are read side by side, and each tile fills in as its answer
arrives: a slow check list does not hold back the rest. The checks wait only for the pull request itself, since they
need its head commit. The screen shows the pull request's labels, and its description comes with the pull request
itself. The diff is read only when you open it with `v`, each time you open it. A change reads again only what it
changed: the assignees after an assignment, the reviews after an approval, the pull request and the lists after a
rename or a label change, the pull request after auto-merge is turned on or off, and the pull request lists after a
merge or a close. The repository's merge settings (which methods it allows, and whether it allows auto-merge) are read
with the pull request itself, for the merge popup.
While a part is read again, the previous answer stays on screen and its tile is marked `⋯`.

### Colours

`GH_LUNA_THEME` picks the palette: `luna` (the default), `dracula`, `catppuccin` (Mocha), `njord`, `carbonfox`, or
`classic`, the colours of the first releases. An unknown name keeps the default.

```shell
GH_LUNA_THEME=dracula gh-luna
```

Labels keep the colours they have on GitHub, lightened when one is too dark to read on a dark screen. Branch and
repository names have a colour of their own, and statuses are green, yellow or red by what they mean. In the lists,
the last activity is green within a week, yellow within a month, and red after (items idle for a month are hidden until
`h` shows them). On the repository list, `private`, `fork` and `archived` have their own colours. In the file tree,
folders stand out from files, and dotfiles step back.

A terminal with `COLORTERM=truecolor` shows the palette as it is, one with 256 colours its nearest match, and others
the 16 ANSI colours. `NO_COLOR` gives a monochrome screen, where every status still carries a symbol. All palettes are
made for a dark background.

### Requirements

- Java 25 for the runner JAR. The native executable has no dependencies.
- `git` on the `PATH`, to read the remotes of local clones.
- A UTF-8 terminal of at least 60×16. The layout is designed for 80×24, and from 100 columns the overview places its
  tiles side by side.

## Keys

| Key | Action |
| --- | --- |
| `↑` `↓`, `j` `k` | Move the selection (on the dashboard, inside the focused tile; on a pull request or an issue, through its description and comments; on the overview of a clone, through its files) |
| `PgUp` `PgDn` | Move a page. On the dashboard, switch focus to the previous or next tile |
| `Home` `End` | First or last row |
| `Tab` `Shift+Tab` | Next or previous tab. On a pull request, leave it for the repository tabs. While a filter is typed, `Tab` completes a qualifier; in the new issue editor, it moves between the title and the description |
| `1` `2` `3` `4` `5` | Repository overview, pull requests, issues, actions, releases |
| `d` | Dashboard |
| `p` | Repository list |
| `Enter` | Open the item or repository, or confirm a proposal. On a pull request or an issue without a proposal, show the description or the comment under the cursor in full (`↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll it; `R` replies to it, `c` comments, `H` hides or deletes it; `Esc` or `Enter` closes it). On the overview of a clone, open or close the folder under the cursor, or show the file under it (`↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll; `←` `→` shift long lines; `Esc` closes). On the actions tab, list the jobs of the run under the cursor; on a job, show its log. On the releases tab, show the release's notes and files (`↑` `↓` scroll the notes, `Tab` moves them to the files and back, `y` copies the chosen file's link, `o` opens the release on GitHub, `Esc` closes). It never starts an operation by itself |
| `space` | Dashboard: mark or unmark the pull request or issue under the cursor, for a bulk change. Repository pull requests or issues tab: the same for the item under the cursor. Each tab acts on its own marks |
| `i` | Pull request or issue: propose assigning it to you. Dashboard, or the repository pull requests or issues tab: the same for the marked items, or the one under the cursor. `Enter` sends it |
| `a` | Pull request: propose an approval. Dashboard or repository pull requests tab: propose approving the marked pull requests. `Enter` sends it |
| `x` | Pull request: propose closing it without merging. Issue: propose closing it as completed. Pull requests and issues tabs: the same for the marked items, or the one under the cursor. Dashboard: propose closing the marked pull requests and issues, or the item under the cursor. On a proposed close that names an issue, `x` again switches between completed and not planned (pull requests still close without merging). Repository list or overview of one of your own forks: delete the fork on GitHub, once you type its full name; the overview then shows it gone. Overview of a clone whose repository GitHub no longer has: delete the clone from the disk, once you type the repository's full name. `Enter` sends it |
| `w` | Overview of a clone: propose resetting the branch to its upstream, naming what it drops. `Enter` sends it. Actions tab: choose the workflow whose runs are listed (`↑` `↓` choose, `Enter` shows its runs, `o` opens it on GitHub, `Esc` closes); `Esc` on the tab shows every workflow again |
| `C` | Pull request: list every check of its head commit. `↑` `↓` choose; `Enter` shows the log of a GitHub Actions job, or opens another app's check in the browser; `o` opens the check on GitHub; `r` reads the checks again; `Esc` closes it. Nothing changes on GitHub |
| `b` | Overview of a clone: pick a branch to switch to (type to filter, `↑` `↓` choose, `Enter` proposes the switch and its update, `Esc` clears the filter, then closes). Refused while a tracked file is changed; git also refuses when an untracked file is in the way |
| `m` | Pull request: open the merge popup. `↑` `↓` choose a merge commit, squash or rebase, auto-merge with one of them, an admin merge, or turning auto-merge off; `Enter` sends the row under the cursor; `Esc` closes it. Dashboard or repository pull requests tab: propose merging the marked pull requests (never an admin merge), each with a merge commit where its repository allows one, otherwise squashed or rebased. `Enter` sends it |
| `t` | Open pull request: propose marking the draft ready for review, or converting it to a draft. `Enter` sends it. Actions tab, or the workflow popup: run a workflow by hand (see [Run a workflow](#features)): a form asks for the branch and the inputs, `Ctrl+S` proposes the run, `Enter` starts it |
| `g` | Open pull request: open the Copilot popup, which says how often Copilot has reviewed it. `↑` `↓` choose the effort (default, lite, balanced, max or adaptive); `Enter` proposes the review, naming the effort and that it uses Copilot credits, and a second `Enter` asks Copilot; `Esc` on the proposal goes back to the popup |
| `v` | Pull request: show the diff (`↑` `↓`, `PgUp` `PgDn`, `Home` `End` scroll it; `←` `→` jump to the previous or next file; `o` opens the files tab on GitHub; `Esc` closes it). Nothing changes on GitHub |
| `e` | Pull request or issue: edit its title. In the popup that shows the description: edit the description (`Enter` breaks the line, `Ctrl+S` proposes it, `Esc` asks once before dropping your edits). Letters are text while the editor is open: `←` `→`, `Home` `End` move, `Backspace` and `Delete` erase, `Esc` cancels. `Enter` proposes the new title, and `Enter` again sends it; `Esc` on the proposal goes back to the editor |
| `l` | Pull request or issue: edit its labels. `↑` `↓` choose a label, `space` ticks or unticks it, `Esc` cancels. `Enter` proposes adding and removing the labels you changed, and `Enter` again sends it. Dashboard, or the repository pull requests or issues tab: the same picker for the marked items (of one repository), or the one under the cursor; each ends with exactly the ticked labels. `Esc` on the proposal goes back to the picker |
| `←` `→` | Repository list: fold or unfold the group under the cursor. Overview of a clone: close or open the folder under the cursor (`←` on a file goes to its folder, `→` on an open folder goes into it) |
| `/` | Filter the list on screen. Each word must match, and qualifiers narrow on one field (see [Filtering and sorting](#filtering-and-sorting)). Repository list: by name. Dashboard tile, or the pull requests and issues tabs: by title, number, repository, author, label or branch. Actions tab: by title, workflow, branch, event, actor, run number or state. Releases tab: by tag, name, author or kind. `PgUp` `PgDn` `Home` `End` move the list while you type; `Enter` opens and ends typing, as does moving to another dashboard tile; `Esc` clears |
| `S` | Sort the list on screen: a popup lists the orders, `↑` `↓` choose, `Enter` sorts, `Esc` closes (see [Filtering and sorting](#filtering-and-sorting)). Each dashboard tile and repository tab keeps its own order |
| `h` | Dashboard tile, or the pull requests and issues tabs: show or hide stale items (see [Stale items](#stale-items)) |
| `H` | Pull request or issue: on the comment under the cursor, open the comment popup: hide it as spam, abuse, off-topic, outdated, duplicate or resolved, unhide it, or delete it, as far as GitHub lets you. `Enter` on a row proposes it and a second `Enter` makes the change. Elsewhere, `H` does what `h` does |
| `c` | Pull request or issue: write a new comment (Markdown; `Enter` breaks the line, `Ctrl+S` proposes it, `Esc` asks once before dropping your text). `Enter` again posts it. Repository list: change scope (`local` shows the clones on disk only, without asking GitHub). Overview of a repository not yet cloned: propose the clone into the scanned folder, over SSH or HTTPS as most of your clones are (with none, as `gh config get git_protocol` says). A folder of that name that is already a clone of the repository is used as it is; any other folder in the way is left alone. Pull requests tab: list closed and merged pull requests too, or open ones only again. Issues tab: list closed issues too, or open ones only again |
| `u` | Overview: propose a branch update (pull, or switch to the default branch and pull). Pull request, issue, dashboard, and the repository pull requests and issues tabs: propose removing you from the assignees, as `i` does; other assignees stay. `Enter` sends it |
| `s` | Overview of a fork: propose syncing the fork's default branch from upstream on GitHub |
| `f` | Repository list or overview of a fork: open the upstream repository. When the parent and the source of the fork network differ, a popup lets you pick one. Read-only |
| `n` | Issues tab: write a new issue. A popup lists the repository's issue templates, then the blank issue and the contact links; `↑` `↓` choose, `Enter` starts from a template (or opens a contact link in the browser), `Esc` cancels. The editor holds the title and the description: `Tab` moves between them, `Enter` on the title goes to the description, `Ctrl+S` proposes the issue, `Esc` asks once before dropping your text and goes back to the templates. `Enter` creates it, and it opens. Repository list, on another owner's repository: fork it. A popup lists your account first, then your organisations; `↑` `↓` choose, `Enter` forks, `Esc` cancels. Refused when the destination already has a repository of that name or a fork of it. The list is read again after |
| `F` | Repository list or overview: open your fork of the repository. gh-luna looks up your fork under your login, then the first 300 forks GitHub lists, and keeps yours and the ones cloned under the folder. One opens at once, with its local clone when there is one; several go to a popup, yours first. Read-only |
| `o` | Open the selected pull request, issue, workflow run or release on GitHub in your browser (on a pull request or an issue, that one; in a run, the job under the cursor; in a log, its job). Nothing changes on GitHub |
| `y` | Releases tab: copy the link of the release under the cursor. In a release: copy the download link of the chosen file (see [Copy a download link](#features)). Nothing changes on GitHub |
| `R` | Pull request or issue: reply to the description or the comment under the cursor, quoting it and mentioning its author, in the same editor as `c`. A comment on the diff is answered on GitHub. Elsewhere, `R` refreshes as `r` does |
| `r` | Refresh the current screen. On a pull request or an issue, only that one is read again. The right of the status bar shows `⋯ refreshing` until every part has answered, then the time of the read (`✓ 13:04`), or `✗ not updated` when GitHub could not answer. While a refresh runs, `r` does nothing |
| `?` | Show or hide help |
| `Esc` | Close help or the comment popup, clear a filter, a proposal or the marks, or go back (from a pull request or an issue, back to its tab, or to the dashboard when it was opened there) |
| `q`, `Ctrl+C` | Quit |

### Mouse

The mouse works too, as a shortcut for the keys above:

| Mouse | Action |
| --- | --- |
| Click a tab | Switch to it, as `Tab` or `1` to `5` would |
| Click a row | Select it and open it, as `Enter` would. A click never confirms a proposal: that still needs `Enter` |
| Click a link | Open it in your browser, as `o` would |
| Wheel | Move the selection, as `↑` `↓` would |

Clicks do nothing while the help or a dialog is open. gh-luna captures the mouse, so the terminal's own text selection
needs a modifier: usually `Shift` while dragging (`Option` on macOS Terminal and iTerm2). Terminals without mouse
reporting simply send no mouse events, and the keys keep working.

The terminal, mouse capture included, is restored on every exit, including errors and `SIGTERM`. If a crash ever leaves it broken, run `reset`.

## Building from source

```sh
./mvnw verify                 # unit tests, formatting check, integration tests on the runner JAR
./mvnw verify -Dnative        # native executable
./mvnw spotless:apply         # format Java and pom.xml
prek run --all-files          # every pre-commit hook, the same ones CI runs
```

Outputs go to `target/`: `gh-luna-<version>.jar`, and `gh-luna-<version>` with `-Dnative`.

> [!NOTE]
> The native build needs GraalVM or Mandrel 25, with `GRAALVM_HOME` pointing at it.

## Development

| Package | Role |
| --- | --- |
| `auth` | Token lookup from `GH_TOKEN` and `gh auth token` |
| `github` | Read-only GitHub calls |
| `repo` | Remotes, the clone scan and the repository catalog |
| `git` | Local git status |
| `tui` | State, key map, pure views and the application loop |
| `cli` | picocli commands |

The TUI tests run headless. To update the golden frames after a deliberate change, run
`./mvnw test -Dgolden.update=true` and review the diff.

Releases: [Release Drafter](.github/workflows/release-drafter.yml) keeps a draft for the next version on `main`.
Push a bare `X.Y.Z` tag (no `v` prefix). [`release.yml`](.github/workflows/release.yml) builds the native executables
and the JAR, attaches them with `SHA256SUMS`, and publishes the release. JReleaser then updates the Homebrew formula.

For coding agents and contributors, see [AGENTS.md](AGENTS.md). The decision record on authentication is in
[auth and feature gaps](docs/research/auth-and-feature-gaps.md).
