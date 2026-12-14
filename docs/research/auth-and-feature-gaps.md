# gh-luna: auth options and V0 feature gaps

Status: research, 2026-12-14. Decision on 2026-12-14: the GitHub App login is postponed; `GH_TOKEN` and `gh auth token` stay. Status column below is updated for the repository picker change. Source of product decisions: the vault pages
`projects/github-tui.md` and `projects/github-tui-repo-picker.md`.

## 1. Where the code is today

- Token lookup (`auth/TokenSource`): `GH_TOKEN`, then `gh auth token` run as a subprocess.
- One GitHub call: `GET /user` (`github/GitHubViewerClient`), read-only in code.
- No device flow, no keyring, no refresh, no config file.

So the current design hands gh-luna whatever token `gh` holds, with no narrowing. That is the concern
raised in this session, and it is correct.

## 2. Auth options compared

| | `gh auth token` / `GH_TOKEN` (classic) | GitHub App, device flow (vault choice) | Fine-grained PAT via `GH_TOKEN` |
|---|---|---|---|
| Permissions | Classic scopes. Default `gh` login requests `repo`, which grants write on every private repo the user can reach. No read-only variant. | Fixed at app registration (read-only: Metadata, Contents, Pull requests, Issues). Enforced by GitHub, not by app code. | Chosen per token (read-only is possible). |
| Repo reach | Everything the user can access. | Only repos or orgs where the app is **installed**. Org-level installs can need an org owner's approval. | Chosen repos. Org access needs org approval. |
| Secret stored by gh-luna | None. Reads another tool's secret. | Refresh token in OS keyring (to build). | None, user supplies it. |
| Expiry | Until revoked. | Access token 8 h, refresh token 6 months (per GitHub docs). | Max 1 year, set by user. |
| Setup effort for user | Zero if `gh` is installed and logged in. | One browser login. Install the app on each account/org. | Create token in settings, copy it. |
| Works for jenkins-infra (org) | Yes, if the user is a member and the org allows OAuth/gh. | Only if the app is installed there. Likely needs an org owner. | Only if the org approves the token. |
| Native image impact | None. | Needs keyring access from a native binary. Not verified. | None. |

### What I checked on the web

- Device flow is for headless CLIs. It must be enabled in the app settings. It needs the client ID only,
  no client secret. ([GitHub docs, device flow](https://docs.github.com/en/enterprise-server@3.2/developers/apps/building-github-apps/identifying-and-authorizing-users-for-github-apps))
- A user token only reaches what both the user and the app can access. Apps installed on a repo that needs
  org-level permissions need an org owner's approval. ([GitHub docs](https://docs.github.com/en/enterprise-server@3.2/developers/apps/building-github-apps/identifying-and-authorizing-users-for-github-apps))
- Expiring user tokens are the default for new apps: access 8 h, refresh 6 months. Refresh invalidates the old pair.
  ([GitHub docs](https://docs.github.com/en/enterprise-server@3.17/apps/creating-github-apps/authenticating-with-a-github-app/refreshing-user-access-tokens))
- **Not verified:** the vault says expiring tokens become mandatory for new apps from 2027-01-05. My search
  did not find that date. Check the GitHub changelog before relying on it. Refresh is needed either way.
- Classic tokens grant access to every repo the user can reach. Fine-grained tokens can be limited to
  chosen repos. `gh` stores its token in the OS credential store, falling back to a plain-text file.
  ([gh auth login manual](https://cli.github.com/manual/gh_auth_login))

### Security risks to design for

1. **Device code phishing.** An attacker can start a device flow and ask the user to enter their code. Show the
   verification URL and user code clearly, say "only enter a code you generated", and never auto-open a URL
   with a code pre-filled.
2. **Token at rest.** Refresh tokens need the OS keyring. A plain file with `0600` is the fallback, and must be
   said out loud in the UI.
3. **Token in logs and errors.** `Token.toString()` already hides the value. Keep it that way for refresh
   and device-flow responses.
4. **Client ID is public.** Fine to ship. A client secret must never exist (the vault already says so).

## 3. Recommendation (for your decision)

The vault's GitHub App choice is still the right security target, because gh-luna can then only read, and the
read-only limit is enforced by GitHub. But the **install and approval step** is a real UX cost, and the
current picker design (personal + several orgs) depends on it. Proposed order:

1. **Default: GitHub App device flow** (`gh-luna auth login`), read-only, refresh token in the keyring.
   Start with the personal account and `jonesbusy/gh-luna`, then test an org such as `jenkins-infra` before
   promising it works.
2. **Fallback: `GH_TOKEN`**, documented as "use a read-only fine-grained token". No automatic use of
   `gh auth token`.
3. **`gh auth token` only as an explicit opt-in** (`--use-gh-token` or a config key), with a warning that it
   carries `gh`'s write scopes. This keeps the convenience but stops the silent escalation.

The one thing I cannot settle from here is whether `jenkins-infra` and your other orgs will approve the App.
That needs a test install, or an answer from an org owner.

## 4. Feature gaps against V0 scope

Scope from the vault (read-only V0). Status is what is in the repo at `87b0882`.

| # | Feature | Status | Notes |
|---|---|---|---|
| 1 | Auth: device flow login, keyring, refresh | Postponed | Decided 2026-12-14: app login waits. Only `GH_TOKEN` and `gh auth token` exist. |
| 2 | Auth: explicit `gh` opt-in, no silent fallback | Missing | Current code still falls back silently to `gh auth token`. |
| 3 | GraphQL client for batched PR and issue lists | Missing | Only REST `GET /user`. Native reflection config will be needed. |
| 4 | Pull request list with filters | Missing | |
| 5 | Pull request detail (body, reviews, comments, changed files) | Missing | |
| 6 | Issue list and detail with comment thread | Missing | |
| 7 | GitHub search syntax and quick filters | Missing | |
| 8 | Saved queries in YAML | Missing | No config file loader. |
| 9 | Repo picker: start-in-clone detection, `--repo`, remote order | Done | `--pick` forces the list. SSH host aliases are not matched yet. |
| 10 | Repo picker: local scan (depth 3), worktree de-dup | Done | Depth 3, skips hidden, `node_modules`, `target`, `build`. |
| 11 | Repo picker: personal and org groups from API | Done | Streams page by page (100 per request). A large account takes about a minute. |
| 12 | Rate-limit and error display in the TUI | Partial | Rate-limit handler is `FAIL`, so errors reach the UI as `IOException`. No reset time shown. |
| 13 | Native build verified (TamboUI in native) | Not verified | Vault: `native-image` not on PATH. Phase 0 gate. |
| 14 | `.pre-commit-config.yaml` (prek) | Done | Added; CI runs `prek run --all-files`. |
| 15 | Mock GitHub server tests | Partial | Local fake API covers `/user`, `/user/repos` and errors. No GraphQL yet. |
| 16 | Keybindings and config file | Missing | V0 needs only the fixed keys in the README. |
| 17 | Release workflow | Present, untested | `release.yml` exists. Not run for a tag yet. |
| 18 | Packaging: flake, Homebrew, jbang | Later | Vault says after v0.0.1. |

### Gaps that conflict with decisions

- **Batch approve and merge** (vault, "proposed first write feature") contradicts "V0 is read-only". It also needs
  `Pull requests: write`, which means the App's permissions change and every user must re-approve. Decide
  before any write code exists. My suggestion: keep V0 read-only and make batch PR actions the first write
  phase.

## 5. Proposed order before adding features (historical)

1. Decide the auth default (section 3) and the write question (section 4).
2. Run a device-flow spike against `gh-luna` and against one org. Record install and approval steps.
3. Verify the native build on the current skeleton (item 13). It is the cheapest gate and may change the keyring
   choice.
4. Then build the read paths: GraphQL client and mock server first, then PR list, PR detail, issues, picker.

## 6. Open questions for you

1. Accept GitHub App device flow as the default, with `GH_TOKEN` fallback and `gh` token as explicit opt-in?
2. Are you willing to install the App on `jenkins-infra` (or ask an owner), or should the picker work without org
   access in V0?
3. Keep V0 read-only, with batch approve and merge as the first write phase?
