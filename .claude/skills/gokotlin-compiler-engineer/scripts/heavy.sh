#!/usr/bin/env bash
# usage: heavy.sh <command...>: runs a heavy command (Gradle tests, golden runs, builds of sample projects). At most TWO at once for all lanes (owner, 2026-12-26), by free memory:
# the first starts with 10 GB available, the second with 14 GB and only when the other has run for 40 s (its memory has settled). First come, first served. A nested call runs directly.
# PROBE=1: the small slot (comparison programs, compiling, up to 5 golden cases): the first with 7 GB available, a second beside it with 12 GB (sentinel, 2026-12-26).
[ -n "$IN_SLOT" ] && exec "$@"
export IN_SLOT=1; S=${SLOTS:-/mnt/volume1/agent-scratchpad/slots}; t0=$SECONDS; n=heavy; [ -n "$PROBE" ] && n=probe
# Old entries of the Go build cache go at most once an hour (134 GB after two days of golden runs, 2026-12-29).
if [ -z "$(find "$S/gocache.stamp" -mmin -60 2>/dev/null)" ]; then mkdir -p "$S"; touch "$S/gocache.stamp"; (nice ionice -c3 "$(dirname "${BASH_SOURCE[0]}")/trim-go-cache.sh" >"$S/gocache.log" 2>&1 &); fi
Q=$S/$n.q; mkdir -p $Q; me=$Q/$(date +%s%N).$$; : > $me; trap 'rm -f $me' EXIT
first() { for f in $Q/*; do [ "$f" = "$me" ] && return 0; kill -0 ${f##*.} 2>/dev/null && return 1; rm -f "$f"; done; return 0; }
free_gb() { awk '/MemAvailable/{print int($2/1048576)}' /proc/meminfo; }
settled() { [ $(( $(date +%s) - $(stat -c %Y "$1.start" 2>/dev/null || echo 0) )) -ge ${SETTLE:-40} ]; }
go() { touch "$1.start"; rm -f $me; [ $((SECONDS-t0)) -gt 5 ] && echo "heavy.sh: waited $((SECONDS-t0)) s for the $n slot" >&2; shift; "$@" 9>&- 8>&-; exit $?; }
exec 9>"$S/$n" 8>"$S/$n.2"
while :; do
  if first; then
    if [ $n = probe ]; then
      if flock -n 9; then
        if flock -n 8; then flock -u 8; [ $(free_gb) -ge 7 ] && go "$S/$n" "$@"
        elif [ $(free_gb) -ge 12 ]; then go "$S/$n" "$@"; fi
        flock -u 9
      elif SETTLE=10 settled "$S/$n" && flock -n 8; then
        [ $(free_gb) -ge 12 ] && go "$S/$n.2" "$@"; flock -u 8
      fi
    elif flock -n 9; then
      if flock -n 8; then flock -u 8; [ $(free_gb) -ge 10 ] && go "$S/$n" "$@"
      elif settled "$S/$n.2" && [ $(free_gb) -ge 14 ]; then go "$S/$n" "$@"; fi
      flock -u 9
    elif settled "$S/$n" && flock -n 8; then
      [ $(free_gb) -ge 14 ] && go "$S/$n.2" "$@"; flock -u 8
    fi
  fi
  sleep 1
done
