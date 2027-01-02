# Configuration

[← Back to README](../README.md) · [Features](features.md) · [Keys](keys.md)

## Command line

| Command | What it does |
| --- | --- |
| `gh-luna` | Start the TUI: inside a clone, the repository of its `origin` remote (then `upstream`, `github`, any other GitHub remote), the dashboard elsewhere |
| `gh-luna --pick` | Start on the repository list, even inside a clone |
| `gh-luna --root ~/git` | Scan this folder (default: the current folder) and up to three levels below it for clones |
| `gh-luna --repo owner/name` | Open one repository |
| `gh-luna whoami` | Print your GitHub login as plain text (exit code 1 when no token works) |
| `gh-luna smoke` | Render the first screen offline, for CI (no terminal, network or token needed) |
| `gh-luna --version` | Print the version |

Without a terminal (pipes, CI), `gh-luna` prints a hint and exits with code 2.

## Authentication

gh-luna reads a token from `GH_TOKEN`, then from `gh auth token` (the GitHub CLI login). Without a token, the
repository list shows local clones only.

The GitHub branch list reads classic protection with the branch names using the same token. It requests no extra scopes.

To open a pull request without a clone, a fine-grained token needs `Contents: Read-only` for the branches and
head commit and `Pull requests: Read and write` to open the pull request.

With a fine-grained token, the releases tab (including tag comparisons) needs the repository permission `Contents: Read-only`, the actions tab and
the job logs need `Actions: Read-only`, and running a workflow needs `Actions: Read and write` (and
`Contents: Read-only`, to read the workflow file). Approving a workflow run held for a maintainer needs
`Actions: Read and write`, and `Pull requests: Read-only` for the warning to list the files the pull request changes. A classic token needs the `workflow` scope to run a workflow.
For an issue transfer (`T`), use a token that can access both repositories and write issues in both.
Creating a branch for an issue (`b`) needs a classic token with the `repo` scope (`public_repo` is enough for a public
repository), or a fine-grained token with `Contents: Read and write` and `Issues: Read and write`. Forking first also
needs `Administration: Read and write`.
Deleting a fork needs the `delete_repo` scope: `gh auth refresh -s delete_repo`.
Listing your saved replies in an editor (`Ctrl+R`) needs the `read:user` scope: `gh auth refresh -s read:user`.
The `starred` scope of the repository list and the overview's stars need the account permission `Starring: Read-only`
with a fine-grained token, and starring or unstarring (`*`) needs `Starring: Read and write`.

The security alerts (`$`) need write access to the repository or more, and a token that may read them: a classic
token with the `security_events` scope (or `repo`, which includes it; `gh auth refresh -s security_events` adds it to
the GitHub CLI login), or a fine-grained token with the repository permission `Dependabot alerts: Read-only`, and
`Code scanning alerts: Read-only` for the code scanning tab, `Secret scanning alerts: Read-only` for the secret
scanning tab. GitHub shows secret scanning alerts only to the repository's admins (and an organisation's owners and
security managers). The advisories tab needs admin access to the repository or the security manager role, and a
classic token with the `repo` scope (`gh auth refresh -s repo`) or a fine-grained token with `Repository security
advisories: Read-only`. Finding the pull request that fixes an alert also reads pull requests (`Pull requests: Read-only`),
and opening the file of a code scanning alert or of a secret's place reads the repository's contents (`Contents:
Read-only`). Dismissing an alert (`x`) is a write: the same classic scope (`security_events` or `repo`), or the
fine-grained permission of its kind set to `Read and write` (`Dependabot alerts`, `Code scanning alerts`, `Secret
scanning alerts`), and the same access (write access, admin access for secret scanning). Reopening one (`x` on a
dismissed alert) needs the same. The doctor (`!`) says whether the token's scopes read the alerts, and for a
fine-grained token names these permissions.

The inbox needs a classic token with the `notifications` or `repo` scope; `gh auth login` grants `repo`. GitHub
refuses notifications to fine-grained tokens, so with one in `GH_TOKEN` the inbox says so and the rest of gh-luna keeps
working. `gh auth refresh -s notifications` adds the scope to the GitHub CLI login.

`!` opens the doctor, which shows where the token came from, its kind, its scopes and the ones gh-luna uses that it
lacks, and how much of each rate limit is left (see [Doctor](features.md#doctor)).

> [!WARNING]
> Both sources give the token's full access, not read-only access. The GitHub CLI login grants `repo` by default,
> which includes write access to every private repository you can reach. gh-luna never prints the token.

### GitHub Packages

Package browsing uses the same login. For a classic token, grant `read:packages` and make sure the account has read access to the package. With GitHub CLI, use `gh auth refresh -h github.com -s read:packages`.

## Colours

`GH_LUNA_THEME` picks the palette: `luna` (the default), `dracula`, `catppuccin` (Mocha), `njord`, `carbonfox`, or
`classic`, the colours of the first releases. An unknown name keeps the default.

```sh
GH_LUNA_THEME=dracula gh-luna
```

Labels keep the colours they have on GitHub, lightened when one is too dark to read on a dark screen. Branch and
repository names have a colour of their own, and statuses are green, yellow or red by what they mean. In the lists,
the last activity is green within a week, yellow within a month, and red after. On the repository list, `private`,
`fork` and `archived` have their own colours. In the file tree, folders stand out from files, and dotfiles step back.

A terminal with `COLORTERM=truecolor` shows the palette as it is, one with 256 colours its nearest match, and others
the 16 ANSI colours. `NO_COLOR` gives a monochrome screen, where every status still carries a symbol. All palettes are
made for a dark background.

## Filtering and sorting

In a diff, file viewer or loaded job log, `/` [finds text](features.md#find-in-a-text) locally. It leaves
all rows visible and ignores case. List qualifiers and sorting do not apply there.

`/` takes a filter in the manner of GitHub's search box. Each word must appear somewhere in the item, `-` in front of
a word or qualifier excludes what it matches, and double quotes keep spaces together (`label:"good first issue"`). A
qualifier gh-luna does not know is matched as plain text. While you type, the filter line lists the qualifiers the
list knows, narrowed to the ones the current word could become (`is:` shows `is:fork is:archived …`). `Tab` completes
the word at the caret as far as those qualifiers agree (`is:f` becomes `is:fork`). A qualifier with no value yet, such as `label:`
half typed, is left out, so the list does not empty while you type. Moving the cursor stops typing and keeps the
keyword: the keys act on the filtered list again (`a` archives the repository under the cursor), and `/` types on.

`←` `→` move the caret in the text, so a word in the middle can change without typing the rest again: letters, a
paste and `Backspace` act at the caret, and `Delete` erases after it. This holds for every filter, search and name
typed on one line, popups included. The branch, tag and topic popups keep `Delete` for the row under the cursor.

| List | Qualifiers |
| --- | --- |
| Dashboard tiles, pull requests and issues tabs | `label:` and `author:` (a whole name, as on GitHub), `repo:`, `branch:`, `no:label`, `is:pr`, `is:issue`, `is:open`, `is:closed`, `is:merged`, `is:draft`, `is:pinned`, `is:sub-issue`, `is:parent`, `is:blocked`, `is:blocking`, `is:stale`, `is:stacked` (in a stack of pull requests), `review:` (`approved`, `changes_requested`, `required`, `none`) |
| Repository list | `owner:`, `is:fork`, `is:archived`, `is:private`, `is:public`, `is:cloned`, `is:gone` |
| Branch picker (`b`) | `remote:`, `is:gone`, `is:local`, `pr:merged`, `pr:open`, `pr:closed`, `pr:none` |
| Actions tab | `workflow:`, `branch:`, `event:`, `actor:`, `is:failing`, `is:pending`, `is:passing`, `is:neutral` |
| Releases tab | `tag:`, `author:`, `is:latest`, `is:prerelease`, `is:draft`, `is:release` (neither a draft nor a pre-release) |
| Discussions tab | `category:`, `author:`, `label:`, `is:open`, `is:closed`, `is:answered`, `is:unanswered`, `is:pinned`, `is:locked` |
| Inbox | `repo:`, `reason:` (`mention`, `review_requested`, `assign`…), `is:unread`, `is:read`, `is:pr`, `is:issue`, `is:release`, `is:discussion`, `is:commit`, `is:ci`, `is:alert` |
| Security popup (`$`), Dependabot | `severity:` (`critical`, `high`, `medium` or `moderate`, `low`), `ecosystem:`, `package:`, `manifest:`, `scope:` (`runtime`, `development`), `has:patch` (a patched version exists), `has:fix` (GitHub links a fixing pull request: asked once the filter names it), `is:direct`, `is:transitive`, `epss:` (a percentage with `>`, `>=`, `<`, `<=` or `=`, a bare number meaning at least: `epss:>1`; an unrated alert never matches), `is:open`, `is:dismissed` (auto-dismissed too), `is:fixed` |
| Security popup, code scanning | `severity:` (`critical` to `low`, or the rule's own `error`, `warning`, `note`), `tool:`, `rule:`, `path:`, `tag:`, `cwe:` (`22` or `CWE-022`), `branch:`, `is:open`, `is:dismissed`, `is:fixed` |
| Security popup, secret scanning | `validity:` (`active`, `inactive`, `unknown`), `provider:`, `type:` (the kind of secret), `is:bypassed`, `is:public`, `is:multi-repo`, `is:generic` (a generic secret: a private key, an authentication header, a connection string, a password), `is:open`, `is:resolved`. The secret is never matched: the filter sees only what the rows show |
| Security popup, advisories | `severity:`, `state:` (`triage`, `draft`, `published`, `closed`, `withdrawn`), `is:private` (triage or draft), `cve:`, `ecosystem:`, `package:`, `reporter:` (a login credited as reporter or finder, or the author of a private report), `credit:` (a login credited with any part) |
| Agents screen (`;`), agents tab of a repository | `repo:`, `agent:` (`claude`, `opencode`, `pi`, `codex`, `copilot`, `hermes`), `is:working`, `is:needs-you`, `is:done`, `is:failed`, `is:stopped`, `is:running`, `is:ended`, `is:question`, `is:write`, and where the work runs: `is:local`, `is:cloud`, `is:review` |
| Feed | `type:` (`push`, `pr`, `review`, `issue`, `comment`, `release`, `star`, `fork`, `create`, `delete`, `wiki`, `discussion`, `member`, `public`, `other`), `repo:`, `actor:` (part of a login, so `-actor:bot` leaves out every bot). Kept between runs: see [Feed filter](#feed-filter) |

For example, `-is:draft label:bug` keeps the pull requests and issues labelled bug that are not drafts.

`S` opens a popup with the orders of the list, the cursor on the current one: `↑` `↓` choose, `Enter` sorts and `Esc`
closes it unchanged. The tile title names an order other than the default, for example `5 · by title`. The cursor
stays on the item it was on. Each dashboard tile and repository tab keeps its own order, and each kind of alert in the
security popup its own while the popup is open (its count reads `40 open · by package`). There, ties fall back to the
default order, then to the alert's number, so the list never jumps between reads.

| List | Orders (default first) |
| --- | --- |
| Pull requests and issues | Most recently updated, least recently updated, newest, oldest (when each was opened), title, author, assignee (unassigned last), labels (unlabelled last); where the list holds pull requests (the dashboard tiles and the pull requests tab) also ready for review (drafts last); on the dashboard also by repository |
| Repository list | Name, most recent push (local clones stay on top) |
| Actions tab | Newest, oldest, failing first, workflow, branch, longest first |
| Releases tab | Newest, oldest, tag, most downloaded |
| Discussions tab | Recently updated, least recently updated, newest, oldest, most upvoted, most commented, title, category |
| Inbox | Newest, oldest, unread first, repository, reason |
| Agents screen, agents tab of a repository | Needs you (then newest), newest, oldest, running first, repository, agent; the runs of this machine before those on GitHub |
| Security popup (`$`), Dependabot | Severity (worst, then newest), newest, oldest, package, manifest, EPSS (highest first, unrated last) |
| Security popup, code scanning | Severity, newest, oldest, rule, file (then line), tool |
| Security popup, secret scanning | Validity (the severity gh-luna gives a secret), newest, oldest, kind of secret, provider |
| Security popup, advisories | Severity, recently updated, newest published (unpublished last), state (triage, draft, published, closed, withdrawn), GHSA, reporter (nobody known last) |

In the default order, a repository's open pinned issues (GitHub allows three) come first in its issues tab, as on
GitHub. Their status column reads `pinned`, so you can see why they break the order.

Each order sorts on what every row already holds: GitHub's listings do not give a pull request's reviews, checks or
conflicts, so those are not orders. The first two show in their own columns once read; filter with `is:draft`, or open
the pull request to see its conflicts. In a repository,
newest and oldest follow the numbers; on the dashboard they compare when each item was opened, across repositories.

An order other than the default sorts the items read so far. On a repository with more pull requests or issues than
gh-luna has read, the tile title counts them (`100 of 4210 · by title`), and the older items read as you scroll take
their place in the order instead of going to the end. GitHub lists by last update, so the oldest pull request of a
large repository appears under `oldest` once the list has been read that far back.

## Searching GitHub

The Search tab sends your query to GitHub on `Enter`. It searches issues and pull requests across repositories
your token can access, independently of the repository picker. Results load one page at a time as you reach
the last row, up to GitHub’s 1,000-result limit. If you exhaust the search quota, the error shows the reset time.
[Code searches](features.md#search-code) have a limit of their own, 10 a minute. Pressing `g` on a result or in its file preview
opens the repository overview without repeating the search.

A repository's pull requests and issues tabs hold the newest items first, and read older ones as you scroll. On a
repository with thousands of them, the filter would only look at the ones read so far. There, while you type the
filter, `Enter` asks GitHub's search for the same keyword instead of opening the item under the cursor, and the tab
shows what GitHub found beside the items it holds, in the tab's order. The tile title counts them (`77 found on
GitHub`). A tab that holds every item filters it here, with no search.

Posting discussion comments requires write access to Discussions. A refused post keeps the draft.

Answer controls require an answerable category and GitHub permission for the selected entry.

Discussion forms come from `.github/DISCUSSION_TEMPLATE/<category-slug>.yml` in the selected repository. The editor uses the title and body. GitHub’s creation API has no field for template labels or poll options.

GitHub decides whether you can manage a discussion. It exposes no permission flag for locking, so the action reports GitHub’s decision after confirmation.

Discussion notifications open without marking them read. A missing or ambiguous title becomes the Discussions filter.

On issues, pull requests and open comments, `J` opens GitHub repositories, Actions runs, files and commits in gh-luna. File and commit links use GitHub even if you have a clone. No checkout or extra configuration is needed.

Discussion links in agent answers open in gh-luna with Enter or `J` without any extra configuration.

Inside a discussion, [`J`](keys.md#actions-releases-and-discussions) lists links in the selected entry without changing the tab filter.
GitHub controls which entries allow reactions and upvotes. `W` changes notifications for the whole discussion,
including when the cursor is on a reply. Subscribing to an ignored discussion turns notifications back on.

The [discussions tab](features.md#discussions) works the same way, with its own qualifiers. GitHub wants the whole name
of a category: gh-luna completes a part of one (`category:design`) when a single category read so far holds it.

The filter's language is GitHub's, so the keyword is sent as typed, in the repository and the kind of the tab, and
for open items only unless `c` lists closed ones too. Some differences remain:

- A word also matches the description and the comments on GitHub, so a result can show without the word in its title.
- `branch:` is sent as `head:`. Qualifiers gh-luna does not know, such as `milestone:` or `assignee:`, are sent as
  they are.
- `is:stale`, `is:pinned`, `is:sub-issue`, `is:parent`, `is:blocked`, `is:blocking`, `is:stacked` and `repo:` are gh-luna's own:
  they are left out of the search and checked on what GitHub found. A keyword made of these only is not searched.
- Stale items are hidden only as the list opens: once GitHub answered, every match shows, stale or not.

GitHub's search gives its results 100 at a time, the most recently updated first. As the cursor nears the end, the
next 100 are read, as the list reads its own older pages, and the tile says how many are read of what GitHub found
(`200 of 1271 found on GitHub`). GitHub's search lists no more than 1000: narrow the keyword to reach the others.
Another keyword shows the list's own matches until `Enter` searches it, and `Esc` gives
the list back as it was. `Enter` while typing always searches, a keyword already searched included, as far as you scrolled. `r` searches again as far as you scrolled, and `c` from the start, with the
list. Search results are not saved. GitHub allows 30
searches a minute: when they are spent, the tab says until when.

### Repositories of any owner

The repository list holds your clones and the repositories of its scope. To reach one of another owner without
knowing its owner, type a keyword after `/` and press `Enter`: gh-luna asks GitHub's repository search for it. What
GitHub finds shows beside the list's own matches, a repository the list holds in its group and the others under
`Found on GitHub`, in GitHub's best-match order with their stars (`★ 41.2k`), so the original project comes before its
forks. `Enter` on one opens it on its repository screens without cloning it, and `Esc` there comes back to the
search. The tile title counts what GitHub found (`2417 found on GitHub`). The `local` scope asks GitHub for nothing,
so it does not search.

The keyword is GitHub's language, with the list's qualifiers turned into GitHub's:

- A word matches the name, the description and the topics on GitHub, so a result can show without the word in its
  name.
- Forks are found too, unless the keyword says otherwise: `is:fork` finds forks only, `-is:fork` leaves them out.
- `owner:` is sent as `user:`, `is:archived` as `archived:true` and `-is:archived` as `archived:false`; `is:private`
  and `is:public` go as they are. Qualifiers the list does not know, such as `language:`, `topic:` or `stars:>100`,
  are sent as typed.
- `is:cloned` and `is:gone` are gh-luna's own: they are left out of the search and checked on what GitHub found. A
  keyword made of these only is not searched.

GitHub gives its 100 best matches; when it found more, a line under the keyword says so: narrow the keyword to reach
the others. Another keyword shows the list's own matches until `Enter` searches it, `Enter` again once typing ends
opens the repository under the cursor, and `Esc` on the list clears the keyword and the search with it. Search
results are not saved, and count against the same 30 searches a minute.

## Stale items

A pull request or issue is stale when nobody updated it in the month before its list was read. Each dashboard tile,
and the pull requests and issues tabs of a repository, hide stale items at first. The tile title counts them, for
example `3 · 2 stale hidden`, and `h` shows or hides them for that tile or tab. Staleness is measured from the moment
the list was read, so rows do not move while you look at them; `r` reads the list again. A pinned issue is never hidden as
stale.

## Saved lists

gh-luna keeps each list it reads (the repositories of a scope, the pull requests, issues and releases of a repository,
and the dashboard searches) in one file per page, and the review decisions and checks of its pull requests in another,
in these folders:

- Linux: `$XDG_CACHE_HOME/gh-luna`, or `~/.cache/gh-luna` when `XDG_CACHE_HOME` is not set
- macOS: `~/Library/Caches/gh-luna`
- Windows: `%LOCALAPPDATA%\gh-luna\cache`

Each signed-in account has its own folder, named after a hash of the token. The token itself is never saved. On Linux
and macOS each account folder is readable by you only. The files hold the titles and authors of the items you saw, so
delete the folder to clear them.

When you open a list, the saved copy shows first and GitHub's answer replaces it. Pressing `r` on the dashboard keeps
what is on screen until GitHub answers, so a pull request you merged does not come back from the saved copy. The four
dashboard searches run side by side. GitHub confirms an unchanged repository, pull request, issue or release list
without counting it against your rate limit. Dashboard searches have no such confirmation, so gh-luna reuses a search for five minutes
after reading it, and asks again when you start it or press `r`. Each [context](features.md#context) has its own saved
searches, and once you changed an item in gh-luna, choosing another context asks GitHub again. The review decisions and checks of a reused
search are still read again. The search limit is 30 requests a minute. If GitHub cannot answer, the saved copy stays on
screen with a notice that gives the time it was saved and the reason.

## Discarding changes

`Delete` in the overview always asks for confirmation. No configuration setting skips this step.

## Worktrees

The worktrees gh-luna creates, with `a` on [`Y`](features.md#local-clones) or for a
[Write task](features.md#delegate-work-in-herdr), go in a folder of its own, never beside your clones:

- Linux: `$XDG_DATA_HOME/gh-luna/worktrees`, or `~/.local/share/gh-luna/worktrees` when `XDG_DATA_HOME` is not set
- macOS: `~/Library/Application Support/gh-luna/worktrees`
- Windows: `%LOCALAPPDATA%\gh-luna\worktrees`

Each clone has its own folder there, its name followed by a short hash of its path, so two clones with the same name
never mix. This is not the cache folder: a worktree may hold work you have not committed. Remove one from gh-luna, or
with `git worktree remove`, rather than by deleting its folder. Worktrees created beside a clone by an earlier version
stay where they are, and gh-luna still lists and removes them.

## Feed filter

The filter of the [feed](features.md#feed) is kept between runs, in one line of a file in your configuration folder:

- Linux: `$XDG_CONFIG_HOME/gh-luna/feed-filter`, or `~/.config/gh-luna/feed-filter` when `XDG_CONFIG_HOME` is not set
- macOS: `~/Library/Application Support/gh-luna/feed-filter`
- Windows: `%APPDATA%\gh-luna\feed-filter`

gh-luna writes it when you stop typing the filter (`Enter` or a move) and removes it when `Esc` clears the filter. You
may also write the line yourself, for example `-type:star -type:fork -type:create -type:delete` to hide stars, forks,
and the creation and deletion of branches. A keyword half typed is never saved. When the file cannot be written, the
feed says so and keeps the filter for the run.

GitHub's Events API takes no filter: the feed reads the same 300 events at most, and the filter narrows them on
screen. When it keeps fewer than 20, the end of the list says that GitHub lists none older, so a quiet repository or
person may not show at all on an account that follows busy ones.

## Trusted folders

When a clone's own git config can run a program or work on another folder (see
[a folder's own git config](features.md#local-clones)), gh-luna asks before it runs git there. The folders you trust are
kept in a file outside every repository, one per line: a fingerprint, a space, then the folder's real path:

- Linux: `$XDG_CONFIG_HOME/gh-luna/trusted-folders`, or `~/.config/gh-luna/trusted-folders` when `XDG_CONFIG_HOME` is
  not set
- macOS: `~/Library/Application Support/gh-luna/trusted-folders`
- Windows: `%APPDATA%\gh-luna\trusted-folders`

The fingerprint is a SHA-256 digest of what the folder held when you trusted it: each risky setting with its value,
and each hook with a digest of its content. It is checked each time the folder is opened. When a setting is added, a
value changes (another `core.sshCommand`, say) or a hook is added or edited, the folder is no longer trusted and
gh-luna asks again, naming the settings. Only the digest is kept and only the names are shown, never a value, which
may hold a secret. A line with a path and no fingerprint, written by an earlier version, does not count: gh-luna asks
once more and replaces it.

Delete a line to be asked again for that folder. A plain clone is never asked about and never written there. The worktree
of a [Write task](#herdr-write-tasks) takes over the trust of its clone, whose config and hooks it shares, in a line of its own.

### Minimum agent versions

| CLI | Minimum version |
| --- | --- |
| Claude Code (`claude`) | 2.1.358 |
| OpenCode (`opencode`) | 2.6.7 |
| pi (`pi`) | 1.12.0 |
| Codex (`codex`) | 0.180.0 |
| GitHub Copilot CLI (`copilot`) | 1.0.129 |
| Hermes (`hermes`) | 1.1.2 |

If the check fails, run the command with `--version` outside the clone. Check which installation comes
first on your `PATH`, upgrade it to at least the version above and try again.

### Trusted for coding agents

A local coding agent runs only in a clone you trusted for agents. It is a separate answer from the one above, and every clone
is asked about once, a plain one too: its `.claude`, `.codex`, `.opencode`, `.pi` and `.agents` folders, `.mcp.json`,
`opencode.json` and, for Copilot CLI, `hooks`, `copilot`, `skills`, `agents`, `extensions`, `mcp.json` and `lsp.json` in `.github` can all make an agent run something. A worktree is asked about on its
own, except one gh-luna creates for a [Write task](#herdr-write-tasks).

The folders are kept in `trusted-agents`, beside `trusted-folders`: one line of JSON per folder, with its repository and
a digest of each of those files, never their content. gh-luna asks again, naming the files, when one is added, changed
or removed, and when the folder holds another repository. A change to `AGENTS.md`, `CLAUDE.md`, `.claude/rules` or `.github/copilot-instructions.md` is not
asked about: they instruct an agent but run nothing. Delete a line to be asked again.

The question comes in a popup the first time you ask an agent about the clone, and wherever one would start or get a
message once the answer no longer holds (see [coding agents](features.md#coding-agents)): it names the folder, its repository and the files found, and `Enter`
writes the line. When the file cannot be written, the answer counts until gh-luna quits and the popup says so.

Not covered: a script elsewhere in the repository that one of those files calls, and the packages in a `node_modules`
folder. A folder whose own git config is not trusted runs no agent: gh-luna asks about it first, then for agents. Neither does one with more than 5,000 of those
files or 64 MB of them.

On the agents screen, filter with `is:ended` or `agent:claude`, for example. `Ctrl+A` marks finished runs
matching the filter. Changing the filter clears the marks. `Delete` asks before removing them.

### Herdr write tasks

Write mode (`:`, then `Tab`) requires the Herdr CLI on the PATH inside Herdr. Check its version with `!`: it was tested
with Herdr 0.9.5. An older one that cannot open a worktree as a workspace starts no task, and asks you to check it: gh-luna does
not fall back to a tab. A new checkout
inherits the trust of its clone when it holds no agent file that differs from those you trusted there. It then has its own
line in `trusted-agents`, so a later change to its agent files is asked about. Write uses the CLI's normal settings and permissions. The agent can send your prompt,
the selected item number and files to its provider and can execute commands with your account's access.

If a Write tab opens but stays empty, check the agent's startup prompts and MCP servers. An MCP server can wait
for input even when the agent looks ready. For example, JBang may ask whether to trust a new JAR after a catalog
update. Run the configured MCP command in a terminal to see the question. Verify the source before granting trust
and pin the version to avoid unexpected upgrades. Check the agent's conversation before resending a prompt.

Herdr pane metadata holds the mode, repository, source path, worktree path, agent, session, pane and terminal IDs, the
task ID that names a Write checkout, and what the conversation is about, such as `Issue #12`. Anyone with access to the Herdr session can read this
metadata. gh-luna saves no run list, prompts or answers to disk. It ignores any old `agent-tasks` files.
When this metadata is lost, as after a crash, an agent you resume in the worktree of a Write task is
[listed without being controlled](features.md#agents-you-resumed-yourself).
Folder trust and each agent’s own history are independent of tab recovery. An agent can ask for trust again in
its Herdr tab, including in a new worktree. Press `t` to review that request yourself. A Codex tab
can be recovered before Codex shows its conversation ID: the metadata says that it is awaited, and which one was asked
for when a conversation is resumed. Tabs opened that way by older versions stay in Herdr only.

### Hermes

Install Hermes Agent with `hermes` on your `PATH`. Use a version whose `hermes chat --help` lists
`--ignore-rules`, `--query-file`, `--oneshot` and `--format stream-json`.
Hermes uses the model, provider and authentication from your active profile. To check the defaults,
run `hermes config get model.default` and `hermes config get model.provider`.

Optionally set `GH_LUNA_HERMES_MODEL` or `GH_LUNA_HERMES_PROVIDER` before starting gh-luna to override
either default. Overrides appear in process arguments. Keep credentials in Hermes.

**Use a trusted profile.** gh-luna starts Hermes outside the clone, skips project rules and requests an
empty tool list because Hermes groups file reads and edits together. Start from an issue, diff or failed
job to include its text. Read-only mode does not sandbox profile hooks, plugins or MCP servers.
They can run commands or change files with your permissions.

**Stopping an answer.** Recent versions of Hermes answer from their gateway, a process shared by your conversations.
Stopping a question in gh-luna ends its command, but the gateway may finish the answer it already accepted.

### Codex CLI

Install `codex` on the `PATH` and run `codex login`. The integration was tested with Codex CLI 0.180.0.
Codex keeps its own thread history, in `~/.codex` or in `CODEX_HOME`. Write tasks use `--sandbox workspace-write` and retain the thread ID for recovery.
For read-only questions, shell commands run under Codex's read-only
sandbox with approvals disabled. Files outside the clone can be read and sent to the provider.

For read-only questions in the background (Herdr App), gh-luna ignores your Codex config and exec policy rules. In a Herdr tab, Codex's own
interface has no option for that, so gh-luna closes each part it can for that launch, and saves nothing in your config:

- **Turned off:** each of your MCP servers, notifications, hooks, plugins, apps, subagents and web search, and the
  repository's own `.codex` settings, which Codex reads only in a folder it trusts. When Codex does not list its MCP
  servers, no tab opens.
- **Rules:** a rule that allows a command does not take it out of the sandbox, and Codex's `auth.json` cannot be read.
- **Still yours:** the model, the provider and the other settings of `config.toml`. Codex's interface also lets the
  model list and read your other Codex threads, and rename or archive them, but not write to them.
- **Permissions changed in the tab**, such as with `/permissions`: gh-luna sends nothing more to that conversation once
  a turn ran with them.

### Copilot CLI

Install `copilot` on the `PATH` and run `copilot login`. The integration was tested with Copilot CLI 1.0.125. gh-luna
gives it none of GitHub's tokens: it uses its own sign-in, or the one of `gh`. Your Copilot plan pays for each question.

- **Read-only questions** run in the background, in Herdr too, with Copilot's tools to view, find and search files only.
  Files outside the clone, the built-in MCP servers, custom instructions and plugins are off, and nothing is approved for
  you, whatever `COPILOT_ALLOW_ALL` says.
- **Folders Copilot trusts:** in a folder you told Copilot to remember, or one inside it, Copilot runs the hooks and MCP
  servers of the repository, and has no option against it. When the clone has such files, gh-luna asks nothing and names
  the first one. Take the folder out of `trustedFolders` in `~/.copilot/config.json` to ask there.
- **Your own hooks and MCP servers**, in `~/.copilot`, still start. The model cannot call the tools of those servers.
- **Write tasks** run in a Herdr tab with your Copilot settings and permissions. Copilot asks whether to trust the new
  worktree first: the run shows `? needs you`, and `t` goes there.

### Copilot on GitHub

To [assign an issue to Copilot cloud](features.md#copilot-on-github), enable Copilot cloud agent for your account
and repository. [GitHub's preview API](https://docs.github.com/en/copilot/how-tos/use-copilot-agents/cloud-agent/use-cloud-agent-via-the-api)
requires a user token. A classic personal access token needs `repo`. A fine-grained token needs read access to Metadata
and read and write access to Actions, Contents, Issues and Pull requests.

Opening Agents or pressing `r` reads your tasks and the reviews you asked Copilot for. While active work is
visible the screen checks GitHub up to three more times at one-minute intervals. A failed read stops automatic checks.
Changing accounts or signing out clears the cloud rows when gh-luna detects the change.

Reading tasks requires separate access. The [agents screen](features.md#copilot-on-github) reads Copilot's tasks with GitHub's agent tasks API, a public preview
that may change. A session's log is read by GitHub CLI (`gh agent-task view`), which must be signed in to the same account. The GitHub CLI login works. A fine-grained token needs the repository permission `Agent tasks: Read-only`,
and `Pull requests: Read-only` for the reviews. This is GitHub's coding agent, not the `copilot` command above.

To ask for changes with `R` on a cloud task, you need write access to the repository and a token that can post
a comment. Before posting, gh-luna checks your access and that Copilot's pull request is still open.

To stop a task with `x`, you need write access to the repository. A fine-grained token needs `Actions: Read and write`.

`Delete` deletes a task on GitHub. A fine-grained token needs `Agent tasks: Read and write` for that. The reviews you
removed from the list, the tasks GitHub did not delete and those removed before gh-luna deleted them are in
`hidden-sessions`, in gh-luna's configuration folder. Delete that file to see them all again.

### What leaves the machine

When you assign an issue to Copilot cloud, gh-luna sends GitHub the assignment, its target repository and branch
and any instructions you typed. GitHub already has the issue. When you confirm a request for changes, gh-luna
posts the `@copilot` comment to the pull request. Anyone who can read the pull request can see the comment.
No files from your machine go with either request.

A question asked with `:` goes to the local agent you chose, which sends it to its own provider on your account and at your
cost: the question, the name of the repository, and the files of the clone the agent chooses to read. Asked from an
issue, the issue goes too: its title, state, author, labels, link, description and comments (see
[start from an issue](features.md#start-from-an-issue)). Asked in Read-only from a
pull request or its diff, the pull request goes too: its title, state, author, base, head, link, description, changed
files and diff, cut to a limit (see [ask about a pull request](features.md#ask-about-a-pull-request)). Asked with `a` from a review
thread, that thread goes: its file, lines, code, commits and visible comments, with the number and title of the pull
request, cut to a limit (see [ask about a review thread](features.md#ask-about-a-review-thread)). Asked from the log of a failed job, the end of the failed
step's log goes, with any secret GitHub did not mask in it, and the names of the workflow, job, step, branch and pull
request (see [start from a failed job](features.md#start-from-a-failed-job)). Steering instructions and
replies (`R`) go to the same agent, which keeps the conversation. In Herdr, what you type in the conversation's tab goes the same way.
gh-luna sends nothing else, passes on none of GitHub's tokens, and writes nothing about the run: a tab gets its
variables from Herdr's server, so gh-luna blanks `GH_TOKEN`, `GITHUB_TOKEN`, `GH_ENTERPRISE_TOKEN` and
`GITHUB_ENTERPRISE_TOKEN` for it (a shell startup file that sets them again wins). The agent keeps its own history of
the session on disk, as it does for any run (Claude Code under `~/.claude/projects`, pi under
`~/.pi/agent/sessions`, Codex under `~/.codex/sessions`, Copilot CLI under `~/.copilot/session-state`, OpenCode in its own data folder); gh-luna reads it there to show the conversation, and never
deletes it. This history stays on disk when you confirm `Delete` in an answer popup or on the agents screen.

## Fork remotes

When `c` finds the fork's parent at the clone destination, the suggested remote uses the parent's SSH or
HTTPS protocol and the fork owner's login as its name. If that name is taken, use `E` on the parent
and `a` to choose a different name. To make the fork `origin` afterwards, rename the remotes with `e` there.

## Where the default branch pulls from

You do not need to edit `.git/config` for this: when `branch.<default>.remote` or `.merge` is missing, or names a remote
that is gone, gh-luna offers to [set them](features.md#local-clones), to your fork when the clone has several remotes.

## Blocked remotes

A block also prevents a push with lease after an amend or rebase.

gh-luna has no configuration file of its own for remotes: `x` in the remotes popup (`E` on the overview of a clone)
writes the block in the clone's own git config, so it protects a plain `git push` from a terminal too:

```ini
[remote "upstream"]
	url = git@github.com:octocat/gh-luna.git
	pushurl = no_push://blocked-by-gh-luna
	gh-luna-pushurl = git@github.com:octocat/push-here.git
```

git knows no `no_push` transport, so every push to the remote fails, while a fetch, which reads `url`, still works.
A push address the remote had before is kept in `gh-luna-pushurl` and put back when you unblock it. gh-luna reads the
block when it reads the clone, shows `✗ blocked` in the remotes and push popups, and refuses a push, a tag's push or
a branch deletion on that remote before git is asked. To unblock by hand, run
`git config --unset remote.<name>.pushurl`.

## Pull request screen

The pull request, its reviews, its comments, its timeline, its checks and the issues it closes are read side by side, and each tile fills in as its
answer arrives: a slow check list does not hold back the rest. The checks wait only for the pull request itself,
since they need its head commit. The diff is read only when you open it with `v`, each time you open it. A change
reads again only what it changed: the assignees after an assignment, the reviews after an approval, the pull request
and the lists after a rename or a label change, the pull request after auto-merge is turned on or off, and the pull
request lists after a merge or a close. The repository's merge settings are read with the pull request itself, for the
merge popup. The timeline is read again with the pull request, since what changes one adds an event to the other. An
issue reads its timeline the same way. While a part is read again, the previous answer stays on screen and its tile is marked `⋯`.

## Editor

On the overview of a clone, `e` opens the file under the cursor (or the one in the file viewer) in your editor:
`VISUAL`, then `EDITOR`, otherwise `vi` (`notepad` on Windows). The value goes through the shell as git runs it, so it
may carry arguments. The file name is never part of that command text: `sh` gets it as an argument, and `cmd.exe` on
Windows reads it from the `GH_LUNA_FILE` variable, in quotes, and does not look for the editor in the clone (a
`notepad.bat` there does not run). gh-luna leaves the screen to the editor and comes back when it exits, then reads the clone again
for its changes. An editor that opens its own window must wait until the file is closed: `code --wait`, `subl -w`.

```sh
EDITOR="code --wait" gh-luna
```

## Requirements

Clone history reads signature headers even when `log.showSignature` is enabled. It needs no GPG or SSH verifier.

- Java 25 for the runner JAR. The native executable has no dependencies.
- `git` on the `PATH`, to read the remotes of local clones. gh-luna only runs `git` and `gh` from an absolute folder of
  the `PATH`: an empty or relative entry such as `.` is skipped, so a program in the current clone is never started. On
  Windows only a `.exe` counts (never a `.cmd` or `.bat`), and `cmd.exe`, `clip.exe` and `rundll32.exe` come from
  `%SystemRoot%\System32`.
- A UTF-8 terminal of at least 60×16. The layout is designed for 80×24, and from 100 columns the overview places its
  tiles side by side.

The terminal is restored on every exit, including errors and `SIGTERM`. If a crash ever
leaves it broken, run `reset`.

## Profiles

Profiles use the existing token. GitHub may withhold fields such as organisation memberships depending on token permissions and visibility. Missing fields are omitted. Only public repositories count.
