#!/usr/bin/env bash
# Release dry run (S8-10, docs/release.md): everything a release publishes, into temporary local stand-ins, then a `gokt init` scaffold that builds and runs from them
# with no checkout. No credentials, no network access to JitPack or the Go proxy for the gokotlin artifacts, nothing is pushed.
#
#   scripts/release-dry-run.sh [vX.Y.Z-dry]        (or: ./gradlew releaseDryRun [-PdryVersion=v0.0.0-dry])
#   KEEP=1 scripts/release-dry-run.sh              keeps the temporary directory (printed at the start)
#
# 1. ./gradlew publishToMavenLocal -x test   -> <tmp>/m2 holds com.github.CaspianVahagn.gokotlin:<module>:<version> (what JitPack serves) and the plugin marker
# 2. scripts/goproxy-pack.go                  -> <tmp>/proxy is a Go proxy (GOPROXY=file://...) with rt/<version> and bind/<version> (what the tags rt/vX.Y.Z, bind/vX.Y.Z give)
# 3. go install .../bind@<version>            -> proves the bind module installs through the proxy
# 4. gokt init <tmp>/app --gokt-version <version> --maven-local     (the published setup, plus mavenLocal())
# (steps 1 and 5 run without a daemon: a reused daemon keeps the PATH / Go proxy of the build that started it)
# 5. <tmp>/app: ./gradlew goktRun with -Dmaven.repo.local=<tmp>/m2 and the Go proxy: prints the hello output
set -euo pipefail

repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
version=${1:-v0.0.0-dry}
case $version in v[0-9]*) ;; *) echo "release-dry-run: the version must look like v0.0.0-dry (a Go tag), got '$version'" >&2; exit 2;; esac
command -v go >/dev/null || { echo "release-dry-run: 'go' not found on PATH" >&2; exit 2; }
[ -x "$repo/cli/build/install/gokt/bin/gokt" ] || { echo "release-dry-run: run ./gradlew :cli:installDist first" >&2; exit 2; }
if [ -z "${JAVA_HOME:-}" ]; then command -v java >/dev/null || { echo "release-dry-run: set JAVA_HOME to a JDK 25" >&2; exit 2; }; fi

work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-dry-run.XXXXXX")
cleanup() { chmod -R u+w "$work" 2>/dev/null || true; if [ -z "${KEEP:-}" ]; then rm -rf "$work"; fi; }
trap cleanup EXIT
m2=$work/m2; proxy=$work/proxy; gomodcache=$work/gomod; gobin=$work/bin
echo "release-dry-run: $version, working in $work"

# the stand-in proxy answers for the gokotlin modules, the machine's module cache for everything else (golang.org/x/tools of bind)
realcache=$(go env GOMODCACHE)/cache/download
goenv() { env GOPROXY="file://$proxy,file://$realcache" GOMODCACHE="$gomodcache" GOSUMDB=off GOWORK=off GOTOOLCHAIN=local GOBIN="$gobin" "$@"; }

echo "== 1/5 publishToMavenLocal -x test (no Go on PATH: the JitPack build does not need it)"
mkdir -p "$work/nogo" && printf '#!/bin/sh\necho "the publish build must not need Go" >&2\nexit 97\n' > "$work/nogo/go" && printf '#!/bin/sh\necho "the publish build must not need gofmt" >&2\nexit 97\n' > "$work/nogo/gofmt" && chmod +x "$work/nogo/go" "$work/nogo/gofmt"
(cd "$repo" && env PATH="$work/nogo:$PATH" VERSION="$version" ./gradlew publishToMavenLocal -x test -Dmaven.repo.local="$m2" -q --console=plain --no-daemon)
group=$m2/com/github/CaspianVahagn/gokotlin
for m in cli compiler-driver compiler-frontend-bridge compiler-backend compiler-goast gradle-plugin; do
  [ -f "$group/$m/$version/$m-$version.pom" ] && [ -f "$group/$m/$version/$m-$version.jar" ] || { echo "release-dry-run: missing artifact $m $version in $group" >&2; exit 1; }
done
[ -f "$m2/io/github/caspianvahagn/gokotlin/io.github.caspianvahagn.gokotlin.gradle.plugin/$version/io.github.caspianvahagn.gokotlin.gradle.plugin-$version.pom" ] \
  || { echo "release-dry-run: the plugin marker is missing" >&2; exit 1; }
echo "   artifacts: $(cd "$group" && ls | paste -sd' ' -)"

echo "== 2/5 Go proxy with rt and bind at $version"
(cd "$repo" && go run scripts/goproxy-pack.go "$repo" "$proxy" "$version" rt bind)

echo "== 3/5 go install github.com/CaspianVahagn/gokotlin/bind@$version"
(cd "$work" && goenv go install "github.com/CaspianVahagn/gokotlin/bind@$version")
[ -x "$gobin/bind" ] || { echo "release-dry-run: go install produced no binary" >&2; exit 1; }

echo "== 4/5 gokt init (published setup, mavenLocal)"
env -u GOKT_HOME -u GOKT_BIND -u GOKT_BIND_DIR "$repo/cli/build/install/gokt/bin/gokt" init "$work/app" --module example.com/dryrun --gokt-version "$version" --maven-local
if grep -rIl --exclude-dir=.gradle --exclude-dir=build -e "$repo" "$work/app"; then echo "release-dry-run: the scaffold refers to the checkout $repo" >&2; exit 1; fi

echo "== 5/5 ./gradlew goktRun in the scaffold, from mavenLocal and the Go proxy only"
out=$(cd "$work/app" && goenv env -u GOKT_HOME -u GOKT_BIND -u GOKT_BIND_DIR ./gradlew goktRun -q --console=plain --no-daemon -Dmaven.repo.local="$m2") || { echo "$out" >&2; exit 1; }
echo "$out"
case $out in *"HELLO, GOKOTLIN") echo "release-dry-run: OK ($version)";; *) echo "release-dry-run: unexpected program output" >&2; exit 1;; esac
