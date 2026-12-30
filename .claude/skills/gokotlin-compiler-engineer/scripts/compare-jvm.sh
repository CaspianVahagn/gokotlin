#!/usr/bin/env bash
# usage: compare-jvm.sh <file.kt> [tree]
# The file may have any name (a golden too): both sides compile a copy that is called Main.kt, so the JVM class is always MainKt.
# Compares JVM Kotlin with the compiler of a gokotlin tree (default: the tree of this script), normal and --prod. Needs an up-to-date `:cli:installDist` there.
# Work directory: ${GOKT_COMPARE:-/mnt/volume1/agent-scratchpad/gokt-compare}/<directory and name of the file>. Exit code 0: both builds print what the JVM prints.
set -u
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
[ $# -ge 1 ] && [ -f "$1" ] || { sed -n 2,5p "$0"; exit 2; }
src=$(realpath "$1"); tree=$(realpath "${2:-$here/../../../..}")
[ -z "${IN_SLOT:-}" ] && exec env PROBE=1 "$here/heavy.sh" bash "$here/compare-jvm.sh" "$src" "$tree"
gokt=$tree/cli/build/install/gokt/bin/gokt-jvm
[ -x "$gokt" ] || { echo "no compiler in $tree: run ./gradlew :cli:installDist there"; exit 2; }
JAVA_HOME=$(cd "$tree" && mise where java); export JAVA_HOME; export PATH=$JAVA_HOME/bin:$PATH
work=${GOKT_COMPARE:-/mnt/volume1/agent-scratchpad/gokt-compare}/$(basename "$(dirname "$src")")-$(basename "$src" .kt); mkdir -p "$work"; cd "$work" || exit 2
kotlin=$(sed -n 's/^kotlin = "\(.*\)"/\1/p' "$tree/gradle/libs.versions.toml")
jars=$HOME/.gradle/caches/modules-2
std=$(find "$jars" -name "kotlin-stdlib-$kotlin.jar" | head -1); co=$(find "$jars" -name 'kotlinx-coroutines-core-jvm-*.jar' ! -name '*sources*' | head -1)
compiler=$(printf '%s:' "$tree"/cli/build/install/gokt/lib/*.jar)
capped() { timeout 100 systemd-run --user --scope -q -p MemoryMax=4G -p MemorySwapMax=0 -- "$@" </dev/null; } # a runaway program ends alone
rm -f jvm.txt go.txt goprod.txt ./*.err
for d in go goprod; do
  mkdir -p $d/src/main/kotlin; cp "$src" $d/src/main/kotlin/Main.kt
  printf 'module example.com/%s\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => %s/rt\n' $d "$tree" > $d/go.mod
done
( mkdir -p jvm; find jvm -name '*.class' -delete
  java -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$std:$co" -d jvm go/src/main/kotlin/Main.kt > jvm.err 2>&1 || { echo "the JVM compiler refuses the program:"; grep error jvm.err; }
  capped java -Xmx2g -cp "jvm:$std:$co" MainKt > jvm.txt 2>&1 ) &
( cd go && capped "$gokt" run > ../go.txt 2> ../go.err; echo "go exit $?"; [ -d gen ] && { gofmt -l gen; GOWORK=off go vet ./gen/...; } ) &
( cd goprod && capped "$gokt" run --prod > ../goprod.txt 2> ../goprod.err; echo "prod exit $?" ) &
wait
grep -hE 'error|panic|\.go:' go.err | head -20
rc=0
diff jvm.txt go.txt && echo SAME || rc=1
diff jvm.txt goprod.txt > prod.diff && echo SAME-PROD || { rc=1; echo "PROD differs:"; head -20 prod.diff; grep -hE 'error|panic' goprod.err | head -5; }
echo "$(wc -l < jvm.txt) lines; generated Go: $work/go/gen"
exit $rc
