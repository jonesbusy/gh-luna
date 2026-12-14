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
- A terminal with UTF-8, at least 60×16 (designed for 80×24; from 100 columns the overview puts its tiles side by
  side). Colours follow the terminal: 24-bit when `COLORTERM` is `truecolor` or `24bit`, 256 colours when `TERM`
  contains `256color`, the 16 ANSI colours otherwise. `NO_COLOR` or `TERM=dumb` gives a monochrome screen, where key
  chips and the selection are reversed, and every status also shows a symbol (`✓`, `!`, `✗`).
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

The header band holds the tab strip: `Tab` moves to the next tab and `Shift+Tab` to the previous one. Each screen is
made of tiles; the tile that holds the selection has the accent border, and the selected item is shown in full in the
tile underneath. The status bar lists the keys that work on the screen, as chips; inside a repository it always
shows `esc` and where it goes back to. On a narrow terminal the least useful hints give way, never `? help` or `q quit`.

- **Dashboard** (outside a clone, or `d` from anywhere): three tiles of yours, newest first, up to 30 each. Your open
  pull requests, pull requests waiting for your review, and issues assigned to you. `↑` `↓` move inside the focused tile
  only; `PgUp` `PgDn` move the focus to the previous or next tile, and each tile keeps its own selection. The focused
  tile takes the room; the others show their first three items. Enter opens that item's repository on its pull request or issue
  tab. `Tab` switches to the repository list.
- **Repository:** `Tab` or `1` overview (a local clone tile, a GitHub tile, and the one next step), `2` pull requests,
  `3` issues.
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
| `↑` `↓` or `j` `k` | Move the selection on the current list; on the dashboard, inside the focused tile |
| `PgUp` `PgDn` | Move a screen at a time. Dashboard: focus the previous or next tile |
| `Home` `End` | First or last row (of the focused tile on the dashboard) |
| `Enter` | Dashboard: open the item's repository. Repository list: open the repository, or fold a group. Repository overview: confirm the proposal. Enter never starts an operation by itself |
| `u` | Repository overview: propose the update (a pull, or a switch to the default branch and a pull), then `Enter` confirms |
| `Tab` `Shift+Tab` | Next or previous tab: Dashboard and Repositories at home, the repository's tabs inside one |
| `d` | Dashboard |
| `p` | Repository list |
| `1` `2` `3` | Repository: overview, pull requests, issues |
| `←` `→` | Repository list: fold or unfold the group under the cursor |
| `/` | Repository list: filter by name. Type, `Enter` to open, `Esc` to clear |
| `c` | Repository list: change scope (an organisation, a login, or everything). Repository overview, not cloned yet: propose the clone, then `Enter` confirms |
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
- Releases: [Release Drafter](.github/workflows/release-drafter.yml) keeps a draft release for the next version
  up to date on `main`. Push a bare `X.Y.Z` tag (no `v` prefix, no pre-release suffix). `release.yml` builds native
  executables for Linux x64, Linux arm64, macOS arm64 and Windows x64, plus the runner JAR, attaches them with
  `SHA256SUMS` to that draft, and publishes it.
- Research notes on auth and the feature gaps: [docs/research/auth-and-feature-gaps.md](docs/research/auth-and-feature-gaps.md).

## License

MIT, see [LICENSE](LICENSE).
