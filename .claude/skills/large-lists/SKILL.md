---
name: large-lists
description: Make a gh-luna list fast and complete on a very large repository (kubernetes/kubernetes, anomalyco/opencode) - progressive rendering as pages arrive, growing the list as the cursor nears its end, exact counts, and GitHub's paging limits. Use when a list is slow to show, its count is late or wrong, it cannot reach older items, or when adding paging to another list.
---

# Large lists in gh-luna

The issues and pull requests tabs are the reference (`WorkClient.morePages`, `Pane.wantsMore`, `AppModel.growList`),
and the releases tab follows them (`ReleasesTab.wantsMore`, `AppModel.growReleases`), as does the security popup,
whose pages GitHub names by cursor one at a time (`SecurityClient.more`, `SecurityPopup.wantsMore`, `SecurityModel.moveSecurity`). Every paged REST list goes
through `PagedList` (`read`, `more`): use it rather than read pages by hand. The repository list uses it to read the
whole list, since the picker filters all of it. In a terminal, **never page by keys**: the list shows
the newest items at once and grows on its own.

## What GitHub does (measured, December 2026)

| Fact | Consequence |
| --- | --- |
| A REST page of 100 takes ~1 s on a large repository | Never read pages one after another before showing anything |
| `/repos/{r}/issues` mixes in pull requests (opencode: ~45 % of entries, kubernetes: ~65 %) | Count issues with GraphQL `issues(states: OPEN) { totalCount }`, never with the listing's length |
| Page numbers past 99 answer **422** ("use cursor based pagination") | Stop at `WorkClient.LAST_PAGE` and say so on the last row |
| A 304 carries **no `Link` header** | Do not rely on `rel="last"` for a cached first page: read until a page is not full |
| A very large list sends only a cursor `rel="next"`, **no `rel="last"`** | `GitHubHttp.lastPage` returns 1 there; check `rel="last"` is present first (`WorkClient.lastPage`) |
| A page past the end answers `[]` (200) | Pages asked side by side past the end only cost requests: bound them by `Link` when you have it |
| A 304 with `If-None-Match` does not count against the rate limit | Save every page (`ListCache`) and send its ETag, also for the pages read later |
| GraphQL `totalCount` is one cheap request | Ask it beside the list, save it, and show the saved count at once |
| Neither `/repos/{r}/pulls` nor `/search/issues` gives a pull request's `reviewDecision` or its checks | One GraphQL query of aliases (`r0: repository { p42: pullRequest(number: 42) }`), `WorkClient.REVIEWS_PER_QUERY` (100) a query, sent as each page arrives; `WorkClient.reviews` keeps the last answers so a refresh never drops them |
| Releases go past page 99 but stop at page 100: page 101 answers **422** ("Only the first 10000 results") | `ReleasesClient.LAST_PAGE` is 100; renovatebot/renovate has 12,703 |
| `/orgs/{org}/repos` gives `rel="last"` and answers 304 to an ETag, but a 304 still takes ~1 s a page | The repository list reads `RepoLister.PARALLEL` (8) pages at once: jenkinsci (2,810) cold in ~9 s, was 48 s |
| `/search/issues` gives 1000 results at most (10 pages of 100), each page a request against 30 a minute | The filter's search (`Pane.wantsMoreFound`, `WorkClient.find`) grows a page at a time on movement, up to `WorkClient.LAST_FOUND_PAGE` |
| `/repos/{r}/issues/{n}/comments` pages all at once are fastest (25 pages: 0.9 s, against 2.1 s 8 at a time) | Comments stay whole and side by side, capped at `GitHubHttp.MAX_CONCURRENT` (20) |

To measure again: `gh api -i "/repos/OWNER/NAME/issues?state=open&per_page=100&page=N"` (status, `Link`) and
`gh api graphql -f query='query{repository(owner:"o",name:"n"){issues(states:OPEN){totalCount}}}'`.

## The pattern

1. **Client reports as it reads.** The first page alone, then batches of `PARALLEL` pages side by side, each batch
   reported (`Listed.reading = true` until the last report). A failed page keeps the pages before it.
2. **The list never shrinks.** With a saved copy, report the fresh pages followed by the saved pages after them
   (`WorkClient.growing`). After a change (`showSaved` false), report once at the end: the saved tail may hold what
   the change removed.
3. **The model carries the depth.** `Items.Ready` has `pages`, `reading` and `total` (`ReleasesTab.Paging` for the
   releases). A refresh reads as many pages as the list holds (`LoadWork.issuePages`, `LoadReleases.pages`); a change
   of scope starts from `FIRST_PAGES`. When a new read starts, the lists shown are marked `reading`
   (`Pane.rereading`): pages read for the old list must not be added to it while the new one is on its way, and after
   `c` the list on screen is not even the one asked for.
4. **Grow on movement.** After the cursor moves, `Pane.wantsMore()` asks for the next pages when the list is not still
   arriving, nothing is read already (`Pane.growing`), and the cursor is within `LOOKAHEAD` rows of the end of the
   *filtered* rows (a narrow filter then reads further back). The answer is matched by its own request id and by the
   lists id it continues; it is added at the end with `Ready.extendedBy` (deduplicated by number), cursor anchored.
5. **Say where the list stands.** The tab shows `total`; the tile shows `loaded of total` while they differ; the last
   row says `⋯ Reading older …`, `↓ reads older …`, or that GitHub lists no further back. Reserve that row only when
   the window reaches the end.
6. **No per-frame work on thousands of items.** `Pane.rows()` and `staleHidden()` are memoised by list identity and
   filter. Any new view over a long list draws only the rows that fit (`AppView.windowStart`).

## Testing

- Client (issues): the test constructor `WorkClient(tokens, endpoint, cache, perPage)` with pages of 10 items lets a test read
  dozens of pages quickly. The fake in `WorkClientTest` sends GitHub-like `Link` headers (`uncounted` drops
  `rel="last"`) and can fail one page (`failing`).
- Model: `LargeListTest`, `LargeReleasesTest`. Number test items away from the fixtures' (`#7`, `#42`): the cursor follows the selected
  item into a new list, and a matching number moves it.
- By hand: build with `./mvnw -o package -DskipTests`, then run
  `XDG_CACHE_HOME=<scratch> java -jar target/gh-luna-*.jar --repo=anomalyco/opencode` inside `tmux new-session -d -x
  130 -y 40`. Drive it with `tmux send-keys` (`3`, `End`) and read it with `tmux capture-pane -p`. An empty
  `XDG_CACHE_HOME` measures a cold open; a second run measures the saved copy. Releases: `--repo=renovatebot/renovate`
  and `5`. Repositories: `--pick` from an empty folder, then `c`, type `jenkinsci`, `Enter`, and watch the GitHub tile
  (`capture-pane -p | sed -n 3p`) until it says `✓`.
- Client tests with small pages: `RepoListerTest` (`smallPages`, the `big` organisation) and `ReleasesClientTest`
  (`client(2)`) send `Link` and ETags and count the 304s.

## Not done yet

- GraphQL `repository.issues(orderBy: UPDATED_AT)` lists issues only (no pull requests wasting half of each page),
  but is read with cursors one page after another and has no free 304.
- A search reaches no further than GitHub's 1000 results: the last row asks to narrow the keyword.
