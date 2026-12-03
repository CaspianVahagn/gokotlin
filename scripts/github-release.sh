#!/usr/bin/env bash
# GitHub Release of a gokotlin tag (S8-10, docs/release.md): the gokt distribution (zip) with checksums, plus the IntelliJ plugin zip when it was built.
# The token is read from the environment (GH_TOKEN, or a Woodpecker secret mapped to it); nothing is stored. Needs `gh`.
#
#   scripts/github-release.sh vX.Y.Z [--dry-run]     --dry-run builds the assets and prints what would be uploaded; it needs no token and uploads nothing
set -euo pipefail
tag=${1:?usage: github-release.sh vX.Y.Z [--dry-run]}
dry=${2:-}
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
case $tag in v[0-9]*) ;; *) echo "github-release: the tag must look like v0.2.0" >&2; exit 2;; esac
cd "$repo"
VERSION=$tag ./gradlew :cli:distZip -q --console=plain
assets=(cli/build/distributions/gokt-"$tag".zip)
shopt -s nullglob
plugin=(intellij-plugin/build/distributions/*.zip)
assets+=("${plugin[@]}")
out=build/release/$tag
rm -rf "$out"; mkdir -p "$out"
for a in "${assets[@]}"; do cp "$a" "$out/"; done
(cd "$out" && sha256sum -- * > SHA256SUMS)
echo "github-release: assets in $out:"; ls -1 "$out"
if [ "$dry" = --dry-run ]; then
  echo "github-release: dry run, would run: gh release create $tag $out/* --title $tag --generate-notes"
  exit 0
fi
: "${GH_TOKEN:?github-release: set GH_TOKEN (a token with contents:write on CaspianVahagn/gokotlin); it is never read from a file}"
command -v gh >/dev/null || { echo "github-release: the gh CLI is needed" >&2; exit 2; }
gh release create "$tag" "$out"/* --repo CaspianVahagn/gokotlin --title "$tag" --generate-notes
