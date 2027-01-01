---
name: refresh-screenshots
description: Refresh one or more gh-luna README gallery screenshots after UI changes or for a release. Use update-screencast for the GIF, MP4 or help.png.
---

# Refresh the README gallery

Read the Screenshots section of README.md and check docs/keys.md for changed shortcuts. Work on the
requested views only. The gallery lives in docs/demo/screenshots. Leave the existing images in place
until their replacements pass review.

## Prepare

Use Bash, Git, tmux, Python 3, VHS and a signed-in GitHub CLI. Put the intended gh-luna binary on
PATH first. Compare `gh-luna --version` with the target release or use the build from the requested
revision. Record its provenance in the handoff. For the picker and prompt, launch from Herdr with
the agent CLIs installed. Herdr App only offers Read-only.

From the repository root, keep the same scratch path across commands.

```bash
scripts=.claude/skills/refresh-screenshots/scripts
scratch=$(mktemp -d /tmp/gallery.XXXXXXXX)
echo "$scratch"
bash "$scripts/start.sh" "$scratch"
tmux -S "$scratch/socket" capture-pane -p
```

This creates an isolated 112×32 session with fresh Luna settings and cache, a temporary clone of
jonesbusy/demo-luna, two extra worktrees and a local README example. The usual GitHub login still
has access to private data. Keep off the dashboard, inbox, global Agents screen and repository list.
Skip docs/demo/prepare.sh for stills. It changes the remote demo repository.

## Capture one view at a time

Inspect the pane after each navigation step. Wait for the expected text and settled data before
capturing. Send Escape separately and allow at least 300 ms before the next key. For example,
from the overview, open the worktree list, check its contents, then render it.

```bash
tmux -S "$scratch/socket" send-keys Y
tmux -S "$scratch/socket" capture-pane -p
python3 "$scripts/capture.py" "$scratch" worktrees
```

The last command writes `$scratch/worktrees.png` via VHS. Use the exact basename below.
If the UI has moved, look at the pane and adjust the route. Never confirm a mutation or send a
prompt for a still. If a draft is open, quit with Ctrl+C or discard only the scratch draft.

| Basename | Route and content |
| --- | --- |
| readme | Overview → R. Show the rendered Python example. |
| links | With the README focused, J lists the three linked PRs. |
| files | Focus the tree with R if needed. Select luna.py and press Enter. |
| worktrees | Overview → Y. Show main, fix/new-moon and feat/phase-names. |
| pr | 2 → c to include closed PRs if needed. Find #39 by number, press Enter and wait for checks. |
| jump | J on #39 opens issue #38. Choose it if other links appear. |
| diff | v on #39 shows the luna.py patch. |
| review | w in the diff. Type “Could we add a test for the boundary between phases?” Leave it unsent. |
| profile | Press @ on the description of #39 by jonesbusy. The helper omits the identifying header. |
| picker | On the overview press `:`. Inspect the temporary clone before trusting it for agents. Wait for the quotas. The helper substitutes sample bars, percentages and credits. |
| prompt | Choose Codex, then Tab to Write so both choices show. Type “Add a test for the first full moon after the reference date.” Leave it unsent. |
| agents | Use a privacy-reviewed frame of the demo recording as described below. |

For an agents list with three populated rows, inspect docs/demo/gh-luna.mp4 and choose a frame
where only demo-luna runs appear. The original frame was near 48 seconds. Check the visible version.
If the video predates the requested UI, retain the existing image and flag it as stale unless a
current demo-only capture is available. Do not start billable agent runs to fill the list.

```bash
ffmpeg -loglevel error -ss 48 -i docs/demo/gh-luna.mp4 -frames:v 1 "$scratch/agents.png"
```

## Review and replace

- Compare each candidate with its current PNG at full size. Check the intended UI change, legibility,
  colour, box edges, short paths, complete text and absence of loading states or shell prompts.
- Check the entire image including the background. Exclude names other than the demo login, email,
  home paths, account usage, private repositories and unrelated sessions. For profile, verify every
  visible pin with `gh api repos/OWNER/REPO --jq .visibility` and check organisation visibility too.
  If a privacy filter stops, inspect the layout and update the filter before rendering.
- Copy only reviewed PNGs by name, e.g. `cp "$scratch/worktrees.png" docs/demo/screenshots/`.
  Keep captions, sample-data disclosure and alt text aligned with the images. Check relative links,
  `git diff --check` and `git status --short`. Report skipped views or mixed versions.
- Stop the session with `tmux -S "$scratch/socket" send-keys C-c` if still running. Remove only the
  temporary directory created for this run after review. Never commit the pane, cache or preview GIF.
