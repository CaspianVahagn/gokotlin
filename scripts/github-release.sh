#!/usr/bin/env bash
# GitHub Release of a gokotlin tag (S8-10, P-51, docs/release.md): the JVM distribution (gokt-<tag>.zip, script `gokt-jvm`), the native launcher `gokt` as a binary per OS and
# architecture (ADR-0033 #1), checksums, plus the IntelliJ plugin zip when it was built.
# The token is read from the environment (GH_TOKEN, or a Woodpecker secret mapped to it); nothing is stored. Needs `gh`.
#
#   scripts/github-release.sh vX.Y.Z [--dry-run|--upload-only|--print-notes]
#     --dry-run      builds the assets into build/release/vX.Y.Z and prints what would be uploaded; it needs no token and uploads nothing
#     --upload-only  builds nothing: checks build/release/vX.Y.Z against its SHA256SUMS and uploads it (what scripts/github-release-docker.sh runs inside the container)
#     --print-notes  prints the release notes of the tag (its section of CHANGELOG.md) and nothing else
# The release body is the section of CHANGELOG.md for the tag: from "## vX.Y.Z" up to the next "## " (docs/release.md, step 7).
set -euo pipefail
tag=${1:?usage: github-release.sh vX.Y.Z [--dry-run|--upload-only|--print-notes]}
dry=${2:-}
case $dry in ''|--dry-run|--upload-only|--print-notes) ;; *) echo "github-release: unknown option $dry" >&2; exit 2;; esac
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
case $tag in v[0-9]*) ;; *) echo "github-release: the tag must look like v0.2.0" >&2; exit 2;; esac
cd "$repo"
# the release notes: the section of CHANGELOG.md of this tag (written in docs/release.md, step 3a)
[ -f CHANGELOG.md ] || { echo "github-release: CHANGELOG.md is missing: the release notes come from its section $tag" >&2; exit 2; }
notes_text=$(awk -v h="## $tag" '
  $0 == h || index($0, h " ") == 1 { on = 1; next }
  on && /^## / { exit }
  on { print }' CHANGELOG.md)
grep -q '[^[:space:]]' <<<"$notes_text" || { echo "github-release: CHANGELOG.md has no section '## $tag' (or it is empty): write the release notes first (docs/release.md, step 3a)" >&2; exit 2; }
if [ "$dry" = --print-notes ]; then printf '%s\n' "$notes_text"; exit 0; fi
notes=$(mktemp)
trap 'rm -f "$notes"' EXIT
printf '%s\n' "$notes_text" > "$notes"
# the committed gokt/ must be the one of this tag (release step "Versions": scripts/launcher-sync.sh)
committed=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' launcher/src/main/kotlin/Build.kt)
[ "$committed" = "$tag" ] || { echo "github-release: launcher/ and gokt/ are generated for $committed, not $tag: run scripts/launcher-sync.sh at the tagged commit" >&2; exit 2; }
out=build/release/$tag
if [ "$dry" != --upload-only ]; then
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
  rm -rf "$out"; mkdir -p "$out"
  for a in "${assets[@]}"; do cp "$a" "$out/"; done
  (cd "$out" && sha256sum -- * > SHA256SUMS)
else
  [ -f "$out/SHA256SUMS" ] || { echo "github-release: no assets in $out: run scripts/github-release.sh $tag --dry-run first" >&2; exit 2; }
  (cd "$out" && sha256sum --quiet -c SHA256SUMS) || { echo "github-release: $out does not match its SHA256SUMS" >&2; exit 2; }
fi
echo "github-release: assets in $out:"; ls -1 "$out"
# a numbered pre-release tag (vX.Y.Z-alpha.N, -beta.N, -rc.N) becomes a GitHub pre-release, so it is not shown as the latest release;
# a plain version and an unnumbered stage (v0.3.0-alpha, owner decision 2026-12-09) are full releases and marked latest
pre=(--latest)
case $tag in *-alpha.*|*-beta.*|*-rc.*) pre=(--prerelease);; esac
if [ "$dry" = --dry-run ]; then
  echo "github-release: dry run, would run: gh release create $tag $out/* --title $tag --notes-file <the CHANGELOG.md section of $tag>${pre:+ ${pre[*]}}"
  exit 0
fi
: "${GH_TOKEN:?github-release: set GH_TOKEN (a token with contents:write on CaspianVahagn/gokotlin); it is never read from a file}"
command -v gh >/dev/null || { echo "github-release: the gh CLI is needed" >&2; exit 2; }
gh release create "$tag" "$out"/* --repo CaspianVahagn/gokotlin --title "$tag" --notes-file "$notes" "${pre[@]}"
