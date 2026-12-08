#!/usr/bin/env bash
# Compares two snapshot trees written by `SNAPSHOT_DIR=<dir> etc/benchmarks/run.sh <name> snapshot`.
#
#   etc/benchmarks/snapshot-diff.sh <baseline-dir> <new-dir> [lang...]
#
# Prints one line per spec and language: identical, the number of files that differ, missing in
# one tree, or absent in both (a generator crash that exists in both trees). For each difference
# it prints the first SNAPSHOT_DIFF_HUNKS unified diff hunks (default 3). Exits 1 when any
# language differs, 0 when every compared pair is identical or absent in both. Names starting
# with an underscore are not specs and are skipped.
set -euo pipefail

usage() {
  echo "usage: etc/benchmarks/snapshot-diff.sh <baseline-dir> <new-dir> [lang...]" >&2
  exit 2
}

[ "$#" -ge 2 ] || usage
baseline="$1"
new="$2"
shift 2
[ -d "$baseline" ] || { echo "no baseline directory: $baseline" >&2; exit 2; }
[ -d "$new" ] || { echo "no new directory: $new" >&2; exit 2; }

if [ "$#" -gt 0 ]; then
  langs="$*"
else
  langs="java kotlin csharp php python ruby node dart go rust swift elixir"
fi
hunks="${SNAPSHOT_DIFF_HUNKS:-3}"

specs="$(
  for dir in "$baseline"/*/ "$new"/*/; do
    [ -d "$dir" ] || continue
    name="$(basename "$dir")"
    case "$name" in _*) ;; *) printf '%s\n' "$name" ;; esac
  done | sort -u
)"

differences=0
identical=0
absent=0
for spec in $specs; do
  for lang in $langs; do
    a="$baseline/$spec/$lang"
    b="$new/$spec/$lang"
    if [ ! -d "$a" ] && [ ! -d "$b" ]; then
      echo "$spec $lang: absent in both"
      absent=$((absent + 1))
      continue
    fi
    if [ ! -d "$a" ]; then
      echo "$spec $lang: missing in baseline"
      differences=$((differences + 1))
      continue
    fi
    if [ ! -d "$b" ]; then
      echo "$spec $lang: missing in new"
      differences=$((differences + 1))
      continue
    fi
    changed="$({ diff -rq "$a" "$b" 2>/dev/null || true; } | wc -l | tr -d ' ')"
    if [ "$changed" -eq 0 ]; then
      echo "$spec $lang: identical"
      identical=$((identical + 1))
      continue
    fi
    echo "$spec $lang: $changed files differ"
    differences=$((differences + 1))
    { diff -ru "$a" "$b" 2>/dev/null || true; } | awk -v max="$hunks" '
      /^@@/ { count++; if (count > max) exit }
      { if (count <= max) print }
    ' | sed 's/^/    /'
  done
done

echo
echo "identical: $identical  differing: $differences  absent in both: $absent"
[ "$differences" -eq 0 ]
