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
| Key | `tui/KeyMap.java` | The only place a key becomes an `Action` |
| State | `tui/AppModel.java`, `tui/AgentModel.java` for the coding agents, `tui/SecurityModel.java` for the security popup, `tui/DiscussionModel.java` for the discussions, records such as `OpenRepo`, `RepoWork`, `Pane`, `PullScreen`, `IssueScreen`, `Dashboard`, `PickerState` | Pure transition, returns an `AppModel.Effect` |
| Effect | `AppModel.Effect` records, run in `tui/GhLunaApp.java` | Calls a client off the UI thread, then `post(...)`s the answer |
| GitHub / git | `github/*Client.java`, `git/Git.java`, `process/Processes` | Blocking calls, errors mapped in one place |
| Answer | `AppModel.on*`, `AgentModel.on*`, `SecurityModel.on*` and `DiscussionModel.on*` handlers | Applied only if its request id is still the current one |
| View | `tui/AppView.java`, `tui/AgentView.java` for the coding agents, `tui/SecurityView.java` for the security popup, and the `*Text` layouts | Pure: state and size in, element out |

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
- **A write reads the timeline again.** Asking for `HEAD` reads `EVENTS` with it (`AppModel.withEvents`); a write that
  needs no `HEAD` asks for `EVENTS` itself. "The result comes later" is no reason to read nothing: the request is already
  an event. A new `PullOperation` fails `TimelineEventsTest` until it does so, or is listed in `WITHOUT_EVENT` with why.
- **A refresh never blanks the screen.** Keep the old content until the answer replaces it (`requesting`,
  `rereading`, `withReload`); never reset a list to a loading state that is already shown.
- **Cursors follow their item, not their row number.** `Pane.withItems`, `FileTree.withPaths`,
  `PickerState.anchoredTo` and `AppModel.onSameComment` are the patterns to copy.
- **A view does no work per frame that depends only on its input.** A large layout is memoised (`CodeView.lines`,
  `LogText.layout`, `DiffText.layout`, `CommentText.layout`), and a long list draws only the rows that fit
  (`AppView.windowStart`).
- **Never expose a token**, never add a client secret, never hand-edit Renovate's pins.

### Navigation

Check how Esc gets back before adding a screen, a popup or a jump from one screen to another.

- **Esc goes back one step at a time:** a proposal, then a popup, then the filter, then the tab, then home
  (`AppModel.closeOverlay`). A jump never skips a step, except when nothing worth seeing is underneath: a pull request
  or an issue opened from the dashboard or the inbox goes straight back (`DetailScreen.fromDashboard`), while a release
  opened from the inbox closes onto the releases tab first.
- **The hint says where Esc goes:** `close` for a popup, `back` or `back to <screen>` for a screen
  (`KeyMap.backToInbox`, `KeyMap.withLinked`, the home label of `repositoryTabHints`). A change to where Esc goes
  changes its label in the same commit.
- **Use the existing ways back, not a new flag:** `state.home()` for the start screen, a `back` field
  (`DetailScreen.back`, `RepoPopup.GitHubBranches.back`) for a screen inside the repository.
- **Leave the list on the item:** when Esc reveals a list, its cursor is on the item that was open, even one read
  apart from the list (`ReleasesTab.including`).
- **Test the whole way back:** in the model, press Esc down to home and check `AppView.hintsFor(state)` at each step.

### `/` and `g` on every new screen

Both are easy to miss, as nothing fails without them. Decide them for each new screen, tile, popup or viewer, and for a
new way to open an existing one: a viewer opened from Search does not get the keys it has inside a repository.

| What is new | `/` | `g` |
| --- | --- | --- |
| A text to read (file, diff, log, notes, comment) | Finds text, with `n` and `N`: add it to `TextSearch.place` and `AppModel.searched`, draw it with `TextSearch.marked` and `AppView.searchLine` | Opens the repository of the text when it is shown outside that repository (`AppModel.openSelectedRepository`) |
| A list that can outgrow the screen | Filters the rows: a `ListFilter`, or the `typing` of the popup as `RepoPopup.Workflows` has | Opens the repository of the selected row when the rows come from several repositories |

- **Where `g` or `/` has another meaning** (`g` searches the files of a clone, copies a group of a log, asks Copilot for
  a review; `/` finds a file on the overview), keep that meaning and do not add a second key.
- **While `/` is typed, every letter is text**, `g`, `n`, `o` and `q` included: `GhLunaApp.modeOf` must answer `FILTER`.
- **Esc clears the search first**, then goes back. After `g`, Esc returns to the same row.
- **Show both keys** in the status bar (`KeyMap.withFind`, `KeyMap.withRepository`) and in the keys of the popup, and list
  them in `docs/keys.md`.
- **Test both**, from each way in: type a word that holds `g`, `n` and `q`, go to the next match, press Esc twice; open
  the repository with `g` and come back. `CodeSearchTest` and `CodeJumpTest` are the examples.
- **When one is left out on purpose**, say so and why in the pull request.

### Marks and checkboxes

What `space` selected looks the same everywhere. Where the list is drawn decides, not what it lists:

| List | Mark | Helper |
| --- | --- | --- |
| On a main screen (dashboard, inbox, agents, repositories, pull requests, issues) | `*` right after the cursor, nothing when unmarked | `AppView.marker(selected, marked)` |
| In the file tree of the overview | `*` before the name, after the tree's guides | `AppView.treeSpans` |
| In a popup, for a bulk change or a choice | `[x]` or `[ ]` | `AppView.checkbox(ticked)` |

- **Never write the symbol in a view**, and never another one (`+`, `✓`) for a selection: call the helper.
- **A popup where marking is optional** (branches, tags, worktrees, security alerts) shows its boxes from the first mark
  on. Every row then keeps the column (`AppView.CHECKBOX_WIDTH`, taken off the width of the text), blank where `space`
  refuses the row: `checkbox(ticked, tickable)`, with the same condition as the refusal in the model.
- **A mark never replaces another symbol.** A state such as the current worktree or an unread thread keeps its own
  column, so a marked row still shows it.
- **Test it:** a frame with a marked row, an unmarked one and, in a popup, one that cannot be marked.

### Popups

Compare a new or changed popup with this list, then look at its golden frames as the user will see them.

- **Rows line up in columns.** The name is on the left, padded to one width for every row (`AppView.pad`, or `fit` when
  it can be long). Numbers, ages, sizes and bars are on the right: `padLeft` each to a fixed width and fill the gap from
  the name, so the last column ends at the same place on every row.
- **What only some rows have never shifts the others.** A reset, an amount or a note goes between the name and the
  aligned columns, and a mark (`!`, `✗`) has its column kept empty when there is none. `AgentView.quotaSpans` is the
  example. Measure with `CharWidth.of`, never `length()`.
- **A number says what it measures.** "82%" with a bar can mean used or left: say which in a heading over the column or
  in the row (`What is left of each plan`), in the popup itself and not only in the docs.
- **The most useful rows come first**, in an order known before any answer: an answer that arrives late fills its row
  and moves none. The order is set in the model, so the cursor and the view agree.
- **One way to choose per popup.** Where rows have a checkbox, every option is a row with a checkbox, ticked with
  `space`: never a letter beside the list (`x remove worktree` under ticked rows). What deletes more than the popup is
  about starts unticked, and a row that needs another ticks it (`PullPopup.CleanUp.toggled`). A letter that switches an
  option is only for a confirmation without a list. Before adding a key, look at how the other popups offer the same
  kind of choice and copy it.
- **Text under the rows is short.** One line per fact, that fits without wrapping at 60 columns, and only for what is
  ticked. Say what is lost or cannot be undone; do not repeat what an unticked box already says, and do not send the
  user to the key of another screen.
- **The keys are inside, on the last row, after an empty one, Esc last**, and say the same as the status bar:
  `AppView.chooseKeys` for a list to pick from, `AgentView.popupKeys` for an agent popup.
- **Use the shared pieces:** `popup(...)` for the border, `padded` for text, `marker` and `selectable` for a row, so the
  text starts in one column and the selection covers the whole row.
- **It fits at 60x16, 80x24 and 120x24.** Decide what goes first when it is narrow (the bars, then the notes), and never
  the number or the keys. Loading, failed, empty and long values keep the same alignment.
- **Test it:** a golden frame per width, plus one for loading and one for a failure, and an assertion that the aligned
  column ends at the same index on every row (`AgentQuotasTest.theBarsAndTheNumbersOfEveryAgentLineUpOnTheRight`).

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
- Work on a `feat/<topic>` or `fix/<topic>` branch.
- **A code change ends with a pull request, without being asked.** Once the checks pass, commit, push and open it with
  the `open-pr` skill, then report its URL. Do not stop to ask first. Never merge it.
- **No pull request** when the user asks for no code change (a question, an investigation, a review, a plan) or says not
  to open one. If the branch already has an open pull request, push to it instead of opening a second one.
