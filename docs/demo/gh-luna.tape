# Demo of gh-luna, recorded with VHS (https://github.com/charmbracelet/vhs).
#
# It writes to GitHub: it comments on and merges the newest pull request of jonesbusy/demo-luna, then opens an issue.
# It also asks three coding agents, on your own accounts: Codex, OpenCode and Claude Code must be installed and signed
# in, and Herdr on the PATH. From the repository root:
#
#   docs/demo/prepare.sh
#   vhs docs/demo/gh-luna.tape
#   docs/demo/prepare.sh --clean
#
# It runs the gh-luna on the PATH: check that `gh-luna --version` is the release to show. The waits for GitHub and the
# agents are cut from the video (Hide, then Show once the answer is on screen), so its length does not depend on them.
# Nothing personal may show: keep off the dashboard, the inbox, the feed and the repositories, which list your own work.

Output "docs/demo/gh-luna.mp4"
Output "docs/demo/gh-luna.gif"

Set Shell bash
Set FontSize 16
Set Width 1200
Set Height 700
Set Padding 20
Set TypingSpeed 55ms
Set WaitTimeout 30s

# Start off camera, in the throwaway folder of prepare.sh. Trust it for agents, and let OpenCode answer a question: its
# answer is read here, so that no note about it takes a line of the screen later.
Hide
Type '. /tmp/luna-demo/env && clear && gh-luna --repo jonesbusy/demo-luna' Enter
Wait+Screen /Pull requests \d/
Wait+Screen /tiny moon phase/
Type ":"
Wait+Screen /Trust for agents/
Enter
Wait+Screen /Choose the agent/
Down
Sleep 200ms
Enter
Wait+Screen /Ask OpenCode/
Type@5ms "Say hello world in five languages"
Ctrl+S
Wait+Screen@60s /Answered in/
Escape
Sleep 500ms
Wait+Screen /Local clone/
Show

# The overview: the clone, GitHub, the commits, the files and the README.
Sleep 2.5s
Type "2"
Sleep 100ms
Hide
Wait+Screen /Name the phase of the moon/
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
Wait+Screen /✓ Commented on #/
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

# The Actions tab: the merge started a run on main. Open the run of the pull request, then its first job, then the log
# from its third step.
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
Wait+Screen /Jobs \d/
Show
Sleep 1.2s
Enter
Sleep 100ms
Hide
Wait+Screen /Set up job/
Show
Sleep 800ms
Down@400ms 3
Sleep 600ms
Enter
Sleep 100ms
Hide
Wait+Screen /lines \d/
Show
Sleep 2.5s
Escape
Sleep 300ms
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
Sleep 1.5s

# Delegate it to Claude Code, in a worktree of its own.
Type ":"
Sleep 100ms
Hide
Wait+Screen /Choose the agent/
Show
Sleep 1s
Up
Sleep 800ms
Enter
Sleep 1.2s
Type "Add age_hours() with a test."
Sleep 1s
Ctrl+S
Sleep 1.5s
Hide
Wait+Screen@60s /Needs you/
Show
Sleep 1.5s
Escape
Sleep 500ms

# Off camera, give Codex something long enough to be still at work while the agents screen shows.
Hide
Type ";"
Wait+Screen /✓ done/
Type "n"
Sleep 1s
Enter
Wait+Screen /Choose the agent/
Down@200ms 3
Enter
Wait+Screen /Ask Codex/
Type@5ms "Say hello world in 50 languages, with the story of each"
Ctrl+S
Wait+Screen@60s /⋯ Working/
Escape
Sleep 500ms
Wait+Screen /⋯ working/
Show

# The agents screen: Claude Code asks whether to trust its new worktree, Codex works, OpenCode is done.
Sleep 3.5s
Up 3
Sleep 300ms
Down@900ms 2
Sleep 800ms
Enter
Sleep 4s

# Help screen, off camera.
Hide
Escape
Sleep 500ms
Type "?"
Sleep 1s
Screenshot "docs/demo/help.png"
Type "q"
Sleep 500ms
Enter
