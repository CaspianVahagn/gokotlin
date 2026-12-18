#!/usr/bin/env bash
# Asks proxy.golang.org and sum.golang.org about every Go module path of a release and waits until each answers 200 (P-306, GK-114, docs/release.md). Without it the first
# `go install .../bind@vX` of a fresh release can fail with "sum.golang.org ... 404 Not Found ... unknown revision". Since ADR-0037 (P-95) the repository root has no tag
# `vX.Y.Z` (its release tag is `X.Y.Z`, which is no Go version), so the root path is not asked: rt, bind and gokt only. Set GOKT_PREWARM_ROOT=1 for a release up to
# v0.12.0-alpha, whose root has the Go version too. The tags must already be pushed. Read-only GETs; nothing is uploaded.
#
#   scripts/goproxy-prewarm.sh vX.Y.Z [timeoutSeconds]      (default 1800)
set -euo pipefail
tag=${1:?usage: goproxy-prewarm.sh vX.Y.Z [timeoutSeconds]}
case $tag in v[0-9]*) ;; *) echo "goproxy-prewarm: the Go version must look like v0.13.0 (the Go tags carry the v), got '$tag'" >&2; exit 2;; esac
timeout=${2:-1800}
# the case-encoded path of github.com/CaspianVahagn/gokotlin (uppercase letters become !lowercase)
root=github.com/!caspian!vahagn/gokotlin
deadline=$(( $(date +%s) + timeout ))
# module path suffix: the subdirectory modules (tags rt/vX, bind/vX, gokt/vX); the repository root only for a release of the old scheme
subs=(/rt /bind /gokt)
[ "${GOKT_PREWARM_ROOT:-0}" != 1 ] || subs=("" "${subs[@]}")
for sub in "${subs[@]}"; do
  mod="$root$sub"
  for url in "https://proxy.golang.org/$mod/@v/$tag.info" "https://sum.golang.org/lookup/$mod@$tag"; do
    while :; do
      code=$(curl -s -o /dev/null -w '%{http_code}' -L "$url" || true)
      if [ "$code" = 200 ]; then break; fi
      if [ "$(date +%s)" -ge "$deadline" ]; then
        echo "goproxy-prewarm: not served after ${timeout}s (last HTTP $code): $url" >&2
        exit 1
      fi
      echo "goproxy-prewarm: HTTP $code for $url, waiting ..."
      sleep 20
    done
    echo "goproxy-prewarm: 200 $url"
  done
done
echo "goproxy-prewarm: $tag is known to proxy.golang.org and sum.golang.org for ${subs[*]:-the root}"
