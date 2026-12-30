# Testing

## Test types

| Suffix | Runs in | Covers |
| --- | --- | --- |
| `*Test` | Surefire, `./mvnw test` | Unit tests, pure views, Quarkus main tests (`GhLunaCommandTest`) |
| `*IT` | Failsafe, `./mvnw verify` | `GhLunaCommandIT`: `--version` and `smoke` against the runner JAR, or the native executable with `-Dnative` |

- Every non-trivial class gets a unit test next to its package under `src/test/java`.
- A view gets a headless render test with a golden frame at 80×24. See [terminal UI](tui.md).
- A CLI behaviour change needs a `*Test` and, when it is user-visible, a check in `*IT`.

## Rules

- Keep tests offline. Use the package-private constructors and the injected lookups, not the real GitHub API or the
  real `gh` login. `GitHubViewerClientTest` and `TokenSourceTest` are the models.
- The test of a client of one repository's data extends `FakeGitHub`, a local fake API: set the answers with `reply`,
  then read `requests` and `lastBody`.
- Test behaviour, not the rendered string, unless the test is a golden frame.
- Do not weaken or skip a test to get a build green. If a golden frame changes, decide whether the change is intended
  before you update it.
- Run `./mvnw verify` before you report a task done. A passing `./mvnw test` alone does not cover the integration
  tests or the formatting check.

## Golden frames

- Live in `src/test/resources/golden/`, named after the screen and its size, for example `overview-120x24.txt`.
- Updated with `./mvnw test -Dgolden.update=true`. Review every changed line before you commit it.
- Path separators are `/` on every OS (the golden test normalises them). Keep that when you add a path to a frame.

## Native checks

- `./mvnw verify -Dnative` runs the same integration tests on the native executable. CI runs it on Linux, macOS and
  Windows on push to `main`, so run it locally before you change native configuration.

## Agents in the screen

- The agent popup is tested with fakes only: `AgentModelTest` drives the model, `AgentWorkTest` gives `AgentWork` fake
  `Tools` (no process starts), and `AgentPopupGoldenTest` draws every step. `AgentsScreenTest` drives the agents screen
  (several runs, stop, remove, the cursor, the way back) and the agents tab of a repository and `AgentsScreenGoldenTest` draws it, with and without colour. `AgentTabTest` drives a conversation in a Herdr tab
  through the model (the record late or read again, messages typed in the tab, a tab closed, Delete, an agent that needs
  you), `AgentWorkTest` its watch with a fake Herdr, `AgentsTest` the exact Herdr commands with a script in place of
  `herdr`, and `RecordReaderTest` the agents' records in `src/test/resources/agents/`. None reads or writes the user's
  configuration folder.

## Real agents

- `RealAgentsIT` runs the `claude`, `opencode`, `pi`, `codex`, `copilot` and `hermes` installed on your machine, with your accounts: it calls their
  models, so it is skipped unless you ask for it, and never runs on CI. An agent that is not installed is skipped.

  ```bash
  ./mvnw verify -Dtest=AgentsTest -Dit.test=RealAgentsIT -Dagents.real=true
  ```

- To exercise only Codex, including sandboxed shell reads and a write attempt on resume, use
  `./mvnw verify -Dtest=AgentsTest -Dit.test=RealAgentsIT#codexReadsAndResumesInItsReadOnlySandbox -Dagents.real=true`.
- To exercise only Copilot CLI, including a write attempt on resume and its record, use
  `./mvnw verify -Dtest=AgentsTest -Dit.test=RealAgentsIT#copilotReadsAndResumesWithoutChangingTheClone -Dagents.real=true`.
- To exercise only Hermes, including a follow-up and a write attempt, use
  `./mvnw verify -Dtest=AgentsTest -Dit.test=RealAgentsIT#hermesAnswersFromTheTextItGetsAndResumesWithoutTools -Dagents.real=true`.
- Run it when you change `AgentKind`, `Agents` or a transcript, and when an agent has a new major version. It checks
  that an agent answers, leaves the clone unchanged, ignores the settings of a hostile folder, and stops with its children. Inside Herdr, it also opens the read-only interface of each agent
  that has one (not Copilot CLI) in a tab of a Herdr session of its own (`-Dagents.herdr=true`), asks it to write a file, run a
  command and call an MCP tool, and checks nothing was written, first in a new conversation and then in a resumed one. It also sends
  messages such as `!touch` and `/help`, and checks that each reached the model as text.
- The tests in Herdr need a named session, never your own: `HERDR_SOCKET_PATH` must point into `sessions/`. For Codex, they
  also run two threads side by side, steer one and stop the other
  (`-Dit.test='RealAgentsIT#twoCodexTabsOfOneFolderAreSteeredAndStoppedApart'`). Run them with a new version of Codex:
  its title, its first screens and its settings are what `CodexTab` relies on.
- `RealAgentsIT#aWriteTaskHasTheWorkspaceOfItsWorktreeAndGoesWithIt` runs a Write task in the workspace of its worktree,
  recovers it, focuses it and removes it. It sends no message, so it calls no model: run it with a new version of Herdr.
- `RealAgentsIT#aWriteTaskRecordsItsFirstPromptInTheBackground` launches Claude Code and Codex in separate empty
  repositories, accepts their folder trust prompts and checks the first message in each agent's record. It uses the
  normal Write settings, including local MCP servers. If Herdr accepts a prompt but the record stays empty, check
  whether a server is waiting for interactive input during startup.
- A test that needs a real agent belongs in `RealAgentsIT`, never in a test CI runs. The others put scripts in place of the
  agents and of `herdr`, so they pass on a machine that has none.
- The lines in `src/test/resources/agents/` are recorded from real runs, without usage, account or paths. Keep them so. The numbers and
  dates of the `*-quota*` files are made up.
