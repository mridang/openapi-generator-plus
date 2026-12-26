#!/usr/bin/env bash
# Proves that a native build of the command line works: it lists the generators, writes all twelve SDKs of a small
# document, one of them through a normaliser script, and must write the same bytes as the JVM.
#
#   etc/native-smoke.sh <binary>         the binary that gradle nativeCompile built, compared with the JVM
#   etc/native-smoke.sh docker <image>   the image of Dockerfile.native, compared with nothing
#
# SPEC names another document, WORK a folder to keep the output in, CLASSPATH_FILE another list of the jars for the JVM.
set -euo pipefail

cd "$(dirname "$0")/.."
spec="${SPEC:-src/spec/resources/specs/oas32/openapi.yaml}"
work="${WORK:-build/native-smoke}"
languages="java-plus,kotlin-plus,csharp-plus,php-plus,python-plus,ruby-plus,node-plus,dart-plus,go-plus,rust-plus,swift-plus,elixir-plus"
rules="NORMALIZER_CLASS=io.github.mridang.codegen.AdvancedOpenAPINormalizer,RUN_SCRIPT=src/test/resources/native/prefix-paths.mjs"
# The formatters rewrite both outputs in the same way, so the comparison is of what the generator wrote.
export SKIP_DOCKER_FORMAT=true

rm -rf "$work"
mkdir -p "$work"

if [ "$1" = docker ]; then
  native=(docker run --rm --label parity.guard=1 --user "$(id -u):$(id -g)" -v "$PWD:/local" "$2")
else
  native=("$1")
fi

failed=0

# generate <folder> <command...>. A failure is remembered, so that the JVM still runs and shows whether it fails too.
generate() {
  local out="$work/$1"
  shift
  "$@" generate -i "$spec" -g "$languages" -o "$out/all" --skip-validate-spec > "$out.log" 2>&1 \
    && "$@" generate -i "$spec" -g go-plus -o "$out/script" --skip-validate-spec --openapi-normalizer "$rules" \
      >> "$out.log" 2>&1 || {
    echo "generation failed, the whole log is $out.log:" >&2
    grep -A 60 'was not generated' "$out.log" >&2 || tail -n 40 "$out.log" >&2
    failed=1
  }
}

"${native[@]}" version
"${native[@]}" list > "$work/list.txt"
for language in ${languages//,/ }; do
  grep -q -- "- $language" "$work/list.txt" || { echo "$language is not registered" >&2; exit 1; }
done

generate native "${native[@]}"
if [ "$1" != docker ]; then
  separator=:
  [ "${OS:-}" != Windows_NT ] || separator=';'
  # The jars nativeCompile put into the binary, the JavaScript engine included.
  classpath="$(tr '\n' "$separator" < "${CLASSPATH_FILE:-build/native/classpath.txt}")"
  generate jvm "${JAVA_HOME:?}/bin/java" -cp "$classpath" io.github.mridang.codegen.Main
fi
[ "$failed" -eq 0 ] || exit 1

grep -rq '/scripted/' "$work/native/script" || { echo "the normaliser script changed nothing" >&2; exit 1; }
# Without Docker a formatter is skipped, and the log must say so.
grep -q 'Skipping golang[^ ]* formatting' "$work/native.log" \
  || { echo "the log does not say that the Go formatter was skipped" >&2; exit 1; }
echo "native: $(find "$work/native" -type f | wc -l | tr -d ' ') files"
if [ "$1" != docker ]; then
  diff -r "$work/jvm" "$work/native"
  echo "the JVM wrote the same bytes"
fi
