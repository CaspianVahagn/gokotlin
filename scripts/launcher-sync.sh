#!/usr/bin/env bash
# The native `gokt` launcher (P-51, ADR-0033): the committed Go module gokt/ is generated from the gokotlin project launcher/ by the JVM compiler.
#
#   scripts/launcher-sync.sh                    regenerate launcher/src/main/kotlin/Build.kt, launcher/src/main/resources/init/, gokt/ (with go.mod, go.sum, tui/) and the rt replace of go.work in place
#   scripts/launcher-sync.sh --check            regenerate into a temporary directory and fail when the committed Build.kt, resources/init/ or gokt/ differ (the gate)
#   scripts/launcher-sync.sh --out DIR [--version X.Y.Z]   write the module to DIR instead (the release dry run: Maven version X.Y.Z, rt required at the Go version vX.Y.Z)
#
# Needs :cli:installDist (the compiler: GOKT_JVM_HOME or cli/build/install/gokt), Go 1.26 and a JDK 25 (JAVA_HOME or PATH).
# gokt/ holds the generated Go of one Kotlin project (P-102a, Q455):
#   the files of gen/cmd/gokt/            package main, with the files it embeds (init/, @GoEmbed, ADR-0041) next to them
#   gen/gokotlin/tui/*.go -> gokt/tui/    the DSL package gokotlin.tui, its import path rewritten to github.com/CaspianVahagn/gokotlin/gokt/tui
#   go.mod                                the `require`s of launcher/go.mod (the pinned Charm modules), rt at the release version (the checkout resolves it through go.work)
#   go.sum                                launcher/go.sum, verbatim
# launcher/go.mod and go.sum must be what `go mod tidy` leaves: the sync fails (--check) or rewrites them (write mode) when the build changed them.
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
[ -f "$repo/launcher/go.sum" ] && cp "$repo/launcher/go.sum" "$work/launcher/"
[ -f "$repo/launcher/gokt.yaml" ] && cp "$repo/launcher/gokt.yaml" "$work/launcher/"
(cd "$repo" && go run scripts/launcher-gen.go "$repo" "$work/launcher" $version)
# Build.kt holds the Maven version (X.Y.Z, ADR-0037); the Go modules (rt in gokt/go.mod and go.work) take the Go version, `v` + the Maven version without a leading v
maven=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' "$work/launcher/src/main/kotlin/Build.kt")
resolved=v${maven#v}
# the build resolves rt from the checkout, whatever version the committed go.mod will require
sed -i.bak "s#=> \.\./rt#=> $repo/rt#" "$work/launcher/go.mod" && rm -f "$work/launcher/go.mod.bak"
# Bootstrap after a version bump: `gokt-jvm` compiles through the native gokt of this checkout (built from the committed gokt/, P-252c), and since P-260 a native gokt
# refuses a compiler of another version. After a bump the committed gokt/ still carries the old version, so it could never regenerate itself. Then the same Go code is
# built once more with only its version constant set to the toolchain's (go build -overlay, gokt/ untouched); it compiles this run, and the next sync (launcherCheck)
# uses the regenerated gokt/ itself.
native=${GOKT_NATIVE:-}
if [ -z "$native" ]; then
  toolchain=$("$jvm/bin/gokt-jvm" --version 2>/dev/null | awk '{print $2; exit}')
  toolchain=${toolchain#v} # `gokt --version` prints the Go version, GOKT_VERSION is the Maven one
  committed=$(sed -n 's/^const GOKT_VERSION = "\(.*\)"$/\1/p' "$repo/gokt/Build.go")
  if [ -n "$toolchain" ] && [ -n "$committed" ] && [ "$toolchain" != "$committed" ]; then
    sed "s/^const GOKT_VERSION = \".*\"$/const GOKT_VERSION = \"$toolchain\"/" "$repo/gokt/Build.go" > "$work/Build.go"
    printf '{"Replace":{"%s":"%s"}}\n' "$repo/gokt/Build.go" "$work/Build.go" > "$work/overlay.json"
    (cd "$repo" && go build -overlay "$work/overlay.json" -o "$work/gokt-bootstrap" ./gokt) || { echo "launcher-sync: cannot build the bootstrap gokt ($committed relabelled $toolchain)" >&2; exit 1; }
    echo "launcher-sync: gokt/ is $committed, the toolchain $toolchain: compiling with a bootstrap gokt of gokt/ relabelled $toolchain" >&2
    native=$work/gokt-bootstrap
  fi
fi
(cd "$work/launcher" && env GOWORK=off GOKT_JVM_HOME="$jvm" GOKT_BIND_DIR="$repo/bind" ${native:+GOKT_NATIVE="$native"} "$jvm/bin/gokt-jvm" build --no-cache >/dev/null 2>"$work/build.log") \
  || { cat "$work/build.log" >&2; echo "launcher-sync: the launcher does not compile" >&2; exit 1; }
cat "$work/build.log" >&2

# the pins: launcher/go.mod without its rt replace (a checkout path), the same file after the build; a difference means go.mod / go.sum are not tidy
norm() { sed -e '/^replace /d' "$1" | sed -e :a -e '/^[[:space:]]*$/{$d;N;ba' -e '}'; }
norm "$work/launcher/go.mod" > "$work/go.mod.built"
norm "$repo/launcher/go.mod" > "$work/go.mod.committed"
untidy=0
cmp -s "$work/go.mod.built" "$work/go.mod.committed" || untidy=1
[ ! -f "$work/launcher/go.sum" ] || cmp -s "$work/launcher/go.sum" "$repo/launcher/go.sum" || untidy=1
[ $untidy -eq 0 ] || [ $mode = write ] || { diff "$work/go.mod.committed" "$work/go.mod.built" >&2 || true; echo "launcher-sync: launcher/go.mod or go.sum is not what the build needs: run scripts/launcher-sync.sh (and go mod tidy in launcher/) and commit them" >&2; exit 1; }

mod=$work/module
mkdir -p "$mod/tui"
cp "$work/launcher/gen/cmd/gokt/"*.go "$mod/"
# the files of @GoEmbed, copied by the driver next to the Go package: go install of the module needs them
[ ! -d "$work/launcher/gen/cmd/gokt/init" ] || cp -R "$work/launcher/gen/cmd/gokt/init" "$mod/init"
# the DSL package: generated next to the program, copied under the module with the import path of its new home
if [ -d "$work/launcher/gen/gokotlin/tui" ]; then
  cp "$work/launcher/gen/gokotlin/tui/"*.go "$mod/tui/"
  gen_path=$(sed -n 's/^module //p' "$work/launcher/go.mod")/gen/gokotlin/tui
  sed -i.bak "s#\"$gen_path\"#\"github.com/CaspianVahagn/gokotlin/gokt/tui\"#" "$mod/"*.go && rm -f "$mod/"*.go.bak
  ! grep -rl "/gen/gokotlin/" "$mod" >/dev/null || { echo "launcher-sync: a generated file still imports gen/gokotlin" >&2; exit 1; }
else
  rmdir "$mod/tui"
fi
# go.mod: the pins of launcher/go.mod, rt at the release version (the replace of a checkout does not belong in the published module)
sed -e '/^replace /d' -e "s#^\(\s*github.com/CaspianVahagn/gokotlin/rt\) v0.0.0\$#\1 $resolved#" "$work/launcher/go.mod" | sed -e :a -e '/^[[:space:]]*$/{$d;N;ba' -e '}' > "$mod/go.mod"
grep -q "gokotlin/rt $resolved" "$mod/go.mod" || { echo "launcher-sync: launcher/go.mod does not require rt v0.0.0 (a replace to ../rt)" >&2; exit 1; }
[ ! -f "$work/launcher/go.sum" ] || cp "$work/launcher/go.sum" "$mod/go.sum"
cp "$repo/LICENSE" "$mod/LICENSE" # each Go module carries the license: the module zip of the Go proxy holds only its own directory
(cd "$mod" && gofmt -l . | sed 's/^/launcher-sync: not gofmt-clean: /' | { grep . && exit 1 || true; })

# go.work: gokt/go.mod requires rt at the release version, which is not tagged yet in a checkout; Go reads that go.mod although ./rt is a workspace module, so the
# workspace replaces exactly that version (a replace at all versions of a workspace module is an error). The file is generated, so that it follows the version.
printf 'go 1.26.0\n\nuse (\n\t./rt\n\t./bind\n\t./gokt\n)\n\nreplace github.com/CaspianVahagn/gokotlin/rt %s => ./rt\n' "$resolved" > "$work/go.work"

case $mode in
  write)
    cp "$work/go.work" "$repo/go.work"
    cp "$work/launcher/src/main/kotlin/Build.kt" "$repo/launcher/src/main/kotlin/"
    rm -rf "$repo/launcher/src/main/resources/init" && mkdir -p "$repo/launcher/src/main/resources" && cp -R "$work/launcher/src/main/resources/init" "$repo/launcher/src/main/resources/init"
    # the tidied go.mod / go.sum of the build go back to launcher/ (rt replace as it is committed)
    if [ $untidy -eq 1 ]; then
      { cat "$work/go.mod.built"; printf '\nreplace github.com/CaspianVahagn/gokotlin/rt => ../rt\n'; } > "$repo/launcher/go.mod"
      [ ! -f "$work/launcher/go.sum" ] || cp "$work/launcher/go.sum" "$repo/launcher/go.sum"
      echo "launcher-sync: launcher/go.mod and go.sum updated (the build changed them)"
    fi
    rm -rf "$out" && mkdir -p "$out" && cp -R "$mod"/. "$out/"
    echo "launcher-sync: $resolved written to launcher/src/main/kotlin/Build.kt, launcher/src/main/resources/init/ and gokt/ ($(find "$out" -type f | wc -l | tr -d ' ') files)";;
  out)
    rm -rf "$out" && mkdir -p "$out" && cp -R "$mod"/. "$out/"
    echo "launcher-sync: $resolved written to $out";;
  check)
    stale=0
    for f in Build.kt; do
      cmp -s "$work/launcher/src/main/kotlin/$f" "$repo/launcher/src/main/kotlin/$f" || { echo "launcher-sync: launcher/src/main/kotlin/$f is stale (scripts/launcher-sync.sh)" >&2; stale=1; }
    done
    diff -r "$work/launcher/src/main/resources/init" "$repo/launcher/src/main/resources/init" >"$work/res.txt" 2>&1 || { head -20 "$work/res.txt" >&2; echo "launcher-sync: launcher/src/main/resources/init is stale (scripts/launcher-sync.sh)" >&2; stale=1; }
    cmp -s "$work/go.work" "$repo/go.work" || { diff "$work/go.work" "$repo/go.work" >&2 || true; echo "launcher-sync: go.work does not replace rt at $resolved (scripts/launcher-sync.sh)" >&2; stale=1; }
    if ! diff -r "$mod" "$repo/gokt" >"$work/diff.txt" 2>&1; then
      head -40 "$work/diff.txt" >&2
      echo "launcher-sync: gokt/ is stale: regenerate with scripts/launcher-sync.sh and commit it" >&2; stale=1
    fi
    [ $stale -eq 0 ] || exit 1
    echo "launcher-sync: gokt/ and the generated launcher sources are up to date ($resolved)";;
esac
