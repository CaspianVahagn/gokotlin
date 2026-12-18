#!/usr/bin/env bash
# GitHub Release of a gokotlin release (S8-10, P-51, P-95, docs/release.md): the JVM distribution (gokt-<vX.Y.Z>.zip, script `gokt-jvm`), the native launcher `gokt` as a binary
# per OS and architecture (ADR-0033 #1), checksums, plus the IntelliJ plugin zip when it was built.
# The argument is the root tag of the release, which is the Maven version (ADR-0037: `0.13.0-alpha`, no `v`); a release up to v0.2.0-alpha.4 has the tag `vX.Y.Z` and is
# accepted too. The asset names carry the Go version `v` + the Maven version without a leading `v` (what `go install .../gokt@` and `gokt --version` say).
# The token is read from the environment (GH_TOKEN, or a Woodpecker secret mapped to it); nothing is stored. Needs `gh`.
#
#   scripts/github-release.sh X.Y.Z [--dry-run|--upload-only|--print-notes]
#     --dry-run      builds the assets into build/release/X.Y.Z and prints what would be uploaded; it needs no token and uploads nothing
#     --upload-only  builds nothing: checks build/release/X.Y.Z against its SHA256SUMS and uploads it (what scripts/github-release-docker.sh runs inside the container)
#     --print-notes  prints the release notes of the tag (its section of CHANGELOG.md) and nothing else
# The release body is the section of CHANGELOG.md for the release: from "## vX.Y.Z" (the heading of the changelog, docs/release.md) or "## X.Y.Z" up to the next "## " (step 7).
set -euo pipefail
tag=${1:?usage: github-release.sh X.Y.Z [--dry-run|--upload-only|--print-notes]}
dry=${2:-}
case $dry in ''|--dry-run|--upload-only|--print-notes) ;; *) echo "github-release: unknown option $dry" >&2; exit 2;; esac
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
case $tag in [0-9]*|v[0-9]*) ;; *) echo "github-release: the release must look like 0.13.0 (or v0.2.0 for a release up to v0.2.0-alpha.4)" >&2; exit 2;; esac
# the Go version of the release (ADR-0037): `v` + the Maven version without a leading v; ver is the Maven version of a new release (the tag without a v)
ver=${tag#v}; gover=v$ver
cd "$repo"
# the release notes: the section of CHANGELOG.md of this release, headed `## vX.Y.Z` or `## X.Y.Z` (written in docs/release.md, step 3a)
[ -f CHANGELOG.md ] || { echo "github-release: CHANGELOG.md is missing: the release notes come from its section $gover" >&2; exit 2; }
notes_text=$(awk -v h1="## $gover" -v h2="## $ver" '
  $0 == h1 || index($0, h1 " ") == 1 || $0 == h2 || index($0, h2 " ") == 1 { on = 1; next }
  on && /^## / { exit }
  on { print }' CHANGELOG.md)
grep -q '[^[:space:]]' <<<"$notes_text" || { echo "github-release: CHANGELOG.md has no section '## $gover' or '## $ver' (or it is empty): write the release notes first (docs/release.md, step 3a)" >&2; exit 2; }
if [ "$dry" = --print-notes ]; then printf '%s\n' "$notes_text"; exit 0; fi
notes=$(mktemp)
trap 'rm -f "$notes"' EXIT
printf '%s\n' "$notes_text" > "$notes"
# the committed gokt/ must be the one of this release (release step "Versions": scripts/launcher-sync.sh); Build.kt holds the Maven version, compared with the Go version here
committed=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' launcher/src/main/kotlin/Build.kt)
[ "v${committed#v}" = "$gover" ] || { echo "github-release: launcher/ and gokt/ are generated for $committed, not $tag: run scripts/launcher-sync.sh at the tagged commit" >&2; exit 2; }
out=build/release/$tag
if [ "$dry" != --upload-only ]; then
  # the Maven version of the build is the tag as it is; the distribution is named after the Go version like the native binaries
  VERSION=$tag ./gradlew :cli:distZip -q --console=plain
  rm -rf "build/release/zip-$tag"; mkdir -p "build/release/zip-$tag"
  cp cli/build/distributions/gokt-"$tag".zip "build/release/zip-$tag/gokt-$gover.zip"
  assets=("build/release/zip-$tag/gokt-$gover.zip")
  shopt -s nullglob
  # the native launcher: one static binary per target, built from the committed gokt/ (the module that `go install github.com/CaspianVahagn/gokotlin/gokt@$gover` builds)
  natives=build/release/natives-$tag
  rm -rf "$natives"; mkdir -p "$natives"
  for target in linux/amd64 linux/arm64 darwin/amd64 darwin/arm64 windows/amd64; do
    os=${target%/*}; arch=${target#*/}; ext=; [ "$os" = windows ] && ext=.exe
    (cd gokt && env CGO_ENABLED=0 GOOS="$os" GOARCH="$arch" go build -trimpath -ldflags "-s -w" -o "$repo/$natives/gokt-$gover-$os-$arch$ext" .)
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
# a numbered pre-release tag (X.Y.Z-alpha.N, -beta.N, -rc.N) becomes a GitHub pre-release, so it is not shown as the latest release;
# a plain version and an unnumbered stage (0.3.0-alpha, owner decision 2026-12-09) are full releases and marked latest
pre=(--latest)
case $tag in *-alpha.*|*-beta.*|*-rc.*) pre=(--prerelease);; esac
if [ "$dry" = --dry-run ]; then
  echo "github-release: dry run, would run: gh release create $tag $out/* --title $tag --notes-file <the CHANGELOG.md section of $tag>${pre:+ ${pre[*]}}"
  exit 0
fi
: "${GH_TOKEN:?github-release: set GH_TOKEN (a token with contents:write on CaspianVahagn/gokotlin); it is never read from a file}"
command -v gh >/dev/null || { echo "github-release: the gh CLI is needed" >&2; exit 2; }
gh release create "$tag" "$out"/* --repo CaspianVahagn/gokotlin --title "$tag" --notes-file "$notes" "${pre[@]}"
