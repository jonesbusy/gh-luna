# gh-luna

A read-only terminal UI for GitHub pull requests and issues.

**Status: Phase 0 skeleton.** The only screen shows the signed-in GitHub account. Pull request and issue
views come next.

## V0 scope: read-only

- V0 reads, never writes. No comments, merges, approvals, closes or re-runs.
- Auth in this skeleton: the `GH_TOKEN` environment variable, then `gh auth token` (the GitHub CLI login).
  A read-only GitHub App login (`gh-luna auth login`, device flow) is planned.
- No client secret exists in this project, and none should ever be added.

## Requirements

- To run the JAR: Java 25. To run the native executable: nothing.
- A terminal with UTF-8, at least 50×12 (designed for 80×24). Colours are optional: `NO_COLOR` or `TERM=dumb`
  gives a monochrome screen, and every status also shows a symbol (`✓`, `!`, `✗`).
- A GitHub token: run `gh auth login`, or set `GH_TOKEN`.

## Build

```sh
./mvnw verify                 # unit tests, formatting check, integration tests on the JAR
./mvnw verify -Dnative        # native executable (needs GraalVM or Mandrel 25 in GRAALVM_HOME)
./mvnw spotless:apply         # format Java and the pom
```

Outputs: `target/gh-luna-<version>.jar` (runner JAR) and, with `-Dnative`, `target/gh-luna-<version>`.

## Run

```sh
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar           # TUI (needs an interactive terminal)
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --version
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar whoami    # prints your login, plain text
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar smoke     # renders the screen offline, for CI
```

Without a terminal (pipes, CI), `gh-luna` prints a hint and exits with code 2. `whoami` exits 1 when no token
works. `smoke` needs no terminal, network or token.

## Keys

| Key | Action |
|---|---|
| `r` | Look up the account again |
| `?` | Show or hide help |
| `Esc` | Close help |
| `q`, `Ctrl+C` | Quit |

The terminal is restored on every exit: `q`, `Ctrl+C`, errors and `SIGTERM`. If a crash ever leaves it broken,
run `reset`.

## Development

- Code layout: `auth` (token lookup), `github` (read-only API calls), `tui` (state, key map, pure view, app
  loop), `cli` (picocli commands).
- TUI tests run headless: the view renders into an in-memory buffer. Update the golden frame with
  `./mvnw test -Dgolden.update=true` and review the diff.
- Pre-commit hooks: `pre-commit install`.
- Releases: push a `vX.Y.Z` tag. `release.yml` builds native executables for Linux x64, Linux arm64, macOS arm64
  and Windows x64, plus the runner JAR, and publishes them with `SHA256SUMS`.

## License

MIT, see [LICENSE](LICENSE).
