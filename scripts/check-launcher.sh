#!/usr/bin/env bash
# The gate check of the native gokt launcher (P-51, ADR-0033): `./gradlew launcherCheck`, or this script after `./gradlew :cli:installDist :cli:classpathManifestJar`.
#
#  1. gokt/ and the generated launcher sources are what the JVM compiler makes of launcher/ (scripts/launcher-sync.sh --check)
#  2. gokt/ is gofmt-clean, vets and builds; the unit tests of the launcher (launcher/src/test, kotlin.test) pass; the stripped binary is at most 15 MB (ADR-0040 section 5,
#     the unstripped size is printed; GOKT_SIZE_BUDGET_MB=<n> lowers or raises the limit for a scratch run that proves the gate fails: it is not a way to lift the limit, change SIZE_BUDGET_MB below with a note in the ADR)
#  3. `gokt init` (also --workspace) and `gokt add` (P-169, P-170, --move-root P-174, the go line of go.work P-186) of the launcher write the same files and print the same text as the
#     JVM CLI, refusals included; the native gokt at the root of a workspace lists the tasks of every project, syncs and checks them all (P-172)
#  4. `gokt build|run|bind` through the launcher give the same gen/, output and exit codes as the JVM CLI; a build with nothing to do starts no JVM (P-251); a signal reaches the JVM
#  5. no JDK on the machine: the JDK and the compiler jars are downloaded from a local mirror (no network), their checksums are verified, a second run downloads nothing,
#     a damaged jar is refused, --no-download refuses to fetch a JDK; the first run prints at most 4 `gokt:` lines and no URL (GOKT_VERBOSE=1 shows the URLs, P-88)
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
cleanup() { [ -n "$mirror_pid" ] && kill "$mirror_pid" 2>/dev/null || true; chmod -R u+w "$work" 2>/dev/null || true; [ -n "${KEEP:-}" ] || rm -rf "$work"; }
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
# the size budget (P-102a, ADR-0040 section 5): the stripped launcher, measured with exactly this command
SIZE_BUDGET_MB=15
budget_mb=${GOKT_SIZE_BUDGET_MB:-$SIZE_BUDGET_MB}
size_of() { stat -c %s "$1" 2>/dev/null || wc -c < "$1" | tr -d ' '; } # linux; wc -c on macOS
(cd "$repo/gokt" && go build -ldflags='-s -w' -o "$work/bin/gokt-stripped" .)
stripped=$(size_of "$work/bin/gokt-stripped"); unstripped=$(size_of "$gokt")
echo "   size: stripped $stripped bytes ($((stripped / 1000000)).$((stripped / 100000 % 10)) MB), unstripped $unstripped bytes ($((unstripped / 1000000)).$((unstripped / 100000 % 10)) MB), budget ${budget_mb} MB stripped"
[ "$stripped" -le $((budget_mb * 1000000)) ] || die "the stripped launcher is $stripped bytes, over the budget of $budget_mb MB (ADR-0040 section 5)"
# the tests run on the JVM compiler, independent of the launcher that is under test
(cd "$repo/launcher" && env GOWORK=off GOKT_BIND_DIR="$repo/bind" "$jvm/bin/gokt-jvm" test 2>&1 | tail -3)

# a project that builds against the checkout (--local-rt), the same one for the JVM CLI and the launcher
scaffold() { # <dir> <program source>
  env -u GOKT_HOME "$jvm/bin/gokt-jvm" init "$1" --module example.com/p --local-rt "$repo/rt" >/dev/null
  printf 'plugins { id("io.github.caspianvahagn.gokotlin") version "%s" }\n' "$mfver" > "$1/build.gradle.kts"
  printf '%s\n' "$2" > "$1/src/main/kotlin/Main.kt"
}

step "3/5 gokt init: same files, same text as the JVM CLI"
mkdir -p "$work/init/jvm" "$work/init/native"
for variant in "--module example.com/demo" "" "--name Shop --gokt-version 0.3.0 --maven-local" "--local-rt $repo/rt --module example.com/demo" "--workspace" "--workspace --module example.com/ws --gokt-version 0.3.0 --maven-local" "--workspace --local-rt $repo/rt"; do
  rm -rf "$work/init/jvm/demo" "$work/init/native/demo"
  # shellcheck disable=SC2086
  (cd "$work/init/jvm" && "$jvm/bin/gokt-jvm" init demo $variant >"$work/init/jvm.out" 2>"$work/init/jvm.err"; echo $? >"$work/init/jvm.rc")
  # shellcheck disable=SC2086
  (cd "$work/init/native" && env -u JAVA_HOME PATH=/usr/bin:/bin "$gokt" init demo $variant >"$work/init/native.out" 2>"$work/init/native.err"; echo $? >"$work/init/native.rc")
  sed -i "s#$work/init/jvm#X#g" "$work/init/jvm.out" "$work/init/jvm.err"; sed -i "s#$work/init/native#X#g" "$work/init/native.out" "$work/init/native.err"
  for f in rc out err; do cmp -s "$work/init/jvm.$f" "$work/init/native.$f" || { diff "$work/init/jvm.$f" "$work/init/native.$f" >&2 || true; die "gokt init $variant: $f differs"; }; done
  diff -r "$work/init/jvm/demo" "$work/init/native/demo" || die "gokt init $variant: the files differ"
  [ "$(cd "$work/init/jvm/demo" && find . -type f -perm -u+x | sort)" = "$(cd "$work/init/native/demo" && find . -type f -perm -u+x | sort)" ] || die "gokt init $variant: the executable files differ"
done
# a non-empty directory and a bad --local-rt: the same refusal
for variant in "--module a/b" "--local-rt /nonexistent"; do
  for who in jvm native; do
    rm -rf "$work/init/$who/full"; mkdir -p "$work/init/$who/full" && : > "$work/init/$who/full/x"
    if [ $who = jvm ]; then cmd=("$jvm/bin/gokt-jvm"); else cmd=("$gokt"); fi
    # shellcheck disable=SC2086
    (cd "$work/init/$who" && "${cmd[@]}" init full $variant >"$who.out" 2>"$who.err"; echo $? >"$who.rc") || true
    sed -i "s#$work/init/$who#X#g" "$work/init/$who/$who.out" "$work/init/$who/$who.err"
  done
  for f in rc out err; do cmp -s "$work/init/jvm/jvm.$f" "$work/init/native/native.$f" || die "gokt init $variant (refused): $f differs"; done
done
# gokt add (P-169, P-170): a workspace and a grown single project, with the refusals (an existing name, a bad name, a program as a library, broken markers) that write nothing
addflow() { # <gokt command...>: runs in the current directory, which holds the projects; prints every exit code
  "$@" init ws --workspace --module example.com/ws; echo "rc=$?"
  (cd ws && "$@" add lib core; echo "rc=$?"
    "$@" add app app-a --uses core; echo "rc=$?"
    (cd core && "$@" add app app-b --uses=core; echo "rc=$?")
    "$@" add app app-a; echo "rc=$?"
    "$@" add lib type; echo "rc=$?"
    "$@" add app x --uses app-a; echo "rc=$?"
    "$@" add dep core app-a; echo "rc=$?"
    "$@" add dep app-a core; echo "rc=$?"
    "$@" add lib util; echo "rc=$?"
    "$@" add dep app-b util; echo "rc=$?"
    "$@" add frob; echo "rc=$?"
    printf '// gokt:projects end\n' >> go.work
    "$@" add lib broken; echo "rc=$?")
  "$@" init app0 --module example.com/app0 --gokt-version 0.3.0 >/dev/null 2>&1
  (cd app0 && "$@" add lib core; echo "rc=$?"
    "$@" add app app1 --uses core; echo "rc=$?"
    "$@" add app app2 --uses .; echo "rc=$?"
    "$@" add dep . core; echo "rc=$?"
    "$@" add dep . core; echo "rc=$?")
  # P-174: --move-root, the refusals first (they write nothing); P-186: the root module's newer go line is the go line of the go.work that the move creates
  "$@" init mv --module example.com/mv --gokt-version 0.3.0 >/dev/null 2>&1
  (cd mv && "$@" add app app1 --move-root src; echo "rc=$?"
    "$@" add app app1 --move-root app1; echo "rc=$?"
    mkdir tools && printf 'package tools\n' > tools/gen.go
    "$@" add app app1 --move-root mv; echo "rc=$?"
    rm -r tools
    printf '\nreplace example.com/x => ../x\n' >> go.mod
    mkdir -p examples/x && printf 'module example.com/mv/x\n\ngo 1.26\n\nreplace example.com/mv => ../..\n' > examples/x/go.mod && printf 'dependencies:\n  - path: ../..\n' > examples/x/gokt.yaml
    sed -i 's/^go 1.26$/go 1.26.0/' go.mod
    "$@" add app app1 --uses mv --move-root mv; echo "rc=$?"
    "$@" add lib core --move-root mv; echo "rc=$?"
    "$@" add app app1 --uses core; echo "rc=$?"
    "$@" add lib more --move-root again; echo "rc=$?")
  "$@" add lib nowhere; echo "rc=$?"
}
rm -rf "$work/add" && mkdir -p "$work/add/jvm" "$work/add/native"
(cd "$work/add/jvm" && set +e && addflow "$jvm/bin/gokt-jvm" >"$work/add/jvm.out" 2>"$work/add/jvm.err")
(cd "$work/add/native" && set +e && addflow env -u JAVA_HOME PATH=/usr/bin:/bin "$gokt" >"$work/add/native.out" 2>"$work/add/native.err")
sed -i "s#$work/add/jvm#X#g" "$work/add/jvm.out" "$work/add/jvm.err"; sed -i "s#$work/add/native#X#g" "$work/add/native.out" "$work/add/native.err"
for f in out err; do cmp -s "$work/add/jvm.$f" "$work/add/native.$f" || { diff "$work/add/jvm.$f" "$work/add/native.$f" >&2 || true; die "gokt add: $f differs"; }; done
diff -r "$work/add/jvm" "$work/add/native" -x '*.out' -x '*.err' || die "gokt add: the files differ"
[ "$(grep -c '^rc=0$' "$work/add/native.out")" = 13 ] || { cat "$work/add/native.out" "$work/add/native.err" >&2; die "gokt add: not the expected exit codes"; }
mv=$work/add/native/mv
[ -f "$mv/mv/go.mod" ] && [ ! -e "$mv/go.mod" ] && [ ! -e "$mv/src" ] && grep -qx 'replace example.com/x => ../../x' "$mv/mv/go.mod" && grep -qx 'replace example.com/mv => ../../mv' "$mv/examples/x/go.mod" && grep -qx 'gokt.modulePrefix=example.com/mv' "$mv/gradle.properties" \
  && [ "$(head -1 "$mv/go.work")" = "go 1.26.0" ] && grep -q '<option value=":mv:goktRun" />' "$mv/.run/mv-goktRun.run.xml" || die "gokt add --move-root: not the expected files: $(cat "$work/add/native.out")"
echo "   init: identical"

step "4/5 build, run, bind through the launcher = the JVM CLI; signals are forwarded"
prog='import go.os.exit
fun main() {
    println("args=" + go.os.args.drop(1).joinToString(","))
    exit(3)
}'
scaffold "$work/p/jvm" "$prog"; cp -R "$work/p/jvm" "$work/p/native"
# $sub: a directory below the project to run in (P-178)
viajvm() { (cd "$work/p/jvm/${sub:-}" && env GOWORK=off GOKT_BIND_DIR="$repo/bind" "$jvm/bin/gokt-jvm" "$@"); }
vialauncher() { (cd "$work/p/native/${sub:-}" && env GOWORK=off GOKT_JVM_HOME="$jvm" "$gokt" "$@"); }
run_both() { # <name> <args...>: same stdout, stderr (paths normalized) and exit code
  local n=$1; shift
  set +e
  viajvm "$@" >"$work/$n.jvm.out" 2>"$work/$n.jvm.err"; echo $? >"$work/$n.jvm.rc"
  vialauncher "$@" >"$work/$n.nat.out" 2>"$work/$n.nat.err"; echo $? >"$work/$n.nat.rc"
  set -e
  sed -i "s#$work/p/jvm#P#g" "$work/$n.jvm.out" "$work/$n.jvm.err"; sed -i "s#$work/p/native#P#g" "$work/$n.nat.out" "$work/$n.nat.err"
  cp "$work/$n.jvm.err" "$work/$n.jvm.err2"; cp "$work/$n.nat.err" "$work/$n.nat.err2" # the bind cache lines are for GOKT_VERBOSE only (P-87)
  for f in rc out err2; do cmp -s "$work/$n.jvm.$f" "$work/$n.nat.$f" || { diff "$work/$n.jvm.$f" "$work/$n.nat.$f" >&2 || true; die "gokt $*: $f differs between the JVM CLI and the launcher"; }; done
  echo "   gokt $*: rc=$(cat "$work/$n.nat.rc"), same output"
}
run_both build build --no-cache
diff -r "$work/p/jvm/gen" "$work/p/native/gen" || die "gen/ differs"
run_both again build
# P-251: the launcher decides a build with nothing to do itself, against the record the JVM wrote: no java starts (a failing one is first on PATH, JAVA_HOME and GOKT_JAVA_HOME)
nojava=$work/nojava; mkdir -p "$nojava/bin"; printf 'JAVA_VERSION="25.0.0"\n' > "$nojava/release"
printf '#!/bin/sh\necho "java started" >&2\nexit 99\n' > "$nojava/bin/java"; chmod +x "$nojava/bin/java"
(cd "$work/p/native" && env GOWORK=off GOKT_JVM_HOME="$jvm" JAVA_HOME="$nojava" GOKT_JAVA_HOME="$nojava" PATH="$nojava/bin:$PATH" "$gokt" build >"$work/nojava.out" 2>"$work/nojava.err") \
  && [ "$(cat "$work/nojava.err")" = "gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)" ] || die "a build with nothing to do must not start java: $(cat "$work/nojava.err")"
echo "   gokt build with nothing to do: decided by the launcher, no JVM"
run_both run run -- a b
# P-167 (GK-032): `gokt run` exits with the program's status 3 and prints no "exit status" line (the program is started directly, not by go run)
[ "$(cat "$work/run.nat.rc")" = 3 ] && grep -qx 'args=a,b' "$work/run.nat.out" && ! grep -q 'exit status' "$work/run.nat.err" || die "gokt run: the exit code or the arguments of the program did not come through"
run_both bind bind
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
run_both clean clean
[ ! -e "$work/p/native/gen" ] || die "clean left gen/"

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
cp -R "$work/add/native/ws" "$work/wsroot"
cat > "$work/wsroot/gradlew" <<'GRADLEW'
#!/bin/sh
echo "gradlew $*" >> "$(dirname "$0")/gradlew.log"
case "$*" in
  *goktTasks*)
    echo '[{"name":"goktTest","group":"gokotlin","description":"Tests core","project":":core"}]'
    echo '[{"name":"goktRun","group":"gokotlin","description":"Runs app-a","project":":app-a"},{"name":"goktTest","group":"gokotlin","description":"Tests app-a","project":":app-a"}]' ;;
esac
GRADLEW
chmod +x "$work/wsroot/gradlew"
(cd "$work/wsroot" && env GOWORK=off "$gokt" tasks --json >"$work/ws.tasks") || die "gokt tasks at the root of a workspace failed"
grep -q '{"name":":app-a:goktRun","kind":"gradle","group":"gokotlin","description":"Runs app-a"}' "$work/ws.tasks" && grep -q '"name":":core:goktTest"' "$work/ws.tasks" || die "gokt tasks at the root of a workspace does not list the tasks of the projects by path: $(cat "$work/ws.tasks")"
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
  # a second run downloads nothing, and starts from the cache
  nojdk env GOKT_VERBOSE=1 "$gokt" build --no-cache >"$work/dl2.out" 2>"$work/dl2.err" || { cat "$work/dl2.err" >&2; die "the second build failed"; }
  [ "$(wc -l < "$work/requests.log")" = "$first" ] || die "the second run downloaded again: $(tail -3 "$work/requests.log")"
  ! grep -q 'downloading' "$work/dl2.err" || die "the second run says it downloads"
  grep -q "^gokt: start-up cache used: $work/ghome/aot/gokt-" "$work/dl2.err" || die "the second run did not start from the cache: $(cat "$work/dl2.err")"
  # P-251: with the downloaded jars too, the launcher decides a build with nothing to do itself: the JDK's java would fail (REAL_JAVA_HOME points nowhere)
  nojdk env REAL_JAVA_HOME=/nonexistent "$gokt" build >"$work/dl3.out" 2>"$work/dl3.err" \
    && [ "$(cat "$work/dl3.err")" = "gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)" ] || die "a build with nothing to do started the JVM of the downloaded jars: $(cat "$work/dl3.err")"
  nojdk "$gokt" doctor >"$work/doctor2.out" 2>&1 || true
  grep -q "gokotlin $mfver is cached" "$work/doctor2.out" && grep -q 'downloaded to' "$work/doctor2.out" || { cat "$work/doctor2.out" >&2; die "doctor does not see the cached toolchain"; }
  echo "   downloaded $first files from the mirror once; the second run: 0 downloads, started from the start-up cache"
fi
echo "check-launcher: OK"
