#!/usr/bin/env bash
# Compares two snapshot trees written by `SNAPSHOT_DIR=<dir> etc/benchmarks/run.sh <name> snapshot`.
#
#   etc/benchmarks/snapshot-diff.sh <baseline-dir> <new-dir> [lang...]
#
# The languages are the arguments; without them, LANGUAGES, then etc/benchmarks/languages, the list
# run.sh generates. Pass them explicitly after a LANGUAGES snapshot. For each spec and language the
# two trees are compared as follows:
#
#   identical               both trees hold the language directory, byte for byte, with the same
#                           executable files and symbolic links
#   empty tree              one side holds no regular file: reported as a difference, not compared
#   N entries differ        the directory trees differ (content, added, removed or unreadable
#                           entries); the first SNAPSHOT_DIFF_HUNKS unified diff hunks are printed
#   crashed in both         both trees hold the same <lang>.crashed marker: a generator crash that
#                           already existed, reported but neither a difference nor compared
#   crash differs           the crash is in one tree only, or its first error line changed
#   not generated           neither tree holds the language: nothing was compared
#
# SPEC.sha256 in each spec directory must match, or the spec itself differs and nothing is compared.
# The exit status is 1 when anything differs, 2 for a usage error, a missing tree, or when no pair
# produced output in both trees, and 0 only when at least one pair was compared and all match.
# A crash that exists in both trees is not a pass on its own: it does not count as compared.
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

# A tree compared with itself, through a symbolic link, or nested in the other, reports identical
# without comparing anything new. The physical paths decide, so an alias is caught as well.
baseline_abs="$(cd "$baseline" && pwd -P)"
new_abs="$(cd "$new" && pwd -P)"
nested=no
case "$new_abs/" in "$baseline_abs/"*) nested=yes ;; esac
case "$baseline_abs/" in "$new_abs/"*) nested=yes ;; esac
if [ "$baseline_abs" = "$new_abs" ] || [ "$nested" = yes ]; then
  echo "baseline and new are the same directory or nested in one another ($baseline_abs, $new_abs); use two separate snapshot trees" >&2
  exit 2
fi

root="$(cd "$(dirname "$0")/../.." && pwd)"
# The language list is the one run.sh uses: LANGUAGES when set, the file otherwise, and the
# arguments after the two directories when given. Pass the languages explicitly after a LANGUAGES
# snapshot, because the file lists all twelve.
if [ "$#" -gt 0 ]; then
  langs="$*"
elif [ -n "${LANGUAGES:-}" ]; then
  langs="$LANGUAGES"
else
  langs="$(tr '\n' ' ' < "$root/etc/benchmarks/languages")"
fi
hunks="${SNAPSHOT_DIFF_HUNKS:-3}"

# The executable files and the symbolic links of a tree, with each link's target. The content diff
# does not see these, so they are listed separately. Other mode bits are not compared.
entry_listing() {
  (
    cd "$1"
    find . -type f -perm -100 | sort
    find . -type l -exec sh -c 'for f; do printf "%s -> %s\n" "$f" "$(readlink "$f")"; done' sh {} + | sort
  )
}

# A spec is a directory of a tree, except names starting with an underscore.
specs="$(
  for dir in "$baseline"/*/ "$new"/*/; do
    [ -d "$dir" ] || continue
    name="$(basename "$dir")"
    case "$name" in _*) ;; *) printf '%s\n' "$name" ;; esac
  done | sort -u
)"
if [ -z "$specs" ]; then
  echo "no spec directories in $baseline or $new: nothing was compared" >&2
  exit 2
fi

differences=0
identical=0
crashed_both=0
compared=0

# The state of one language in one tree: its directory, its crash marker, or absent.
state_of() {
  if [ -d "$1" ]; then
    echo ok
  elif [ -f "$2" ]; then
    echo "crashed: $(cat "$2")"
  else
    echo absent
  fi
}

for spec in $specs; do
  base_spec="$baseline/$spec"
  new_spec="$new/$spec"
  base_sha="$base_spec/SPEC.sha256"
  new_sha="$new_spec/SPEC.sha256"
  if [ ! -f "$base_sha" ] || [ ! -f "$new_sha" ]; then
    missing=""
    [ -f "$base_sha" ] || missing="baseline"
    [ -f "$new_sha" ] || missing="${missing:+$missing and }new"
    echo "$spec: SPEC.sha256 missing in $missing; spec not compared"
    differences=$((differences + 1))
    continue
  fi
  if ! cmp -s "$base_sha" "$new_sha"; then
    echo "$spec: the spec differs (SPEC.sha256 $(cat "$base_sha") against $(cat "$new_sha")); its snapshots are not comparable"
    differences=$((differences + 1))
    continue
  fi

  for lang in $langs; do
    a="$base_spec/$lang"
    b="$new_spec/$lang"
    base_state="$(state_of "$a" "$base_spec/$lang.crashed")"
    new_state="$(state_of "$b" "$new_spec/$lang.crashed")"

    if [ "$base_state" = absent ] && [ "$new_state" = absent ]; then
      echo "$spec $lang: not generated in either tree"
      differences=$((differences + 1))
      continue
    fi
    if [ "$base_state" = ok ] && [ "$new_state" = ok ]; then
      : # compared below
    elif [ "$base_state" != ok ] && [ "$new_state" != ok ] && [ "$base_state" = "$new_state" ]; then
      echo "$spec $lang: crashed in both trees, same error (not compared): ${base_state#crashed: }"
      crashed_both=$((crashed_both + 1))
      continue
    else
      echo "$spec $lang: baseline is $base_state; new is $new_state"
      differences=$((differences + 1))
      continue
    fi

    # A tree with no regular file is not evidence of anything: a generator that writes nothing on
    # both sides would otherwise pass as identical.
    empty_side=""
    [ -n "$(find "$a" -type f | head -n 1)" ] || empty_side="baseline"
    [ -n "$(find "$b" -type f | head -n 1)" ] || empty_side="${empty_side:+$empty_side and }new"
    if [ -n "$empty_side" ]; then
      echo "$spec $lang: empty tree, no regular file in the $empty_side"
      differences=$((differences + 1))
      continue
    fi
    compared=$((compared + 1))
    rc=0
    changed="$(diff -rq "$a" "$b" 2>&1)" || rc=$?
    if [ "$rc" -eq 2 ]; then
      echo "$spec $lang: cannot compare, diff failed:"
      printf '%s\n' "$changed" | sed 's/^/    /'
      differences=$((differences + 1))
      continue
    fi
    modes_differ=no
    if ! diff <(entry_listing "$a") <(entry_listing "$b") > /dev/null 2>&1; then
      modes_differ=yes
    fi
    if [ "$rc" -eq 0 ] && [ "$modes_differ" = no ]; then
      echo "$spec $lang: identical"
      identical=$((identical + 1))
      continue
    fi
    if [ "$rc" -eq 0 ]; then
      echo "$spec $lang: executable bits or symbolic link targets differ"
    else
      echo "$spec $lang: $(printf '%s\n' "$changed" | grep -c .) entries differ"
    fi
    differences=$((differences + 1))
    if [ "$modes_differ" = yes ]; then
      diff <(entry_listing "$a") <(entry_listing "$b") 2>&1 | sed 's/^/    /' || true
    fi
    if [ "$rc" -eq 1 ]; then
      { diff -ru "$a" "$b" 2>&1 || true; } | awk -v max="$hunks" '
        /^@@/ { count++; if (count > max) exit }
        { if (count <= max) print }
      ' | sed 's/^/    /'
    fi
  done
done

echo
echo "identical: $identical  differing: $differences  crashed in both (same error): $crashed_both  compared: $compared"
[ "$differences" -eq 0 ] || exit 1
[ "$compared" -gt 0 ] || { echo "nothing was compared" >&2; exit 2; }
