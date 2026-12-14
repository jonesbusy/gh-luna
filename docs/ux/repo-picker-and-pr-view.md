# Repository picker and pull request view

Status: the dashboard, the repository tabs and the pull request and issue lists are built (read-only). The picker and the repository screen actions are built. Pull request detail (files, checks, comments) is not.

## Principles

- **Local first.** The picker shows the clones found under the folder right away. GitHub is asked after that, so the screen is never empty while the network call runs.
- **Personal by default.** GitHub is asked only for the signed-in user's own repositories. Other owners are loaded on request.
- **Nothing heavy without a warning.** Loading every repository the token can reach is behind an explicit choice and a confirmation.
- **Enter goes somewhere useful.** Choosing a repository opens its pull requests, not a placeholder.
- **Writes only on confirm.** The pull request flow is read-only. The repository screen clones, pulls and syncs forks, each only after a confirming Enter.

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

Outside a clone the TUI opens on the dashboard. `--pick` opens the repository list instead. `Tab` switches between
the two, and `d` and `p` go to one from anywhere. The header band names both; the active one is a chip.

Each group is a tile with its own selection. `↑ ↓` move inside the focused tile and stop at its ends; `PgUp` and
`PgDn` move the focus to the previous or next tile (empty tiles included, so one press is always one tile), and a
tile keeps its selection while another has the focus. Until the user moves the focus, it goes to the first tile that
has items once the searches answer. The focused tile has the accent border and takes the room, scrolling around the
cursor; the others show their first three items and `… N more`. The selected item is shown in full in the
*Selected* tile at the bottom, which gives way when the terminal is short. Below is
`src/test/resources/golden/dashboard-80x24.txt`:

```
 ◆ gh-luna    Dashboard   Repositories                                   v1.2.3
╭ Your pull requests 3 ────────────────────────────────────────────────────────╮
│ › ● #42    Change 42                                 octocat/gh-luna      3h │
│   ● #43    Change 43                                 octocat/gh-luna      3h │
│   ● #5     Change 5                                  octocat/dotfiles     3h │
│                                                                              │
│                                                                              │
│                                                                              │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Review requested 0 ──────────────────────────────────────────────────────────╮
│ None                                                                         │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Assigned issues 4 ───────────────────────────────────────────────────────────╮
│   ● #7     Problem 7                                 octocat/dotfiles     1d │
│   ● #8     Problem 8                                 octocat/gh-luna      1d │
│   ● #9     Problem 9                                 octocat/gh-luna      1d │
│   … 1 more                                                                   │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Selected ────────────────────────────────────────────────────────────────────╮
│ #42  Change 42                                                               │
│ open · pull request · octocat/gh-luna · by octocat · 3h ago                  │
│ https://github.com/octocat/gh-luna/pull/42                                   │
╰──────────────────────────────────────────────────────────────────────────────╯
  ↑↓  move  pgup/dn  tile  enter  open  tab  repos  ?  help  q  quit
```

- Three searches, one per group: your open pull requests (`author:@me`), pull requests that request your review
  (`review-requested:@me`), and open issues assigned to you (`assignee:@me`). Up to 30 each, most recently updated
  first.
- Enter opens the item's repository on the pull request or issue tab. The item stays selected in its list.
- Each group states its own failure: a rejected token, a network error, or "Sign in" when there is no token. Local
  clones stay reachable from the repository list.

## Repository tabs: overview, pull requests, issues

The repository screen has three tabs, in the header band. `Tab` and `Shift+Tab` move along them, and `1`, `2` and
`3` jump to one. The active tab is a chip (accent background, reversed without colour). The number after a list is its
size; `30+` means GitHub had more than the first page.

**Overview** (`1`): a *Local clone* tile (path, branch, changes) and a *GitHub* tile (fork, default branch, open
work), side by side from 100 columns, then a *Next step* tile with the accent border. This is where clone, update and
fork sync are proposed (see the next section).

**Pull requests** (`2`) and **issues** (`3`): the list tile, and a *Selected* tile with the item in full. The frame
below is `src/test/resources/golden/pulls-80x24.txt`, the snapshot the tests compare with.

```
 ◆ gh-luna   octocat/gh-luna    Overview   Pull requests 2   Issues 1    v1.2.3
╭ Pull requests 2 ─────────────────────────────────────────────────────────────╮
│ › ● #42    Change 42                            feat/42        open       3h │
│   ● #43    Change 43                            feat/43        open       3h │
│                                                                              │
│                                                                              │
│                                                                              │
│                                                                              │
│                                                                              │
│                                                                              │
…
╭ Selected ────────────────────────────────────────────────────────────────────╮
│ #42  Change 42                                                               │
│ open · pull request · octocat/gh-luna · by octocat · 3h ago                  │
│ https://github.com/octocat/gh-luna/pull/42                                   │
╰──────────────────────────────────────────────────────────────────────────────╯
  tab  issues  ↑↓  move  r  refresh  p  repos  ?  help  q  quit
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
 ◆ gh-luna   octocat/gh-luna    Overview   Pull requests 2   Issues 1    v1.2.3
╭ Local clone ─────────────────────────────────────────────────────────────────╮
│ Path      /work/gh-luna                                                      │
│ Branch    main, 2 behind origin/main                                         │
│ Changes   none                                                               │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ GitHub ──────────────────────────────────────────────────────────────────────╮
│ Fork      fork of upstream/gh-luna                                           │
│ Default   main                                                               │
│ Open      2 pull requests · 1 issue                                         │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Next step ───────────────────────────────────────────────────────────────────╮
│  enter  Update main with 2 new commits from origin/main                      │
│  s      Update the fork's main from upstream/gh-luna on GitHub (the clone... │
╰──────────────────────────────────────────────────────────────────────────────╯
```

Facts:

- **Clone:** the path, or "not cloned yet".
- **Branch:** the branch, and how it compares with its upstream. "Not on a branch" for a detached HEAD.
- **Changes:** "none", or the counts of changed and untracked files.
- **Fork:** "fork of owner/name, default branch main", "not a fork", or why GitHub could not say.

Next step: each operation has its own key, `u` update, `c` clone, `s` sync fork, and Enter only confirms what was
proposed. Enter is for navigating and confirming, never for starting an operation. The rules live in `RepoPlan`, a pure function of the facts, so they are tested without git or the network.

| State | Offered | Shown instead |
| --- | --- | --- |
| Not cloned | `c`: clone into the scanned folder (never Enter) | |
| Local changes | nothing | "commit, stash or discard them before updating" |
| Clean, on the default branch, behind upstream | `u`: update the branch from its upstream | |
| Clean, on another branch | `u`: switch to the default branch and update it | |
| Clean, ahead of upstream | nothing | "N commits not pushed" |
| Clean, diverged | nothing | "resolve it in a terminal" |
| Clean, up to date | nothing | "up to date" |
| No upstream | nothing | "no upstream branch" |
| Detached HEAD, default branch unknown | nothing | "sign in to see the default branch" |

Rules:

- **Local changes block every update.** gh-luna never discards work. The plugin-modernizer tool resets and cleans the clone before it updates; this screen does not.
- **Update is fast-forward only.** A branch that would need a merge commit is reported as diverged, not merged.
- **Sync is offered only for a fork.** `s` is shown and works only when GitHub says the repository is a fork. It updates the fork's default branch on GitHub (`merge-upstream`) and needs a token that can write the fork's contents. The clone is not changed; update it afterwards.
- **Every operation needs a confirming Enter.** `u`, `c` or `s` proposes; Enter runs it. Esc cancels the proposal, and the plan is checked again before the operation runs.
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
