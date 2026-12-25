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
  (several runs, stop, remove, the cursor, the way back) and `AgentsScreenGoldenTest` draws it, with and without colour. None reads or writes the user's
  configuration folder.

## Real agents

- `RealAgentsIT` runs the `claude`, `opencode` and `pi` installed on your machine, with your accounts: it calls their
  models, so it is skipped unless you ask for it, and never runs on CI. An agent that is not installed is skipped.

  ```bash
  ./mvnw verify -Dtest=AgentsTest -Dit.test=RealAgentsIT -Dagents.real=true
  ```

- Run it when you change `AgentKind`, `Agents` or a transcript, and when an agent has a new major version. It checks
  that an agent answers, writes and runs nothing, ignores the settings of a hostile folder, and stops with its children.
- The lines in `src/test/resources/agents/` are recorded from real runs, without usage, account or paths. Keep them so.
