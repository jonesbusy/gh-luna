# Repository picker and pull request view

Status: the dashboard, the repository tabs and the pull request and issue lists are built (read-only). The picker and the repository screen actions are built. Pull request detail (files, checks, comments) is not.

## Principles

- **Local first.** The picker shows the clones found under the folder right away. GitHub is asked after that, so the screen is never empty while the network call runs.
- **Personal by default.** GitHub is asked only for the signed-in user's own repositories. Other owners are loaded on request.
- **Nothing heavy without a warning.** Loading every repository the token can reach is behind an explicit choice and a confirmation.
- **Enter goes somewhere useful.** Choosing a repository opens its pull requests, not a placeholder.
- **Writes only on confirm.** The pull request flow is read-only. The repository screen clones, pulls and syncs forks, each after a second Enter.

## Picker

### Layout

```
 gh-luna                                                     read-only · v1.2.3
╭ Repositories ──────────────────────────────────────────────────────────────╮
│  ✓ signed in as octocat, 3 repositories in this scope, token from GH_TOKEN │
│  Scope   personal (octocat)   c to change                                  │
│  Folder  /work · depth 3 · 1 clone                                         │
│                                                                            │
│  ▾ Personal (2)                                                            │
│  › ○ octocat/dotfiles                        API                           │
│    ○ octocat/gh-luna                         local · API                   │
│  ▾ jenkins-infra (1)                                                       │
│    ○ jenkins-infra/plugin-modernizer         API                           │
╰────────────────────────────────────────────────────────────────────────────╯
 enter open  / filter  c scope  r refresh  ? help  q quit             ✓ 3 repos
```

### Load order

1. Scan the folder for clones (depth 3). Show local rows as soon as the scan ends.
2. Ask GitHub for the personal scope. Pages stream in (100 per request), so the list grows while the call continues.
3. Fetch the organisations the user belongs to, in the background, for the scope dialog.

Requests carry an id. A result for an older scope or an older refresh is dropped.

### Grouping

Repositories are grouped in this order: **Cloned locally** (every repository with a clone under the scanned folder, so the ones you work on are at the top), **Personal** (your other repositories), then one group per other owner. A repository appears once.

### Keys

| Key | Action |
| --- | --- |
| ↑ ↓ / j k | Move one row |
| PgUp PgDn | Move one page (the visible list height) |
| Home End | First / last row |
| ← → | Fold / unfold the group under the cursor (folding a repository folds its group and moves to the heading) |
| Enter | Open the repository's pull requests (see below); on a group heading, fold or unfold it |
| / | Filter by typing; Esc clears |
| c | Change scope (the dialog below) |
| r | Reload the current scope |
| d | Dashboard (the start page outside a clone) |
| p | Repository list |
| ? | Key help |
| q, Ctrl+C | Quit |

### Scope dialog (`c`)

```
╭ Change scope ──────────────────────────────╮
│  Login  acme-tools▏                        │
│                                            │
│  › personal (octocat)                      │
│    jenkins-infra                           │
│    everything (all repositories, slow)     │
╰────────────────────────────────────────────╯
```

- The list starts with **personal**, then the organisations the user belongs to.
- Typing a login loads that owner directly, so an organisation the user is not part of can be reached. Only login characters are accepted. The login is checked against GitHub when loaded; an unknown name shows an error instead of an empty list.
- **everything** is the only option that loads every repository the token reaches. Selecting it shows a warning with the repository count when known, and a second Enter confirms. Esc backs out.
- Enter on an option loads that scope; the filter is cleared because it was typed for the previous list.

### Empty and failure states

- No clones and no repositories in the scope: say so and point to `c`.
- No token: local clones still show, with how to sign in (`gh auth login` or `GH_TOKEN`).
- Rejected token: say which source was rejected and how to refresh it.
- Unknown login or network error: show the message in the list header; the scope stays selected so `c` can change it.

## Start page: dashboard

Outside a clone the TUI opens on the dashboard. `--pick` opens the repository list instead, and `d` and `p` switch
between the two from either page. The header names both: `[Dashboard]` marks the active one.

```
 gh-luna    [Dashboard]   Repositories                                  v1.2.3
╭ Dashboard ───────────────────────────────────────────────────────────────────╮
│                                                                              │
│  Your pull requests (2)                                                      │
│  › #42    Add repository picker             octocat/gh-luna           3h     │
│    #17    Fix fork sync message             octocat/dotfiles          1d     │
│                                                                              │
│  Review requested (1)                                                        │
│    #88    Bump Quarkus                      acme/service              1d     │
│                                                                              │
│  Assigned issues (0)                                                         │
│    None                                                                      │
│                                                                              │
│  #42  Add repository picker                                                  │
│  pull request · octocat/gh-luna · open · by octocat · 3h ago                 │
│  https://github.com/octocat/gh-luna/pull/42                                  │
╰──────────────────────────────────────────────────────────────────────────────╯
 ↑↓ move  enter open  p repos  r refresh  ? help  q quit
```

- Three searches, one per group: your open pull requests (`author:@me`), pull requests that request your review
  (`review-requested:@me`), and open issues assigned to you (`assignee:@me`). Up to 30 each, most recently updated
  first.
- Enter opens the item's repository on the pull request or issue tab. The item stays selected in its list.
- Each group states its own failure: a rejected token, a network error, or "Sign in" when there is no token. Local
  clones stay reachable from the repository list.

## Repository tabs: overview, pull requests, issues

The repository screen has three tabs, switched with `1`, `2` and `3`. The active one is bracketed, so it reads without
color. The number after a list is its size; `30+` means GitHub had more than the first page.

```
 owner/gh-luna
 [Overview]    Pull requests 12    Issues 3
```

**Overview** (`1`): the clone, the branch, the changes, the fork, and the one next step. This is where clone,
update and fork sync are proposed (see the next section).

**Pull requests** (`2`) and **issues** (`3`):

```
 [Pull requests 3]    Overview    Issues 2
╭ owner/gh-luna ───────────────────────────────────────────────────────────────╮
│  › #42    Add repository picker       feat/repo-picker   draft     3h        │
│    #39    Document prek hooks         docs/prek          open      2d        │
│    #31    Bump Quarkus                dependabot/quarkus open      1mo       │
│                                                                              │
│  #42  Add repository picker                                                  │
│  pull request · owner/gh-luna · draft · by octocat · 3h ago                  │
│  https://github.com/owner/gh-luna/pull/42                                    │
╰──────────────────────────────────────────────────────────────────────────────╯
 1-3 tabs  r refresh  p repos  ? help  q quit
```

- Rows show the number, the title, the branch (pull requests) or the labels (issues), the status and the age. The
  selected item is also shown in full underneath, so a long title is never cut off.
- Status words: `draft`, `open`, `closed`, `merged`. Age: `now`, `5m`, `3h`, `2d`, `4mo`, `1y`, relative to when the
  screen was drawn.
- `↑ ↓`, `PgUp PgDn`, `Home End` move the selection. Enter does nothing on these tabs, and so does `s`: the lists are
  read-only.
- `r` reads the repository again, both lists included. A list that was already loaded stays on screen while the new
  one arrives.
- Empty, loading, sign-in and failure states are shown in place of the rows, each with what to do next.

Pull requests are read with one REST request per list (the GitHub client library would fetch each pull request again
to read its draft flag, so the JSON is read directly). Issues exclude pull requests: GitHub's issue listing includes
them.

## Repository screen: clone, update, fork sync

The overview tab shows what the local clone and GitHub say, then one next step.

```
 octocat/gh-luna
 [Overview]    Pull requests 12    Issues 3

 Clone        /home/me/git/gh-luna
 Branch       main, 2 behind origin/main
 Changes      1 untracked file, not committed
 Fork         not a fork

 ✗ 1 untracked file: commit, stash or discard them before updating
```

Facts:

- **Clone:** the path, or "not cloned yet".
- **Branch:** the branch, and how it compares with its upstream. "Not on a branch" for a detached HEAD.
- **Changes:** "none", or the counts of changed and untracked files.
- **Fork:** "fork of owner/name, default branch main", "not a fork", or why GitHub could not say.

Next step: the rules live in `RepoPlan`, a pure function of the facts, so they are tested without git or the network.

| State | Offered on Enter | Shown instead |
| --- | --- | --- |
| Not cloned | Clone into the scanned folder | |
| Local changes | nothing | "commit, stash or discard them before updating" |
| Clean, on the default branch, behind upstream | Update the branch from its upstream | |
| Clean, on another branch | Switch to the default branch and update it | |
| Clean, ahead of upstream | nothing | "N commits not pushed" |
| Clean, diverged | nothing | "resolve it in a terminal" |
| Clean, up to date | nothing | "up to date" |
| No upstream | nothing | "no upstream branch" |
| Detached HEAD, default branch unknown | nothing | "sign in to see the default branch" |

Rules:

- **Local changes block every update.** gh-luna never discards work. The plugin-modernizer tool resets and cleans the clone before it updates; this screen does not.
- **Update is fast-forward only.** A branch that would need a merge commit is reported as diverged, not merged.
- **Sync is offered only for a fork.** `s` is shown and works only when GitHub says the repository is a fork. It updates the fork's default branch on GitHub (`merge-upstream`) and needs a token that can write the fork's contents. The clone is not changed; update it afterwards.
- **Every operation needs a second Enter.** Esc cancels the proposal, and the plan is checked again before the operation runs.
- **Reading** fetches first, so "behind" counts against GitHub now. A failed fetch (offline) is shown, and the local state is still read.
- **Git never prompts** (`GIT_TERMINAL_PROMPT=0`, `BatchMode` for ssh). A clone or update that needs a password fails with git's message instead of freezing the screen.
- **Git is run through the git CLI,** not JGit, so it uses the user's SSH agent and credential helpers as they are.
- `r` reads the repository again, and is refused while an operation runs.

### Pull request detail (not built)

A view for one pull request, with tabs Overview, Files, Checks and Comments, is the next step after the lists. The
selected item under the list is the detail for now.

## Out of scope for this step

- Writing to GitHub (approve, merge, comment).
- Diff rendering beyond file-level counts.
- Pull request files, checks and comments; search beyond the three dashboard queries; paging beyond 30 items.
- GitHub App sign-in (postponed; see `docs/research/auth-and-feature-gaps.md`).

## Open questions

- Whether a local clone should be auto-selected when its repository is also the current one (already done when started inside a clone).
- Cache of the organisation list between runs; not needed for V0.
