#!/usr/bin/env bash
# GitHub Release of a gokotlin tag (S8-10, P-51, docs/release.md): the JVM distribution (gokt-<tag>.zip, script `gokt-jvm`), the native launcher `gokt` as a binary per OS and
# architecture (ADR-0033 #1), checksums, plus the IntelliJ plugin zip when it was built.
# The token is read from the environment (GH_TOKEN, or a Woodpecker secret mapped to it); nothing is stored. Needs `gh`.
#
#   scripts/github-release.sh vX.Y.Z [--dry-run]     --dry-run builds the assets and prints what would be uploaded; it needs no token and uploads nothing
set -euo pipefail
tag=${1:?usage: github-release.sh vX.Y.Z [--dry-run]}
dry=${2:-}
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
case $tag in v[0-9]*) ;; *) echo "github-release: the tag must look like v0.2.0" >&2; exit 2;; esac
cd "$repo"
# the committed gokt/ must be the one of this tag (release step "Versions": scripts/launcher-sync.sh)
committed=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' launcher/src/main/kotlin/Build.kt)
[ "$committed" = "$tag" ] || { echo "github-release: launcher/ and gokt/ are generated for $committed, not $tag: run scripts/launcher-sync.sh at the tagged commit" >&2; exit 2; }
VERSION=$tag ./gradlew :cli:distZip -q --console=plain
assets=(cli/build/distributions/gokt-"$tag".zip)
shopt -s nullglob
# the native launcher: one static binary per target, built from the committed gokt/ (the module that `go install github.com/CaspianVahagn/gokotlin/gokt@$tag` builds)
natives=build/release/natives-$tag
rm -rf "$natives"; mkdir -p "$natives"
for target in linux/amd64 linux/arm64 darwin/amd64 darwin/arm64 windows/amd64; do
  os=${target%/*}; arch=${target#*/}; ext=; [ "$os" = windows ] && ext=.exe
  (cd gokt && env CGO_ENABLED=0 GOOS="$os" GOARCH="$arch" go build -trimpath -ldflags "-s -w" -o "$repo/$natives/gokt-$tag-$os-$arch$ext" .)
done
assets+=("$natives"/*)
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
