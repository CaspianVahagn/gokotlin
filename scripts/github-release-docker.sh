#!/usr/bin/env bash
# GitHub Release without gh on the host (docs/release.md step 7): builds the assets here (scripts/github-release.sh --dry-run, no token), then uploads them from a
# throwaway container with a pinned gh (scripts/docker/gh-release/). The container asks for the token itself; it sees only the release script, the
# launcher's Build.kt (the tag check), CHANGELOG.md (the release notes) and build/release/<tag>, all read-only, runs as the calling user (so it can read them under any umask), with a read-only root file system, no capabilities and a tmpfs for gh's config.
#
#   scripts/github-release-docker.sh X.Y.Z [--no-build]     --no-build reuses build/release/X.Y.Z from an earlier run (its SHA256SUMS is checked); X.Y.Z is the root tag of ADR-0037 (vX.Y.Z for the old tags)
set -euo pipefail
tag=${1:?usage: github-release-docker.sh X.Y.Z [--no-build]}
opt=${2:-}
case $opt in ''|--no-build) ;; *) echo "github-release-docker: unknown option $opt" >&2; exit 2;; esac
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
command -v docker >/dev/null || { echo "github-release-docker: docker is needed" >&2; exit 2; }
[ "$opt" = --no-build ] || "$repo/scripts/github-release.sh" "$tag" --dry-run
assets=$repo/build/release/$tag
[ -f "$assets/SHA256SUMS" ] || { echo "github-release-docker: no assets in $assets" >&2; exit 2; }
image=gokotlin-gh-release:local
docker build -q -t "$image" "$repo/scripts/docker/gh-release" >/dev/null
docker run --rm -it \
  --read-only --tmpfs /tmp:rw,noexec,nosuid,size=16m \
  --cap-drop ALL --security-opt no-new-privileges \
  --user "$(id -u):$(id -g)" \
  -v "$repo/scripts/github-release.sh:/work/scripts/github-release.sh:ro" \
  -v "$repo/launcher/src/main/kotlin/Build.kt:/work/launcher/src/main/kotlin/Build.kt:ro" \
  -v "$repo/CHANGELOG.md:/work/CHANGELOG.md:ro" \
  -v "$assets:/work/build/release/$tag:ro" \
  "$image" "$tag"
