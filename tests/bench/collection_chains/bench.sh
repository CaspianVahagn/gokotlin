#!/usr/bin/env bash
# Benchmark of eager collection chains (P-142): gokotlin compile time, Go compile time, execution time.
# Usage: mise exec -- tests/bench/collection_chains/bench.sh <label>   (needs ./gradlew :cli:installDist first; java from mise)
# Writes results/<label>/{compile.txt,bench.txt}. Not part of any gradle task.
set -euo pipefail
command -v java >/dev/null || { echo "java not on PATH: run under mise exec --" >&2; exit 1; }
export GOWORK=off   # the repo go.work covers rt and bind only
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
label=${1:?label}
gokt="$root/cli/build/install/gokt/bin/gokt-jvm"
out="$here/results/$label"
mkdir -p "$out"
runs=5

median() { sort -n | awk '{a[NR]=$1} END {print a[int((NR+1)/2)]}'; }
ms() { local s e; s=$(date +%s%N); "$@" >/dev/null 2>&1; e=$(date +%s%N); echo $(( (e - s) / 1000000 )); }

# Stress project: the 12 chain functions of Chains.kt repeated 40 times (480 chains), compile time only.
stress="$here/build/stress"
rm -rf "$stress"; mkdir -p "$stress/src/main/kotlin"
sed "s|=> ../../../rt|=> $root/rt|; s|collection_chains|collection_chains_stress|" "$here/go.mod" > "$stress/go.mod"
{
  echo "package stress"
  echo "data class Book(val title: String, val pages: Int, val year: Int)"
  for i in $(seq 1 40); do
    sed -n '/^\/\*\* filter + map into a list/,$p' "$here/src/main/kotlin/Chains.kt" | sed -E "s/^fun ([a-zA-Z]+)\(/fun \1_$i(/"
  done
} > "$stress/src/main/kotlin/Stress.kt"

{
  echo "# $label  $(date -Iseconds)  $(go version)  $(git -C "$root" rev-parse --short HEAD)"
  echo "# median of $runs runs, milliseconds"
  for proj in "$here" "$stress"; do
    name=$(basename "$proj")
    t=$(for i in $(seq $runs); do (cd "$proj" && ms "$gokt" build --no-cache); done | median)
    pkg=$(cd "$proj" && go list ./gen/...)
    (cd "$proj" && go build ./gen/...)   # warm the dependency cache
    g=$(for i in $(seq $runs); do (cd "$proj" && ms go build -gcflags="$pkg=-trimpath=/bench$RANDOM$i" ./gen/...); done | median)
    lines=$(cat "$proj"/gen/*/*.go | wc -l)
    echo "$name gokt_build_ms=$t go_build_pkg_ms=$g generated_go_lines=$lines"
  done
} | tee "$out/compile.txt"

(cd "$here" && go test -run TestResults . && go test -run '^$' -bench . -benchmem -count "$runs" ./... ) | tee "$out/bench.txt"
