#!/usr/bin/env bash
# Prepares the demo repository for the next recording of docs/demo/gh-luna.tape, which comments on and merges the
# newest pull request, then opens an issue. Run it again before each recording.
# Usage: docs/demo/prepare.sh [owner/name]   (default: jonesbusy/demo-luna)
set -euo pipefail

repo=${1:-jonesbusy/demo-luna}
recorded_issue="Show the moon age in hours" # the issue the tape opens
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

gh repo clone "$repo" "$work" -- --quiet
cd "$work"

# Undo the previous recording: drop the merged change from main and close the issue the tape opened.
root=$(git rev-list --max-parents=0 HEAD)
if ! git diff --quiet "$root" HEAD -- luna.py; then
  git checkout "$root" -- luna.py
  git commit --quiet -m "Reset the demo [skip ci]"
  git push --quiet origin HEAD
fi
gh issue list --repo "$repo" --search "in:title \"$recorded_issue\"" --json number --jq '.[].number' |
  while read -r n; do gh issue close "$n" --repo "$repo" --reason "not planned" >/dev/null; done

# Keep the Actions tab short: drop the runs of main and of the pull request the tape merges.
for branch in main feat/phase; do
  gh run list --repo "$repo" --branch "$branch" --limit 100 --json databaseId --jq '.[].databaseId' |
    while read -r id; do gh run delete "$id" --repo "$repo" >/dev/null; done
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
