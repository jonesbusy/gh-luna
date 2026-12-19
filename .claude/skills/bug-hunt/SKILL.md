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
- A result dropped because another screen or repository replaced the one holding its request id while it ran.
- A guard that skips a refresh because an older read is still running, when that read started before the change.

### Flicker

A refresh of something already on screen must keep it until the answer replaces it. Look for:

- A `withLoad` / `loading(...)` / `opening(...)` call on a refresh, which clears items or text, resets the cursor or
  scroll, or closes and reopens a popup.
- A row removed, then put back by the reload (`Items.filtered` while closed items are shown).
- A list reported twice, first incomplete. Examples: pinned issues added after the list, or `Partial` pages replacing a
  full list.
- A cursor kept as a row number when rows are added or removed above it (lists, file tree, comments, picker).

### Performance

- **Sequential calls** in `GhLunaApp` or a client that could run side by side (a list and its extras, a head and its
  reactions).
- **Hidden calls inside a library.** Check its bytecode with `javap -c -p` when in doubt. An example is github-api
  loading the user's login before each call.
- **The same endpoint read twice** for one effect, or an `Effect.Batch` whose effects read the same data.
- **Work on every frame.** A key press or a tick renders the whole view, so heavy work there repeats constantly.
  Examples: laying out a large log, diff or Markdown text, filtering and sorting a long list twice, building rows
  that are not shown, rendering a frame for a mouse event that never reads it.

## 3. Verify each finding yourself

A subagent's finding is a claim, so trace it in the code before changing anything.

- **Follow the path end to end.** Go from the key, to the state change, to the effect, to the answer, to the view, and
  confirm the bug actually shows on screen.
- **Check the intent.** If the code comment says the behaviour is deliberate, it is not a bug.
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
