# gh-luna: agent guide

gh-luna is a read-only terminal UI for GitHub pull requests and issues. It is a Java 25 application on Quarkus,
picocli and TamboUI, built with the Maven wrapper and shipped as a native executable.

## Commands

- Coding agents should set `MUNINN_OUTPUT=json` when running Maven commands. This enables the Muninn core extension
  and produces a compact JSON build report.
- `./mvnw verify`: the full check (unit tests, Spotless, integration tests on the runner JAR). Run it before a commit.
- `./mvnw spotless:apply`: format Java and `pom.xml`.
- `./mvnw test -Dgolden.update=true`: rewrite the golden frames after a deliberate UI change. Review the diff.
- `./mvnw verify -Dnative`: native build, needs Mandrel or GraalVM 25 in `GRAALVM_HOME`. Slow: run it when you touch
  reflection, resources, providers or native arguments.
- `prek run --all-files`: every pre-commit hook, the same set CI runs.

## Rules that always apply

- **Read-only.** The only writes are the ones the user confirms on a repository screen (clone, branch update, fork
  sync). Do not add a write call to GitHub without updating the scope in `docs/features.md#what-gh-luna-writes`.
- **Never expose a token.** `Token.toString()` masks the value. Error messages and logs must not contain it.
- **No client secret.** None exists in this project and none may be added.
- **Stay on Quarkus 4.0.x.** Renovate enforces it. Do not change the platform version by hand.
- **Renovate owns the pins.** Do not hand-edit the action SHAs, the Mandrel version, or the release hashes in
  `flake.nix`.
- **Keep the README current.** When you change a key, a command, a flag, or the scope of what gh-luna does, update
  `README.md` and the user guides in `docs/` (`features.md`, `keys.md`, `configuration.md`) in the same change.
- **Leave generated output alone.** Do not edit `target/` or `hs_err_pid*.log`.

## Conventions

- Java is formatted by Spotless with palantir-java-format. Run `./mvnw spotless:apply` rather than formatting by hand.
- Commit messages use a conventional prefix (`feat`, `fix`, `test`, `chore`, `docs`), then a lowercase
  imperative summary with no full stop: `chore: build and test native on Linux, macOS and Windows`.
- Work on a `feat/<topic>` branch and merge through a pull request into `main`.
- A pull request title has no conventional prefix: it starts with a capital letter (`Update a pull request's branch
  with a merge commit or a rebase`). One label sets its release notes section instead: `enhancement`, `bug`,
  `documentation` or `dependencies`, none for a `chore`. The full steps are in the `open-pr` skill (`.claude/skills/open-pr/SKILL.md`).

## Detailed guidance

Read the file that matches the task before you start:

- [Java code](docs/agent-instructions/java.md): packages, state and views, comments, Quarkus wiring.
- [Terminal UI](docs/agent-instructions/tui.md): pure views, key mapping, monochrome, golden frames.
- [GitHub access](docs/agent-instructions/github-api.md): read-only calls, tokens, errors, pagination, scope.
- [Testing](docs/agent-instructions/testing.md): test types, what each covers, when to add one.
- [Native image and releases](docs/agent-instructions/release-and-native.md): native constraints, tags, Homebrew, Scoop,
  Nix.

Skills in `.claude/skills/`: `work-on-luna` (the change loop: state, effect, answer, view, test), `bug-hunt` (the
pass for stale data, flicker and performance before a release), `large-lists` (progressive rendering, growing a list
as you scroll, and GitHub's paging limits on very large repositories), `update-screencast` (record the README demo
again), `refresh-screenshots` (refresh one or more README gallery PNGs) and `open-pr`.

`README.md` and the user guides it links in `docs/` are the source of truth for behaviour. Keep it current instead of adding planning documents.
