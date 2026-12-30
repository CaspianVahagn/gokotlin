#!/usr/bin/env bash
# Removes old entries of the Go build cache. Usage: trim-go-cache.sh [hours, default 6] [limit in GB, default 40]
# Every build with a changed rt or compiler leaves entries that nothing uses again: 134 GB after two days (2026-12-29). Go's own cleaning keeps 5 days.
# Safe beside running builds: Go sets the time of an entry when it uses it (at most once an hour), and an entry that is gone is built again. So never below 2 hours.
# Only files over 64 KB: the messages of the compiler and of vet are small entries of their own, and Go says nothing when they are gone while the package is still there. Then
# `go build -gcflags=-m` and `go vet` print nothing and the escape and vet goldens fail (17 of them, 2026-12-30). A missing large file is a miss, and the package is built again.
# When the cache is still over the limit after that, entries of more than 3 hours go too. heavy.sh starts this at most once an hour.
set -euo pipefail
hours=${1:-6}; limit=${2:-40}; dir=$(go env GOCACHE)
[ "$hours" -ge 2 ] || { echo "trim-go-cache.sh: at least 2 hours, running builds use the newer entries" >&2; exit 2; }
[ -n "$dir" ] && [ -f "$dir/README" ] && [ -d "$dir/00" ] && [ -d "$dir/ff" ] || { echo "trim-go-cache.sh: '$dir' is no Go build cache" >&2; exit 1; }
size() { find "$dir" -type f -printf '%s\n' 2>/dev/null | awk '{ s += $1 } END { printf "%d", s / 1e9 }' || true; }
trim() { # files, and the folders with the programs of `go run` (kept since Go 1.24; Go sets the time of the folder)
  find "$dir" -mindepth 2 -maxdepth 2 -path "$dir/[0-9a-f][0-9a-f]/*-[ad]" -type f -size +64k -mmin +$(($1 * 60)) -delete 2>/dev/null || true
  find "$dir" -mindepth 2 -maxdepth 2 -path "$dir/[0-9a-f][0-9a-f]/*-d" -type d -mmin +$(($1 * 60)) -exec rm -rf {} + 2>/dev/null || true
}
before=$(size); trim "$hours"; after=$(size)
if [ "$after" -gt "$limit" ] && [ "$hours" -gt 3 ]; then trim 3; after=$(size); fi
echo "trim-go-cache.sh: $before GB -> $after GB"
