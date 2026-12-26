---
name: bug-hunt
description: Hunt and fix bugs in gh-luna before a release - stale data, missing refresh after an operation, flicker (content removed then drawn again instead of updated), and performance (duplicate or sequential calls, work done on every frame) - with no behaviour change. Use when asked for a bug hunt, a pre-release check, a stability or performance pass, or to look for stale data, flicker or duplicate calls.
---

# Bug hunt before a release

The goal is a release without regressions or visible jank. Fix what is found, in place, with **no behaviour change**:
no new key, screen or option. A finding that needs one is reported, not fixed. Read the `work-on-luna` skill first:
its invariants are what the hunt checks.

## 1. Prepare

```bash
git switch main && git pull && git switch -c fix/bug-hunt
gh issue list --state all --label bug --limit 200 --json number,title,state
```

- An **open** bug issue is a known limitation: do not fix it as part of the hunt. Typical ones are pagination caps
  ("stops at N without saying so").
- A **closed** bug issue is a fixed bug: look for the same bug in a sibling flow. For example, #92 fixed a new issue
  missing from the dashboard, but the same gap existed for a new pull request.
- A code comment that says a reset is on purpose (`r` starts the repository list over) is a decision, not a bug.

## 2. Hunt in three areas

The code is large (`AppModel` and `AppView` run to thousands of lines). Run the three areas as parallel read-only
subagents, each with this skill's checklist for its area and the list of open issues to skip. Ask each one for
**confirmed findings only**: file and line, the keys that reproduce it, what the user sees, and a precise fix. Also
ask for a short list of what they checked and found fine.

### Stale data and missing refresh

For each write's answer handler (`onPullActionDone`, `onIssueActionDone`, `onBulkDone`, `onOperationDone`,
`onCommitted`, `onPullCreated`, `onIssueCreated`, `onDispatched`, `onJobRerun`, `onRunsApproved`, `onInboxDone`,
`onRepoActionDone`, `onEdited`), list everything on screen or kept in state that depends on what changed:

- **Repository view:** tab rows and their counts.
- **Dashboard and inbox:** the dashboard tiles, and the inbox with its unread count.
- **Local clone:** the overview's git status, files and README, and the repository list with its clones.

Then check each is read again or updated locally. Look also for:

- A field the rows carry (assignees, labels, draft, state) that one operation updates and a sibling operation forgets.
  The dashboard tiles hang on some of these: `i`/`u` move an item to the assigned tile, but a picker (`I`, `Q`) that
  only re-reads the head must move it too (`movedOnDashboard`, `askedOnDashboard` in `onPullHead`).
- A write that **creates** an item (a new pull request, a new issue, a revert) and does not add it to the user's tile
  as `onPullCreated` does with `Dashboard.withOpened`. Its answer must carry the new item's number, title and URL.
- A repository-wide change (deleting a label, renaming a branch) that reaches items other than the one on screen: the
  dashboard rows of the same repository keep the old value until `r`.
- A write from a screen opened over a list (star from the overview) that the list behind it depends on (the starred
  scope of the repository list), when `Esc` goes back to that list without reading it again.
- **The timeline of the open item.** Almost every change adds a line to it (a review asked of Copilot, a lock, a revert
  that mentions the original), even one whose result takes minutes or lives in another item. For each `PullOperation`,
  compare the event GitHub adds with the words in `Timeline`: an operation answered with `Effect.NONE`, or with a
  `loadPull`/`loadIssue` without `HEAD` or `EVENTS`, is suspect. `TimelineEventsTest` checks them all: read the reasons
  in its `WITHOUT_EVENT` again. Check the other `on*` handlers by hand, since that test does not reach them.
- **An event GitHub adds after it answers** (a mention from another item): read at once, it is missed. Read it with
  `loadPullLater`.
- A result dropped because another screen or repository replaced the one holding its request id while it ran.
- A guard that skips a refresh because an older read is still running, when that read started before the change.

- **What was confirmed, not what is there now.** A reset, a push or a deletion runs on the state its question
  described: pass that state in the effect and refuse when it changed (`Effect.Run.confirmed`, `--force-with-lease` with
  the commit seen).
- **An `on*` handler that returns an `Effect`** called as a method reference or a statement: the compiler accepts it and
  the effect is dropped. Wrap it in `run(...)`.
- **An ETag kept after a partial failure**: the next poll answers 304 and the missing part is never read.

### Flicker

A refresh of something already on screen must keep it until the answer replaces it. Look for:

- A `withLoad` / `loading(...)` / `opening(...)` call on a refresh, which clears items or text, resets the cursor or
  scroll, or closes and reopens a popup.
- A row removed, then put back by the reload (`Items.filtered` while closed items are shown).
- A list reported twice, first incomplete. Examples: pinned issues added after the list, or `Partial` pages replacing a
  full list.
- A cursor kept as a row number when rows are added or removed above it (lists, file tree, comments, picker). Check
  the first read too: `Partial` pages of the repository list reorder the rows while the user moves.
- **The same search run again.** A state that keeps what was found "until the answer replaces it" but an accessor
  (`shownFor`) that hides it while `searching` is set: the rows, a stale filter or a "N found" count blink. Use an
  accessor that keeps the old answer (`PickerSearch.keptFor`, `Pane.shownFilter`).
- **A refresh that lets the list grow meanwhile.** `requesting(id)` must also mark the paging as read
  (`Paging.reading(true)`, `Pane.rereading`), or `End` reads older pages that the refresh's first report then drops.
- **Drafts cleared before the read that replaces them.** Sent review comments vanish from the diff, then come back as
  threads: clear them when the threads arrive, not when the write answers.

### Performance

- **Sequential calls** in `GhLunaApp` or a client that could run side by side (a list and its extras, a head and its
  reactions, the clone's git reads beside GitHub's facts, one call per marked item or per README badge).
- **A bulk change or check that loops one target at a time.** A `for` loop over the marked or listed repositories,
  forks, clones, runs or pull requests waits on each call in turn: N slow calls take N times as long. Run the targets
  through `throttledAll` with a bounded parallelism (`REPO_CHANGE_PARALLELISM` for repositories, `BULK_PARALLELISM`
  for pull requests and runs), and report each result as it ends, as `changeStep` does. Keep a loop sequential only
  when the calls must not overlap: an order-dependent write, or two writes to the same clone's git state.
- **A probe, then the same page again.** A first read with `per_page=1` to test access, followed by a full read of
  page 1. Read page 1 once with `per_page=100` and go on from its `Link` header.
- **The same lookup repeated per item** inside one effect (each badge re-reading the default branch and the workflows):
  read it once per repository within the call, never across calls.
- **Hidden calls inside a library.** Check its bytecode with `javap -c -p` when in doubt. An example was the
  github-api library, since removed: it read the user's login before each first call, and one `GET /orgs/{login}`
  per organisation that `/user/orgs` had already named.
- **The same endpoint read twice** for one effect, or an `Effect.Batch` whose effects read the same data.
- **Work on every frame.** A key press or a tick renders the whole view, so heavy work there repeats constantly.
  Examples: laying out a large log, diff or Markdown text, filtering and sorting a long list twice, building rows
  that are not shown, rendering a frame for a mouse event that never reads it.
- **A memo missed twice per frame.** A single-entry memo (`DiffText.layout`) called by the view and by the hints with
  different arguments (`onGitHub` true and false) evicts itself on each call.
- **An unmemoised `rows()` asked many times per frame.** The hints call `selected()` and `ListPlan.of` once per offered
  key, each rebuilding the list. Memoise on the immutable inputs by identity and leave the cursor and marks out of the
  key (`PickerState.Rows`, `Pane.Rows`).
- **Laying out every entry, then windowing.** A conversation lays out each comment, then keeps the rows that fit: only
  the entries within one screen of the cursor can show. A cache smaller than the list (`CommentText`'s 256) then
  misses on every frame.
- **A timeout on the headers only.** `HttpRequest.timeout` ends once the headers arrive: a body that stops in its middle
  waits for ever. `GitHubHttp` limits the whole answer.
- **A pool that goes on after a failure.** Pages asked side by side still run after one was refused: join them with
  `GitHubHttp.joinAll`.
- **A whole reload for one part.** A local change needs the clone read again (`Effect.LoadClone`), not GitHub's facts.
- **Pages asked by number while the list grows** repeat some rows: keep only the unseen ones (`CommitGraph.unseen`).

## 3. Verify each finding yourself

A subagent's finding is a claim, so trace it in the code before changing anything.

- **Follow the path end to end.** Go from the key, to the state change, to the effect, to the answer, to the view, and
  confirm the bug actually shows on screen.
- **Check the intent.** If the code comment says the behaviour is deliberate, it is not a bug.
- **Reject a fix that rests on what GitHub does not document**, such as GraphQL and REST listing a pull request's
  files in the same order. A wrong guess shows wrong data, which is worse than a slow read.
- **Write the regression test first**, and see it fail without the fix: `git stash -- <main file>`, run the test,
  then `git stash pop`.

## 4. Fix

- One fix per commit, `fix: <what the user no longer sees>`, each with its regression test.
- Copy the existing pattern rather than inventing one. The patterns are listed in the `work-on-luna` skill: anchored
  cursors, `rereading`/`withReload`, local dashboard updates and memoised layouts.
- Unchanged golden frames prove a rendering optimisation changed nothing. If a golden frame changes, the fix changed
  behaviour: rethink it.
- Leave these out and report them instead:
  - a fix that would change what the user can do;
  - a fix that makes data less fresh (a cache that skips a read the user expects);
  - a fix that needs new state, when the gain is small.

## 5. Finish

```bash
./mvnw -o verify            # every test, Spotless and the integration tests
prek run --all-files        # the hooks CI runs
```

Run `./mvnw verify -Dnative` when a fix touches the GitHub connection, reflection, resources or providers. If it was
not run, say so.

Report to the user, grouped by area:

- **Fixed:** one line each, saying what the user saw before.
- **Found, not fixed:** each with the reason.
- **Results:** the commits and the test totals.

Do not push. Offer to open the pull request with the `open-pr` skill, with the `bug` label.

## Left by earlier hunts

Check these first: each was found, then left on purpose. Fix one only when its reason no longer holds.

- **Merge settings** are read again with every read of a pull request's head (a small call; caching it would skip a
  read the user expects after changing the settings).
- **Tab between a diff and the commits** reads both again, and entering a commit's diff from the commits reads the
  review threads again.
- **The branch picker** shows "Asking git" for a moment after a deletion.
- **The dashboard** keeps the pull requests of a fork that was deleted.
- **Viewed marks of a diff** are read up to 30 GraphQL pages in sequence, while the diff shows the first 100 files. One
  page is enough only if GraphQL and REST list the files in the same order, which GitHub does not document.
- **Repository marks** keep old labels after a single-item `l` (cosmetic: `relabel` tolerates a label already gone).
- **A bulk approval from the dashboard** leaves the review decision of its rows as it was until `r`: one approval does not
  say whether the pull request now has enough, and the dashboard is not searched again after a change.
- **Issues a merge closes** stay in the assigned tile until `r`: whether GitHub closes them depends on the base branch.
- **The pull request of a deleted remote branch** keeps its state in the branch picker and on the dashboard until it is
  read again.
- **The branch list of GitHub** (`b` on the history) reads the first 1000 branches by name, then sorts them: GitHub's
  GraphQL orders branches by name only.
- **The list cache** in the user's cache folder is never pruned: a cleanup would delete files, which needs a decision.
- **The view is drawn 25 times a second** even when nothing changed. `TuiRunner` draws an answer on the next tick only,
  so the tick cannot just be turned off. Keep each frame cheap instead: build only the rows on screen (`windowed`).
- **Esc in the run-workflow form** drops the values typed without asking.
- **A failed read of the viewed marks** of a diff is kept in `PullPopup.Viewed.failure` and never shown.
- **The contributor statistics** (`ActivityClient.history`, `Activity.ranking`) have no screen yet: they are for the
  Activity screen of issues #376 and #379 to #381, not dead code.
- **`n` in an agent's answer, then `Esc`,** closes the popup instead of going back to the answer: a new question belongs to
  no conversation (`AgentModel.leaveQuestion`). A reply goes back.
- **Cleanup not done yet** (no behaviour change, worth a pass of its own): the copies of canonical constructor calls in
  the withers of `PullScreen`, `RepoWork`, `PullRequest`, `IssueScreen`, `PickerState` and `AppState` (one record a
  commit: two swapped arguments of the same type compile); the auxiliary constructors only tests use on `PullRequest`,
  `Issue` and `WorkItem`; the boolean lists of `KeyMap.repositoryTabHints` and `pullHints`; the twins `updatePull` and
  `updateIssue`; `Git.deleteBranches` and `deleteTags`, which differ by a noun.
