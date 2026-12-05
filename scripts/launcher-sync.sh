#!/usr/bin/env bash
# The native `gokt` launcher (P-51, ADR-0033): the committed Go module gokt/ is generated from the gokotlin project launcher/ by the JVM compiler.
#
#   scripts/launcher-sync.sh                    regenerate launcher/src/main/kotlin/{Build,Resources}.kt, gokt/ and the rt replace of go.work in place
#   scripts/launcher-sync.sh --check            regenerate into a temporary directory and fail when the committed Build.kt, Resources.kt or gokt/ differ (the gate)
#   scripts/launcher-sync.sh --out DIR [--version vX.Y.Z]   write the module to DIR instead (the release dry run: version vX.Y.Z, rt required at vX.Y.Z)
#
# Needs :cli:installDist (the compiler: GOKT_JVM_HOME or cli/build/install/gokt), Go 1.26 and a JDK 25 (JAVA_HOME or PATH).
# gokt/ holds the generated Go of one Kotlin project: the files of gen/cmd/gokt/ plus a go.mod that requires rt at the release version (the checkout resolves it through go.work).
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
mode=write; out=$repo/gokt; version=
while [ $# -gt 0 ]; do
  case $1 in
    --check) mode=check; shift;;
    --out) out=$2; mode=out; shift 2;;
    --version) version=$2; shift 2;;
    *) echo "launcher-sync: unknown argument '$1'" >&2; exit 2;;
  esac
done
jvm=${GOKT_JVM_HOME:-$repo/cli/build/install/gokt}
[ -x "$jvm/bin/gokt-jvm" ] || { echo "launcher-sync: $jvm/bin/gokt-jvm is missing: run ./gradlew :cli:installDist first" >&2; exit 2; }
command -v go >/dev/null || { echo "launcher-sync: go not found on PATH" >&2; exit 2; }
if [ -z "${JAVA_HOME:-}" ]; then command -v java >/dev/null || { echo "launcher-sync: set JAVA_HOME to a JDK 25" >&2; exit 2; }; fi

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-launcher-sync.XXXXXX")
trap 'rm -rf "$work"' EXIT
# a copy of the project, so that the generated sources of another version and the build output never touch launcher/
mkdir -p "$work/launcher"
cp -R "$repo/launcher/src" "$repo/launcher/go.mod" "$work/launcher/"
[ -f "$repo/launcher/gokt.yaml" ] && cp "$repo/launcher/gokt.yaml" "$work/launcher/"
(cd "$repo" && go run scripts/launcher-gen.go "$repo" "$work/launcher" $version)
resolved=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' "$work/launcher/src/main/kotlin/Build.kt")
# the build resolves rt from the checkout, whatever version the committed go.mod will require
sed -i.bak "s#=> \.\./rt#=> $repo/rt#" "$work/launcher/go.mod" && rm -f "$work/launcher/go.mod.bak"
(cd "$work/launcher" && env GOWORK=off GOKT_JVM_HOME="$jvm" GOKT_BIND_DIR="$repo/bind" "$jvm/bin/gokt-jvm" build --no-cache >/dev/null 2>"$work/build.log") \
  || { cat "$work/build.log" >&2; echo "launcher-sync: the launcher does not compile" >&2; exit 1; }
grep -v '^gokt: bind cache' "$work/build.log" >&2 || true

mod=$work/module
mkdir -p "$mod"
cp "$work/launcher/gen/cmd/gokt/"*.go "$mod/"
printf 'module github.com/CaspianVahagn/gokotlin/gokt\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt %s\n' "$resolved" > "$mod/go.mod"
cp "$repo/LICENSE" "$mod/LICENSE" # each Go module carries the license: the module zip of the Go proxy holds only its own directory
(cd "$mod" && gofmt -l . | sed 's/^/launcher-sync: not gofmt-clean: /' | { grep . && exit 1 || true; })

# go.work: gokt/go.mod requires rt at the release version, which is not tagged yet in a checkout; Go reads that go.mod although ./rt is a workspace module, so the
# workspace replaces exactly that version (a replace at all versions of a workspace module is an error). The file is generated, so that it follows the version.
printf 'go 1.26.0\n\nuse (\n\t./rt\n\t./bind\n\t./gokt\n)\n\nreplace github.com/CaspianVahagn/gokotlin/rt %s => ./rt\n' "$resolved" > "$work/go.work"

case $mode in
  write)
    cp "$work/go.work" "$repo/go.work"
    cp "$work/launcher/src/main/kotlin/Build.kt" "$work/launcher/src/main/kotlin/Resources.kt" "$repo/launcher/src/main/kotlin/"
    rm -rf "$out" && mkdir -p "$out" && cp "$mod"/* "$out/"
    echo "launcher-sync: $resolved written to launcher/src/main/kotlin/{Build,Resources}.kt and gokt/ ($(ls "$out" | wc -l | tr -d ' ') files)";;
  out)
    rm -rf "$out" && mkdir -p "$out" && cp "$mod"/* "$out/"
    echo "launcher-sync: $resolved written to $out";;
  check)
    stale=0
    for f in Build.kt Resources.kt; do
      cmp -s "$work/launcher/src/main/kotlin/$f" "$repo/launcher/src/main/kotlin/$f" || { echo "launcher-sync: launcher/src/main/kotlin/$f is stale (scripts/launcher-sync.sh)" >&2; stale=1; }
    done
    cmp -s "$work/go.work" "$repo/go.work" || { diff "$work/go.work" "$repo/go.work" >&2 || true; echo "launcher-sync: go.work does not replace rt at $resolved (scripts/launcher-sync.sh)" >&2; stale=1; }
    if ! diff -r "$mod" "$repo/gokt" >"$work/diff.txt" 2>&1; then
      head -40 "$work/diff.txt" >&2
      echo "launcher-sync: gokt/ is stale: regenerate with scripts/launcher-sync.sh and commit it" >&2; stale=1
    fi
    [ $stale -eq 0 ] || exit 1
    echo "launcher-sync: gokt/ and the generated launcher sources are up to date ($resolved)";;
esac
