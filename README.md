<div align="center">

# 🌙 gh-luna

**Your GitHub pull requests, issues, Actions and releases, in one terminal UI.**

[![CI](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml/badge.svg)](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/jonesbusy/gh-luna)](https://github.com/jonesbusy/gh-luna/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[Features](#features) · [Install](#install) · [Quick start](#quick-start) · [Docs](#documentation)

</div>

![gh-luna demo: merge a pull request, read a job log, open an issue, hand it to a coding agent, then follow three agents](docs/demo/gh-luna.gif)

gh-luna shows your own work across every repository, then lets you dive into any repository's pull requests, issues,
workflow runs and releases without leaving the terminal. It reads freely and changes something only after you
confirm it.

## Features

- **Dashboard:** your pull requests, review requests, everything assigned to you, and the open pull requests you
  already reviewed, in one screen. Each open pull request shows its checks (`✓ 4/4`, `✗ 3/4`, `⋯` while they run) and
  whether it is approved, has changes requested or still awaits approval, here and on a repository's pull requests tab.
  `c` narrows it all to one organisation or user, on top of the filter of each tile.
- **[Search](docs/features.md#search)** finds issues and pull requests across repositories. Try `is:pr author:@me` or
  add `repo:owner/name` to limit the search to one repository.
- **Inbox:** your GitHub notifications, the read ones dimmed. Open a thread on its screen, mark it read or done, or unsubscribe from it, one at a time or all at once (`Ctrl+A`).
- **Feed:** what the people and repositories you follow did (`F` on the dashboard), newest first, with repeated pushes, reviews
  and stars on one row. Enter opens the pull request, issue, release, commits or repository an event is about. It is read
  again at GitHub's poll interval while it is on screen, and marks the events that are new since. `/` filters it by
  event type, repository and actor (`-type:star -type:fork`), and the filter is kept for the next run. `c` switches to
  your own activity or to one of your organisations' (private events included), and `A` on a repository's overview
  shows its feed.
- **Notifications:** `W` watches a repository as GitHub's watch menu does (participating and @mentions, all activity,
  or ignore), and subscribes to a pull request or an issue, or unsubscribes from it.
- **Security alerts:** `$` on any repository tab lists its open Dependabot alerts, worst first, with the package,
  ecosystem, manifest and summary. Enter reads one in full (the advisory, its GHSA and CVE identifiers, the vulnerable
  and patched versions, its CVSS score) and opens the pull request that fixes it. `Tab` shows the code scanning alerts
  (the rule, the tool, the file and line): Enter reads one with its rule's help, its CWEs and where it was last found,
  and Enter there opens the file at its lines. The secret scanning tab lists the leaked secrets, generic ones too (the kind of secret,
  its provider, whether it still works, a push protection bypass, a public leak) and where each was found: Enter opens
  the file at that line, or the issue or comment on GitHub. The secret itself is never shown. The advisories tab lists
  the repository's own security advisories in every state (triage, draft, published, closed), for its admins and
  security managers, with who reported each (a credited reporter or finder, or the author of a private report):
  Enter reads one with its description, CVSS score, CWEs, vulnerable and patched packages and credits. `/` filters each
  kind with its own qualifiers (`severity:`, `package:`, `has:fix`, `rule:`, `validity:`, `state:`…) and `S` sorts it
  (newest, package, rule, provider…); `c` lists the dismissed, fixed and resolved alerts too. `x` dismisses an open
  alert (or every alert marked with `space` or `Ctrl+A`) with GitHub's reason for its kind and an optional comment, or
  reopens a dismissed or resolved one, each after a
  confirmation that names it; the only changes the popup makes.
- **Repositories:** local clones merged with every repository your token can reach. Clone, add a fork to an existing upstream checkout, repair a default branch that pulls from nowhere, update, switch branch,
  fork and sync, with a file viewer that hands a file to your editor (`e`) and the diff of your local changes (`v`).
  Read the commit history of any branch on GitHub (`l`, then `b` to pick the branch, with how far each is ahead of and
  behind the default branch), cloned or not, with its tags and a graph of its branches and merges (`g` hides it), searched by message or tag (`/`), or, in a
  clone, of every branch and tag git has (`Tab`, offline too), and compare two branches or tags there (`c`): the commits one has that the
  other lacks, and the diff of the whole range. Every list of commits read from GitHub shows each commit's checks as
  GitHub does (`✓ 4/4`, `✗ 3/4`, `⋯` while they run). Clone history flags unsigned unpushed commits with `!`.
  The history counts each commit's comments; its diff shows them, each
  under its line, `c` comments on the commit or on the line under the cursor, and `e` and `Delete` edit or delete your
  own. A commit opens under its whole message, its author, committer and co-authors, its parents, its signature, its
  checks and the pull requests that contain it; `y` copies its full hash. The overview shows the README beside the files, from the clone's disk or,
  without a clone, straight from GitHub, where you can also browse a branch's files; `R` moves the keys to it to scroll
  it. Any Markdown file opens laid out, GitHub's alerts (`> [!NOTE]` and the rest), `<details>` blocks, HTML lists, links and `<pre>` code, tables (Markdown or HTML, as All Contributors writes them) and centred `<p align="center">` headers included, its deleted text struck through, its emoji shortcodes (`:tada:`) as emoji, its fenced code under the name of its language and in colour,
  like its `diff` blocks, its badges as chips (a GitHub Actions one with its status) and its links selectable with `]` and `[`. Blame any file (`b` in
  the file viewer) and jump from a line to its commit. Find a file by name (`/`), cloned or not, search the text of a
  clone's files (`g`) and open the file at a match, or at a line of the local diff (Enter).
  See how many commits, contributors, branches and tags a repository has, and since when (`i`), cloned or not, and the
  git config that applies in a clone, its secrets masked (`Tab`). See its commits over time and its top committers (`I`),
  over the last week, month or year, or the whole history.
  In commit history, press `b` to see which branches have classic protection and inspect the selected rule.
  Discard changes to a file or folder with `Delete` after reviewing the list.
  Amend the last commit with `C` and review the commits a push with lease (`P`) would replace.
  Create a branch, commit the files you mark, push, and open a pull request from it. Without a clone, press `n` on the
  pull requests tab to choose the head and base branches on GitHub. List the tags (`T`), create one
  on any commit and push it, or straight on GitHub without a clone, so a release can follow, or delete tags locally, on the remote, or both. See the repository's description, licence, website, topics and stars on the overview, with a graph of its commits per week over the last year, its top committers and how you watch it, add or remove a topic (`L`), change its description and merge settings (`,`), and star or unstar the
  repository (`*`). List the repositories you starred with the `starred` scope (`c` in the list), and unstar up to
  20 of them at once (`space` marks, `*` unstars). Clean up branches, several at
  once, here and on the remote, filtered by remote, gone or the state of their pull request (`is:gone`, `-remote:upstream`, `pr:merged`), see whether each one's pull request was merged, mark them all at once (`Ctrl+A`), update the default branch without leaving yours, or pull your own. Stash and unstash
  changes (`z`), list, add, rename and remove remotes and block pushes to one (`E`), pick the remote a push goes to, and list,
  add, open and remove worktrees, several at once (`Y`). Fork a repository from the list or its overview (`n`), and pick any of its forks in a popup (`F`, yours and your organisations' first). From the list, sync forks, delete your forks or the clones of
  repositories GitHub no longer has, archive, change visibility, star or unstar, on one repository or up to 20 marked
  ones.
- **Pull requests:** the author's association with the repository (first-time contributor, member, ...), reviews and who is asked for one, checks, diff (with the files in conflict with the base branch, and a cursor that opens a line or a range on GitHub with `o`, review threads under their lines, `c` to post a review comment on a line or a range, or `e` and `Delete` on your own, `R` to reply in a thread, `x` to resolve it, `a` to ask a coding agent about it in a clone, and `v` to mark a file as viewed), commits (each with its own diff and whether GitHub verifies its signature), comments (`e` edits your own), and the issues they close (`K` links or unlinks one by hand, as GitHub's Development sidebar does). Write a review (`w`: comment, approve or request changes, with a summary and the line comments kept for it), approve (or withdraw your approval or change request), merge (with auto-merge),
  find assignees (`I`) and reviewers (`Q`) by login with `/` and GitHub suggestions, ask users and teams to review or withdraw a request, check it out in your clone, from a fork too (`s`), update the branch (merge commit or rebase), move it onto another base branch (`B`), delete it once merged (a popup offers it right after the merge, with the pull request's agent sessions), remove its worktree (`Y`), revert it once merged, toggle draft, close or reopen, re-run a flaky check, or ask Copilot
  for a review.
- **Stacked pull requests:** a pull request in a GitHub stack shows its place in the lists (`⧉ 3/5`), and its stack
  and base under the list (`stack #397 · 3 of 5 · into main`); `/is:stacked` lists only those. `S` on one shows its
  stack from the top to the bottom, says when it needs a rebase, and opens any of its pull requests; `[` and `]` go to
  the one below or above. `m` merges it with the pull requests below it, through GitHub's asynchronous merge, after a
  question that names them all, and follows the merge while you keep working. `K` on the pull requests tab lists the
  repository's stacks.
- **Locked conversations:** a pull request or an issue says when its conversation is locked, and why. `z` locks it, with
  a reason (off-topic, too heated, resolved, spam) or none, or unlocks it.
- **Issues:** read, comment, edit your own comments, apply labels, create or delete repository labels from the label
  picker, assign yourself or others, close (as completed, not planned or a duplicate), reopen, pin or unpin.
  Use `T` to transfer an open issue to another repository, and `b` to create a branch linked to the issue, in your fork
  when you cannot push to the repository, and switch your clone to it. Create an issue from a repository template or as a
  sub-issue of the one on screen. `J` jumps between an issue, its parent and sub-issues, the issues it is blocked by or
  blocks, the issue it duplicates, and the pull requests that close it; `K` adds or removes any of those relationships.
  On a pull request or an issue, `J` also lists what mentions it and what its conversation mentions, as GitHub's
  "mentioned this" entries in the timeline.
  On a large repository the newest issues show at once, the tab counts every one, and the list grows as you scroll.
- **Comment preview:** `Ctrl+P` in the comment composer of a pull request or an issue switches between the Markdown
  source and the comment laid out as the conversation will show it.
- **Saved replies:** `Ctrl+R` in a comment, a review or a description lists the saved replies of your GitHub account and
  inserts one at the cursor.
- **Reactions:** the conversation shows the reactions under the description and each comment, and `+` adds or removes
  yours.
- **Timeline:** between the comments, the conversation shows what happened to a pull request or an issue, as GitHub
  does: labels added or removed, assignees, references from commits and other issues, closes and reopens, renames,
  review requests and approvals, pushed and force-pushed commits, merges.
- **References:** `#12`, `GH-12`, `owner/name#12` and commit references in a description or a comment read as links,
  and a pasted address of an issue, a pull request or a commit reads as GitHub shows it (`owner/name#12`, `#12
  (comment)`, `owner/name@abc1234`). In the comment reader, release notes, security alerts and advisories,
  Markdown files and the focused README tile, choose a link with `]` or `[`. Press `Enter` to open an issue or pull
  request in gh-luna or `o` to open the link in the browser. `Esc` comes back to the same
  place. `J` in any of these texts, and in the comment popup, lists the issues and pull requests it links to, each once
  with its state and title, to open one in gh-luna or in the browser.
- **Mentions and references while writing:** in every Markdown editor (a comment, a description, a review and its line
  comments, a new issue or pull request), `@` lists the conversation's participants and the users who can be assigned,
  and `#` the repository's issues and pull requests, filtered as you type. A number or words that match none of them
  are looked up on GitHub, so an old item is offered too.
- **Copy and paste:** drag to select text on any screen or popup and copy it with your terminal. Use the terminal's
  paste shortcut or `Ctrl+V` where you type.
- **GitHub Actions:** browse runs by job and step, list their artifacts, read and copy job logs divided by step and opened at the
  first error, follow a job that runs until its log opens, re-run a job, the failed jobs or a whole run, cancel a queued or running run, start `workflow_dispatch` workflows, and
  approve the runs of a pull request from a fork or from Copilot cloud agent that wait for a maintainer, after a warning.
- **Discussions:** the discussions of a repository that has them, with their category, state, answers and upvotes, filtered,
  searched on GitHub, sorted, or narrowed to one category. `Enter` reads one: its answer first, then its comments with
  their replies, its poll and its reactions. Press `J` on an entry to follow mentions and links to repositories,
  pull requests, issues and discussions. Press `+` to react, `u` to toggle an upvote or `W` to change your subscription.
  Each change asks for confirmation.
  Press `c` to comment or `R` to reply in a thread.
  Use `a` to mark an answer, `H` to manage comments and `e` in the reader to edit your own.
  Press `n` on the tab to start a discussion.
  Use `x` to close or reopen a discussion and `e` to edit it.
  Open discussions from the inbox, the feed, or a numbered reference.
- **GitHub Packages:** press `J` in the repository list, then `P` on the owner’s profile. Press Enter to inspect versions, tags and publication dates.
- **Releases:** notes, assets and download links copied to the clipboard. Press `v` to compare the selected tag with another
  loaded release. A repository with thousands of releases shows the newest at once and reads older ones as you scroll.
- **Bulk changes:** mark items with `space`, then approve, merge, close, reopen, draft, label or assign them all at once. On
  the repository list, a change that is hard to take back waits until you type what it does (`delete 3 forks`).
- **GitHub-style filters:** `/` with qualifiers like `label:bug -is:draft`, and `S` to sort, for example ready for
  review first. On a repository with more pull requests or issues than gh-luna has read, `Enter` asks GitHub's search
  for the same keyword. On the repository list, `Enter` searches every repository on GitHub, so `opencode` finds the
  original and its forks, which open without a clone.
- **[Find in a text](docs/features.md#find-in-a-text):** `/` in a pull request, an issue, a discussion, release notes, a security
  alert, a diff, a file or a job log finds text as you type. Use `n` and `N` to go from match to match.
- **Assign an issue to [Copilot cloud](docs/features.md#copilot-on-github)** with `:` on an open issue or its row.
  Choose Copilot cloud, add optional instructions and press `Ctrl+S`, then `Enter` to confirm. Copilot works on GitHub
  without a clone, Herdr or Copilot CLI. It may use GitHub AI credits and Actions minutes. Follow the task on `;`.
- **Delegate work** with `:` in Herdr from a clone’s overview, or from an issue or a pull request, open or under the cursor of its tab. Choose an agent and press `Tab` for Write. This starts Claude Code,
  OpenCode, pi, Codex or Copilot CLI in a new worktree and branch, in [a folder of its own](docs/configuration.md#worktrees). From an issue, the agent gets the
  description and comments, and your prompt is optional. In Write, the agent has its normal permissions and can run shell commands.
  In Herdr the task has a workspace of its own, under its repository.
  The worktree inherits the trust you gave the clone. Removing the task keeps its worktree, unless you tick it with `space` in the
  confirmation: uncommitted work is asked about once more. The branch stays. Worktrees provide no sandbox. See [delegation](docs/features.md#delegate-work-in-herdr).
- **Check what a Write task changed** with `v` on its conversation or its row in Agents, also while it works: the diff of
  its worktree, committed or not. `l` lists its commits. See
  [the changes of a Write task](docs/features.md#the-changes-of-a-write-task).
- **Sum up a pull request** with `:` on it, on its row or in its diff, or ask your own question about it. The agent gets its
  description and its diff, reads the clone and changes nothing. See
  [ask about a pull request](docs/features.md#ask-about-a-pull-request).
- **Ask about a review thread** with `a` on it in the diff: the agent gets that thread alone, with its code and its
  comments, and the popup previews them. See
  [ask about a review thread](docs/features.md#ask-about-a-review-thread).
- **Explain or fix a failed job** with `:` in its log: Read-only gives the likely cause, Write fixes it in a new
  worktree. The agent gets the end of the failed step's log. See [failed jobs](docs/features.md#start-from-a-failed-job).
- **Follow the agents:** each repository has an Agents tab with its runs alone, which counts those that go from any
  of its tabs. The issues and pull requests tabs mark what an agent works on (`⋯ agent`, or `? agent` when it
  needs you). `J` goes from an issue or a pull request to its agent session or Copilot's task on GitHub, and back. See
  [sessions, issues and pull requests](docs/features.md#sessions-issues-and-pull-requests). The worktrees (`Y`) and the
  branch picker (`b`) show the agent in each one, and keep those where one works or needs you. See
  [agents in the worktrees and branches](docs/features.md#agents-in-the-worktrees-and-branches).
- **Coding agents:** `:` on a clone's overview asks Claude Code, OpenCode, pi, Codex or Copilot CLI about the repository, and shows how much of each plan is left.
  gh-luna checks the [minimum CLI version](docs/configuration.md#minimum-agent-versions) before launch.
  With several installed, you choose one from a list first. `Ctrl+O` in the question chooses its model
  (see [the model](docs/features.md#the-model-of-an-agent)).
  Press `Esc` to keep browsing, `;` to see the answer and `R` to follow up. A `#12` in an answer opens in gh-luna
  (`]` chooses it, `J` lists them all), and `Esc` comes back to the answer. In [Herdr](https://herdr.dev) each
  question runs in a tab of its own, where `R` can also steer the agent while it works and `t` focuses the tab.
  If a run shows `? needs you` at startup, press `t` to answer in Herdr. Your request waits until the agent is ready.
  A message that did not go comes back in the editor on `R`, and none is sent twice by itself.
  Quit and reopen gh-luna in the same Herdr session, then press `;` to find live Read-only and Write tabs.
  Herdr App runs questions locally, so they stop on quit. Codex reads files using shell commands in its read-only sandbox, and can read
  outside the clone. Claude Code, OpenCode, pi and Copilot CLI have file reading tools only.
  [Hermes](docs/configuration.md#hermes) uses your active profile, including its plugins and hooks. Hermes and Copilot CLI answer
  read-only questions in the background, in Herdr too. On `;`, mark finished runs with `Space` or all matching
  finished runs with `Ctrl+A`. `Delete` asks before removing their answers and closing their Herdr tabs.
  In an answer popup, `Delete` targets only the finished conversation on screen.
  `;` also lists [Copilot's tasks and reviews on GitHub](docs/features.md#copilot-on-github) that you started, not those of other people. It refreshes active work up to three times. `Enter` shows details, `Enter` there follows the log of a session,
  `J` opens the pull request, `x` stops a running task and `Delete` deletes it on GitHub, for good, once it ended (a review only leaves the list). On a cloud task with an open pull request
  by Copilot, press `R` to ask for changes. Review the `@copilot` comment with `Ctrl+S` and press `Enter` to post it.
  Up to 4 questions run at once. Every clone is trusted for agents
  once before the first question, and again when a file that can make an agent run something changes. `Ctrl+S`
  sends the question, under a line that names the agent, what it may do and its folder. It runs only inside
  [Herdr](https://herdr.dev) or Herdr App; see [coding agents](docs/features.md#coding-agents).
- **Works offline:** lists are cached on disk and shown instantly, and the `local` scope needs no token at all.
- **Fits your terminal:** native binaries for Linux, macOS and Windows, six themes, and `NO_COLOR`.

See [all features](docs/features.md) for the details.

> [!IMPORTANT]
> Every change, on GitHub or on disk, opens a popup that names it exactly, and runs only when you press `Enter`. See
> [what gh-luna writes](docs/features.md#what-gh-luna-writes).

## Install

**GitHub CLI extension** (Linux, macOS on Apple silicon, Windows)

```sh
gh extension install jonesbusy/gh-luna
gh luna
```

Update with `gh extension upgrade luna`. It uses your `gh auth login` token.

**Homebrew** (macOS and Linux)

```sh
brew install jonesbusy/tap/gh-luna
```

**Scoop** (Windows)

```powershell
scoop bucket add jonesbusy https://github.com/jonesbusy/scoop-bucket
scoop install jonesbusy/gh-luna
```

**Nix** (flake)

```sh
nix run github:jonesbusy/gh-luna
```

**Release archives:** download the zip for your platform from the
[latest release](https://github.com/jonesbusy/gh-luna/releases/latest), unzip it, and run `bin/gh-luna`
(`bin/gh-luna.exe` on Windows). The runner JAR, `gh-luna-X.Y.Z.jar`, needs Java 25.

You also need `git` on the `PATH` and a UTF-8 terminal of at least 60×16 (80×24 recommended).

## Quick start

```sh
gh auth login              # or: export GH_TOKEN=<token>
gh-luna                    # inside a clone: its origin's repository; elsewhere: the dashboard
```

Then:

| Key | Action |
| --- | --- |
| `↑` `↓` / `Enter` | Move and open |
| `d` / `N` / `p` | Dashboard / inbox / repository list |
| `/` on Search | Search GitHub issues and pull requests across repositories. `Enter` searches, then opens a result |
| `/` in a text | Find a word in a conversation, a comment, release notes, a security alert, a diff, a file or a job log; `n` / `N` next / previous match |
| `Tab` / `Shift+Tab` | Next / previous tab: Dashboard, Search, Inbox, Feed, Agents, Repositories, or the tabs of a repository |
| `F` | Show the activity feed from Dashboard, Search or Inbox (`c` there: a popup to choose yours, or an organisation's) |
| `c` | On the dashboard: choose the organisation or user whose work it lists, until you quit |
| `A` | On a repository's overview: its activity feed |
| `I` | On a repository's overview: its commits over time and its top committers |
| `:` | On an open issue or its row, choose Copilot cloud to assign it on GitHub (`Ctrl+S` proposes, `Enter` confirms), or a local agent when the repository or your fork of it is cloned. In a clone, ask a local agent about the repository from its overview, the row under the cursor of the pull requests and issues tabs, an open issue, PR or its diff, or the log of a failed job. The issue, the PR with its diff (Read-only) or the log goes with the prompt, which is optional there. `Ctrl+S` sends. In Herdr, `Tab` switches between Read-only (ask, explain, sum up) and Write (delegate, fix). The status bar shows it where it works; elsewhere it does nothing |
| `;` | The agents screen, also a tab of the header: this session’s runs and live gh-luna tabs in Herdr, the agents you resumed in its worktrees after a crash, and the Copilot tasks and reviews you started on GitHub. `n` there picks a clone and asks a new question about it, Read-only or Write. A repository’s own Agents tab (`Tab`) lists its runs alone, with the same keys |
| `$` | On a repository: its security alerts (Dependabot, code scanning, secret scanning) and advisories; `Tab` switches, `x` dismisses an alert |
| `1` – `6` | Overview, pull requests, issues, actions, releases, discussions |
| `/` / `S` | Filter / sort |
| `o` / `O` | Open link / copy it |
| `]` / `[` | Choose a link in a comment, release notes, an alert, a Markdown file, the README or an agent's answer; `Enter` opens an issue, pull request or discussion`#12` in gh-luna |
| `J` | Pull request or issue: its agent sessions, linked items and mentions, including people. Pull requests or issues tab: the agent session on the item. Session or agents screen: what it is about. In a text with links: the issues, pull requests and discussions it links to |
| `@` | Pull request, issue or discussion: the profile of the author of the entry under the cursor or in the reader |
| `?` | Help; `/` in it filters the shortcuts |
| `q` | Quit (asks first; `Ctrl+C` quits at once) |

Other useful commands:

```sh
gh-luna --pick             # start on the repository list
gh-luna --root ~/git       # scan this folder and up to three levels below it
gh-luna --repo owner/name  # open one repository
```

> [!WARNING]
> gh-luna uses the token from `GH_TOKEN` or `gh auth token` with its full access, not read-only access. See
> [authentication](docs/configuration.md#authentication) for fine-grained token permissions.

> [!CAUTION]
> Git runs programs that a repository's own `.git/config` names. A folder that arrived with its `.git` (an archive, a
> shared drive) and whose config can run a program is not read until you trust it, and again after that config
> changes: see [trusted folders](docs/configuration.md#trusted-folders). Open only folders you trust.

## Documentation

| Guide | Contents |
| --- | --- |
| [Features](docs/features.md) | Every screen and action, and the full list of what gh-luna writes |
| [Keys](docs/keys.md) | Every key binding |
| [Configuration](docs/configuration.md) | Command line, authentication, themes, filtering and sorting, cache, trusted folders, requirements |
| [Development](docs/development.md) | Building from source, tests, project layout, releases |

## Profiles

On the repository list, press `J` for the owner. In the scope dialog (`c`), press Tab for the selected or typed login. Use ↑ and ↓ to move, `r` to refresh, `o` to browse, `O` to copy the URL and Esc to return.

To select an @mention in the comment reader, use `[` and `]` or Tab and Shift+Tab, then Enter, `o` or `O`. Esc restores the reader. Team names, code and agent conversations stay plain.

Press `@` on a description, a comment or a discussion reply, or while reading it in full, to open the profile of its author. Esc returns to the same entry or reader. Bots and deleted accounts have no profile.

`J` on an issue, pull request or open comment lists linked GitHub repositories and files before mentioned users. Enter opens a repository in gh-luna or a file in the browser at the linked revision and section. Press Esc to return from a repository. Each mentioned user appears once. A lone mention opens directly. In the list use Enter to open a profile or `o` for GitHub.

On profiles, move to a pin, All repositories or an organisation and press Enter. Existing clones open locally. `o` browses the selected entry and `O` copies its URL. Esc retraces up to 16 profile jumps, restoring the previous repository and scope, and reads them again. Going to another screen, such as the dashboard with `d`, forgets the jumps.

Press `A` on a profile for its public activity in the feed (up to 300 events from the last 30 days). Esc returns to the profile and restores your usual feed.
