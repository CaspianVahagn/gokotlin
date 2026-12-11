#!/usr/bin/env bash
# Build benchmark of `gokt` (P-04): the scenarios of the measurement table of tickets/done/P-04-incremental-builds.md, three runs each, the median is printed.
#
#   scripts/bench-build.sh                 (JDK 25 and Go on PATH, e.g. `mise exec -- scripts/bench-build.sh`; after ./gradlew :cli:installDist; needs Go and the module cache of tests/e2e/gin_sqlite)
#   RUNS=5 scripts/bench-build.sh          more runs per scenario
#   KEEP=1 scripts/bench-build.sh          keep the temporary copy of the projects (printed at the start)
#
# The projects are copies of tests/e2e/gin_sqlite and a hello world in a temporary directory; the `replace` of rt is made absolute, GOWORK=off, GOKT_BIND_DIR is bind/ of
# this checkout. Wall clock of one `gokt` process (JVM start included), two decimals; noise is about 0.3 s.
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
gokt=$repo/cli/build/install/gokt/bin/gokt-jvm
runs=${RUNS:-3}
[ -x "$gokt" ] || { echo "bench-build: run ./gradlew :cli:installDist first" >&2; exit 2; }
command -v go >/dev/null || { echo "bench-build: 'go' not found on PATH" >&2; exit 2; }

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-bench.XXXXXX")
cleanup() { if [ -z "${KEEP:-}" ]; then rm -rf "$work"; fi; }
trap cleanup EXIT
echo "bench-build: $runs runs per scenario, working in $work" >&2

export GOWORK=off GOKT_BIND_DIR=$repo/bind
unset GOKT_BIND GOKT_BIND_TRANSITIVE

# copy a project without its generated output, rt as an absolute replace target
copy_project() { # <from> <to>
  mkdir -p "$2"
  (cd "$1" && tar cf - --exclude=./gen --exclude=./build .) | (cd "$2" && tar xf -)
  sed -i "s#=> \.\./\.\./\.\./rt#=> $repo/rt#; s#=> \.\./rt#=> $repo/rt#" "$2/go.mod"
}
gin=$work/gin; copy_project "$repo/tests/e2e/gin_sqlite" "$gin"
hello=$work/hello; mkdir -p "$hello/src/main/kotlin"
printf 'module example.com/hello\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => %s/rt\n' "$repo" > "$hello/go.mod"
printf 'fun main() {\n    println("hello")\n}\n' > "$hello/src/main/kotlin/Main.kt"

# seconds of the command (arguments) in the directory $1, to stdout
now() { date +%s.%N; }
timeit() { # <dir> <command...>
  local dir=$1; shift
  local t0 t1
  t0=$(now); (cd "$dir" && "$@" >/dev/null 2>&1) || { echo "bench-build: failed: $*" >&2; return 1; }; t1=$(now)
  awk -v a="$t0" -v b="$t1" 'BEGIN { printf "%.3f\n", b - a }'
}
median() { sort -n | awk '{ a[NR] = $1 } END { printf "%.2f", (NR % 2) ? a[(NR + 1) / 2] : (a[NR / 2] + a[NR / 2 + 1]) / 2 }'; }

# scenario <name> <dir> <setup-function-or-empty> <command...>: the setup runs before every run and is not timed
scenario() {
  local name=$1 dir=$2 setup=$3; shift 3
  local times=()
  for ((i = 0; i < runs; i++)); do
    [ -z "$setup" ] || "$setup"
    times+=("$(timeit "$dir" "$@")")
  done
  printf '| %-62s | %5s s |\n' "$name" "$(printf '%s\n' "${times[@]}" | median)"
}

cold() { rm -rf "$gin/build" "$gin/gen"; }
warm_cache() { rm -rf "$gin/gen" "$gin/build/gokt/last-build"; }
touch_all() { find "$gin/src" -name '*.kt' -exec touch {} +; }
edit_one() { echo "// edit $RANDOM$RANDOM" >> "$(find "$gin/src" -name '*.kt' | sort | head -1)"; }
hello_clean() { rm -rf "$hello/gen" "$hello/build/gokt/last-build"; }

# P-183 (GK-042): a workspace with one gokotlin library and two programs that use it (`path:`), listed in one go.work as `gokt add` writes it. The library is
# gin_sqlite without its `fun main` (packages app.store, app.web, app.model: gin and sqlite), each program is gin_sqlite's Main.kt.
ws=$work/ws; lib=$ws/todo
copy_project "$repo/tests/e2e/gin_sqlite" "$lib"
rm -f "$lib/src/main/kotlin/app/Main.kt" "$lib/app_test.go"
sed -i 's#^module .*#module example.com/todo#' "$lib/go.mod"
for a in app1 app2; do
  mkdir -p "$ws/$a/src/main/kotlin/app"
  cp "$repo/tests/e2e/gin_sqlite/src/main/kotlin/app/Main.kt" "$ws/$a/src/main/kotlin/app/"
  printf 'module example.com/%s\n\ngo 1.26.0\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => %s/rt\n' "$a" "$repo" > "$ws/$a/go.mod"
  printf 'dependencies:\n  - path: ../todo\n' > "$ws/$a/gokt.yaml"
  cp "$ws/$a/go.mod" "$ws/$a/go.mod.orig"
done
printf 'go 1.26.0\n\n// gokt:projects begin\nuse ./todo\nuse ./app1\nuse ./app2\n// gokt:projects end\n' > "$ws/go.work"
# the second program as on its first build: no build/, no gen/, go.mod as written (gokt adds the library's requirements again)
app2_first() { rm -rf "$ws/app2/build" "$ws/app2/gen" "$ws/app2/go.sum"; cp "$ws/app2/go.mod.orig" "$ws/app2/go.mod"; }

echo "warming up (Go build cache, module cache, gokt-bind)" >&2
(cd "$gin" && "$gokt" build >/dev/null 2>&1) || { echo "bench-build: the first gokt build of gin_sqlite failed (is the Go module cache warm? GOFLAGS=-mod=mod needs it)" >&2; exit 1; }
(cd "$hello" && "$gokt" build >/dev/null 2>&1)
(cd "$lib" && "$gokt" build >/dev/null 2>&1) || { echo "bench-build: the gokt build of the library of the workspace failed" >&2; exit 1; }
(cd "$ws/app1" && "$gokt" build >/dev/null 2>&1) || { echo "bench-build: the gokt build of app1 of the workspace failed" >&2; exit 1; }

echo "| Scenario                                                       |   Median |"
echo "|----------------------------------------------------------------|----------|"
scenario "gin_sqlite, empty build/ (cold binding cache)" "$gin" cold "$gokt" build
scenario "gin_sqlite, warm binding cache, full build (--no-cache)" "$gin" "" "$gokt" build --no-cache
(cd "$gin" && "$gokt" build >/dev/null 2>&1)
scenario "gin_sqlite, nothing changed (the no-op skip)" "$gin" "" "$gokt" build
scenario "gin_sqlite, all .kt touched (mtime only; skipped)" "$gin" touch_all "$gokt" build
scenario "gin_sqlite, one .kt edited (full build)" "$gin" edit_one "$gokt" build
scenario "gin_sqlite, GOKT_BIND_TRANSITIVE=0 (full build)" "$gin" "" env GOKT_BIND_TRANSITIVE=0 "$gokt" build --no-cache
(cd "$gin" && "$gokt" build >/dev/null 2>&1)
scenario "gin_sqlite, gokt bind (bind cache hit)" "$gin" "" "$gokt" bind
scenario "hello world, stdlib only (full build)" "$hello" "" "$gokt" build --no-cache
scenario "hello world, nothing changed (the no-op skip)" "$hello" "" "$gokt" build
scenario "workspace: library alone, full build (--no-cache)" "$lib" "" "$gokt" build --no-cache
scenario "workspace: app1 (uses the library), full build (--no-cache)" "$ws/app1" "" "$gokt" build --no-cache
scenario "workspace: app2's first build, app1 built before (P-183)" "$ws/app2" app2_first "$gokt" build
scenario "java -version (JVM start)" "$work" "" java -version
(cd "$gin" && "$gokt" build >/dev/null 2>&1)
scenario "go build ./... of the generated gin_sqlite (Go build cache warm)" "$gin" "" env GOFLAGS=-mod=mod go build ./...
