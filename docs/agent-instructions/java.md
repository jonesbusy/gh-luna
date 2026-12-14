# Java code

## Layout

- Packages under `io.github.jonesbusy.ghluna`: `cli` (picocli commands), `auth` (token lookup), `github` (read-only
  GitHub calls), `repo` (remotes, clone scan, catalog), `git` (local git status), `tui` (state, keys, views, loop).
- Put a new class in the package that owns its concern. Do not add a package without a clear new concern.

## State and views

- Keep state transitions and views pure. A view takes state and a size and returns an element. It does no I/O.
- Model values as records (`Token`, `Viewer`, and the variants of `RepoInfo`). Reject invalid values in the
  constructor, as `Token` does with its blank check.
- Long calls run off the UI thread. Each request carries an id, and a result for an older request is dropped, so a
  slow response never overwrites a newer screen.

## Quarkus wiring

- Annotate a bean `@Singleton`. Put `@Inject` on the public no-argument constructor, which delegates to a
  package-private constructor that takes the dependency. Tests use the package-private one with a local endpoint.
- Keep Quarkus out of the domain classes. Only the entry points and beans carry framework annotations.

## Errors

- Map HTTP errors in one place (`GitHubConnection.failure`). A 401 becomes `RejectedTokenException`. Other errors
  become an `IOException` that names the status and the URL without its query string.
- Report rate limits as errors. Do not wait for them. This is set in `GitHubConnection.open`.
- Strip a secret from any message that a library builds. The code already does this in `AccountLookup` and
  `RepoLister`: follow that pattern.

## Comments

- Write a comment only for a reason the code cannot show: a platform quirk, a defensive guard, or a trade-off.
  Do not describe what the code does.
- Keep them to one line where possible. Existing examples: "Defensive: never surface the secret, even if a library put
  it in a message", and "Never block the UI for minutes: report limits as errors instead of waiting".
- Javadoc goes on public types and on non-obvious behaviour. One sentence is enough.

## Formatting

- Spotless runs palantir-java-format and removes unused imports. The build fails on unformatted code.
- LF line endings, 4-space indent, UTF-8 (see `.editorconfig`).
