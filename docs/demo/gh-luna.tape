# Demo of gh-luna, recorded with VHS (https://github.com/charmbracelet/vhs).
#
# It writes to GitHub: it comments on and merges the newest pull request of jonesbusy/demo-luna, then opens an issue.
# Prepare the demo repository first, then record from the repository root:
#
#   docs/demo/prepare.sh
#   DEMO_DIR=~/git/github/jenkinsci vhs docs/demo/gh-luna.tape
#
# DEMO_DIR is any folder without a clone of the demo repository. The waits for GitHub are cut from the video (Hide,
# then Show once the answer is on screen), so its length does not depend on the network.

Output "docs/demo/gh-luna.mp4"
Output "docs/demo/gh-luna.gif"

Set Shell bash
Set FontSize 16
Set Width 1200
Set Height 700
Set Padding 20
Set TypingSpeed 55ms
Set WaitTimeout 30s

# Start off camera on the pull requests of the demo repository. An empty cache keeps a saved list from showing a pull
# request merged in an earlier recording.
Hide
Type 'cd "${DEMO_DIR:-$HOME}" && clear && XDG_CACHE_HOME=$(mktemp -d) gh-luna --repo jonesbusy/demo-luna' Enter
Wait+Screen /Pull requests \d/
Type "2"
Wait+Screen /Name the phase of the moon/
Sleep 500ms
Show

# The pull requests of the repository.
Sleep 2s

# Open the newest one: merge status, checks, the issue it closes.
Enter
Sleep 100ms
Hide
Wait+Screen /passing/
Show
Sleep 2.5s

# Comment on it.
Type "c"
Sleep 600ms
Type "Checks are green, merging."
Sleep 800ms
Ctrl+S
Sleep 1.2s
Enter
Sleep 100ms
Hide
Wait+Screen /Comments 1/
Show
Sleep 1.5s

# Merge it with a merge commit.
Type "m"
Sleep 1.8s
Enter
Sleep 100ms
Hide
Wait+Screen /Merged/
Wait+Screen /✓ \d\d:\d\d/
Show
Sleep 1.5s

# The Actions tab: the merge started a run on main. Open the run of the pull request, then the log of its first job.
Escape
Sleep 500ms
Type "4"
Sleep 100ms
Hide
Wait+Screen /Merge pull request #/
Show
Sleep 1.5s
Down
Sleep 600ms
Enter
Sleep 100ms
Hide
Wait+Screen /Set up job/
Show
Sleep 1.5s
Enter
Sleep 100ms
Hide
Wait+Screen /lines \d/
Show
Sleep 1.2s
Right@600ms 3
Sleep 1.2s
Escape
Sleep 300ms
Escape
Sleep 400ms

# Open a new issue from a template.
Type "3"
Sleep 800ms
Type "n"
Hide
Wait+Screen /Feature request/
Show
Sleep 1s
Down
Sleep 600ms
Enter
Sleep 800ms
Type "Show the moon age in hours"
Sleep 400ms
Tab
Type "Hours read better."
Sleep 800ms
Ctrl+S
Sleep 1.2s
Enter
Sleep 100ms
Hide
Wait+Screen /opened just now/
Show
Sleep 3s

# Help screen, off camera.
Hide
Type "?"
Sleep 1s
Screenshot "docs/demo/help.png"
Type "q"
