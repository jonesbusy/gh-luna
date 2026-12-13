# gh-luna Phase 0 plan (skeleton)

Source of truth: vault notes `projects/github-tui.md`, `projects/github-tui-repo-picker.md`,
`projects/plugin-modernizer/native-build.md`, and the `tui-design` skill.

## Scope

- One read-only screen: the signed-in GitHub account, read with the `gh` token (`GH_TOKEN` env first, then `gh auth token`).
- `--version`, plus two non-TUI commands: `smoke` (offline, renders the screen headlessly, for CI and native checks)
  and `whoami` (prints the viewer login, plain text).
- No write calls. No device flow yet. No client secret anywhere.

## Stack

Quarkus 4.0.2, `quarkus-picocli`, Quarkiverse `quarkus-github-api` 2.0.0.CR7, TamboUI 0.7.0
(`tamboui-toolkit`, `tamboui-widgets`, `tamboui-jline3-backend` runtime), Java 25, Maven wrapper (Maven 3.9.16),
Spotless with palantir-java-format.

## Files

Build: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`

Main code, package `io.github.jonesbusy.ghluna`:

| File | Role |
|---|---|
| `cli/GhLunaCommand` | Top command. Starts the TUI when stdout is a terminal, otherwise prints a hint and exits 2 |
| `cli/VersionProvider` | `--version` from `quarkus.application.version` |
| `cli/SmokeCommand` | Headless render of the home screen, checks the frame, prints it |
| `cli/WhoamiCommand` | Prints the viewer login (plain text, script friendly) |
| `auth/Token`, `auth/TokenSource` | Token lookup. `Token.toString()` never prints the value |
| `github/Viewer`, `github/ViewerClient`, `github/GitHubViewerClient` | Read-only `GET /user` through the Quarkiverse client |
| `github/AccountLookup`, `github/LookupResult` | Domain: token + client to a result (signed in, no token, rejected, failed) |
| `tui/HomeState`, `tui/HomeModel` | State and transitions (pure, request ids to drop stale results) |
| `tui/Action`, `tui/KeyMap` | Input mapping: key to action |
| `tui/Theme` | Colour or monochrome (`NO_COLOR`, `TERM=dumb`) |
| `tui/HomeView` | Pure render: state + size to element, too-small screen, help overlay, status bar |
| `tui/HomeApp` | TamboUI `ToolkitApp` glue: loop, async load, quit |
| `tui/Frames` | Render an element to a buffer and plain text (tests and `smoke`) |

Resources: `application.properties` (logging, packaging, native args with the JLine `--exclude-config` lines
copied from Plugin Modernizer).

Tests: one unit test per non-trivial class, snapshot-style view tests at 80x24, `@QuarkusMainTest` for
`--version` and `smoke`, `@QuarkusMainIntegrationTest` for the same against the runner JAR or the native binary.

Repo files: `LICENSE` (MIT), `README.md`, `.gitignore`, `.editorconfig`, `renovate.json`,
`.pre-commit-config.yaml`, `.github/workflows/ci.yml`, `.github/workflows/release.yml`.

## Verification

`./mvnw verify`, run the JAR with `--version`, `smoke`, `whoami`, then `./mvnw verify -Dnative` with the local
GraalVM. Commit in logical steps, push `main`.
