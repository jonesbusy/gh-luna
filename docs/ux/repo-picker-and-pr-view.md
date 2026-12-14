# Repository picker and pull request view

Status: planned. The picker part is implemented on `feat/repo-picker`; the PR view is not built yet.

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
| p | Back to the picker from a repository |
| ? | Key help |
| q, Ctrl+C | Quit |

### Scope dialog (`c`)

```
╭ Change scope ─────────────────────────────╮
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

## Repository screen: clone, pull, fork sync

Implemented in `feat/repo-actions`. Opening a repository from the picker shows its local clone, git state, fork status and the operations on offer. The pull request list described below comes next.

```
 octocat/gh-luna
 Local clone  /home/me/git/gh-luna
 Branch       feat/x tracks origin/feat/x, ↑2 ↓1 · 3 changed
 Fork         fork of jenkins-infra/gh-luna · default branch main

 Pull /home/me/git/gh-luna with git pull --ff-only?
 enter confirms · esc cancels
```

- **Not cloned:** Enter proposes a clone into the scanned folder (`https://github.com/owner/name.git`). Pull and sync are refused with the reason.
- **Cloned:** Enter proposes a pull (fast-forward only). `u` proposes a pull, `s` a fork sync.
- **Fork sync** is shown only for forks. It asks GitHub to merge the upstream's default branch into the fork (`merge-upstream`), and needs a token that can write the fork's contents. Without a token the fork status says so.
- **Every operation needs a second Enter.** Esc cancels the proposal. Nothing runs from a key alone.
- **Reading** fetches the remotes first, so "behind" counts against GitHub now. A failed fetch (offline) is shown and the local state is still read.
- Git never prompts (`GIT_TERMINAL_PROMPT=0`, `BatchMode` for ssh): a clone or pull that needs a password fails with git's message instead of freezing the screen.
- `r` reads the repository again (refused while an operation runs).

## Enter opens the pull request view

Enter on a repository goes straight to its pull requests. There is no intermediate screen.

```
 octocat/gh-luna · Pull requests · open                       local: ~/git/gh-luna
╭──────────────────────────────────────────────────────────────────────────────╮
│ › #42  Add repository picker                 feat/repo-picker   ✓ clean      │
│   #39  Document prek hooks                   docs/prek          ⚠ behind     │
│   #31  Bump Quarkus                          dependabot/...     ✗ checks fail│
╰──────────────────────────────────────────────────────────────────────────────╯
 enter open PR  i issues  / filter  o browser  esc back  q quit
```

- **Merge status** comes from GraphQL `mergeStateStatus`, `reviewDecision` and the check rollup. A single query per page keeps this cheap.
- **Filter** `/` works like the picker; `s` toggles open / closed / all.
- **i** switches to issues of the same repository; **esc** returns to the picker.
- Repositories with no local clone show a line saying so. Reading the PR does not need a clone.

### Pull request detail

Tabs: **Overview**, **Files**, **Checks**, **Comments**.

- Overview: title, author, branch, merge status, reviews, description (rendered as plain text in V0).
- Files: changed files with additions and deletions; the diff view is a later step.
- Checks: each check run with its status and link.
- Comments: review threads, read-only.

No approve, merge or comment actions in V0. The keys shown are only the ones that work.

## Out of scope for this step

- Writing to GitHub (approve, merge, comment).
- Diff rendering beyond file-level counts.
- GitHub App sign-in (postponed; see `docs/research/auth-and-feature-gaps.md`).

## Open questions

- Whether a local clone should be auto-selected when its repository is also the current one (already done when started inside a clone).
- Cache of the organisation list between runs; not needed for V0.
