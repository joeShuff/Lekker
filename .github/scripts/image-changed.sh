#!/usr/bin/env bash
# Says whether the Docker image needs building: "changed=true" when anything that goes into it
# differs from <commit>. The web app and the server are one image, so a change to either counts.
# Usage: image-changed.sh <commit>. An empty or unknown commit counts as changed.
set -euo pipefail

# Keep in step with what the Dockerfile copies.
paths=(Dockerfile .dockerignore frontend backend shared)

from=${1:-}
if [ -n "$from" ] && git cat-file -e "$from^{commit}" 2>/dev/null; then
  files=$(git diff --name-only "$from" HEAD -- "${paths[@]}")
else
  files="everything (nothing to compare with)"
fi

if [ -n "$files" ]; then
  echo "Changed since ${from:-the start}:" >&2
  echo "$files" >&2
  echo "changed=true"
else
  echo "Nothing in the image has changed since $from, so it isn't built." >&2
  echo "changed=false"
fi
