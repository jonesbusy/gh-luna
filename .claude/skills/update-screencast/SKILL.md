---
name: update-screencast
description: Record gh-luna's README screencast again (docs/demo) - prepare the demo repository and throwaway folder, adapt the VHS tape, record, and check every second of the video for personal information. Use when asked to update, re-record, extend or fix the screencast, the demo GIF or MP4, or help.png, for a new release or a UI change.
---

# Update the screencast

- `docs/demo/gh-luna.tape`: the scenario, for [VHS](https://github.com/charmbracelet/vhs). It writes `gh-luna.gif`,
  `gh-luna.mp4` and `help.png`.
- `docs/demo/prepare.sh`: resets `jonesbusy/demo-luna` on GitHub and builds `/tmp/luna-demo` (clone, gh-luna settings,
  a Herdr session of its own). Its header and the tape's say what they need and write.

## 1. Before

- `gh-luna --version` must be the release to show: the tape runs the one on the `PATH`, not this checkout.
- Codex, OpenCode and Claude Code are signed in, and `herdr` and `vhs` are on the `PATH`.
- Recording comments on, merges and opens items in `jonesbusy/demo-luna`, and spends a little on three agents.

## 2. Try the scenario by hand first

A recording takes over 3 minutes and stops at the first `Wait` that no longer matches. Walk through the whole
scenario once in tmux to find every changed text and key together:

```bash
docs/demo/prepare.sh
tmux -L luna new-session -d -x 113 -y 33 "bash -c '. /tmp/luna-demo/env; exec gh-luna --repo jonesbusy/demo-luna'"
tmux -L luna send-keys 2 && sleep 1 && tmux -L luna capture-pane -p   # and so on; ';' is sent as '\;'
tmux -L luna kill-server
```

## 3. Edit the tape

- Cut each wait for GitHub or an agent: `Hide`, `Wait+Screen /text/`, `Show`. Wait for a text, never a fixed time.
- `Sleep` at least 300ms after `Escape`: a key sent at once after it is read as Alt and that key.
- VHS has no `Home` key: use `Up 3`.
- The agent picker starts on the agent chosen last, so the order of the questions sets the `Up` and `Down` to press.
- The three statuses come from: Claude Code asking to trust its new worktree (`needs you`), Codex on a long question
  asked just before the agents screen (`working`), OpenCode on a short one asked at the start (`done`). OpenCode may
  refuse a long question and end in seconds. Ask Codex nothing that needs a file: its sandbox may not start.
- Check with `vhs validate docs/demo/gh-luna.tape`.

## 4. Record

```bash
docs/demo/prepare.sh && vhs -q docs/demo/gh-luna.tape
```

Run `prepare.sh` again before each take. After a failure, the last screen VHS printed shows what the `Wait` missed.

## 5. Check the video

Make sheets of one frame per second and look at all of them, and at `help.png`:

```bash
mkdir -p <scratchpad>/frames
ffmpeg -v error -i docs/demo/gh-luna.mp4 -vf "fps=1,scale=1000:-1,tile=2x4" <scratchpad>/frames/%02d.png
```

With VHS from Nix, `ffmpeg` may be missing from the `PATH`: `strings "$(readlink -f "$(command -v vhs)")" | grep -o
'/nix/store/[^:" ]*ffmpeg[^:" ]*/bin'` finds the one it uses.

- **Nothing personal:** only the login `jonesbusy` and `/tmp/luna-demo` paths. No real name (look at the `pushed` line
  of the pull request), home folder, email, other repository or Copilot task. Never open the dashboard, the inbox, the
  feed or the repositories on camera.
- The version in the header is the right one, and Herdr itself is never shown.
- The agents screen shows three agents with three different statuses.
- About a minute at most, and a GIF of about 1 MB.

## 6. After

- `docs/demo/prepare.sh --clean` stops the Herdr session and deletes `/tmp/luna-demo`.
- Update the alt text of the GIF in `README.md` when the scenario changed.
- Open the pull request with the `open-pr` skill, label `documentation`.
