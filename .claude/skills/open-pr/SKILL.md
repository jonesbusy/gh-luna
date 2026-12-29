---
name: open-pr
description: Open a pull request on gh-luna the way the project wants it - a plain capitalised title with no conventional prefix, one label that sets the release notes category, and a Problem/Change/Tests body. Use when a code change is finished, without waiting to be asked, unless the user wanted no code change or no pull request, and when asked to open, create or raise a pull request, or to push a branch for review.
---

# Open a pull request on gh-luna

Commits keep their conventional prefix (`feat: ...`, see `AGENTS.md`). The pull request does not: its title is what
Release Drafter copies into the release notes, and its label picks the section.

## 1. Branch

- Never open from `main`. Create `feat/<topic>` (or `fix/<topic>`, `docs/<topic>`) from an up-to-date `main`.
- Run `./mvnw verify` and `prek run --all-files` before pushing. Both must pass.

## 2. Title

- No prefix: drop `feat:`, `fix:`, `docs:`, `chore:`, `test:` and any scope.
- First letter capital, imperative, no full stop, at most about 72 characters.
- Say what the user gets, not how: `Update a pull request's branch with a merge commit or a rebase`.

## 3. Label

At most one, from the commit type. It decides the section in `.github/release-drafter.yml`.

| Commit type | Label |
| --- | --- |
| `feat` | `enhancement` |
| `fix` | `bug` |
| `docs` | `documentation` |
| dependency bump | `dependencies` |
| `chore` (build and CI included), `test`, refactor | none (lands in *Other changes*) |

A change to the build or the CI workflows is a `chore`: it takes no label. Do not create a label.

## 4. Body

Follow the earlier pull requests (for example #74):

```markdown
## Problem

Why the change is needed, or what the user could not do. Link the issue.

## Change

What changes for the user, then the GitHub calls or classes involved. Say if a new write is added and that
`docs/features.md#what-gh-luna-writes` lists it.

## Tests

- The behaviour each new test covers.
- `./mvnw verify` passes.

Closes #<issue>
```

End the body with the attribution line the session asks for, if any.

## 5. Create it

```bash
git push -u origin <branch>
gh pr create --base main --head <branch> --title "<Title>" --label <label> --body-file <file>
```

Leave out `--label` for a `chore`, `test` or refactor. Write the body to a file in the scratchpad, not inline, so Markdown and backticks survive the shell. Report the pull
request URL. Never merge it.
