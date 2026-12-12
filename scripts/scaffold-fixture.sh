#!/usr/bin/env bash
# The scaffold of the native gokt pinned to a fixture (P-252d): `gokt init` (every variant, and the refusals) and a `gokt add` flow (P-169, P-170, --move-root P-174, the go
# line of go.work P-186, the refusals that write nothing) run in a temporary directory; their exit codes, stdout, stderr and the files they leave are written as text and compared
# with launcher/testdata/scaffold.txt. Before P-252d launcherCheck compared these with the JVM CLI's copy of the commands; the copy is gone (gokt-jvm runs the native gokt).
#
#   scripts/scaffold-fixture.sh [--gokt <binary>] [--work <dir>] [--update]
#
#   --gokt     the native gokt to check (default: go build of the checkout's gokt/)
#   --work     where the projects are written (kept; default: a temporary directory that is removed); launcherCheck reuses the workspace <work>/add/ws
#   --update   write the fixture instead of comparing (after an intended change of a template or of init / add; review the diff of the fixture)
#
# A file is one line `<x|-> <sha256> <path>` (x: executable) of its text with the work directory as X, the checkout as REPO and the release version as VERSION, so the fixture
# holds on every machine and survives a version bump; the files of the Gradle wrapper that are the repository's own bytes are `<x|-> repo <path>`. Needs Go 1.26; no JVM.
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
fixture=$repo/launcher/testdata/scaffold.txt
gokt=; work=; update=0
while [ $# -gt 0 ]; do
  case $1 in
    --gokt) gokt=$2; shift 2;;
    --work) work=$2; shift 2;;
    --update) update=1; shift;;
    *) echo "scaffold-fixture: unknown argument '$1'" >&2; exit 2;;
  esac
done
tmp=$(mktemp -d "${TMPDIR:-/tmp}/gokt-scaffold-fixture.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
if [ -z "$gokt" ]; then
  (cd "$repo" && go build -o "$tmp/gokt" ./gokt)
  gokt=$tmp/gokt
fi
[ -n "$work" ] || work=$tmp/work
rm -rf "$work/init" "$work/add" && mkdir -p "$work/init" "$work/add"
work=$(cd "$work" && pwd)
# gokt add looks for the Gradle build upwards: one above the work directory would change the refusals of the flow
d=$work; while [ "$d" != / ]; do d=$(dirname "$d"); [ ! -e "$d/settings.gradle.kts" ] && [ ! -e "$d/settings.gradle" ] || { echo "scaffold-fixture: $d holds a Gradle settings file above the work directory $work: use --work or TMPDIR outside a Gradle build" >&2; exit 2; }; done
version=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' "$repo/launcher/src/main/kotlin/Build.kt")
sha() { if command -v sha256sum >/dev/null; then sha256sum | cut -d' ' -f1; else shasum -a 256 | cut -d' ' -f1; fi; }
# the text with the machine's paths and the version replaced (sed with | as delimiter: the paths hold no |; their regular expression characters are escaped)
esc() { printf '%s' "$1" | sed 's/[].*^$|\\[]/\\&/g'; }
work_re=$(esc "$work"); repo_re=$(esc "$repo"); version_re=$(esc "$version")
norm() { sed -e "s|$work_re|X|g" -e "s|$repo_re|REPO|g" -e "s|$version_re|VERSION|g"; }
# the native gokt alone: no JDK on PATH, no JAVA_HOME (init and add never start one)
native() { env -u JAVA_HOME PATH=/usr/bin:/bin "$gokt" "$@"; }

# <dir>: one line per file below it, in byte order of the paths
files() {
  (cd "$1" && find . -type f | LC_ALL=C sort) | while IFS= read -r f; do
    local rel=${f#./} mode=- hash
    [ -x "$1/$rel" ] && mode=x
    case $rel in
      gradlew|*/gradlew|gradlew.bat|*/gradlew.bat|gradle/wrapper/*|*/gradle/wrapper/*)
        local base=${rel##*gradle/wrapper/}
        if [ "$base" != "$rel" ]; then base=gradle/wrapper/$base; else base=${rel##*/}; fi
        if cmp -s "$1/$rel" "$repo/$base"; then echo "$mode repo $rel"; continue; fi;;
    esac
    hash=$(norm < "$1/$rel" | sha)
    echo "$mode $hash $rel"
  done
}

# <name> <command...>: the exit code, stdout and stderr of one command, in the current directory
record() {
  local name=$1; shift
  local rc=0
  "$@" >"$tmp/out" 2>"$tmp/err" || rc=$?
  echo "=== $name" | norm
  echo "rc=$rc"
  echo "--- stdout"; norm < "$tmp/out"
  echo "--- stderr"; norm < "$tmp/err"
}

describe() {
  # gokt init: every variant writes a fresh demo/
  for variant in "--module example.com/demo" "" "--name Shop --gokt-version 0.3.0 --maven-local" "--local-rt $repo/rt --module example.com/demo" "--workspace" \
      "--workspace --module example.com/ws --gokt-version 0.3.0 --maven-local" "--workspace --local-rt $repo/rt"; do
    rm -rf "$work/init/demo"
    # shellcheck disable=SC2086
    (cd "$work/init" && record "init demo $variant" native init demo $variant)
    echo "--- files"; files "$work/init/demo"
  done
  # a directory that is not empty and a bad --local-rt: refused, nothing written
  for variant in "--module a/b" "--local-rt /nonexistent"; do
    rm -rf "$work/init/full"; mkdir -p "$work/init/full" && : > "$work/init/full/x"
    # shellcheck disable=SC2086
    (cd "$work/init" && record "init full $variant (refused)" native init full $variant)
    echo "--- files"; files "$work/init/full"
  done
  # gokt add: a workspace and a grown single project, with the refusals (an existing name, a bad name, a program as a library, broken markers) that write nothing
  local a=$work/add
  (cd "$a" && record "init ws --workspace" native init ws --workspace --module example.com/ws)
  (cd "$a/ws" && record "add lib core" native add lib core)
  (cd "$a/ws" && record "add app app-a --uses core" native add app app-a --uses core)
  (cd "$a/ws/core" && record "(in core) add app app-b --uses=core" native add app app-b --uses=core)
  (cd "$a/ws" && record "add app app-a (exists)" native add app app-a)
  (cd "$a/ws" && record "add lib type (a keyword)" native add lib type)
  (cd "$a/ws" && record "add app x --uses app-a (a program)" native add app x --uses app-a)
  (cd "$a/ws" && record "add dep core app-a (a library lists no path dependencies)" native add dep core app-a)
  (cd "$a/ws" && record "add dep app-a core (listed already)" native add dep app-a core)
  (cd "$a/ws" && record "add lib util" native add lib util)
  (cd "$a/ws" && record "add dep app-b util" native add dep app-b util)
  (cd "$a/ws" && record "add frob" native add frob)
  printf '// gokt:projects end\n' >> "$a/ws/go.work"
  (cd "$a/ws" && record "add lib broken (broken markers)" native add lib broken)
  (cd "$a" && native init app0 --module example.com/app0 --gokt-version 0.3.0 >/dev/null 2>&1)
  (cd "$a/app0" && record "(app0) add lib core" native add lib core)
  (cd "$a/app0" && record "(app0) add app app1 --uses core" native add app app1 --uses core)
  (cd "$a/app0" && record "(app0) add app app2 --uses . (the root is a program)" native add app app2 --uses .)
  (cd "$a/app0" && record "(app0) add dep . core" native add dep . core)
  (cd "$a/app0" && record "(app0) add dep . core (again)" native add dep . core)
  # --move-root: the refusals first (they write nothing); the root module's newer go line is the go line of the go.work that the move creates
  (cd "$a" && native init mv --module example.com/mv --gokt-version 0.3.0 >/dev/null 2>&1)
  (cd "$a/mv" && record "(mv) add app app1 --move-root src" native add app app1 --move-root src)
  (cd "$a/mv" && record "(mv) add app app1 --move-root app1" native add app app1 --move-root app1)
  mkdir "$a/mv/tools" && printf 'package tools\n' > "$a/mv/tools/gen.go"
  (cd "$a/mv" && record "(mv) add app app1 --move-root mv (Go code of the root module)" native add app app1 --move-root mv)
  rm -r "$a/mv/tools"
  printf '\nreplace example.com/x => ../x\n' >> "$a/mv/go.mod"
  mkdir -p "$a/mv/examples/x" && printf 'module example.com/mv/x\n\ngo 1.26\n\nreplace example.com/mv => ../..\n' > "$a/mv/examples/x/go.mod" && printf 'dependencies:\n  - path: ../..\n' > "$a/mv/examples/x/gokt.yaml"
  sed -i.bak 's/^go 1.26$/go 1.26.0/' "$a/mv/go.mod" && rm -f "$a/mv/go.mod.bak"
  (cd "$a/mv" && record "(mv) add app app1 --uses mv --move-root mv (the root is a program)" native add app app1 --uses mv --move-root mv)
  (cd "$a/mv" && record "(mv) add lib core --move-root mv" native add lib core --move-root mv)
  (cd "$a/mv" && record "(mv) add app app1 --uses core" native add app app1 --uses core)
  (cd "$a/mv" && record "(mv) add lib more --move-root again (the root is no project now)" native add lib more --move-root again)
  (cd "$a" && record "add lib nowhere (no Gradle build)" native add lib nowhere)
  echo "=== the files of the add flow"; files "$a"
}

describe > "$tmp/scaffold.txt"
if [ $update -eq 1 ]; then
  mkdir -p "$(dirname "$fixture")" && cp "$tmp/scaffold.txt" "$fixture"
  echo "scaffold-fixture: wrote $fixture"
  exit 0
fi
[ -f "$fixture" ] || { echo "scaffold-fixture: $fixture is missing: scripts/scaffold-fixture.sh --update" >&2; exit 1; }
if ! diff -u "$fixture" "$tmp/scaffold.txt" >"$tmp/diff"; then
  head -60 "$tmp/diff" >&2
  echo "scaffold-fixture: gokt init / gokt add write other files or messages than launcher/testdata/scaffold.txt; if intended: scripts/scaffold-fixture.sh --update, and review the diff" >&2
  exit 1
fi
echo "scaffold-fixture: gokt init and gokt add match launcher/testdata/scaffold.txt"
