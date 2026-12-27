#!/bin/sh
set -eu
base=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
export PATH="$base/extra-large-recomp/.venv/bin:/opt/homebrew/bin:/usr/local/bin:$PATH"
command -v python3 >/dev/null || { echo "Install Python 3.11 or newer. See README.md." >&2; exit 1; }
exec python3 -B "$base/bootstrap.py" "$@"
