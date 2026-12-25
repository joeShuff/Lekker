#!/usr/bin/env bash
# Says whether a part of Lekker needs building: "true" when any of the paths differ from <commit>.
# Usage: changed.sh <commit> <path>... An empty or unknown commit counts as changed.
set -euo pipefail

from=$1
shift
if [ -n "$from" ] && git cat-file -e "$from^{commit}" 2>/dev/null; then
  files=$(git diff --name-only "$from" HEAD -- "$@")
else
  files="everything (nothing to compare with)"
fi

if [ -n "$files" ]; then
  echo "Changed since ${from:-the start}:" >&2
  echo "$files" >&2
  echo true
else
  echo "No changes since $from, so it isn't built." >&2
  echo false
fi
