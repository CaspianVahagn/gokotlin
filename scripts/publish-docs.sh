#!/usr/bin/env bash
# Publishes documentation-static/ to the gh-pages branch, which GitHub Pages serves ("deploy from a branch", root).
# No CI: run `pnpm run publish` in ../gokotlinDocs, commit documentation-static/, then run this script.
#
#   scripts/publish-docs.sh    refuse with uncommitted changes in documentation-static/, then force-push its history as origin gh-pages
#
# Idempotent: the subtree split of an unchanged folder gives the same commit, so a second run pushes nothing new.
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
dir=documentation-static
cd "$repo"
[ -f "$dir/index.html" ] || { echo "publish-docs: $dir/index.html missing: run pnpm run publish in ../gokotlinDocs first" >&2; exit 2; }
if [ -n "$(git status --porcelain -- "$dir")" ]; then
  echo "publish-docs: $dir has uncommitted or untracked changes: commit the docs first" >&2
  git status --short -- "$dir" >&2
  exit 1
fi
sha=$(git subtree split --prefix "$dir" HEAD)
echo "publish-docs: $dir at $(git rev-parse --short HEAD) -> gh-pages $(git rev-parse --short "$sha")"
git push -f origin "$sha:refs/heads/gh-pages"
