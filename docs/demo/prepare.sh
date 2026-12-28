#!/usr/bin/env bash
# Prepares the demo repository for the next recording of docs/demo/gh-luna.tape, which comments on and merges the
# newest pull request, then opens an issue, and the throwaway folder it runs in. Run it again before each recording.
# Usage: docs/demo/prepare.sh           prepare a recording
#        docs/demo/prepare.sh --clean   stop the demo's Herdr session and delete its folder
set -euo pipefail

repo=jonesbusy/demo-luna
demo=/tmp/luna-demo  # on screen, so it must not name anyone; the tape reads $demo/env
session=luna-demo    # a Herdr session of its own: the agents run there, off camera
herdr_home=${XDG_CONFIG_HOME:-$HOME/.config}/herdr/sessions/$session

clean() {
  if herdr session list | grep -q "^$session .*running"; then herdr session stop "$session" >/dev/null; fi
  if [[ -d $herdr_home ]]; then herdr session delete "$session" >/dev/null; fi
  # The links to OpenCode's own folders go first, so that nothing behind them is deleted
  rm -f "$demo/config/opencode" "$demo/data/opencode"
  rm -rf "$demo"
}

clean
if [[ ${1:-} == --clean ]]; then exit; fi

recorded_issue="Show the moon age in hours" # the issue the tape opens
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

gh repo clone "$repo" "$work" -- --quiet
cd "$work"
# The pull request's timeline shows who committed: the login, not your own name and email. In the environment, as
# variables already set there win over git's configuration.
export GIT_AUTHOR_NAME=${repo%/*} GIT_COMMITTER_NAME=${repo%/*}
export GIT_AUTHOR_EMAIL=$GIT_AUTHOR_NAME@users.noreply.github.com GIT_COMMITTER_EMAIL=$GIT_AUTHOR_NAME@users.noreply.github.com

# Undo the previous recording: drop the merged change from main and close the issue the tape opened.
root=$(git rev-list --max-parents=0 HEAD)
if ! git diff --quiet "$root" HEAD -- luna.py; then
  git checkout "$root" -- luna.py
  git commit --quiet -m "Reset the demo [skip ci]"
  git push --quiet origin HEAD
fi
gh issue list --repo "$repo" --search "in:title \"$recorded_issue\"" --json number --jq '.[].number' |
  while read -r n; do gh issue close "$n" --repo "$repo" --reason "not planned" >/dev/null; done

# Keep the Actions tab short: drop the runs of main and of the pull request the last recording merged. One not merged
# yet keeps its runs, as the tape waits for its checks.
branches=(main)
[[ -n $(gh pr list --repo "$repo" --head feat/phase --json number --jq '.[].number') ]] || branches+=(feat/phase)
for branch in "${branches[@]}"; do
  gh run list --repo "$repo" --branch "$branch" --limit 100 --json databaseId --jq '.[].databaseId' |
    xargs -r -P 4 -I{} gh run delete {} --repo "$repo" >/dev/null
done

issue() { # title, label, body: reuses the open issue of that title, prints its number
  local n
  n=$(gh issue list --repo "$repo" --search "in:title \"$1\"" --json number,title \
    --jq "map(select(.title == \"$1\"))[0].number // empty")
  [[ -n $n ]] || n=$(gh issue create --repo "$repo" --title "$1" --label "$2" --body "$3" | grep -o '[0-9]*$')
  echo "$n"
}

pr() { # branch, title, label, body, file, content, [--draft]: opens the pull request unless one is open
  if [[ -n $(gh pr list --repo "$repo" --head "$1" --json number --jq '.[].number') ]]; then return; fi
  git switch --quiet -C "$1" origin/main
  printf '%s\n' "$6" >>"$5"
  git add "$5"
  git commit --quiet -m "$2"
  git push --quiet --force origin "$1"
  gh pr create --repo "$repo" --head "$1" --title "$2" --label "$3" --body "$4" "${@:7}" >/dev/null 2>&1
}

phase=$(issue "Name the phase of the moon" enhancement "Show *waxing crescent*, *full moon*… instead of a number of days.")
issue "Age is one day off near midnight" bug "The age jumps a day early for timezones east of UTC." >/dev/null
issue "Add a full moon calendar" enhancement "List the full moons of a year." >/dev/null

pr docs/age "Document the age function" documentation "Explains what the age of the moon is." README.md \
  $'\n`luna.age(day)` returns the days since the last new moon, from 0 to 29.5.'
pr feat/south "Support the southern hemisphere" enhancement "Mirrors the phase drawing south of the equator." luna.py \
  $'\n\nSOUTH = "south"' --draft
# Opened last, so it is first in "Your pull requests" on the dashboard. The tape merges it.
pr feat/phase "Name the phase of the moon" enhancement "Fixes #$phase" luna.py \
  $'\n\ndef phase(day: date) -> str:\n    """Name of the phase."""\n    return "full moon" if 13.8 < age(day) < 15.8 else "new moon"'

# Wait for the checks, so the pull request shows them passing.
sleep 5
gh pr checks feat/phase --repo "$repo" --watch >/dev/null || true
gh pr list --repo "$repo"

# gh-luna gets its own configuration, cache and worktrees, so nothing of yours shows: no saved list, no other clone.
mkdir -p "$demo"/{config/gh-luna,data,cache}
gh repo clone "$repo" "$demo/demo-luna" -- --quiet
# OpenCode keeps its login and its conversations in these folders, and gh-luna reads the answers there.
ln -s "${XDG_CONFIG_HOME:-$HOME/.config}/opencode" "$demo/config/opencode"
ln -s "${XDG_DATA_HOME:-$HOME/.local/share}/opencode" "$demo/data/opencode"
# The agents screen lists your Copilot tasks on GitHub, private repositories included: hide every one of them.
gh api "agents/tasks?is_archived=false&per_page=50" --jq '.tasks[] | "2100-01-01T00:00:00Z TASK:\(.id)"' \
  >"$demo/config/gh-luna/hidden-sessions"

(
  cd "$demo/demo-luna"
  unset "${!HERDR_@}" # those of the Herdr this script may run in
  setsid herdr --session "$session" server >"$demo/herdr.log" 2>&1 </dev/null &
)
for _ in {1..50}; do
  if [[ -S $herdr_home/herdr.sock ]]; then break; fi
  sleep 0.1
done
workspace=$(HERDR_SOCKET_PATH=$herdr_home/herdr.sock herdr workspace create --cwd "$demo/demo-luna" --label demo |
  jq -r .result.workspace.workspace_id)

cat >"$demo/env" <<EOF
unset HERDR_PANE_ID HERDR_TAB_ID
export HERDR_ENV=1 HERDR_WORKSPACE_ID=$workspace HERDR_SOCKET_PATH=$herdr_home/herdr.sock
export GH_CONFIG_DIR=${GH_CONFIG_DIR:-${XDG_CONFIG_HOME:-$HOME/.config}/gh}
export XDG_CONFIG_HOME=$demo/config XDG_DATA_HOME=$demo/data XDG_CACHE_HOME=$demo/cache
cd $demo/demo-luna
EOF
echo "Ready: vhs docs/demo/gh-luna.tape"
