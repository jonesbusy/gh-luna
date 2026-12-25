# Development

[← Back to README](../README.md)

## Build

```sh
./mvnw verify                 # unit tests, formatting check, integration tests on the runner JAR
./mvnw verify -Dnative        # native executable
./mvnw spotless:apply         # format Java and pom.xml
prek run --all-files          # every pre-commit hook, the same ones CI runs
```

Outputs go to `target/`: `gh-luna-<version>.jar`, and `gh-luna-<version>` with `-Dnative`.

> [!NOTE]
> The native build needs GraalVM or Mandrel 25, with `GRAALVM_HOME` pointing at it.

## Layout

| Package | Role |
| --- | --- |
| `auth` | Token lookup from `GH_TOKEN` and `gh auth token` |
| `github` | GitHub calls |
| `repo` | Remotes, the clone scan and the repository catalog |
| `git` | Local git status |
| `process` | Commands run on the machine, and files replaced whole |
| `tui` | State, key map, pure views and the application loop |
| `cli` | picocli commands |

## Tests

The TUI tests run headless. To update the golden frames after a deliberate change, run
`./mvnw test -Dgolden.update=true` and review the diff.

## Releases

[Release Drafter](../.github/workflows/release-drafter.yml) keeps a draft for the next version on `main`. Push a bare
`X.Y.Z` tag (no `v` prefix). [`release.yml`](../.github/workflows/release.yml) builds the native executables and the
JAR, attaches them with `SHA256SUMS`, and publishes the release. JReleaser then updates the Homebrew formula and
the Scoop manifest.

## More

- [AGENTS.md](../AGENTS.md): guide for coding agents and contributors.
- [Auth and feature gaps](research/auth-and-feature-gaps.md): the decision record on authentication.
