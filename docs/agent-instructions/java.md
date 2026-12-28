# Java code

## Layout

- Packages under `io.github.jonesbusy.ghluna`: `cli` (picocli commands), `auth` (token lookup), `github` (read-only
  GitHub calls), `repo` (remotes, clone scan, catalog), `git` (local git status), `process` (running `git` and `gh`
  with a deadline), `agent` (the user's coding agents, run read-only), `tui` (state, keys, views, loop).
- Run a local command through `Processes.run`: it reads the output on its own thread and stops the command and its
  children at the deadline. Never read a process's output before waiting for it with a timeout.
- Run a command that answers over minutes through `LiveCommand`: lines as they arrive, a stop, a deadline.
- Start a coding agent through `Agents` only. It is what checks `AgentTrust`, and what keeps GitHub's token, the terminal's variables and programs
  from inside the repository away from the agent. A new agent is a constant of `AgentKind` with its `Transcript`,
  and its `ModelListing` and `QuotaRequest`: commands that call no model and leave nothing behind, or none.
- Put a new class in the package that owns its concern. Do not add a package without a clear new concern.

## State and views

- Keep state transitions and views pure. A view takes state and a size and returns an element. It does no I/O.
- Model values as records (`Token`, `Viewer`, and the variants of `RepoInfo`). Reject invalid values in the
  constructor, as `Token` does with its blank check.
- A record with many components changes them by name, through its private `Copy` class and `copy` method (`RepoWork`,
  `SecurityPopup`, `AgentList`): `copy(next -> next.popup = value)`. Only `Copy.made()` and the factory methods call the
  canonical constructor, so two components of the same type cannot be swapped, and a new one is added in one place.
- Group the components that change together in a small record of their own, as `RepoWork.ItemList` does, and keep the
  accessors that the callers read on the outer record.
- Long calls run off the UI thread. Each request carries an id, and a result for an older request is dropped, so a
  slow response never overwrites a newer screen.
- Give each kind of request its own id (`OpenRepo` keeps one for the details, one for the lists, one for a change), so
  a newer request of one kind never drops the answers of another. Match a result by its id, not by the screen on view:
  the user may have left that screen.

## Quarkus wiring

- Annotate a bean `@Singleton`. Put `@Inject` on the public no-argument constructor, which delegates to a
  package-private constructor that takes the dependency. Tests use the package-private one with a local endpoint.
- Keep Quarkus out of the domain classes. Only the entry points and beans carry framework annotations.

## Errors

- Map HTTP errors in one place: `GitHubHttp`. A 401 becomes `RejectedTokenException`. Other errors become an
  `IOException` with GitHub's own message (`GitHubHttp.failure`), or with the status and the path without its query
  string when GitHub gave none or the bare message is too vague (`GitHubHttp.listFailure`).
- Report rate limits as errors. Do not wait for them, and do not retry: `GitHubHttp` does neither.
- Strip a secret from any message that a library builds. The code already does this in `AccountLookup` and
  `RepoLister`: follow that pattern.

## Comments

- Write a comment only for a reason the code cannot show: a platform quirk, a defensive guard, or a trade-off.
  Do not describe what the code does.
- Keep them to one line where possible. Existing examples: "Defensive: never surface the secret, even if a library put
  it in a message", and "Never block the UI for minutes: report limits as errors instead of waiting".
- Javadoc goes on public types and on non-obvious behaviour. One sentence is enough.

## Formatting

- Spotless runs palantir-java-format, orders the imports and removes the unused ones. The build fails on unformatted
  code.
- Import every type: no fully qualified name in the code. `spotless:apply` replaces most of them with an import, but it
  misses a few, so do not rely on it. The only exception is a type whose simple name is already taken in the file, such
  as `github.Commit` in `RepoPopup`, which has its own `Commit`.
- Do not add Spotless's `indent` step: it also turns the tabs inside a text block into spaces, which changes the string.
- LF line endings, 4-space indent, UTF-8 (see `.editorconfig`).
