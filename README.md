# gh-luna

A read-only terminal UI for GitHub pull requests and issues.

**Status: repository picker.** Pick a repository from your clones and from GitHub, or open the one you are in.
Pull request and issue views come next.

## V0 scope: read-only

- V0 reads GitHub. It writes only what the user confirms on a repository screen: clone, pull (fast-forward only) and
  sync a fork. No comments, merges, approvals, closes or re-runs.
- Auth: the `GH_TOKEN` environment variable, then `gh auth token` (the GitHub CLI login). Both give the token's full
  access, not read-only access. A read-only GitHub App login is postponed: an app only reaches repositories in the
  accounts and organisations where it is installed.
- No client secret exists in this project, and none should ever be added.

## Requirements

- To run the JAR: Java 25. To run the native executable: nothing.
- A terminal with UTF-8, at least 50×12 (designed for 80×24). Colours are optional: `NO_COLOR` or `TERM=dumb`
  gives a monochrome screen, and every status also shows a symbol (`✓`, `!`, `✗`).
- A GitHub token for the repository list: run `gh auth login`, or set `GH_TOKEN`. Without one, the list shows your
  local clones only.
- `git` on the PATH to read the remotes of local clones.

## Build

```sh
./mvnw verify                 # unit tests, formatting check, integration tests on the JAR
./mvnw verify -Dnative        # native executable (needs GraalVM or Mandrel 25 in GRAALVM_HOME)
./mvnw spotless:apply         # format Java and the pom
prek run --all-files          # every pre-commit hook, the same ones CI runs
```

Outputs: `target/gh-luna-<version>.jar` (runner JAR) and, with `-Dnative`, `target/gh-luna-<version>`.

## Run

```sh
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar                 # inside a clone: that repository; elsewhere: the list
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --pick          # always the repository list
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --root ~/git    # scan this folder for clones (default: current folder)
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --repo owner/name  # open one repository
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --version
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar whoami          # prints your login, plain text
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar smoke           # renders the screen offline, for CI
```

Without a terminal (pipes, CI), `gh-luna` prints a hint and exits with code 2. `whoami` exits 1 when no token
works. `smoke` needs no terminal, network or token.

## The repository list

- **Local clones:** every folder with a `.git` entry, up to 3 levels below the scanned folder, whose remote points to
  GitHub. Hidden folders, `node_modules`, `target` and `build` are skipped. A worktree counts once, with its main
  clone. The remote is picked in this order: `upstream`, `github`, `origin`, then any other GitHub remote.
- **GitHub:** every repository the token can reach (your own, collaborator and organisation repositories). The list
  arrives page by page, 100 repositories per request, so a large account takes a while to load. Local clones show
  at once.
- **Groups:** `Personal` (owned by you), one group per owner, and `Local clones` when GitHub was not asked.
- **Badges:** `local` (cloned), `API` (GitHub only), `local · API` (both). `●` marks the clone gh-luna was started in.

## Keys

| Key | Action |
|---|---|
| `↑` `↓` or `j` `k` | Move the selection |
| `Enter` | Open the selected repository (on a group heading: fold or unfold it) |
| `←` `→` | Fold or unfold the group under the cursor |
| `PgUp` `PgDn` `Home` `End` | Move a screen at a time, or to the first or last row |
| `c` | Change scope: an organisation, a login, or everything |
| `/` | Filter by name. Type, `Enter` to open, `Esc` to clear |
| `r` | Scan folders and ask GitHub again (on a repository: read it again) |
| `p` | Back to the repository list |
| `Enter`, then `Enter` again | On a repository: clone it (not cloned) or pull it (cloned). Enter once shows the proposal |
| `u` | On a repository: propose a pull (fast-forward only) |
| `s` | On a fork: propose syncing it from its upstream on GitHub (needs a token that can write) |
| `?` | Show or hide help |
| `Esc` | Close help, clear the filter, or go back |
| `q`, `Ctrl+C` | Quit |

The terminal is restored on every exit: `q`, `Ctrl+C`, errors and `SIGTERM`. If a crash ever leaves it broken,
run `reset`.

## Development

- Code layout: `auth` (token lookup), `github` (read-only API calls), `repo` (remotes, clone scan, repository
  catalog), `tui` (state, key map, pure view, app loop), `cli` (picocli commands).
- TUI tests run headless: the view renders into an in-memory buffer. Update the golden frame with
  `./mvnw test -Dgolden.update=true` and review the diff.
- Hooks: install [prek](https://github.com/j178/prek) and run `prek install` once per clone. Hooks are listed in
  `.pre-commit-config.yaml`, which pre-commit also reads. CI runs `prek run --all-files`.
- Releases: push a `vX.Y.Z` tag. `release.yml` builds native executables for Linux x64, Linux arm64, macOS arm64
  and Windows x64, plus the runner JAR, and publishes them with `SHA256SUMS`.
- Research notes on auth and the feature gaps: [docs/research/auth-and-feature-gaps.md](docs/research/auth-and-feature-gaps.md).

## License

MIT, see [LICENSE](LICENSE).
