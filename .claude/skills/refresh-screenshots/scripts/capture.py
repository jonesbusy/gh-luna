"""Render selected Luna panes with VHS, leaving the gallery untouched."""
import argparse
from pathlib import Path
import re
import subprocess

SGR = re.compile(r"\033\[[0-9;]*m")


def prepare(frame, name):
    lines = frame.splitlines()
    plain = SGR.sub("", frame)
    if len(lines) != 32 or "\033" in plain:
        raise SystemExit("Expected a 32-row pane with colour escapes only")
    if name == "profile":
        if "@jonesbusy" not in plain.splitlines()[0]:
            raise SystemExit("Expected the demo owner profile")
        for i, row in enumerate(plain.splitlines()):
            if row.startswith("╭ Repositories ") and "pinned" in row:
                return lines[i:]
        raise SystemExit("Cannot locate public pins")
    if "jonesbusy/demo-luna" not in plain:
        raise SystemExit("Expected the demo repository")
    if "Choose the agent" in plain and name != "picker":
        raise SystemExit("Use picker to replace account quotas")
    if name == "picker":
        if "Choose the agent" not in plain:
            raise SystemExit("Expected the agent picker")
        # Replace both labels and bars. Stop if the installed providers/layout differ.
        samples = iter([80, 50, 60, 90, 75])

        def quota(match):
            value = next(samples, None)
            if value is None:
                raise SystemExit("Unexpected extra quota")
            blocks = value // 10
            return "█" * blocks + "░" * (10 - blocks) + match[1] + f"{value:3}%"

        frame, credits = re.subn(
            r" +[\d,]+ of [\d,]+",
            lambda m: "1,500 of 2,000".rjust(len(m[0])),
            frame,
        )
        frame, bars = re.subn(r"[█░]{10}( +\033\[39m) *\d+%", quota, frame)
        if (credits, bars, plain.count("%")) != (1, 5, 5):
            raise SystemExit("Check picker layout and adapt sample quotas before capture")
        lines = frame.splitlines()
    return lines


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scratch", type=Path)
    parser.add_argument("name", type=str)
    args = parser.parse_args()
    if not re.fullmatch("[a-z][a-z0-9-]*", args.name):
        parser.error("Use the PNG basename without extension")
    root = args.scratch.resolve()
    frame = subprocess.check_output(
        ["tmux", "-S", str(root / "socket"), "capture-pane", "-pe", "-t", "gallery"],
        text=True,
    )
    rows = prepare(frame, args.name)

    # Position every row explicitly so tmux padding and wide glyphs don't wrap.
    data = "".join(f"\033[{i};1H{line}\033[0m" for i, line in enumerate(rows, 1))
    (root / "pane").write_text("\033[2J\033[?25l" + data)
    # VHS needs an output frame even for a still.
    (root / "still.tape").write_text(f"""Set Shell bash
Set Width 1200
Set Height 700
Set FontSize 16
Set Padding 20
Set TypingSpeed 1ms
Output "preview.gif"
Type "clear && cat pane && read -rs"
Enter
Sleep 650ms
Screenshot "{args.name}.png"
""")
    subprocess.run(["vhs", "-q", "still.tape"], cwd=root, check=True)


if __name__ == "__main__":
    main()
