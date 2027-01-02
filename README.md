<div align="center">

# 🌙 luna

**Review pull requests, follow CI and work with coding agents from your terminal.**

[![CI](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml/badge.svg)](https://github.com/jonesbusy/gh-luna/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/jonesbusy/gh-luna)](https://github.com/jonesbusy/gh-luna/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[Why Luna](#why-luna) · [Install](#install) · [Quick start](#quick-start) · [Screenshots](#screenshots) · [Docs](#documentation)

</div>

## Why Luna?

In 2026, AI-generated code changed how I work. I started building Luna to bring the parts of my
workflow together in one terminal. I wanted to go from a GitHub issue to an agent session, then back to
the pull request to review the code.
GitHub is still at the centre of my workflow. These days I barely open the GitHub web app.

I also built Luna to manage [multiple repositories](docs/features.md#repositories). I can clone a project,
update local branches and sync forks from the same list. When reviews pile up, I can select several pull
requests and [approve, merge or label them in a batch](docs/features.md#bulk-changes), from the
dashboard, a repository or the results of a [search](docs/features.md#search) across GitHub.

I can give an agent its own Git worktree and keep reviewing another pull request.
When the agent needs me, I can jump straight back to its session. I use [Herdr](https://herdr.dev), a terminal
multiplexer, for that part of the workflow.

I'm keeping development solo for now. If people find Luna useful, I may open it up to contributions later.
In the meantime, give it a try at your own risk :D

![gh-luna demo: merge a pull request, read a job log, open an issue, hand it to a coding agent, then follow three agents](docs/demo/gh-luna.gif)

[Watch the screencast (MP4)](docs/demo/gh-luna.mp4)

## Install

With the [GitHub CLI](https://cli.github.com/) on Linux, macOS with Apple silicon or Windows, sign in once and install the extension.

```sh
gh auth login
gh extension install jonesbusy/gh-luna
gh luna
```

Update with `gh extension upgrade luna`. You'll need Git on your `PATH` and a UTF-8 terminal
at least 60×16 cells in size (80×24 recommended).

<details>
<summary>Homebrew, Scoop, Nix and standalone downloads</summary>

**Homebrew** (macOS and Linux)

```sh
brew install jonesbusy/tap/gh-luna
```

**Scoop** (Windows)

```powershell
scoop bucket add jonesbusy https://github.com/jonesbusy/scoop-bucket
scoop install jonesbusy/gh-luna
```

**Nix** (flake)

```sh
nix run github:jonesbusy/gh-luna
```

**Release archives:** download the zip for your platform from the
[latest release](https://github.com/jonesbusy/gh-luna/releases/latest), unzip it, and run `bin/gh-luna`
(`bin/gh-luna.exe` on Windows). The runner JAR, `gh-luna-X.Y.Z.jar`, needs Java 25.

Run `gh-luna` in place of `gh luna` with these installations.

</details>

## Quick start

Run `gh luna` inside a clone to open its repository. Start elsewhere to see your dashboard,
or explore the [demo repository](https://github.com/jonesbusy/demo-luna) with `gh luna --repo jonesbusy/demo-luna`.

| Task | Press |
| --- | --- |
| Move, open, go back | `↑` `↓`, `Enter`, `Esc` |
| Find your work | `d` dashboard, `N` inbox, `p` repositories |
| Browse a repository | `1` overview, `2` pull requests, `3` issues, `4` Actions, `5` releases, `6` discussions |
| Review a pull request | `v` diff, `c` on a line to comment, `w` to write a review |
| Follow a link | `J` for related items, GitHub Actions runs, files and commit diffs, `@` for the author |
| Open the repository overview | `g` on a dashboard, Search, inbox, feed or Agents row, or in a code search preview |
| Search GitHub | `Tab` to Search, `/` to type, `←` `→` to move in the text, `space` or `Ctrl+A` to mark results for a bulk change, `c` for code; `g` on a repository searches its code |
| Work with agents | `:` ask, `;` see sessions, `Y` on the overview to see worktrees |
| Find a shortcut or quit | `?` then `/` to search help, `q` to quit |

[Local coding agents](docs/features.md#coding-agents) use their own CLI login and billing.
Delegating changes requires Herdr. Herdr App supports read-only questions.

> [!WARNING]
> Luna uses the full permissions of `GH_TOKEN` or your GitHub CLI token. Check the confirmation before making
> changes and open only trusted clones. See [what Luna writes](docs/features.md#what-gh-luna-writes),
> [token permissions](docs/configuration.md#authentication) and [trusted folders](docs/configuration.md#trusted-folders).

## Screenshots

Explore [demo-luna](https://github.com/jonesbusy/demo-luna) in twelve screens. Select any image for the full-size view.

| Read the README beside the file tree | Open a file with syntax highlighting |
| --- | --- |
| ![Read the README beside the file tree](docs/demo/screenshots/readme.png) | ![Open a file with syntax highlighting](docs/demo/screenshots/files.png) |

| Check the conversation and CI results | Inspect the patch with `v` |
| --- | --- |
| ![Check the conversation and CI results](docs/demo/screenshots/pr.png) | ![Inspect the patch with `v`](docs/demo/screenshots/diff.png) |

| Draft a review with `w` | Jump from the PR to its issue with `J` |
| --- | --- |
| ![Draft a review with `w`](docs/demo/screenshots/review.png) | ![Jump from the PR to its issue with `J`](docs/demo/screenshots/jump.png) |

| Choose an agent and check remaining quotas (sample values) | Switch between Read-only and Write with `Tab` |
| --- | --- |
| ![Agent picker with sample plan quotas](docs/demo/screenshots/picker.png) | ![Codex prompt in Write mode with Read-only available](docs/demo/screenshots/prompt.png) |

| See which agent needs you with `;` | Switch worktrees with `Y` |
| --- | --- |
| ![See which agent needs you with `;`](docs/demo/screenshots/agents.png) | ![Switch worktrees with `Y`](docs/demo/screenshots/worktrees.png) |

| Pick a linked PR from the README with `J` | See @jonesbusy’s public pins with `@` |
| --- | --- |
| ![Pick a linked PR from the README with `J`](docs/demo/screenshots/links.png) | ![See @jonesbusy’s public pins with `@`](docs/demo/screenshots/profile.png) |

## Documentation

| Guide | Contents |
| --- | --- |
| [Features](docs/features.md) | Every screen and action, and the full list of what gh-luna writes |
| [Keys](docs/keys.md) | Every key binding |
| [Configuration](docs/configuration.md) | Command line, authentication, themes, filtering and sorting, cache, trusted folders, requirements |
| [Development](docs/development.md) | Building from source, tests, project layout, releases |
