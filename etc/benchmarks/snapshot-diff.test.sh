#!/usr/bin/env bash
# Tests for etc/benchmarks/snapshot-diff.sh: every outcome it can report, with fixture trees built
# in a temporary directory. Run it directly: etc/benchmarks/snapshot-diff.test.sh
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
script="$here/snapshot-diff.sh"
work="$(mktemp -d "${TMPDIR:-/tmp}/snapshot-diff-test.XXXXXX")"
trap 'rm -rf "$work"' EXIT
failures=0
output=""
status=0

# A tree with one spec ("petstore") and the given language directories, each with one file.
tree() {
  local root="$1"
  shift
  mkdir -p "$root/petstore"
  printf 'spec-hash\n' > "$root/petstore/SPEC.sha256"
  local lang
  for lang in "$@"; do
    mkdir -p "$root/petstore/$lang/src"
    printf 'generated %s\n' "$lang" > "$root/petstore/$lang/src/Client.txt"
  done
}

run() {
  output="$("$script" "$@" 2>&1)"
  status=$?
}

expect_status() {
  local want="$1" name="$2"
  if [ "$status" -ne "$want" ]; then
    echo "FAIL $name: exit $status, want $want"
    printf '%s\n' "$output" | sed 's/^/    /'
    failures=$((failures + 1))
  else
    echo "ok   $name"
  fi
}

expect_text() {
  local want="$1" name="$2"
  if ! printf '%s\n' "$output" | grep -qF -- "$want"; then
    echo "FAIL $name: output lacks '$want'"
    printf '%s\n' "$output" | sed 's/^/    /'
    failures=$((failures + 1))
  fi
}

fresh() {
  rm -rf "$work/a" "$work/b"
  mkdir -p "$work/a" "$work/b"
}

fresh; tree "$work/a" java; tree "$work/b" java
run "$work/a" "$work/b" java
expect_status 0 "identical trees pass"
expect_text "petstore java: identical" "identical trees are reported identical"

fresh; tree "$work/a" java; tree "$work/b" java
printf 'changed\n' > "$work/b/petstore/java/src/Client.txt"
run "$work/a" "$work/b" java
expect_status 1 "a changed byte fails"
expect_text "petstore java: 1 entries differ" "a changed byte is counted"
expect_text "+changed" "the changed line is shown"

fresh; tree "$work/a" java; tree "$work/b" java
printf 'extra\n' > "$work/b/petstore/java/src/Extra.txt"
run "$work/a" "$work/b" java
expect_status 1 "an added file fails"

fresh; tree "$work/a" java; tree "$work/b" java
rm "$work/b/petstore/java/src/Client.txt"
run "$work/a" "$work/b" java
expect_status 1 "a removed file fails"

fresh; tree "$work/a" java; tree "$work/b" java
chmod +x "$work/b/petstore/java/src/Client.txt"
run "$work/a" "$work/b" java
expect_status 1 "an executable bit change fails"
expect_text "executable bits or symbolic link targets differ" "an executable bit change is named"

fresh; tree "$work/a" java; tree "$work/b" java
printf 'one\n' > "$work/a/petstore/java/one.txt"
printf 'two\n' > "$work/a/petstore/java/two.txt"
ln -s one.txt "$work/a/petstore/java/link"
ln -s two.txt "$work/b/petstore/java/link"
printf 'one\n' > "$work/b/petstore/java/one.txt"
printf 'two\n' > "$work/b/petstore/java/two.txt"
run "$work/a" "$work/b" java
expect_status 1 "a symbolic link retarget fails"

fresh; tree "$work/a" java; tree "$work/b" java
ln -s nowhere "$work/b/petstore/java/dangling"
run "$work/a" "$work/b" java
expect_status 1 "an unreadable or dangling entry fails rather than reading as identical"

fresh; tree "$work/a" java; tree "$work/b" java
mkdir -p "$work/a/petstore/java/src/empty-in-a"
run "$work/a" "$work/b" java
expect_status 1 "an empty directory only in one tree fails"

fresh; tree "$work/a" java; tree "$work/b" java
printf 'other spec\n' > "$work/b/petstore/SPEC.sha256"
run "$work/a" "$work/b" java
expect_status 1 "a different spec hash fails without comparing"
expect_text "the spec differs" "a different spec hash is named"

fresh; tree "$work/a" java; tree "$work/b" java
rm "$work/b/petstore/SPEC.sha256"
run "$work/a" "$work/b" java
expect_status 1 "a spec without its hash fails"

fresh; tree "$work/a" java; tree "$work/b" java
rm -rf "$work/b/petstore/java"
printf 'Exception in thread\n' > "$work/a/petstore/java.crashed"
printf 'Caused by: boom\n' > "$work/b/petstore/java.crashed"
run "$work/a" "$work/b" java
expect_status 1 "a crash in one tree only fails"

fresh; tree "$work/a" java; tree "$work/b" java
rm -rf "$work/a/petstore/java" "$work/b/petstore/java"
printf 'Caused by: boom\n' > "$work/a/petstore/java.crashed"
printf 'Caused by: boom\n' > "$work/b/petstore/java.crashed"
run "$work/a" "$work/b" java
expect_status 2 "a crash in both with no other pair is not a pass"
expect_text "nothing was compared" "a crash in both with no other pair is reported as nothing compared"

fresh; tree "$work/a" java kotlin; tree "$work/b" java kotlin
rm -rf "$work/a/petstore/kotlin" "$work/b/petstore/kotlin"
printf 'Caused by: boom\n' > "$work/a/petstore/kotlin.crashed"
printf 'Caused by: boom\n' > "$work/b/petstore/kotlin.crashed"
run "$work/a" "$work/b" java kotlin
expect_status 0 "a crash that is the same in both trees is known and passes"
expect_text "crashed in both trees, same error" "the known crash is reported"

fresh; tree "$work/a" java kotlin; tree "$work/b" java kotlin
rm -rf "$work/a/petstore/kotlin" "$work/b/petstore/kotlin"
printf 'Caused by: boom\n' > "$work/a/petstore/kotlin.crashed"
printf 'Caused by: other\n' > "$work/b/petstore/kotlin.crashed"
run "$work/a" "$work/b" java kotlin
expect_status 1 "a crash with a different error fails"

fresh; tree "$work/a" java; tree "$work/b" java
run "$work/a" "$work/b" java kotlin
expect_status 1 "a requested language never generated in either tree fails"
expect_text "not generated in either tree" "the missing language is named"

fresh; mkdir -p "$work/a" "$work/b"
run "$work/a" "$work/b" java
expect_status 2 "empty trees with no spec fail rather than pass"

fresh; tree "$work/a" java; tree "$work/b" java
run "$work/a/petstore" "$work/b/petstore" java
expect_status 1 "a directory passed one level too deep fails"

fresh; tree "$work/a" java; tree "$work/b" java
printf 'changed\n' > "$work/b/petstore/java/src/Client.txt"
SNAPSHOT_DIFF_HUNKS=0 run "$work/a" "$work/b" java
expect_status 1 "a difference with hunks disabled still fails"

fresh; tree "$work/a" java; tree "$work/b" java
run "$work/a" "$work/b" java kotlin
expect_text "petstore kotlin: not generated in either tree" "the default list is not used when languages are given"

if [ "$failures" -ne 0 ]; then
  echo "$failures failing"
  exit 1
fi
echo "all snapshot-diff tests pass"
