---
name: work-on-luna
description: Make a change to gh-luna's code - a key, a screen, a GitHub read or write, a fix - the way the codebase is built - state in AppModel, an Effect run by GhLunaApp, an answer matched by request id, a pure view, and a test through the model's fixtures. Use before changing anything under src/ in gh-luna, when adding a feature or fixing a bug, or when unsure where code or a test belongs.
---

# Work on gh-luna

`AGENTS.md` holds the rules and `docs/agent-instructions/` the details. This skill is the loop that ties them together,
plus what is easy to get wrong. Read the guide that matches the task before you start (`tui.md`, `java.md`,
`github-api.md`, `testing.md`, `release-and-native.md`).

## 1. Find where the change goes

One action always crosses the same layers. Follow an existing key end to end before adding one.

| Layer | Where | What it does |
| --- | --- | --- |
| Key | `tui/KeyMap.java` (mouse: `MouseMap.java`) | The only place a key becomes an `Action` |
| State | `tui/AppModel.java`, records such as `OpenRepo`, `RepoWork`, `Pane`, `PullScreen`, `IssueScreen`, `Dashboard`, `PickerState` | Pure transition, returns an `AppModel.Effect` |
| Effect | `AppModel.Effect` records, run in `tui/GhLunaApp.java` | Calls a client off the UI thread, then `post(...)`s the answer |
| GitHub / git | `github/*Client.java`, `git/Git.java`, `process/Processes` | Blocking calls, errors mapped in one place |
| Answer | `AppModel.on*` handlers | Applied only if its request id is still the current one |
| View | `tui/AppView.java` and the `*Text` layouts | Pure: state and size in, element out |

Search with `grep -n "case <COMMAND>" src/main/java/io/github/jonesbusy/ghluna/tui/AppModel.java` to land on a
key's handler, and `grep -n "record <Effect>("` to find its effect.

## 2. Keep the invariants

- **Read-only unless confirmed.** A write is proposed, shown by `AppView.confirmDialog`, and runs only on Enter. A
  new write also goes in `docs/features.md#what-gh-luna-writes`.
- **One request id per kind of read.** A new read gets its own id (`nextId()`), stored where its answer is checked.
  Match an answer by id, never by the screen on view: the user may have left it.
- **After a write, refresh what it changed and nothing else.** Read again only the changed parts (`loadPull(EnumSet.of(...))`,
  `loadIssue`, `loadWork`, `reloadRepo`). GitHub's search lags behind a change, so the dashboard is updated locally
  (`changedOnDashboard`, `showOnDashboard`, `Dashboard.withAssigned`/`withOpened`) instead of searched again.
- **A refresh never blanks the screen.** Keep the old content until the answer replaces it (`requesting`,
  `rereading`, `withReload`); never reset a list to a loading state that is already shown.
- **Cursors follow their item, not their row number.** `Pane.withItems`, `FileTree.withPaths`,
  `PickerState.anchoredTo` and `AppModel.onSameComment` are the patterns to copy.
- **A view does no work per frame that depends only on its input.** A large layout is memoised (`CodeView.lines`,
  `LogText.layout`, `DiffText.layout`, `CommentText.layout`), and a long list draws only the rows that fit
  (`AppView.windowStart`).
- **Never expose a token**, never add a client secret, never hand-edit Renovate's pins.

## 3. Test through the model

Tests are offline and drive `AppModel` directly: `model.update(Command.X)` returns the effect, then call the `on*`
handler with that effect's request id as `GhLunaApp` would.

- **Fixtures:** `PullFixtures` (`openPull`, `withComments`, `item`, `clean`, `openedPull` to pull the `LoadPull`
  id out of a batch), `IssueFixtures` (`opened`, `item`), `CloneFixtures.insideAClone(...)`, `TestClock.FIXED`.
- **Signed-in user:** `model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()))`.
  Without it, `state.picker().login()` is empty and anything that depends on the user is skipped.
- **A dashboard already read** while inside a clone: feed `model.state().dashboard().requestId()` to `onDashboard`
  and `onDashboardDone` for every `Dashboard.Group`.
- **Prove the test catches the bug:** run it once without the fix (`git stash -- <main file>`) and see it fail.
- **Views:** golden frames in `src/test/resources/golden/` through `ScreensGoldenTest`. An unexpected golden diff is
  a regression. Update with `./mvnw test -Dgolden.update=true` only after a deliberate change, and review the diff.
- **GitHub clients:** a local `HttpServer` (see `RepoInfoClientTest`, `WorkClientTest`). Record the paths asked to
  assert that a call is not repeated.

## 4. Build and check

```bash
./mvnw -q -o spotless:apply test -Dtest='SomeTest,OtherTest'   # quick loop; -q prints nothing when green
./mvnw -o verify                                               # before every commit: tests, Spotless, ITs
```

- With `-q` a green run prints nothing. To be sure, read `target/surefire-reports/TEST-*.xml` or run without `-q`.
- Spotless rewrites files: run `spotless:apply` before committing, then re-read a file you plan to edit again.
- Touching reflection, resources, providers or native arguments needs `./mvnw verify -Dnative` (slow).

## 5. Finish

- Update `README.md` and `docs/features.md`, `keys.md`, `configuration.md` when a key, command, flag or scope
  changes, plus `KeyMapTest` for a key.
- One commit per change: `feat: ...`, `fix: ...`, lowercase imperative, no full stop.
- Work on a `feat/<topic>` or `fix/<topic>` branch. Open the pull request with the `open-pr` skill. Never merge it.
