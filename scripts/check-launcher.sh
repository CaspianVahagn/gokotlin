#!/usr/bin/env bash
# The gate check of the native gokt launcher (P-51, ADR-0033): `./gradlew launcherCheck`, or this script after `./gradlew :cli:installDist :cli:classpathManifestJar`.
#
#  1. gokt/ and the generated launcher sources are what the JVM compiler makes of launcher/ (scripts/launcher-sync.sh --check)
#  2. gokt/ is gofmt-clean, vets and builds; the unit tests of the launcher (launcher/src/test, kotlin.test) pass; the stripped binary is at most 15 MB (ADR-0040 section 5,
#     the unstripped size is printed; GOKT_SIZE_BUDGET_MB=<n> lowers or raises the limit for a scratch run that proves the gate fails: it is not a way to lift the limit, change SIZE_BUDGET_MB below with a note in the ADR)
#  3. `gokt init` (also --workspace) and `gokt add` (P-169, P-170, --move-root P-174, the go line of go.work P-186) write the files and print the text of the fixture
#     launcher/testdata/scaffold.txt, refusals included (scripts/scaffold-fixture.sh; before P-252d: the same as the JVM CLI's copy of the commands, which is gone); the native gokt at
#     the root of a workspace lists the tasks of every project, syncs and checks them all (P-172)
#  4. `gokt build|run|bind` through the launcher give the same gen/, output and exit codes as `gokt-jvm` (build and run through a compile request, P-252a); so do `export`,
#     `api-dump`, `api-check` and `build --debug` (orchestrated by the launcher, P-252b); a build or a run with nothing to compile starts no JVM (P-251, P-252a); a signal reaches the JVM.
#     Since P-252c `gokt-jvm` runs the native gokt too, which hands its compiles back to that JVM (the compile server): the pair compares the two ways a compile is started.
#     P-254: the launcher's compiles go to its compiler daemon (`gokt serve`, in a serve directory of this run, stopped at the end)
#  5. no JDK on the machine: the JDK and the compiler jars are downloaded from a local mirror (no network), their checksums are verified, a second run downloads nothing,
#     a damaged jar is refused, --no-download refuses to fetch a JDK; the first run prints at most 4 `gokt:` lines and no URL (GOKT_VERBOSE=1 shows the URLs, P-88); a
#     compiler daemon started after the start-up cache exists starts from it (P-250, P-254)
#
# Needs a JDK 25 (JAVA_HOME or PATH) for the JVM CLI that it compares with, and Go 1.26. Nothing leaves the machine.
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
jvm=$repo/cli/build/install/gokt
# P-250: no start-up cache (and no training build in the background) for the comparisons of steps 3 and 4, which use the real ~/.gokt; step 5 (its own GOKT_HOME) checks the cache
export GOKT_AOT=off
# the manifest of the version that launcher/ is generated for (a dry run leaves manifests of other versions in the build directory)
mfver=$(sed -n 's/^const val GOKT_VERSION = "\(.*\)"$/\1/p' "$repo/launcher/src/main/kotlin/Build.kt")
manifest=$repo/cli/build/generated/classpath/cli-$mfver-classpath.jar
[ -x "$jvm/bin/gokt-jvm" ] && [ -f "$manifest" ] || { echo "check-launcher: run ./gradlew :cli:installDist :cli:classpathManifestJar first" >&2; exit 2; }
command -v go >/dev/null || { echo "check-launcher: go not found on PATH" >&2; exit 2; }
if [ -z "${JAVA_HOME:-}" ]; then command -v java >/dev/null || { echo "check-launcher: set JAVA_HOME to a JDK 25" >&2; exit 2; }; fi
realjava=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-launcher-check.XXXXXX")
mirror_pid=
# P-254: the compiler daemons of this run live below $work (step 4: GOKT_SERVE_DIR, step 5: its GOKT_HOME) and are stopped at the end
export GOKT_SERVE_DIR=$work/serve
stop_daemons() {
  [ -x "$work/bin/gokt" ] || return 0
  "$work/bin/gokt" serve --stop >/dev/null 2>&1 || true
  env -u GOKT_SERVE_DIR GOKT_HOME="$work/ghome" "$work/bin/gokt" serve --stop >/dev/null 2>&1 || true
}
cleanup() { stop_daemons; [ -n "$mirror_pid" ] && kill "$mirror_pid" 2>/dev/null || true; chmod -R u+w "$work" 2>/dev/null || true; [ -n "${KEEP:-}" ] || rm -rf "$work"; }
trap cleanup EXIT
echo "check-launcher: working in $work"
step() { echo "== $*"; }
die() { echo "check-launcher: FAIL: $*" >&2; exit 1; }
sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

step "1/5 gokt/ is up to date"
"$repo/scripts/launcher-sync.sh" --check

step "2/5 the workspace: rt, bind and gokt build together; gokt/ vets and builds; launcher unit tests"
(cd "$repo" && go list -m all >/dev/null)
(cd "$repo/rt" && go vet ./...)
(cd "$repo/bind" && go vet ./... && go test ./...)
[ -z "$(cd "$repo/gokt" && gofmt -l .)" ] || die "gokt/ is not gofmt-clean"
(cd "$repo/gokt" && go vet ./... && go build -o /dev/null ./...)
mkdir -p "$work/bin"
(cd "$repo" && go build -o "$work/bin/gokt" ./gokt && go build -o "$work/bin/mirror" scripts/launcher-mirror.go)
gokt=$work/bin/gokt
# P-252d: gokt-jvm init|add|clean run the native gokt; here the one under test
export GOKT_NATIVE=$gokt
# the size budget (P-102a, ADR-0040 section 5): the stripped launcher, measured with exactly this command
SIZE_BUDGET_MB=15
budget_mb=${GOKT_SIZE_BUDGET_MB:-$SIZE_BUDGET_MB}
size_of() { stat -c %s "$1" 2>/dev/null || wc -c < "$1" | tr -d ' '; } # linux; wc -c on macOS
(cd "$repo/gokt" && go build -ldflags='-s -w' -o "$work/bin/gokt-stripped" .)
stripped=$(size_of "$work/bin/gokt-stripped"); unstripped=$(size_of "$gokt")
echo "   size: stripped $stripped bytes ($((stripped / 1000000)).$((stripped / 100000 % 10)) MB), unstripped $unstripped bytes ($((unstripped / 1000000)).$((unstripped / 100000 % 10)) MB), budget ${budget_mb} MB stripped"
[ "$stripped" -le $((budget_mb * 1000000)) ] || die "the stripped launcher is $stripped bytes, over the budget of $budget_mb MB (ADR-0040 section 5)"
# the tests run on the JVM compiler, independent of the launcher that is under test
# P-791: the tests remove their temporary directories. They get an own TMPDIR, so that what one leaves is seen here (a class that uses tempDir() without TempDirTest)
mkdir -p "$work/testtmp"
(cd "$repo/launcher" && env TMPDIR="$work/testtmp" GOWORK=off GOKT_BIND_DIR="$repo/bind" "$jvm/bin/gokt-jvm" test 2>&1 | tail -3)
left=$(find "$work/testtmp" -maxdepth 1 -name 'gokt-launcher-test-*')
[ -z "$left" ] || die "the launcher tests left temporary directories (does the test class extend TempDirTest?): $(head -3 <<<"$left")"

# a project that builds against the checkout (--local-rt), the same one for the JVM CLI and the launcher
scaffold() { # <dir> <program source>
  "$gokt" init "$1" --module example.com/p --local-rt "$repo/rt" >/dev/null
  printf 'plugins { id("io.github.caspianvahagn.gokotlin") version "%s" }\n' "$mfver" > "$1/build.gradle.kts"
  printf '%s\n' "$2" > "$1/src/main/kotlin/Main.kt"
}

step "3/5 gokt init and gokt add: the files and the text of launcher/testdata/scaffold.txt"
"$repo/scripts/scaffold-fixture.sh" --gokt "$gokt" --work "$work/scaffold"
mv=$work/scaffold/add/mv
[ -f "$mv/mv/go.mod" ] && [ ! -e "$mv/go.mod" ] && [ ! -e "$mv/src" ] && grep -qx 'replace example.com/x => ../../x' "$mv/mv/go.mod" && grep -qx 'replace example.com/mv => ../../mv' "$mv/examples/x/go.mod" && grep -qx 'gokt.modulePrefix=example.com/mv' "$mv/gradle.properties" \
  && [ "$(head -1 "$mv/go.work")" = "go 1.26.0" ] && grep -q '<option value=":mv:goktRun" />' "$mv/.run/mv-goktRun.run.xml" || die "gokt add --move-root: not the expected files"
# gokt-jvm init is the native one (P-252d): the same files and text
mkdir -p "$work/fwd/jvm" "$work/fwd/native"
(cd "$work/fwd/jvm" && "$jvm/bin/gokt-jvm" init demo --workspace --module example.com/ws >"$work/fwd/jvm.out" 2>"$work/fwd/jvm.err")
(cd "$work/fwd/native" && "$gokt" init demo --workspace --module example.com/ws >"$work/fwd/native.out" 2>"$work/fwd/native.err")
sed -i "s#$work/fwd/jvm#X#g" "$work/fwd/jvm.out"; sed -i "s#$work/fwd/native#X#g" "$work/fwd/native.out"
cmp -s "$work/fwd/jvm.out" "$work/fwd/native.out" && cmp -s "$work/fwd/jvm.err" "$work/fwd/native.err" && diff -r "$work/fwd/jvm/demo" "$work/fwd/native/demo" || die "gokt-jvm init is not gokt init"
echo "   init, add: as in the fixture; gokt-jvm init runs the native gokt"

step "4/5 build, run, bind through the launcher = the JVM CLI; signals are forwarded"
prog='import go.os.exit
fun main() {
    println("args=" + go.os.args.drop(1).joinToString(","))
    exit(3)
}'
scaffold "$work/p/jvm" "$prog"; cp -R "$work/p/jvm" "$work/p/native"
# $sub: a directory below the project to run in (P-178)
# $pdir: the pair of projects below $work (default p)
viajvm() { (cd "$work/${pdir:-p}/jvm/${sub:-}" && env GOWORK=off GOKT_BIND_DIR="$repo/bind" "$jvm/bin/gokt-jvm" "$@"); }
vialauncher() { (cd "$work/${pdir:-p}/native/${sub:-}" && env GOWORK=off GOKT_JVM_HOME="$jvm" "$gokt" "$@"); }
run_both() { # <name> <args...>: same stdout, stderr (paths normalized) and exit code
  local n=$1; shift
  set +e
  viajvm "$@" >"$work/$n.jvm.out" 2>"$work/$n.jvm.err"; echo $? >"$work/$n.jvm.rc"
  vialauncher "$@" >"$work/$n.nat.out" 2>"$work/$n.nat.err"; echo $? >"$work/$n.nat.rc"
  set -e
  sed -i "s#$work/${pdir:-p}/jvm#P#g" "$work/$n.jvm.out" "$work/$n.jvm.err"; sed -i "s#$work/${pdir:-p}/native#P#g" "$work/$n.nat.out" "$work/$n.nat.err"
  cp "$work/$n.jvm.err" "$work/$n.jvm.err2"; cp "$work/$n.nat.err" "$work/$n.nat.err2" # the bind cache lines are for GOKT_VERBOSE only (P-87)
  [ -z "${nat_filter:-}" ] || sed -i "$nat_filter" "$work/$n.nat.out" # what only the launcher's own build leaves behind
  for f in rc out err2; do cmp -s "$work/$n.jvm.$f" "$work/$n.nat.$f" || { diff "$work/$n.jvm.$f" "$work/$n.nat.$f" >&2 || true; die "gokt $*: $f differs between the JVM CLI and the launcher"; }; done
  echo "   gokt $*: rc=$(cat "$work/$n.nat.rc"), same output"
}
run_both build build --no-cache
diff -r "$work/p/jvm/gen" "$work/p/native/gen" || die "gen/ differs"
# P-254: the launcher's compile ran in its compiler daemon, which is still there for the next build
(cd "$work/p/native" && env GOWORK=off GOKT_JVM_HOME="$jvm" "$gokt" serve --status >"$work/serve.status") && grep -q '^gokt: compiler daemon [0-9]* (gokt .*: up .*, 1 builds ' "$work/serve.status" \
  || die "the launcher's build did not compile in a compiler daemon: $(cat "$work/serve.status")"
echo "   gokt build compiled in the compiler daemon (gokt serve)"
run_both again build
# P-251: the launcher decides a build with nothing to do itself, against the record the JVM wrote: no java starts (a failing one is first on PATH, JAVA_HOME and GOKT_JAVA_HOME)
nojava=$work/nojava; mkdir -p "$nojava/bin"; printf 'JAVA_VERSION="25.0.0"\n' > "$nojava/release"
printf '#!/bin/sh\necho "java started" >&2\nexit 99\n' > "$nojava/bin/java"; chmod +x "$nojava/bin/java"
(cd "$work/p/native" && env GOWORK=off GOKT_JVM_HOME="$jvm" JAVA_HOME="$nojava" GOKT_JAVA_HOME="$nojava" PATH="$nojava/bin:$PATH" "$gokt" build >"$work/nojava.out" 2>"$work/nojava.err") \
  && [ "$(cat "$work/nojava.err")" = "gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)" ] || die "a build with nothing to do must not start java: $(cat "$work/nojava.err")"
echo "   gokt build with nothing to do: decided by the launcher, no JVM"
# P-252a: the toolchain of the checkout reads compile requests: the launcher resolved the project and sent one; the record names the program, so a run with nothing to compile needs no JVM either
[ -f "$work/p/native/build/gokt/request.json" ] && grep -q '"command": "compile"' "$work/p/native/build/gokt/request.json" || die "the launcher did not send a compile request"
grep -q '^program \./gen/cmd/[A-Za-z_][A-Za-z0-9_]*$' "$work/p/native/build/gokt/last-build" || die "the record of the build does not name the program: $(cat "$work/p/native/build/gokt/last-build")"
set +e
(cd "$work/p/native" && env GOWORK=off GOKT_JVM_HOME="$jvm" JAVA_HOME="$nojava" GOKT_JAVA_HOME="$nojava" PATH="$nojava/bin:$PATH" "$gokt" run -- n >"$work/nojava-run.out" 2>"$work/nojava-run.err"); rc=$?
set -e
[ "$rc" = 3 ] && grep -qx 'args=n' "$work/nojava-run.out" && ! grep -q 'java started' "$work/nojava-run.err" || die "gokt run with nothing to compile must not start java (exit $rc): $(cat "$work/nojava-run.err")"
echo "   gokt run with nothing to compile: the program of the record, no JVM"
run_both run run -- a b
# P-167 (GK-032): `gokt run` exits with the program's status 3 and prints no "exit status" line (the program is started directly, not by go run)
[ "$(cat "$work/run.nat.rc")" = 3 ] && grep -qx 'args=a,b' "$work/run.nat.out" && ! grep -q 'exit status' "$work/run.nat.err" || die "gokt run: the exit code or the arguments of the program did not come through"
run_both bind bind
# P-252b: export, api-dump, api-check and build --debug are orchestrated by the launcher (the JVM compiles a request); a project with a library package next to the program
scaffold "$work/x/jvm" "$prog"
mkdir -p "$work/x/jvm/src/main/kotlin/shapes"
printf 'package shapes\n\nclass Box(val width: Int) {\n    fun area(): Int = width * width\n}\n' > "$work/x/jvm/src/main/kotlin/shapes/Shapes.kt"
cp -R "$work/x/jvm" "$work/x/native"
pdir=x run_both export export --out out
diff -r "$work/x/jvm/out" "$work/x/native/out" || die "the exported trees differ"
[ "$(cat "$work/export.nat.out")" = "gokt: exported 1 package (1 Go files) to out" ] || die "gokt export: $(cat "$work/export.nat.out")"
grep -q '"targets": {"export": ' "$work/x/native/build/gokt/request.json" || die "gokt export did not send an export request"
pdir=x run_both exportcheck export --out out --check
pdir=x run_both apidump api-dump
cmp -s "$work/x/jvm/api.txt" "$work/x/native/api.txt" || die "api.txt differs"
pdir=x run_both apicheck api-check --strict
pdir=x run_both debugbuild build --debug
[ -x "$work/x/native/build/gokt/debug/p" ] && grep -q "^//line $work/x/native/src/main/kotlin/Main.kt:" "$work/x/native/gen/cmd/p/Main.go" || die "gokt build --debug: no debug binary or no absolute //line paths"
for side in jvm native; do grep -rl "$work/x/$side/" "$work/x/$side/gen" | xargs sed -i "s#$work/x/$side/#P/#g"; done
diff -r "$work/x/jvm/gen" "$work/x/native/gen" || die "gen/ of build --debug differs"
run_both bad build --nope
[ "$(cat "$work/bad.nat.rc")" = 2 ] || die "a usage error must exit 2"
# P-178 (GK-040): a gokt.yaml without a go.mod stops the search for the project: exit 1 with the same message, the parent project is not built; a subdirectory names its project
for who in jvm native; do
  mkdir -p "$work/p/$who/app/src/main/kotlin"
  printf 'source: src/main/kotlin\n' > "$work/p/$who/app/gokt.yaml"
  printf 'fun main() { println("app") }\n' > "$work/p/$who/app/src/main/kotlin/Main.kt"
done
parent_files() { (cd "$work/p/native" && find gen build/gokt -type f -exec sha256sum {} + | sort); }
parent_before=$(parent_files)
sub=app run_both nogomod build
sub=app/src/main/kotlin run_both nogomod2 clean
[ "$(cat "$work/nogomod.nat.rc")" = 1 ] && grep -qx 'gokt: app/gokt.yaml found but no go.mod in app/: .*' "$work/nogomod.nat.err" || die "gokt build next to a gokt.yaml without go.mod: $(cat "$work/nogomod.nat.err")"
[ "$parent_before" = "$(parent_files)" ] || die "gokt build in app/ changed the parent project"
rm -rf "$work/p/jvm/app" "$work/p/native/app"
sub=src run_both subdir build
grep -qx 'gokt: project P' "$work/subdir.nat.err" || die "gokt build in src/ does not name its project: $(cat "$work/subdir.nat.err")"
printf 'fun main() { val x: Int = "no" }\n' > "$work/p/jvm/src/main/kotlin/Main.kt"; cp "$work/p/jvm/src/main/kotlin/Main.kt" "$work/p/native/src/main/kotlin/Main.kt"
run_both broken build
[ "$(cat "$work/broken.nat.rc")" = 1 ] || die "a compile error must exit 1"
# P-252a, P-252c: both sides' builds went through compile requests (gokt-jvm through the native gokt and its compile server), so clean removes and names the same files
run_both clean clean
[ ! -e "$work/p/native/gen" ] || die "clean left gen/"
[ ! -e "$work/p/native/build/gokt/request.json" ] || die "clean left build/gokt/request.json"

# P-102c: plain mode (no terminal here) keeps the usage of `gokt` without arguments, and `tasks` / `help <x>` / `doctor` keep line output; none of them needs the JVM
# a copy without the Gradle wrapper: `tasks` must not start a Gradle (which would download a distribution), the check stays offline
cp -R "$work/p/native" "$work/p/nowrap"; rm -f "$work/p/nowrap/gradlew"
set +e
(cd "$work/p/nowrap" && env GOWORK=off "$gokt" >"$work/noargs.out" 2>"$work/noargs.err"); noargs_rc=$?
set -e
[ "$noargs_rc" = 2 ] && [ ! -s "$work/noargs.out" ] && grep -q '^usage: gokt <command> \[options\]' "$work/noargs.err" || die "gokt without arguments must print the usage on stderr and exit 2 without a terminal"
(cd "$work/p/nowrap" && env GOWORK=off "$gokt" tasks >"$work/tasks.out") && grep -q '^gokt commands:' "$work/tasks.out" && grep -q '^  build ' "$work/tasks.out" || die "gokt tasks must list the commands as lines"
(cd "$work/p/nowrap" && env GOWORK=off "$gokt" tasks --json >"$work/tasks.json") && grep -q '^\[{"name":"init","kind":"command"' "$work/tasks.json" || die "gokt tasks --json must print one JSON line"
(cd "$work/p/nowrap" && env GOWORK=off "$gokt" help build >"$work/help.nat") && (cd "$work/p/nowrap" && env GOWORK=off "$gokt" build --help >"$work/help.cmd") && cmp -s "$work/help.nat" "$work/help.cmd" || die "gokt help build must print what gokt build --help prints"
(cd "$work/p/nowrap" && env GOWORK=off "$gokt" doctor >"$work/doctor.proj" 2>&1) || true
grep -q 'project readiness' "$work/doctor.proj" && ! grep -q $'\033' "$work/doctor.proj" || die "gokt doctor in a project must list the readiness lines, without colours in plain mode"
echo "   gokt, tasks, help <command>, doctor: plain output"

# P-172: the root of a workspace (no go.mod; the one of step 3): the tasks of every project by path, gokt sync runs goktSync of all, doctor checks the root and lists the projects.
# A stand-in gradlew answers goktTasks with one line per project, as Gradle started in the root does, so nothing is downloaded and no JVM starts
cp -R "$work/scaffold/add/ws" "$work/wsroot"
cat > "$work/wsroot/gradlew" <<'GRADLEW'
#!/bin/sh
echo "gradlew $*" >> "$(dirname "$0")/gradlew.log"
case "$*" in
  *goktTasks*)
    echo '[{"name":"goktTest","group":"gokt","description":"Tests core","project":":core"}]'
    echo '[{"name":"goktRun","group":"gokt","description":"Runs app-a","project":":app-a"},{"name":"goktTest","group":"gokt","description":"Tests app-a","project":":app-a"}]' ;;
esac
GRADLEW
chmod +x "$work/wsroot/gradlew"
(cd "$work/wsroot" && env GOWORK=off "$gokt" tasks --json >"$work/ws.tasks") || die "gokt tasks at the root of a workspace failed"
grep -q '{"name":":app-a:goktRun","kind":"gradle","group":"gokt","description":"Runs app-a"}' "$work/ws.tasks" && grep -q '"name":":core:goktTest"' "$work/ws.tasks" || die "gokt tasks at the root of a workspace does not list the tasks of the projects by path: $(cat "$work/ws.tasks")"
(cd "$work/wsroot/app-a" && env GOWORK=off "$gokt" tasks --json >"$work/ws.app.tasks") && grep -q '{"name":"goktRun","kind":"gradle"' "$work/ws.app.tasks" || die "gokt tasks in a project of a workspace must list its own tasks by name: $(cat "$work/ws.app.tasks")"
(cd "$work/wsroot" && env GOWORK=off "$gokt" sync >"$work/ws.sync" 2>&1) && grep -q '^gokt: ./gradlew goktSync (app-a, app-b, core, util)$' "$work/ws.sync" && grep -qx 'gradlew goktSync' "$work/wsroot/gradlew.log" || die "gokt sync at the root of a workspace must run goktSync of all projects: $(cat "$work/ws.sync")"
(cd "$work/wsroot" && env GOWORK=off "$gokt" doctor >"$work/ws.doctor" 2>&1) || true
grep -q '^  workspace readiness' "$work/ws.doctor" && grep -q '^  projects:' "$work/ws.doctor" && grep -q '^  [a-zFOK-]* *app-a ' "$work/ws.doctor" && ! grep -q 'FAIL' "$work/ws.doctor" || die "gokt doctor at the root of a workspace: $(cat "$work/ws.doctor")"
echo "   the root of a workspace: tasks of every project, sync, doctor"

# a fake JDK 25 whose java prints how it was started and ends on a signal: `gokt debug` (and with it every delegated command) hands the arguments, the environment and the signals on
fake=$work/fakejdk; mkdir -p "$fake/bin" "$work/jvmhome/lib"
printf 'JAVA_VERSION="25.0.0"\n' > "$fake/release"; : > "$work/jvmhome/lib/b.jar"; : > "$work/jvmhome/lib/a.jar"
cat > "$fake/bin/java" <<'JAVA'
#!/bin/sh
trap 'echo got-signal; exit 42' INT TERM
echo "java $*"
echo "JAVA_HOME=$JAVA_HOME GOKT_BIND=$GOKT_BIND"
echo ready
while true; do sleep 0.1; done
JAVA
chmod +x "$fake/bin/java"
# a background job of a non-interactive shell ignores SIGINT, and the fake java would inherit that: reset it with perl (when there is none, only SIGTERM is tested)
sigs=TERM; command -v perl >/dev/null && sigs="INT TERM"
for sig in $sigs; do
  : > "$work/sig.out"; rm -f "$work/sig.rc"
  (set +e; cd "$work/p/native"; env -u JAVA_HOME GOKT_JAVA_HOME="$fake" GOKT_JVM_HOME="$work/jvmhome" GOKT_BIND=/x/bind \
      perl -e '$SIG{INT} = "DEFAULT"; exec @ARGV' "$gokt" debug --listen 127.0.0.1:0 --break Main.kt:1 -- "x y" >"$work/sig.out" 2>"$work/sig.err"; echo $? >"$work/sig.rc") &
  pid=$!
  for _ in $(seq 100); do grep -q '^ready$' "$work/sig.out" && break; sleep 0.1; done
  grep -q '^ready$' "$work/sig.out" || die "the fake java did not start: $(cat "$work/sig.err")"
  launcher=$(pgrep -P "$pid" -f 'gokt debug' | head -1)
  [ -n "$launcher" ] || die "the launcher process was not found"
  kill -$sig "$launcher"
  for _ in $(seq 100); do [ -s "$work/sig.rc" ] && break; sleep 0.1; done
  [ -s "$work/sig.rc" ] || { kill -KILL "$launcher" 2>/dev/null || true; die "SIG$sig did not end the launcher"; }
  wait "$pid" || true
  [ "$(cat "$work/sig.rc")" = 42 ] && grep -q '^got-signal$' "$work/sig.out" || die "SIG$sig did not reach the JVM (exit $(cat "$work/sig.rc"))"
done
grep -qx "java -XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m -cp $work/jvmhome/lib/a.jar:$work/jvmhome/lib/b.jar gokotlin.cli.MainKt debug --listen 127.0.0.1:0 --break Main.kt:1 -- x y" "$work/sig.out" || { cat "$work/sig.out" >&2; die "the JVM was started with other arguments"; }
grep -qx "JAVA_HOME=$fake GOKT_BIND=/x/bind" "$work/sig.out" || die "JAVA_HOME or GOKT_BIND did not reach the JVM"
echo "   SIGINT and SIGTERM are forwarded; classpath, arguments and environment as expected"

step "5/5 no JDK on the machine: JDK and compiler jars from a local mirror, checksums, nothing downloaded twice"
mir=$work/mirror; mkdir -p "$mir/jdk"
"$work/bin/mirror" build "$manifest" "$jvm/lib" "$mir"
# a stand-in Temurin archive: a JDK 25 whose bin/java starts the machine's real JDK (a real 200 MB archive would only slow the gate down)
rm -rf "$work/jdkroot" && mkdir -p "$work/jdkroot/jdk-25.0.0+0/bin"
printf 'JAVA_VERSION="25.0.0"\n' > "$work/jdkroot/jdk-25.0.0+0/release"
printf '#!/bin/sh\nexec "$REAL_JAVA_HOME/bin/java" "$@"\n' > "$work/jdkroot/jdk-25.0.0+0/bin/java"; chmod +x "$work/jdkroot/jdk-25.0.0+0/bin/java"
tar -C "$work/jdkroot" -czf "$mir/jdk/OpenJDK25U-fake.tar.gz" jdk-25.0.0+0
printf '%s  OpenJDK25U-fake.tar.gz\n' "$(sha "$mir/jdk/OpenJDK25U-fake.tar.gz")" > "$mir/jdk/OpenJDK25U-fake.tar.gz.sha256.txt"
"$work/bin/mirror" serve "$mir" "$work/requests.log" "$work/addr" & mirror_pid=$!
for _ in $(seq 50); do [ -s "$work/addr" ] && break; sleep 0.1; done
[ -s "$work/addr" ] || die "the mirror did not start"
base=http://$(cat "$work/addr")
gobin=$(dirname "$(command -v go)")
if [ -x "$gobin/java" ]; then echo "   (java is next to go in $gobin: the no-JDK part is skipped)"; else
  scaffold "$work/q" "fun main() { println(\"hello\") }"
  nojdk() { (cd "$work/q" && env -i HOME="$work/h" PATH="$gobin:/usr/bin:/bin" GOWORK=off GOKT_HOME="$work/ghome" GOKT_MAVEN_URL="$base" GOKT_JDK_URL="$base/jdk/OpenJDK25U-fake.tar.gz" \
      GOKT_BIND_DIR="$repo/bind" REAL_JAVA_HOME="$realjava" "$@"); }
  # --no-download: no JDK, no download, a clear refusal and nothing in the cache
  if nojdk "$gokt" --no-download build >"$work/nd.out" 2>"$work/nd.err"; then die "--no-download built without a JDK"; fi
  grep -q 'downloads are off' "$work/nd.err" || die "--no-download: unexpected message: $(cat "$work/nd.err")"
  [ ! -e "$work/ghome/jdk" ] && [ ! -s "$work/requests.log" ] || die "--no-download downloaded something"
  nojdk "$gokt" doctor >"$work/doctor.out" 2>&1 || true; grep -q 'no JDK 25 found' "$work/doctor.out" || die "doctor did not report the missing JDK: $(cat "$work/doctor.out")"
  # a damaged jar is refused and leaves nothing behind
  victim=$(find "$mir/org" -name 'kotlin-stdlib-*.jar' | head -1); cp "$victim" "$work/victim.orig"; printf 'x' >> "$victim"
  if nojdk "$gokt" build >"$work/bad.out" 2>"$work/bad.err"; then die "a jar with a wrong checksum was accepted"; fi
  grep -q 'checksum' "$work/bad.err" || die "no checksum message: $(cat "$work/bad.err")"
  grep -q 'downloading Temurin JDK 25' "$work/bad.err" || die "the JDK was not downloaded first: $(cat "$work/bad.err")"
  [ -f "$work/ghome/jdk/temurin-25/.gokt-complete" ] || die "the verified JDK is not in place"
  ls "$work/ghome/jars" >/dev/null 2>&1 && [ -e "$work/ghome/jars/$mfver" ] && die "a damaged download left $mfver in the cache"
  cp "$work/victim.orig" "$victim"
  # the real run: downloads the JDK and the jars, builds
  : > "$work/requests.log"
  nojdk "$gokt" build >"$work/dl.out" 2>"$work/dl.err" || { cat "$work/dl.err" >&2; die "the build with downloads failed"; }
  grep -q 'fetching the compiler' "$work/dl.err" && ! grep -q 'downloading Temurin' "$work/dl.err" || die "unexpected download messages (the JDK is in place already): $(head -3 "$work/dl.err")"
  [ "$(grep -c '^gokt: ' "$work/dl.err")" -le 4 ] && ! grep -q 'http' "$work/dl.err" || die "the first run prints more than 4 gokt: lines, or URLs without GOKT_VERBOSE: $(cat "$work/dl.err")"
  [ -f "$work/q/gen/cmd/q/Main.go" ] || [ -n "$(find "$work/q/gen" -name '*.go' | head -1)" ] || die "the build produced no gen/"
  [ -f "$work/ghome/jdk/temurin-25/.gokt-complete" ] && [ -f "$work/ghome/jars/$mfver/.gokt-complete" ] || die "the toolchain cache is incomplete"
  first=$(wc -l < "$work/requests.log"); [ "$first" -gt 5 ] || die "expected downloads, the mirror saw $first requests"
  # P-250: the first build created the start-up cache of this JDK and toolchain in the background (GOKT_AOT is unset in this environment)
  for _ in $(seq 600); do [ -n "$(ls "$work/ghome/aot/"gokt-*.aot 2>/dev/null)" ] && break; sleep 0.5; done
  [ -n "$(ls "$work/ghome/aot/"gokt-*.aot 2>/dev/null)" ] || die "no start-up cache after the first build: $(cat "$work/ghome/aot/"*.log 2>/dev/null)"
  # P-254: the first build's compiler daemon started without the cache; the next one starts from it
  nojdk "$gokt" serve --stop >/dev/null
  # a second run downloads nothing, and starts from the cache
  nojdk env GOKT_VERBOSE=1 "$gokt" build --no-cache >"$work/dl2.out" 2>"$work/dl2.err" || { cat "$work/dl2.err" >&2; die "the second build failed"; }
  [ "$(wc -l < "$work/requests.log")" = "$first" ] || die "the second run downloaded again: $(tail -3 "$work/requests.log")"
  ! grep -q 'downloading' "$work/dl2.err" || die "the second run says it downloads"
  grep -q "^gokt: start-up cache used: $work/ghome/aot/gokt-" "$work/dl2.err" || die "the second run did not start from the cache: $(cat "$work/dl2.err")"
  # P-251: with the downloaded jars too, the launcher decides a build with nothing to do itself: the JDK's java would fail (REAL_JAVA_HOME points nowhere)
  nojdk env REAL_JAVA_HOME=/nonexistent "$gokt" build >"$work/dl3.out" 2>"$work/dl3.err" \
    && [ "$(cat "$work/dl3.err")" = "gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)" ] || die "a build with nothing to do started the JVM of the downloaded jars: $(cat "$work/dl3.err")"
  nojdk "$gokt" doctor >"$work/doctor2.out" 2>&1 || true
  grep -q "gokt $mfver is cached" "$work/doctor2.out" && grep -q 'downloaded to' "$work/doctor2.out" || { cat "$work/doctor2.out" >&2; die "doctor does not see the cached toolchain"; }
  echo "   downloaded $first files from the mirror once; the second run: 0 downloads, started from the start-up cache"

  # P-646: several gokt that fetch the JDK and the compiler at the same time, after one that was killed in the middle; an empty GOKT_HOME of its own
  chome=$work/chome
  cenv=(env -i HOME="$work/h" PATH="$gobin:/usr/bin:/bin" GOWORK=off GOKT_HOME="$chome" GOKT_AOT=off GOKT_MAVEN_URL="$base" GOKT_JDK_URL="$base/jdk/OpenJDK25U-fake.tar.gz" GOKT_BIND_DIR="$repo/bind" REAL_JAVA_HOME="$realjava")
  printf 'kotlin-stdlib-' > "$mir/stall"
  "${cenv[@]}" "$gokt" setup >"$work/killed.out" 2>&1 & killed=$!
  for _ in $(seq 200); do [ -n "$(find "$chome/jars" -name 'kotlin-stdlib-*.jar.part' -size +0 2>/dev/null)" ] && break; sleep 0.1; done
  [ -n "$(find "$chome/jars" -name 'kotlin-stdlib-*.jar.part' -size +0 2>/dev/null)" ] || die "the download did not stall: $(cat "$work/killed.out")"
  kill -9 "$killed"; wait "$killed" 2>/dev/null || true
  rm "$mir/stall"
  [ ! -e "$chome/jars/$mfver" ] || die "a killed download left $mfver in the cache"
  # what was killed an earlier day is removed, what may still be downloading is kept
  mkdir -p "$chome/jars/0.0.0.part-old"; touch -d '2 days ago' "$chome/jars/0.0.0.part-old"
  young=$(ls -d "$chome/jars/$mfver".part-*)
  rm -rf "$chome/jdk"
  pids=()
  for i in 1 2 3 4 5 6; do "${cenv[@]}" "$gokt" setup >"$work/c$i.out" 2>&1 & pids+=($!); done
  for i in 1 2 3 4 5 6; do wait "${pids[$((i - 1))]}" || die "setup $i of 6 at once failed: $(cat "$work/c$i.out")"; done
  complete() { # <GOKT_HOME>
    [ -f "$1/jdk/temurin-25/.gokt-complete" ] && [ -f "$1/jars/$mfver/.gokt-complete" ] || die "incomplete toolchain in $1"
    n=0
    while read -r jar; do
      got=$(sha "$1/jars/$mfver/$jar"); orig=$(find "$mir" -name "$jar" | head -1)
      [ "$got" = "$(sha "$orig")" ] || die "$1: $jar differs from the mirror's"
      n=$((n + 1))
    done < "$1/jars/$mfver/classpath.txt"
    [ "$n" -gt 5 ] && [ "$(ls "$1/jars/$mfver"/*.jar | wc -l)" -eq "$n" ] || die "$1: $n jars in classpath.txt, not those in the directory"
  }
  complete "$chome"
  [ ! -e "$chome/jars/0.0.0.part-old" ] || die "a staging directory of two days ago is still there"
  [ "$(cd "$chome/jars" && ls -d -- *part* | wc -l)" -eq 1 ] && [ -d "$young" ] || die "staging directories are left in $chome/jars: $(ls "$chome/jars")"
  [ "$(ls "$chome/jdk")" = temurin-25 ] || die "staging directories are left in $chome/jdk: $(ls "$chome/jdk")"
  # a damaged installation (no marker) is replaced
  rm "$chome/jars/$mfver/.gokt-complete"; rm "$chome/jdk/temurin-25/.gokt-complete"
  "${cenv[@]}" "$gokt" setup >"$work/c7.out" 2>&1 || die "setup over an incomplete installation failed: $(cat "$work/c7.out")"
  complete "$chome"
  # an error of the file system is a message of gokt, not a stack trace
  mkdir -p "$work/fhome" && : > "$work/fhome/jars"
  if "${cenv[@]}" GOKT_HOME="$work/fhome" "$gokt" setup >"$work/fs.out" 2>&1; then die "setup into a file succeeded"; fi
  grep -q '^gokt: cannot fetch the compiler' "$work/fs.out" && ! grep -q 'goroutine\|Exception\|panic' "$work/fs.out" || die "a file system error: $(cat "$work/fs.out")"
  # gokt-bind: four installations at once, with a stand-in go that writes its binaries slowly
  mkdir -p "$work/fakego"
  printf '#!/bin/sh\nfor b in bind gokt-api; do printf half > "$GOBIN/$b"; sleep 1; printf done >> "$GOBIN/$b"; chmod +x "$GOBIN/$b"; done\n' > "$work/fakego/go"; chmod +x "$work/fakego/go"
  pids=()
  for i in 1 2 3 4; do env -i HOME="$work/h" PATH="$work/fakego:/usr/bin:/bin" GOKT_HOME="$chome" GOKT_AOT=off GOKT_MAVEN_URL="$base" REAL_JAVA_HOME="$realjava" "$gokt" setup >"$work/b$i.out" 2>&1 & pids+=($!); done
  for i in 1 2 3 4; do wait "${pids[$((i - 1))]}" || die "gokt-bind, setup $i of 4 at once failed: $(cat "$work/b$i.out")"; done
  bindir=$chome/bind/$mfver/bin
  [ "$(cat "$bindir/bind")" = halfdone ] && [ "$(cat "$bindir/gokt-api")" = halfdone ] && [ "$(ls "$bindir" | tr '\n' ' ')" = 'bind gokt-api ' ] || die "gokt-bind: $(ls "$bindir")"
  echo "   6 at once after a killed one: one complete JDK and compiler, nothing left over; a damaged one is replaced; 4 gokt-bind installs at once"
fi
echo "check-launcher: OK"
