#!/usr/bin/env bash
# Release rehearsal (docs/release.md step 1): the gate with the version number of the release, before the release run. Usage: scripts/release-rehearsal.sh X.Y.Z-alpha [stage ...]
# It works in a clone of HEAD below ${TMPDIR:-/tmp}, sets the version there as the release pipeline does (.genki/src/main/kotlin/Pipeline.kt) and runs the same tests. Nothing is published,
# this checkout stays as it is. It finds what a run with the old number hides: that version of `rt` is on GitHub, the new one is not yet, so a test that does not take `rt` from the
# checkout passes before the release and fails in it. The IntelliJ plugin is tested with the IDE of `platformVersion`, not with an installed one.
# Stages (default: all but cli, which is a part of check): intellij gradle-plugin check cli e2e go compare dry-run assets. Logs: <clone>/../<stage>.log. KEEP=1 keeps the clone of a run without a failure.
set -euo pipefail
version=${1:?usage: scripts/release-rehearsal.sh X.Y.Z [stage ...]}; version=${version#v}; shift
stages=${*:-intellij gradle-plugin check e2e go compare dry-run assets}
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
work=$(mktemp -d "${TMPDIR:-/tmp}/gokt-rehearsal.XXXXXX"); tree=$work/gokotlin; failed=()
[ -z "$(git -C "$repo" status --porcelain)" ] || echo "release-rehearsal: uncommitted changes are not part of it"
git clone -q --no-hardlinks "$repo" "$tree"; cd "$tree"
# the version is the one of the release, with its -alpha: without its notes the last stage (assets) fails after an hour and a half
scripts/github-release.sh "$version" --print-notes >/dev/null || { echo "release-rehearsal: is $version the full version of the release (0.22.2-alpha, not 0.22.2)?" >&2; rm -rf "$work"; exit 2; }
echo "release-rehearsal: $version of $(git log -1 --format=%h), working in $work"

run() { # name command...
  local name=$1 start=$SECONDS; shift
  if "$@" </dev/null >"$work/$name.log" 2>&1; then echo "ok      $name $((SECONDS - start)) s"
  else echo "FAILED  $name $((SECONDS - start)) s, $work/$name.log"; grep -E 'FAILED|^FAIL|went wrong|^e: ' "$work/$name.log" | head -12 || true; failed+=("$name"); fi
}
gradle() { ./gradlew --console=plain "$@"; }
gomodules() { [ -z "$(gofmt -l rt bind)" ] && for m in rt bind; do (cd $m && go vet ./... && go test -race ./...) || return 1; done; }
setversion() {
  sed -i "s/^gokt\.version=.*/gokt.version=$version/" gradle.properties
  sed -i "s/^pluginVersion=.*/pluginVersion=$version/" intellij-plugin/gradle.properties
  gradle launcherSync :cli:installDist &&
    (cd tests/interop/consumer_lib && ../../../cli/build/install/gokt/bin/gokt-jvm export --out ../consumer/lib) &&
    go mod edit -require="github.com/CaspianVahagn/gokotlin/rt@v$version" tests/interop/consumer/go.mod &&
    cli/build/install/gokt/bin/gokt-jvm --version | grep -F "gokt v$version " &&
    git add -A && git -c user.name=rehearsal -c user.email=rehearsal@localhost commit -q --allow-empty -m "Version $version"
}

run version setversion
[ ${#failed[@]} = 0 ] || exit 1
for s in $stages; do
  case $s in
    intellij) run intellij gradle -p intellij-plugin -PplatformPath=none clean test buildPlugin ;;
    gradle-plugin) run gradle-plugin env GOTOOLCHAIN=auto ./gradlew --console=plain -p gradle-plugin check ;;
    check) run check gradle --continue check ;;
    cli) run cli gradle :cli:test ;;
    e2e) run e2e gradle e2eTest ;;
    go) run go gomodules ;;
    # generated programs against JVM Kotlin (docs/release.md); its count is for the release notes
    compare) run compare gradle compareJvm -Pseed=1 -Pprograms=1000; grep -hE '^(release notes:|NEW )' "$work/compare.log" | cut -c1-400 || true ;;
    dry-run) run dry-run gradle releaseDryRun ;;
    assets) run assets scripts/github-release.sh "$version" --dry-run ;;
    *) echo "release-rehearsal: no stage '$s'" >&2; exit 2 ;;
  esac
done
run unchanged git diff --exit-code --stat HEAD
if [ ${#failed[@]} -gt 0 ]; then echo "release-rehearsal: failed: ${failed[*]}"; exit 1; fi
echo "release-rehearsal: all green for $version"
if [ -z "${KEEP:-}" ]; then chmod -R u+w "$work"; rm -rf "$work"; fi
