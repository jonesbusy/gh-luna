<div align="center">

# 🌙 gh-luna

**Your GitHub pull requests, issues, Actions and releases, in one terminal UI.**

[![CI](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml/badge.svg)](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/jonesbusy/gh-luna)](https://github.com/jonesbusy/gh-luna/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[Features](#features) · [Install](#install) · [Quick start](#quick-start) · [Docs](#documentation)

</div>

```text
 ◆ gh-luna    Dashboard   Inbox 2   Repositories                         v1.2.3
╭ Your pull requests 3 ────────────────────────────────────────────────────────╮
│ › ● #42    Change 42                                 octocat/gh-luna      3h │
│   ● #43    Change 43                                 octocat/gh-luna      3h │
│   ● #5     Change 5                                  octocat/dotfiles     3h │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Review requested 0 ──────────────────────────────────────────────────────────╮
│ None                                                                         │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Assigned to you 4 ───────────────────────────────────────────────────────────╮
│   ● #7     Problem 7                                 octocat/dotfiles     1d │
│   ● #8     Problem 8                                 octocat/gh-luna      1d │
│   … 1 more                                                                   │
╰──────────────────────────────────────────────────────────────────────────────╯
╭ Reviewed by you 1 ───────────────────────────────────────────────────────────╮
│   ● #100   Change 100                                octocat/dotfiles     3h │
╰──────────────────────────────────────────────────────────────────────────────╯
  ↑↓  move  space  mark  i  assign me  enter  open  ?  help  q  quit
```

gh-luna shows your own work across every repository, then lets you dive into any repository's pull requests, issues,
workflow runs and releases without leaving the terminal. It reads freely and changes something only after you
confirm it.

## Features

- **Dashboard:** your pull requests, review requests, everything assigned to you, and the open pull requests you
  already reviewed, in one screen.
- **Inbox:** your unread GitHub notifications. Open a thread on its screen, mark it read or done, or unsubscribe from it.
- **Repositories:** local clones merged with every repository your token can reach. Clone, update, switch branch,
  fork and sync, with a read-only file viewer.
- **Pull requests:** reviews, checks, diff, commits (each with its own diff), comments, and the issues they close. Approve (or withdraw your approval), merge (with auto-merge),
  update the branch (merge commit or rebase), toggle draft, re-run a flaky check, or ask Copilot for a review.
- **Issues:** read, comment, label, assign, close, and create new ones from the repository's templates. `J` jumps
  between an issue and the pull requests that close it.
- **GitHub Actions:** browse runs and jobs, read job logs opened at the first error, re-run a job, start
  `workflow_dispatch` workflows, and approve the runs of a fork's pull request that wait for a maintainer, after a
  warning.
- **Releases:** notes, assets and download links copied to the clipboard.
- **Bulk changes:** mark items with `space`, then approve, merge, close, draft, label or assign them all at once.
- **GitHub-style filters:** `/` with qualifiers like `label:bug -is:draft`, and `S` to sort.
- **Works offline:** lists are cached on disk and shown instantly, and the `local` scope needs no token at all.
- **Fits your terminal:** native binaries for Linux, macOS and Windows, mouse support, six themes, and `NO_COLOR`.

See [all features](docs/features.md) for the details.

> [!IMPORTANT]
> Every change, on GitHub or on disk, opens a popup that names it exactly, and runs only when you press `Enter`. See
> [what gh-luna writes](docs/features.md#what-gh-luna-writes).

## Install

**GitHub CLI extension** (Linux, macOS on Apple silicon, Windows)

```sh
gh extension install jonesbusy/gh-luna
gh luna
```

Update with `gh extension upgrade luna`. It uses your `gh auth login` token.

**Homebrew** (macOS and Linux)

```sh
brew install jonesbusy/tap/gh-luna
```

**Nix** (flake)

```sh
nix run github:jonesbusy/gh-luna
```

**Release archives:** download the zip for your platform from the
[latest release](https://github.com/jonesbusy/gh-luna/releases/latest), unzip it, and run `bin/gh-luna`
(`bin/gh-luna.exe` on Windows). The runner JAR, `gh-luna-X.Y.Z.jar`, needs Java 25.

You also need `git` on the `PATH` and a UTF-8 terminal of at least 60×16 (80×24 recommended).

## Quick start

```sh
gh auth login              # or: export GH_TOKEN=<token>
gh-luna                    # inside a clone: that repository; elsewhere: the dashboard
```

Then:

| Key | Action |
| --- | --- |
| `↑` `↓` / `Enter` | Move and open |
| `d` / `N` / `p` | Dashboard / inbox / repository list |
| `1` – `5` | Overview, pull requests, issues, actions, releases |
| `/` / `S` | Filter / sort |
| `o` | Open link |
| `?` | Help |
| `q` | Quit |

Other useful commands:

```sh
gh-luna --pick             # start on the repository list
gh-luna --root ~/git       # scan this folder for clones
gh-luna --repo owner/name  # open one repository
```

> [!WARNING]
> gh-luna uses the token from `GH_TOKEN` or `gh auth token` with its full access, not read-only access. See
> [authentication](docs/configuration.md#authentication) for fine-grained token permissions.

## Documentation

| Guide | Contents |
| --- | --- |
| [Features](docs/features.md) | Every screen and action, and the full list of what gh-luna writes |
| [Keys](docs/keys.md) | Every key binding and the mouse |
| [Configuration](docs/configuration.md) | Command line, authentication, themes, filtering and sorting, cache, requirements |
| [Development](docs/development.md) | Building from source, tests, project layout, releases |
