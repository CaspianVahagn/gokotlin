#!/usr/bin/env bash
# Edit-build loop of the Gradle plugin (P-49): `./gradlew goktBuild` after an edit, in one Gradle daemon, with the compiler daemon (`gokt serve`, P-254; before it the
# persistent worker of the Gradle daemon) and with one JVM per compile (-Pgokotlin.worker=false). Wall clock of the whole gradlew call, the daemon is already running (a warm-up build comes first), median of RUNS runs.
#
#   scripts/bench-gradle-worker.sh               (JDK 25 and Go on PATH, e.g. `mise exec -- scripts/bench-gradle-worker.sh`; after ./gradlew :cli:installDist)
#   RUNS=7 scripts/bench-gradle-worker.sh
#   KEEP=1 scripts/bench-gradle-worker.sh        keep the temporary project (printed at the start)
#
# The project is `gokt init --local-rt` of this checkout (hello world); GOKT_BIND_DIR is bind/ of this checkout.
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
gokt=$repo/cli/build/install/gokt/bin/gokt-jvm
runs=${RUNS:-5}
[ -x "$gokt" ] || { echo "bench-gradle-worker: run ./gradlew :cli:installDist first" >&2; exit 2; }
command -v go >/dev/null || { echo "bench-gradle-worker: 'go' not found on PATH" >&2; exit 2; }

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-bench-gradle.XXXXXX")
# P-254: a compiler daemon of its own below $work, stopped at the end (the user's daemons in ~/.gokt/serve are not used)
export GOKT_SERVE_DIR=$work/serve
cleanup() { (cd "$work/app" 2>/dev/null && ./gradlew --stop >/dev/null 2>&1 || true); for p in $(pgrep -f "gokotlin.cli.ServeMain $GOKT_SERVE_DIR" || true); do kill "$p" 2>/dev/null || true; done; if [ -z "${KEEP:-}" ]; then rm -rf "$work"; fi; }
trap cleanup EXIT
echo "bench-gradle-worker: $runs runs per scenario, working in $work" >&2

export GOKT_BIND_DIR=$repo/bind GOWORK=off GOFLAGS=-mod=mod
unset GOKT_BIND GOKT_BIND_TRANSITIVE
"$gokt" init "$work/app" --module example.com/app --local-rt "$repo/rt" >/dev/null
cd "$work/app"
main=src/main/kotlin/Main.kt

now() { date +%s.%N; }
edit() { echo "// edit $RANDOM$RANDOM" >> "$main"; }
median() { sort -n | awk '{ a[NR] = $1 } END { printf "%.2f", (NR % 2) ? a[(NR + 1) / 2] : (a[NR / 2] + a[NR / 2 + 1]) / 2 }'; }
scenario() { # <name> <gradle args...>
  local name=$1; shift
  local times=()
  for ((i = 0; i < runs; i++)); do
    edit
    local t0 t1; t0=$(now); ./gradlew -q "$@" >/dev/null 2>&1 || { echo "bench-gradle-worker: failed: $*" >&2; return 1; }; t1=$(now)
    times+=("$(awk -v a="$t0" -v b="$t1" 'BEGIN { printf "%.3f\n", b - a }')")
  done
  printf '| %-62s | %5s s |\n' "$name" "$(printf '%s\n' "${times[@]}" | median)"
}

echo "warming up (Gradle daemon, gokt-bind, Go build cache)" >&2
./gradlew -q goktBuild >/dev/null 2>&1 || { echo "bench-gradle-worker: the first goktBuild failed" >&2; exit 1; }
echo "| Scenario (one Gradle daemon, a .kt edit before every run)       |   Median |"
echo "|----------------------------------------------------------------|----------|"
scenario "goktBuild, one JVM per compile (-Pgokotlin.worker=false)" goktBuild -Pgokotlin.worker=false
./gradlew -q goktBuild >/dev/null 2>&1 # starts the compiler daemon
scenario "goktBuild, compiler daemon (default)" goktBuild

