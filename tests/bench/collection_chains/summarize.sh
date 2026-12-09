#!/usr/bin/env bash
# Median ns/op, B/op, allocs/op per benchmark from results/<label>/bench.txt; with two labels, also the speedup.
# Usage: summarize.sh <label> [<label-after>]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
med() { # file -> "name ns B allocs" medians
  awk '/^BenchmarkChains\// {n=$1; sub(/^BenchmarkChains\//,"",n); sub(/-[0-9]+$/,"",n); ns[n]=ns[n] " " $3; b[n]=b[n] " " $5; a[n]=a[n] " " $7; if (!(n in seen)) {seen[n]=1; order[++k]=n}}
       function m(s,  arr,c){c=split(s,arr," "); asort(arr); return arr[int((c+1)/2)]}
       END {for (i=1;i<=k;i++) {n=order[i]; print n, m(ns[n]), m(b[n]), m(a[n])}}' "$1"
}
if [ $# -eq 1 ]; then
  echo "| chain / n | ns/op | B/op | allocs/op |"; echo "|---|---:|---:|---:|"
  med "$here/results/$1/bench.txt" | awk '{printf "| %s | %s | %s | %s |\n",$1,$2,$3,$4}'
else
  echo "| chain / n | ns/op $1 | ns/op $2 | speedup | B/op $1 | B/op $2 | allocs $1 | allocs $2 |"; echo "|---|---:|---:|---:|---:|---:|---:|---:|"
  join <(med "$here/results/$1/bench.txt" | sort) <(med "$here/results/$2/bench.txt" | sort) |
    awk '{printf "| %s | %s | %s | %.2fx | %s | %s | %s | %s |\n",$1,$2,$5,$2/$5,$3,$6,$4,$7}' | sort -t'|' -k2,2V
fi
