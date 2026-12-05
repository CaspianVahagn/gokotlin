#!/usr/bin/env bash
# Asks for the GitHub token without echo, keeps it only in this process's environment and runs the mounted scripts/github-release.sh <tag> --upload-only.
# The token is never passed through `docker run -e` (visible in `docker inspect`) and never written to disk.
set -euo pipefail
tag=${1:?usage: entrypoint.sh vX.Y.Z}
[ -t 0 ] || { echo "gh-release: needs an interactive terminal (docker run -it) to read the token" >&2; exit 2; }
read -r -s -p "GitHub token for the release of $tag (contents:write on CaspianVahagn/gokotlin): " GH_TOKEN; echo
[ -n "$GH_TOKEN" ] || { echo "gh-release: empty token" >&2; exit 2; }
export GH_TOKEN
exec bash /work/scripts/github-release.sh "$tag" --upload-only
