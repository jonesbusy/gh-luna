#!/usr/bin/env bash
# Start from a new private scratch directory. Keep the caller's gh login.
set -euo pipefail
cd "${1:?pass the directory returned by mktemp -d}"
[[ -z $(ls -A) ]] || { echo 'Expected an empty directory' >&2; exit 1; }
gh-luna --version | tee version
git clone -q https://github.com/jonesbusy/demo-luna.git demo-luna
scratch=$PWD
cd demo-luna
git worktree add -b feat/phase-names ../phase-names
git worktree add -b fix/new-moon ../new-moon
cat >>README.md <<'MARKDOWN'

## Usage

```python
from datetime import date
from luna import age, phase

today = date.today()
print(age(today), phase(today))
```

| Function | Result |
| --- | --- |
| age | Days since the last new moon |
| phase | Name of the phase |

## Pull requests

- [Name the phase of the moon](https://github.com/jonesbusy/demo-luna/pull/39)
- [Document the age function](https://github.com/jonesbusy/demo-luna/pull/4)
- [Support the southern hemisphere](https://github.com/jonesbusy/demo-luna/pull/31)
MARKDOWN

export GH_CONFIG_DIR=${GH_CONFIG_DIR:-${XDG_CONFIG_HOME:-$HOME/.config}/gh}
export XDG_CONFIG_HOME=$scratch/config XDG_DATA_HOME=$scratch/data XDG_CACHE_HOME=$scratch/cache
unset NO_COLOR
tmux -S "$scratch/socket" -f /dev/null new-session -d -x 112 -y 32 -s gallery \
    'TERM=xterm-256color exec gh-luna --repo jonesbusy/demo-luna'
