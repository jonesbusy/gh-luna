# gh-luna

A read-only terminal UI for GitHub pull requests and issues.

**Status: dashboard, repository tabs and pull request / issue lists (read-only).** The dashboard shows your own work
across GitHub. A repository has tabs for its overview (clone, branch, fork), its pull requests and its issues.

## V0 scope: read-only

- V0 reads GitHub. It writes only what the user confirms on a repository screen: clone, update a branch (no merge
  commits) and sync a fork. No comments, merges, approvals, closes or re-runs.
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
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar                 # inside a clone: that repository; elsewhere: the dashboard
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --pick          # the repository list instead of the start page
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --root ~/git    # scan this folder for clones (default: current folder)
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --repo owner/name  # open one repository
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar --version
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar whoami          # prints your login, plain text
java -jar target/gh-luna-0.0.1-SNAPSHOT.jar smoke           # renders the screen offline, for CI
```

Without a terminal (pipes, CI), `gh-luna` prints a hint and exits with code 2. `whoami` exits 1 when no token
works. `smoke` needs no terminal, network or token.

## Start page and repository tabs

- **Dashboard** (outside a clone, or `d` from anywhere): three lists of yours, newest first, up to 30 each. Your open
  pull requests, pull requests waiting for your review, and issues assigned to you. Enter opens that item's repository
  on its pull request or issue tab.
- **Repository:** `1` overview (clone, branch, changes, fork, and the one next step), `2` pull requests, `3` issues.
  The pull request and issue lists are the first 30 open items of the repository, with the selected one in full below.
  Lists are read-only: Enter does nothing there.
- **Esc** goes back to the start page the repository was opened from.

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
| --- | --- |
| `↑` `↓` or `j` `k` | Move the selection on the current list |
| `PgUp` `PgDn` `Home` `End` | Move a screen at a time, or to the first or last row |
| `Enter` | Dashboard: open the item's repository. Repository list: open the repository, or fold a group. Repository overview: the proposed update |
| `Enter`, then `Enter` again | Repository overview: confirm the proposed clone or update. Enter once shows it |
| `d` | Dashboard |
| `p` | Repository list |
| `1` `2` `3` | Repository: overview, pull requests, issues |
| `←` `→` | Repository list: fold or unfold the group under the cursor |
| `/` | Repository list: filter by name. Type, `Enter` to open, `Esc` to clear |
| `c` | Repository list: change scope (an organisation, a login, or everything) |
| `s` | Repository overview, on a fork: propose updating the fork's default branch from its upstream on GitHub (needs a token that can write) |
| `r` | Refresh what is on screen |
| `?` | Show or hide help |
| `Esc` | Close help, clear the filter or the proposal, or go back to the start page |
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
