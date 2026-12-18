#!/usr/bin/env bash
# Asks JitPack to build a tag and waits until the artifacts are served (S8-10, docs/release.md). JitPack builds on the first request, which is slow and can time out,
# so a release does this before it is announced. The tag must already be pushed. Needs network access to https://jitpack.io; nothing is uploaded.
#
#   scripts/jitpack-prewarm.sh X.Y.Z [timeoutSeconds]      (default 1800)
# The tag is the root tag, which JitPack serves verbatim as the Maven version: `X.Y.Z` since ADR-0037 (P-95); `vX.Y.Z` for the releases up to v0.2.0-alpha.4 and their successors
# up to v0.12.0-alpha, whose tags have the `v`.
set -euo pipefail
tag=${1:?usage: jitpack-prewarm.sh X.Y.Z [timeoutSeconds]}
timeout=${2:-1800}
base=https://jitpack.io/com/github/CaspianVahagn/gokotlin
# the artifacts exist when the last published module's POM is served; the build log says why not
probe="$base/gradle-plugin/$tag/gradle-plugin-$tag.pom"
deadline=$(( $(date +%s) + timeout ))
echo "jitpack-prewarm: requesting the build of $tag (first request starts it)"
while :; do
  code=$(curl -s -o /dev/null -w '%{http_code}' -L "$probe" || true)
  if [ "$code" = 200 ]; then break; fi
  if [ "$(date +%s)" -ge "$deadline" ]; then
    echo "jitpack-prewarm: not served after ${timeout}s (last HTTP $code). Build log:" >&2
    curl -s -L "$base/$tag/build.log" | tail -n 60 >&2 || true
    exit 1
  fi
  echo "jitpack-prewarm: HTTP $code, waiting ..."
  sleep 20
done
for m in cli compiler-driver compiler-frontend-bridge compiler-backend compiler-goast; do
  code=$(curl -s -o /dev/null -w '%{http_code}' -L "$base/$m/$tag/$m-$tag.pom")
  [ "$code" = 200 ] || { echo "jitpack-prewarm: $m $tag is not served (HTTP $code)" >&2; exit 1; }
done
# what the native gokt downloads first (P-85): the classpath manifest jar; a .txt was silently dropped by JitPack in v0.2.0-alpha.3
manifest="$base/cli/$tag/cli-$tag-classpath.jar"
code=$(curl -s -o /dev/null -w '%{http_code}' -L "$manifest")
[ "$code" = 200 ] || { echo "jitpack-prewarm: the classpath manifest of the native gokt is not served (HTTP $code): $manifest" >&2; exit 1; }
echo "jitpack-prewarm: $tag is served; check the plugin marker once: curl -sI https://jitpack.io/io/github/caspianvahagn/gokotlin/io.github.caspianvahagn.gokotlin.gradle.plugin/$tag/io.github.caspianvahagn.gokotlin.gradle.plugin-$tag.pom"
