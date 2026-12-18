#!/usr/bin/env bash
# Release dry run (S8-10, docs/release.md): everything a release publishes, into temporary local stand-ins, then a `gokt init` scaffold that builds and runs from them
# with no checkout. No credentials, no network access to JitPack or the Go proxy for the gokotlin artifacts, nothing is pushed.
#
#   scripts/release-dry-run.sh [X.Y.Z-dry]         (or: ./gradlew releaseDryRun [-PdryVersion=0.0.0-dry.1])
#   The argument is the Maven version (ADR-0037, P-95: what JitPack serves, the plugin line, the jar names: `0.0.0-dry.1`); the Go version (the module versions, `go install`,
#   `gokt --version`) is `v` + it (`v0.0.0-dry.1`). A leading `v` is accepted and stays in the Maven version (the old scheme), so both schemes can be tried.
#   KEEP=1 scripts/release-dry-run.sh              keeps the temporary directory (printed at the start)
#
# 1. ./gradlew publishToMavenLocal -x test   -> <tmp>/m2 holds com.github.CaspianVahagn.gokotlin:<module>:<version> (what JitPack serves, with cli-<version>-classpath.jar) and the plugin marker
# 2. scripts/goproxy-pack.go                  -> <tmp>/proxy is a Go proxy (GOPROXY=file://...) with rt/<goversion>, bind/<goversion> and gokt/<goversion> (what the tags rt/vX.Y.Z, bind/vX.Y.Z,
#                                                gokt/vX.Y.Z give; the gokt module is generated for <version> by scripts/launcher-sync.sh, as the release step "Versions" does)
# 3. go install .../gokt@<goversion>, .../bind@<goversion>   -> proves both modules install through the proxy
# 4. gokt --version, gokt init <tmp>/app --maven-local   with the installed native launcher, no JDK on its PATH (the published setup, plus mavenLocal())
# 5. gokt setup, then gokt run in <tmp>/app with the native launcher: the JDK is the machine's, the compiler jars come from a mirror of <tmp>/m2 (launcher-mirror.go, GOKT_MAVEN_URL),
#    gokt-bind is `go install`ed from the proxy, setup creates the start-up cache (P-250) and run starts from it: prints the hello output
# (steps 1 and 6 run without a daemon: a reused daemon keeps the PATH / Go proxy of the build that started it)
# 6. <tmp>/app: ./gradlew goktRun with -Dmaven.repo.local=<tmp>/m2 and the Go proxy: prints the hello output; the plugin's goktNative installs the native gokt of the
#    version (go install .../gokt@<goversion>, P-252c), which runs the command and compiles in the compiler daemon of `gokt serve` (P-254)
# 7. the same with GOPROXY=off after removing the plugin's native gokt: goktNative installs it again from the warm Go module cache alone (offline, P-252c)
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
version=${1:-0.0.0-dry.1}   # the Maven version
case $version in [0-9]*|v[0-9]*) ;; *) echo "release-dry-run: the version must look like 0.0.0-dry.1, got '$version'" >&2; exit 2;; esac
goversion=v${version#v}     # the Go version (ADR-0037)
command -v go >/dev/null || { echo "release-dry-run: 'go' not found on PATH" >&2; exit 2; }
[ -x "$repo/cli/build/install/gokt/bin/gokt-jvm" ] || { echo "release-dry-run: run ./gradlew :cli:installDist first" >&2; exit 2; }
if [ -z "${JAVA_HOME:-}" ]; then command -v java >/dev/null || { echo "release-dry-run: set JAVA_HOME to a JDK 25" >&2; exit 2; }; fi

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-dry-run.XXXXXX")
cleanup() { [ -n "${mirror_pid:-}" ] && kill "$mirror_pid" 2>/dev/null || true; pkill -f "gokotlin.cli.ServeMain $work/serve" 2>/dev/null || true; chmod -R u+w "$work" 2>/dev/null || true; if [ -z "${KEEP:-}" ]; then rm -rf "$work"; fi; }
trap cleanup EXIT
m2=$work/m2; proxy=$work/proxy; gomodcache=$work/gomod; gobin=$work/bin; mirror_pid=
echo "release-dry-run: $version (Go $goversion), working in $work"

# the stand-in proxy answers for the gokotlin modules, the machine's module cache for everything else (golang.org/x/tools of bind)
realcache=$(go env GOMODCACHE)/cache/download
goenv() { env GOPROXY="file://$proxy,file://$realcache" GOMODCACHE="$gomodcache" GOSUMDB=off GOWORK=off GOTOOLCHAIN=local GOBIN="$gobin" "$@"; }

echo "== 1/7 publishToMavenLocal -x test (no Go on PATH: the JitPack build does not need it)"
mkdir -p "$work/nogo" && printf '#!/bin/sh\necho "the publish build must not need Go" >&2\nexit 97\n' > "$work/nogo/go" && printf '#!/bin/sh\necho "the publish build must not need gofmt" >&2\nexit 97\n' > "$work/nogo/gofmt" && chmod +x "$work/nogo/go" "$work/nogo/gofmt"
(cd "$repo" && env PATH="$work/nogo:$PATH" VERSION="$version" ./gradlew publishToMavenLocal -x test -Dmaven.repo.local="$m2" -q --console=plain --no-daemon)
group=$m2/com/github/CaspianVahagn/gokotlin
[ -f "$group/cli/$version/cli-$version-classpath.jar" ] || { echo "release-dry-run: the classpath manifest of the launcher is missing from the cli publication" >&2; exit 1; }
for m in cli compiler-driver compiler-frontend-bridge compiler-backend compiler-goast gradle-plugin; do
  [ -f "$group/$m/$version/$m-$version.pom" ] && [ -f "$group/$m/$version/$m-$version.jar" ] || { echo "release-dry-run: missing artifact $m $version in $group" >&2; exit 1; }
done
[ -f "$m2/io/github/caspianvahagn/gokotlin/io.github.caspianvahagn.gokotlin.gradle.plugin/$version/io.github.caspianvahagn.gokotlin.gradle.plugin-$version.pom" ] \
  || { echo "release-dry-run: the plugin marker is missing" >&2; exit 1; }
echo "   artifacts: $(cd "$group" && ls | paste -sd' ' -)"

echo "== 2/7 Go proxy with rt, bind and gokt at $goversion"
(cd "$repo" && go run scripts/goproxy-pack.go "$repo" "$proxy" "$goversion" rt bind)
# the launcher module at this version: generated Go of launcher/ (version constants, rt required at $goversion), packed from a directory that is no git work tree
"$repo/scripts/launcher-sync.sh" --out "$work/launcher-repo/gokt" --version "$version"
(cd "$repo" && go run scripts/goproxy-pack.go "$work/launcher-repo" "$proxy" "$goversion" gokt)

echo "== 3/7 go install gokt@$goversion and bind@$goversion"
(cd "$work" && goenv go install "github.com/CaspianVahagn/gokotlin/gokt@$goversion" && goenv go install "github.com/CaspianVahagn/gokotlin/bind@$goversion")
# a pre-release shaped version: gokt/go.mod must require rt at exactly this tag, or `go install` of a tag like v0.2.0-alpha.2 would look for a release that does not exist
grep -Eqx "(require )?[[:space:]]*github.com/CaspianVahagn/gokotlin/rt $goversion" "$work/launcher-repo/gokt/go.mod" || { echo "release-dry-run: gokt/go.mod does not require rt $goversion" >&2; exit 1; }
[ -x "$gobin/bind" ] && [ -x "$gobin/gokt" ] || { echo "release-dry-run: go install produced no binary" >&2; exit 1; }
gokt=$gobin/gokt
(cd "$repo" && go build -o "$gobin/launcher-mirror" scripts/launcher-mirror.go)

echo "== 4/7 gokt --version, gokt init (published setup, mavenLocal) with the native launcher, no JDK on its PATH"
nojava() { env -u JAVA_HOME -u GOKT_HOME -u GOKT_BIND -u GOKT_BIND_DIR -u GOKT_JVM_HOME PATH="$(dirname "$(command -v go)"):/usr/bin:/bin" "$@"; }
[ "$(nojava "$gokt" --version)" = "gokt $goversion (Kotlin $(sed -n 's/^kotlin *= *"\(.*\)"/\1/p' "$repo/gradle/libs.versions.toml"))" ] || { echo "release-dry-run: gokt --version of the installed launcher is not $goversion" >&2; exit 1; }
nojava "$gokt" init "$work/app" --module example.com/dryrun --maven-local
if grep -rIl --exclude-dir=.gradle --exclude-dir=build -e "$repo" "$work/app"; then echo "release-dry-run: the scaffold refers to the checkout $repo" >&2; exit 1; fi
grep -q "version \"$version\"" "$work/app/build.gradle.kts" || { echo "release-dry-run: the scaffold of the launcher does not pin $version" >&2; exit 1; }
grep -Eqx "(require )?[[:space:]]*github.com/CaspianVahagn/gokotlin/rt $goversion" "$work/app/go.mod" || { echo "release-dry-run: the scaffold of the launcher does not require rt $goversion" >&2; exit 1; }

echo "== 5/7 gokt run with the native launcher: compiler jars from a mirror of mavenLocal, gokt-bind from the Go proxy"
"$gobin/launcher-mirror" build "$group/cli/$version/cli-$version-classpath.jar" "$repo/cli/build/install/gokt/lib" "$work/mirror" "$m2"
rm -f "$work/requests.log"; "$gobin/launcher-mirror" serve "$work/mirror" "$work/requests.log" "$work/addr" & mirror_pid=$!
for _ in $(seq 50); do [ -s "$work/addr" ] && break; sleep 0.1; done
[ -s "$work/addr" ] || { echo "release-dry-run: the jar mirror did not start" >&2; exit 1; }
# P-250: gokt setup creates the start-up cache of the released toolchain (a training build of the sample bundled in the cli jar), so the run below starts from it
out=$(cd "$work/app" && goenv env -u GOKT_BIND -u GOKT_BIND_DIR -u GOKT_JVM_HOME -u GOKT_AOT GOKT_HOME="$work/gokthome" GOKT_MAVEN_URL="http://$(cat "$work/addr")" GOFLAGS=-mod=mod "$gokt" setup) || { echo "$out" >&2; exit 1; }
echo "$out"
case $out in *"start-up cache ready at $work/gokthome/aot/gokt-"*) ;; *) echo "release-dry-run: gokt setup did not create the start-up cache: $(cat "$work/gokthome/aot/"*.log 2>/dev/null)" >&2; exit 1;; esac
out=$(cd "$work/app" && goenv env -u GOKT_BIND -u GOKT_BIND_DIR -u GOKT_JVM_HOME -u GOKT_AOT GOKT_HOME="$work/gokthome" GOKT_MAVEN_URL="http://$(cat "$work/addr")" GOFLAGS=-mod=mod GOKT_VERBOSE=1 "$gokt" run 2>&1) || { echo "$out" >&2; exit 1; }
case $out in *"gokt: start-up cache used: $work/gokthome/aot/gokt-"*) ;; *) echo "$out" >&2; echo "release-dry-run: gokt run did not start from the start-up cache" >&2; exit 1;; esac
out=$(printf '%s\n' "$out" | grep -v '^gokt: ')
echo "$out"
case $out in *"HELLO, GOKOTLIN") ;; *) echo "release-dry-run: unexpected output of gokt run" >&2; exit 1;; esac
[ -x "$work/gokthome/bind/$version/bin/bind" ] && [ -f "$work/gokthome/jars/$version/.gokt-complete" ] || { echo "release-dry-run: the toolchain cache of the launcher is incomplete" >&2; exit 1; }
kill "$mirror_pid" 2>/dev/null || true; mirror_pid=

echo "== 6/7 ./gradlew goktRun in the scaffold, from mavenLocal and the Go proxy only"
out=$(cd "$work/app" && goenv env -u GOKT_HOME -u GOKT_BIND -u GOKT_BIND_DIR -u GOKT_NATIVE GOKT_AOT=off GOKT_SERVE_DIR="$work/serve" ./gradlew goktRun -q --console=plain --no-daemon -Dmaven.repo.local="$m2") || { echo "$out" >&2; exit 1; }
echo "$out"
case $out in *"HELLO, GOKOTLIN") ;; *) echo "release-dry-run: unexpected program output" >&2; exit 1;; esac
[ -x "$work/app/build/gokt/bin/gokt" ] || { echo "release-dry-run: goktNative left no native gokt in build/gokt/bin" >&2; exit 1; }
[ "$("$work/app/build/gokt/bin/gokt" --version | cut -d' ' -f2)" = "$goversion" ] || { echo "release-dry-run: the plugin's native gokt is not $goversion" >&2; exit 1; }

echo "== 7/7 offline: goktNative installs the native gokt from the warm Go module cache alone (GOPROXY=off)"
rm -f "$work/app/build/gokt/bin/gokt"
echo "// offline" >> "$work/app/src/main/kotlin/Main.kt"
out=$(cd "$work/app" && goenv env -u GOKT_HOME -u GOKT_BIND -u GOKT_BIND_DIR -u GOKT_NATIVE GOKT_AOT=off GOKT_SERVE_DIR="$work/serve" GOPROXY=off ./gradlew goktRun -q --console=plain --no-daemon -Dmaven.repo.local="$m2") || { echo "$out" >&2; exit 1; }
echo "$out"
case $out in *"HELLO, GOKOTLIN") ;; *) echo "release-dry-run: unexpected program output offline" >&2; exit 1;; esac
[ -x "$work/app/build/gokt/bin/gokt" ] || { echo "release-dry-run: goktNative did not install the native gokt offline" >&2; exit 1; }
echo "release-dry-run: OK ($version)"
