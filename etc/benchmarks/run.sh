#!/usr/bin/env bash
# Benchmark a real-world OpenAPI spec: generate it into all twelve SDKs with this repository's
# generator, then compile each generated SDK in the container image its Spec class uses.
#
#   etc/benchmarks/run.sh <name>            generate, then compile
#   etc/benchmarks/run.sh <name> generate   stop after generation
#   etc/benchmarks/run.sh <name> smoke      generate, then run each SDK against a mock server
#   SNAPSHOT_DIR=<dir> etc/benchmarks/run.sh <name> snapshot
#                                           generate only, with the formatter skipped, into
#                                           <dir>/<name>/<lang>/ (etc/benchmarks/README.md)
#   etc/benchmarks/run.sh <name> models     generate only the models (formatter skipped), then compile
#                                           them and keep every compiler error, not only the first
#
# The spec URL is read from etc/benchmarks/<name>/spec.url. Everything produced lands in a fresh
# directory under ${TMPDIR:-/tmp}, printed first; nothing is written into the repository except
# the Gradle build output under build/. Exits 1 when any generation crashed, or, in smoke mode,
# when any SDK fails its smoke program.
#
# Smoke mode starts a Prism mock of the spec (static examples) on a dedicated Docker network. Each
# language then builds its SDK in its profile image and runs etc/benchmarks/<name>/smoke/<file>,
# a minimal program that uses the SDK's public API to call one list, one get-by-id and one
# create-with-body operation, and asserts that each comes back typed. The mock and the network
# are removed on exit; the mock's log and every language log stay in the work directory.
set -euo pipefail

MOCK_IMAGE="stoplight/prism:5.8.2"

root="$(cd "$(dirname "$0")/../.." && pwd -P)"
# shellcheck source=spec-title.sh
. "$root/etc/benchmarks/spec-title.sh"
# The one list of languages: snapshot-diff.sh reads the same file, so the two cannot disagree.
LANGUAGES="${LANGUAGES:-$(tr '\n' ' ' < "$root/etc/benchmarks/languages")}"
sha256() {
  if command -v shasum > /dev/null 2>&1; then shasum -a 256 "$@"; else sha256sum "$@"; fi
}
name="${1:?usage: etc/benchmarks/run.sh <name> [generate|smoke|snapshot|models]}"
mode="${2:-compile}"
case "$mode" in
  compile | generate | smoke | snapshot | models) ;;
  *)
    echo "usage: etc/benchmarks/run.sh <name> [generate|smoke|snapshot|models]" >&2
    exit 2
    ;;
esac

spec_url=""
if [ -f "$root/etc/benchmarks/$name/spec.url" ]; then
  spec_url="$(head -n 1 "$root/etc/benchmarks/$name/spec.url" | tr -d '[:space:]')"
fi
# A benchmark without a spec.url is generated locally by ShapeMatrixGenerator: matrix is the 3.1
# document and matrix32 the 3.2 one. Their smoke mode needs a served spec, so it is refused. The
# petstore fixture is a snapshot-only spec: it is read from the repository and has no compile or
# smoke mode.
if [ -z "$spec_url" ]; then
  if [ "$name" = petstore ] && [ "$mode" = snapshot ]; then
    :
  else
    case "$name" in
      matrix | matrix32) ;;
      *)
        echo "$name has no spec.url and no local generator" >&2
        exit 2
        ;;
    esac
  fi
  [ "$mode" != smoke ] || {
    echo "smoke mode needs a spec.url; $name is generated locally" >&2
    exit 2
  }
fi
# The JVM options the Docker image runs the generator with (etc/docker-entrypoint.sh reads the same file), and quiet logging.
jvm_opts=("@$root/etc/generator.jvmopts" "-Dlogback.configurationFile=$root/etc/benchmarks/logback-quiet.xml")
work="$(mktemp -d "${TMPDIR:-/tmp}/openapi-bench-$name.XXXXXX")"
mkdir -p "$work/logs" "$work/sdk" "$work/mock"
echo "work dir: $work"

# The generator is the test-scope helper ClientGenerator, run through BenchmarkRunner, on the
# classpath Gradle resolves for the tests. ci-local.sh supplies JDK 25 for both steps. It runs
# before the spec is fetched or generated, because the local generators are on this classpath.
"$root/etc/ci-local.sh" gradle -q benchmarkClasspath > "$work/logs/gradle.log" 2>&1 || {
  echo "gradle build failed: $work/logs/gradle.log" >&2
  exit 1
}

# The image starts from an AOT cache recorded over all twelve languages (Dockerfile), so the benchmark does
# too. The JVM refuses a cache for a class path that holds a folder, so the classes are packed into jars. The
# jars are kept until a class changes, and the cache for as long as the JVM accepts it for them.
classpath=""
IFS=: read -ra entries < "$root/build/benchmark.classpath" || [ "${#entries[@]}" -gt 0 ]
for entry in "${entries[@]}"; do
  case "$entry" in
    "$root"/build/*.jar) ;;
    "$root"/build/*)
      [ -d "$entry" ] || continue
      folder="${entry#"$root"/build/}"
      jar="$root/build/benchmark-${folder//\//-}.jar"
      if [ ! -s "$jar" ] || [ -n "$(find "$entry" -newer "$jar" -print -quit)" ]; then
        "$root/etc/ci-local.sh" java -m jdk.jartool/sun.tools.jar.Main --create --file "$jar" \
          -C "$entry" . >> "$work/logs/aot.log" 2>&1
      fi
      entry="$jar"
      ;;
  esac
  classpath="${classpath:+$classpath:}$entry"
done
aot_cache="$root/build/benchmark.aot"
aot_accepted() {
  "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -XX:AOTMode=on -XX:AOTCache="$aot_cache" -cp "$classpath" \
    -version >> "$work/logs/aot.log" 2>&1
}
if [ ! -s "$aot_cache" ] || ! aot_accepted; then
  rm -f "$aot_cache"
  "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -XX:AOTCacheOutput="$aot_cache" -Dbenchmark.skipFormatter=true \
    -cp "$classpath" io.github.mridang.codegen.generators.BenchmarkRunner \
    "$(paste -sd, "$root/etc/benchmarks/languages")" "$root/src/spec/resources/specs/petstore/openapi.yaml" \
    "$work/aot-training" >> "$work/logs/aot.log" 2>&1 && aot_accepted || {
    echo "recording the AOT cache failed: $work/logs/aot.log" >&2
    exit 1
  }
  rm -rf "$work/aot-training"
fi
jvm_opts+=("-XX:AOTCache=$aot_cache")

if [ "$mode" = snapshot ] && [ "$name" = petstore ]; then
  spec="$root/src/spec/resources/specs/petstore/openapi.yaml"
  echo "spec:     $spec (repository fixture)"
elif [ -n "$spec_url" ] && [ "$mode" = snapshot ]; then
  # A snapshot is repeated for every refactor, so each spec is downloaded once into the cache and
  # read from there afterwards. SPEC_CACHE_DIR overrides the cache location. The cache file is keyed
  # by the URL, so a changed spec.url is fetched again; the snapshot records the spec's hash, so a
  # cache that was purged and refetched with different content is refused rather than compared.
  cache_dir="${SPEC_CACHE_DIR:-${TMPDIR:-/tmp}/openapi-spec-cache}"
  url_key="$(printf '%s' "$spec_url" | sha256 | cut -c1-16)"
  spec="$cache_dir/$name-$url_key.yaml"
  if [ ! -s "$spec" ]; then
    mkdir -p "$cache_dir"
    curl -fsSL "$spec_url" -o "$spec.tmp"
    mv "$spec.tmp" "$spec"
  fi
  echo "spec:     $spec_url (cached at $spec)"
elif [ -n "$spec_url" ]; then
  spec="$work/$(basename "${spec_url%%\?*}")"
  curl -fsSL "$spec_url" -o "$spec"
  echo "spec:     $spec_url"
else
  # ShapeMatrixGenerator writes the matrix document for the OpenAPI version it is given; it needs
  # no network.
  case "$name" in
    matrix) matrix_version=3.1 ;;
    *) matrix_version=3.2 ;;
  esac
  spec="$work/$name.json"
  "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -cp "$classpath" io.github.mridang.codegen.generators.ShapeMatrixGenerator \
    "$matrix_version" "$spec" > "$work/logs/spec.log" 2>&1 || {
    echo "spec generation failed: $work/logs/spec.log" >&2
    exit 1
  }
  echo "spec:     generated locally by ShapeMatrixGenerator ($matrix_version)"
fi
echo "version:  $(grep -m1 -oE '"?openapi"?[[:space:]]*:[[:space:]]*"?[0-9.]+' "$spec" || echo unknown)"

# The mock serves the spec from a directory, so the files it references by relative path (listed
# one per line in spec.files, relative to the spec's own URL) are fetched next to it.
if [ "$mode" = smoke ]; then
  # mock.sed, when present, rewrites the example values the mock serves; the spec itself is untouched.
  if [ -f "$root/etc/benchmarks/$name/mock.sed" ]; then
    sed -f "$root/etc/benchmarks/$name/mock.sed" "$spec" > "$work/mock/$(basename "$spec")"
  else
    cp "$spec" "$work/mock/"
  fi
  if [ -f "$root/etc/benchmarks/$name/spec.files" ]; then
    spec_base="${spec_url%/*}"
    while IFS= read -r rel; do
      rel="$(printf '%s' "$rel" | tr -d '[:space:]')"
      [ -n "$rel" ] || continue
      mkdir -p "$work/mock/$(dirname "$rel")"
      curl -fsSL "$spec_base/$rel" -o "$work/mock/$rel"
    done < "$root/etc/benchmarks/$name/spec.files"
  fi
fi

# Snapshot mode is the oracle for a refactor that must not change any generated byte. It runs
# only the generator, with the language formatter skipped (-Dbenchmark.skipFormatter=true), so it
# needs neither Docker nor a compile, and writes each SDK to $SNAPSHOT_DIR/<name>/<lang>/. The
# comparison is of raw generator output; formatter-written files are not compared.
#
# Each spec directory also holds SPEC.sha256, the hash of the spec the snapshot was made from. A
# directory that already holds snapshots of another spec is refused, so a baseline is never
# compared with output from a different document. A generator crash leaves no language directory
# but writes <lang>.crashed beside it, holding the first error line; snapshot-diff.sh compares
# those markers, so a crash that is the same in both trees is known, and any other is a difference.
if [ "$mode" = snapshot ]; then
  snapshot_root="${SNAPSHOT_DIR:?SNAPSHOT_DIR must name the directory the snapshots are written to}"
  snapshot_out="$snapshot_root/$name"
  spec_sha="$(sha256 "$spec" | cut -d' ' -f1)"
  if [ -f "$snapshot_out/SPEC.sha256" ] && [ "$(cat "$snapshot_out/SPEC.sha256")" != "$spec_sha" ]; then
    echo "$snapshot_out holds snapshots of another spec ($(cat "$snapshot_out/SPEC.sha256")); use a new SNAPSHOT_DIR" >&2
    exit 2
  fi
  # A snapshot is never written over an earlier one: a baseline compared with itself would report
  # identical. Every language is checked before anything is generated, so a refused run writes nothing.
  for lang in $LANGUAGES; do
    if [ -e "$snapshot_out/$lang" ] || [ -e "$snapshot_out/$lang.crashed" ]; then
      echo "$snapshot_out/$lang already holds a snapshot; use a new SNAPSHOT_DIR (snapshots are never overwritten)" >&2
      exit 2
    fi
  done
  mkdir -p "$snapshot_out"
  printf '%s\n' "$spec_sha" > "$snapshot_out/SPEC.sha256"
  snapshot_results="$work/snapshot-results.tsv"
  : > "$snapshot_results"
  snapshot_crashed=0
  # ALL_AT_ONCE=1 generates every language in one JVM, all at the same time on one pool, into the same
  # <root>/<name>/<lang>/ folders and crash markers. LANGUAGES sets the order the languages are handed over.
  if [ "${ALL_AT_ONCE:-}" = 1 ]; then
    all_langs="$(printf '%s\n' $LANGUAGES | paste -sd, -)"
    all_results="$work/snapshot-results-all.tsv"
    log="$work/logs/all.snapshot.log"
    rc=0
    "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -Dbenchmark.skipFormatter=true -Dbenchmark.many=true \
      -Dbenchmark.results="$all_results" -cp "$classpath" \
      io.github.mridang.codegen.generators.BenchmarkRunner "$all_langs" "$spec" "$snapshot_out" > "$log" 2>&1 || rc=$?
    if [ ! -s "$all_results" ]; then
      echo "the all-at-once run wrote no result (exit $rc): $log" >&2
      exit 1
    fi
    cp "$all_results" "$snapshot_results"
    snapshot_crashed="$(grep -c "$(printf '\tno\t')" "$snapshot_results" || true)"
    for lang in $LANGUAGES; do
      echo "done  $name  $lang  (all at once)"
    done
    LANGUAGES=""
  fi
  for lang in $LANGUAGES; do
    out="$snapshot_out/$lang"
    marker="$snapshot_out/$lang.crashed"
    log="$work/logs/$lang.snapshot.log"
    start=$(date +%s)
    rc=0
    "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -Dbenchmark.skipFormatter=true -cp "$classpath" \
      io.github.mridang.codegen.generators.BenchmarkRunner "$lang" "$spec" "$out" > "$log" 2>&1 || rc=$?
    gen_s=$(($(date +%s) - start))
    generated=yes
    if [ "$rc" -ne 0 ]; then
      generated=no
      snapshot_crashed=$((snapshot_crashed + 1))
      rm -rf "$out"
      crash="$(grep -m1 'Caused by' "$log" || grep -m1 'Exception in thread' "$log" || true)"
      [ -n "$crash" ] || crash="generator exit $rc"
      crash="${crash//$spec/<spec>}"
      crash="${crash//$out/<out>}"
      printf '%s\n' "$crash" > "$marker"
    fi
    printf '%s\t%s\t%s\n' "$lang" "$generated" "$gen_s" >> "$snapshot_results"
    echo "done  $name  $lang  generated=$generated ${gen_s}s"
  done
  echo
  printf '%-9s %-10s %7s\n' language generated "gen s"
  while IFS="$(printf '\t')" read -r lang generated gen_s; do
    printf '%-9s %-10s %7s\n' "$lang" "$generated" "$gen_s"
  done < "$snapshot_results"
  echo
  echo "snapshots: $snapshot_out"
  echo "logs: $work/logs"
  [ "$snapshot_crashed" -eq 0 ]
  exit $?
fi

# The names the generator derives from the document title (see BenchmarkRunner): the package and
# module names of each language are these words in its own convention, so the build and smoke
# commands below never name the fixture. Only the build and smoke modes use them, so the snapshot
# mode above never reads the title. spec_title reads info.title only, so a schema title nested
# earlier in the document (a minified JSON document has them all on one line) is never taken.
# A document with no info.title leaves the names empty, and the message says so.
title="$(spec_title "$spec")"
if [ -z "$title" ]; then
  echo "warning: no info.title on its own line in $spec; the package names are empty" >&2
fi
words="$(printf '%s' "$title" | tr 'A-Z' 'a-z' | tr -c 'a-z0-9' ' ')"
snake="$(printf '%s\n' $words | paste -sd_ -)"
kebab="$(printf '%s\n' $words | paste -sd- -)"
flat="$(printf '%s\n' $words | paste -sd '' -)"
pascal="$(for w in $words; do printf '%s%s' "$(printf '%s' "${w%"${w#?}"}" | tr 'a-z' 'A-Z')" "${w#?}"; done)"

# The image, setup and compile command of each language, copied from the Spec classes: the
# runtime image is getRuntimeImage(), SETUP is the part of getSetupCommands() that installs the
# dependencies the compile needs (the docs, lint and tool installs are left out), and BUILD is the
# compile command of the language's BuildSpec. The seven languages without a BuildSpec use the
# type-check or static-analysis command of their spec instead, because they have no compile step.
# SMOKE_FILE is the program in etc/benchmarks/<name>/smoke/ and SMOKE_RUN runs it once the SDK
# builds; the program is mounted read-only at /smoke.
profile() {
  SETUP=""
  SMOKE_FILE=""
  SMOKE_RUN=""
  case "$1" in
    java)
      IMAGE="maven:3.9-eclipse-temurin-25-alpine"
      BUILD="mvn compile -B"
      SMOKE_FILE="java.java"
      SMOKE_RUN='mvn -q -B dependency:build-classpath -Dmdep.outputFile=target/cp.txt && cp /smoke/java.java Smoke.java && java -cp "target/classes:$(cat target/cp.txt)" Smoke.java'
      ;;
    kotlin)
      IMAGE="gradle:9-jdk21@sha256:4a011ed0edfe2feb7dace27d1fedf22caf217918b59932a95605cb7beec142c4"
      # The generated gradle.properties sizes the heap from the number of models; KOTLIN_HEAP overrides it.
      BUILD="gradle assemble compileTestKotlinJvm --console=plain"
      if [ -n "${KOTLIN_HEAP:-}" ]; then
        BUILD="export GRADLE_OPTS=\"-Dorg.gradle.jvmargs=-Xmx${KOTLIN_HEAP} -Dkotlin.daemon.jvmargs=-Xmx${KOTLIN_HEAP}\"; $BUILD"
      fi
      SMOKE_FILE="kotlin.kt"
      # The examples source set is compiled with the tests; the smoke program takes the place of the
      # quickstart there, so runQuickstart runs it with the SDK's own test runtime class path.
      SMOKE_RUN="cp /smoke/kotlin.kt src/examples/kotlin/com/example/$flat/examples/Quickstart.kt && gradle runQuickstart --console=plain"
      ;;
    csharp)
      IMAGE="mcr.microsoft.com/dotnet/sdk:10.0-alpine"
      BUILD="dotnet build src/$pascal/$pascal.csproj"
      SMOKE_FILE="csharp.cs"
      # The quickstart project references the SDK; the smoke program takes the place of its Program.cs.
      SMOKE_RUN="cp /smoke/csharp.cs examples/Quickstart/Program.cs && dotnet run --project examples/Quickstart/Quickstart.csproj"
      ;;
    php)
      IMAGE="composer:2@sha256:1b73755de4f19775ba6087fd5313664493e06fab72b6fc27dc2044e87bb7c4c3"
      SETUP="COMPOSER_PROCESS_TIMEOUT=600 composer install --no-interaction --prefer-dist"
      # ext-zstd is not installed in the image, so phpstan reports the zstd_* functions as
      # undefined in lib/. Those, and only those, are ignored; any other finding fails.
      # --debug runs in one process: a large SDK with many findings overflows a parallel worker's buffer.
      BUILD='vendor/bin/phpstan analyse --no-progress --memory-limit=-1 --debug --error-format=raw > phpstan.out 2>&1; rc=$?; cat phpstan.out; if [ $rc -ne 0 ] && grep -v "Function zstd_[a-z_]* not found" phpstan.out | grep -q -e ":[0-9]*:" -e "Internal error"; then exit 1; fi; exit 0'
      SMOKE_FILE="php.php"
      SMOKE_RUN="cp /smoke/php.php smoke.php && php smoke.php"
      ;;
    python)
      IMAGE="python:3.14-alpine"
      SETUP="pip install --quiet -e . --group dev"
      # The test folder exists only when the generated tests are emitted; check it only then.
      BUILD="mypy ${snake}/ && if [ -d test ]; then mypy test/; fi"
      SMOKE_FILE="python.py"
      SMOKE_RUN="python /smoke/python.py"
      ;;
    ruby)
      IMAGE="ruby:4.0-alpine"
      SETUP="apk add --no-cache gcc g++ make musl-dev linux-headers > /dev/null 2>&1; bundle install --quiet"
      BUILD="bundle exec steep check"
      SMOKE_FILE="ruby.rb"
      SMOKE_RUN="ruby -Ilib /smoke/ruby.rb"
      ;;
    node)
      IMAGE="node:24-alpine"
      SETUP="npm install"
      # tsconfig.jest.json belongs to the generated tests; type-check it only when it exists.
      BUILD="export NODE_OPTIONS=--max-old-space-size=8192; npx tsc --noEmit && if [ -f tsconfig.jest.json ]; then npx tsc -p tsconfig.jest.json; fi"
      SMOKE_FILE="node.ts"
      # The package's exports point at dist/, so the SDK is built first; the program runs from the
      # SDK root so that it can import the package by name.
      SMOKE_RUN="npm run build > build.log 2>&1 && cp /smoke/node.ts smoke.mts && node smoke.mts"
      ;;
    dart)
      IMAGE="dart:stable@sha256:6440c7d5fd8713b0706d0b6190eb2be7ad896101e225fc9d7657034b23ab0592"
      SETUP="dart pub get"
      BUILD="dart analyze --fatal-warnings --fatal-infos"
      SMOKE_FILE="dart.dart"
      SMOKE_RUN="cp /smoke/dart.dart smoke.dart && dart run smoke.dart"
      ;;
    go)
      IMAGE="golang:1.26-alpine"
      BUILD="go build ./..."
      SMOKE_FILE="go.go"
      SMOKE_RUN="mkdir -p cmd/smoke && cp /smoke/go.go cmd/smoke/main.go && go run ./cmd/smoke"
      ;;
    rust)
      IMAGE="rust:1.96-slim"
      BUILD="CARGO_PROFILE_DEV_DEBUG=0 CARGO_BUILD_JOBS=2 cargo build"
      SMOKE_FILE="rust.rs"
      SMOKE_RUN="mkdir -p examples && cp /smoke/rust.rs examples/smoke.rs && cargo run --quiet --example smoke"
      ;;
    swift)
      IMAGE="swift:6.2@sha256:4e50a9e711e8682a8c42bacfeed204568adfd6985a63b3789a165f28d296a28a"
      SETUP="swift package resolve"
      BUILD="SWIFT_SDK_STRICT_WARNINGS=1 swift build"
      SMOKE_FILE="swift.swift"
      # The Quickstart executable target is the smoke program's slot; swift run builds it with the SDK.
      SMOKE_RUN="cp /smoke/swift.swift examples/quickstart.swift && swift run Quickstart"
      ;;
    elixir)
      IMAGE="elixir:1.19-alpine"
      SETUP="mix local.hex --force && mix local.rebar --force && mix deps.get"
      BUILD="mix compile --warnings-as-errors --force"
      SMOKE_FILE="elixir.exs"
      SMOKE_RUN="cp /smoke/elixir.exs smoke.exs && mix run smoke.exs"
      ;;
  esac
}

# The models mode compiles with the checks below, which keep going after a failing check (or raise the
# compiler's error limit), so the log holds every error the compiler reports. The compile mode keeps BUILD.
models_build() {
  # One entry per check: the models mode runs each one to its end and fails when any of them fails.
  MODELS_STEPS=("$BUILD")
  case "$1" in
    java)
      # javac with -Xmaxerrs 100000, over every source file, on the classpath Maven resolves.
      MODELS_STEPS=(
        'mvn -B -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt'
        'find . -name "*.java" -not -path "./target/*" > sources.txt && mkdir -p target/errs && javac -Xmaxerrs 100000 -d target/errs -cp "$(cat target/cp.txt)" @sources.txt'
      )
      ;;
    kotlin)
      # compileKotlin is ambiguous in this multiplatform project; the JVM target is the one that compiles the models.
      MODELS_STEPS=("gradle compileKotlinJvm --continue --console=plain")
      ;;
    php)
      # phpstan with no filter (the zstd lines are the environment, see RC-8), then php -l on every file.
      MODELS_STEPS=(
        'vendor/bin/phpstan analyse --no-progress --memory-limit=-1 --debug --error-format=raw'
        'find . -name "*.php" -not -path "./vendor/*" -exec php -l {} \;'
      )
      ;;
    python)
      MODELS_STEPS=(
        "mypy ${snake}/"
        'if [ -d test ]; then mypy test/; fi'
        "python -m compileall -q ${snake}"
      )
      ;;
    ruby)
      MODELS_STEPS=(
        'bundle exec steep check'
        'find . -name "*.rb" -not -path "./vendor/*" -exec ruby -c {} \;'
      )
      ;;
    go)
      # The generated module has no go.sum, so the dependencies are resolved first, as a build would do.
      MODELS_STEPS=("go mod tidy" "go build -gcflags=-e ./..." "go vet ./...")
      ;;
    rust)
      MODELS_STEPS=("CARGO_BUILD_JOBS=2 cargo build --keep-going")
      ;;
  esac
}

# Start the Prism mock on its own network. The language containers reach it by name, so the
# mock's name is the host in SMOKE_BASE_URL. Prism 5.8.2 is pinned: the floating 5 tag crashes at
# start-up (TypeError in createServer.js, reading node:cluster's default export).
mock_net=""
mock_name=""
cleanup() {
  local rc=$?
  if [ -n "$mock_name" ]; then
    docker logs "$mock_name" > "$work/logs/mock.log" 2>&1 || true
    docker rm -f "$mock_name" > /dev/null 2>&1 || true
  fi
  if [ -n "$mock_net" ]; then
    docker network rm "$mock_net" > /dev/null 2>&1 || true
  fi
  return "$rc"
}

start_mock() {
  mock_net="openapi-smoke-$$"
  mock_name="openapi-smoke-mock-$$"
  docker network create --label com.mridang.openapi.benchmark=1 "$mock_net" > /dev/null
  docker run -d --name "$mock_name" --network "$mock_net" --label com.mridang.openapi.benchmark=1 \
    -v "$work/mock:/spec:ro" "$MOCK_IMAGE" mock -h 0.0.0.0 "/spec/$(basename "$spec")" > /dev/null
  for _ in $(seq 1 90); do
    if [ "$(docker inspect -f '{{.State.Running}}' "$mock_name")" != true ]; then
      break
    fi
    if docker exec "$mock_name" node -e \
      "require('http').get('http://127.0.0.1:4010/', () => process.exit(0)).on('error', () => process.exit(1))" \
      > /dev/null 2>&1; then
      echo "mock:     http://$mock_name:4010 ($MOCK_IMAGE)"
      return 0
    fi
    sleep 2
  done
  echo "mock server did not start: $work/logs/mock.log" >&2
  docker logs "$mock_name" > "$work/logs/mock.log" 2>&1 || true
  return 1
}

# A run that crashed earlier can leave containers or networks behind; remove them so they cannot
# hold the disk or collide with this run. Containers go first, because a network with an attached
# container cannot be removed.
remove_leftovers() {
  local id
  for id in $(docker ps -aq --filter label=com.mridang.openapi.benchmark=1); do
    docker rm -f "$id" > /dev/null 2>&1 || true
  done
  for id in $(docker network ls -q --filter label=com.mridang.openapi.benchmark=1); do
    docker network rm "$id" > /dev/null 2>&1 || true
  done
}

if [ "$mode" = smoke ]; then
  remove_leftovers
  trap cleanup EXIT
  start_mock
fi

results="$work/results.tsv"
: > "$results"
crashed=0
failed=0

for lang in $LANGUAGES; do
  out="$work/sdk/$lang"
  log="$work/logs/$lang.generate.log"

  start=$(date +%s)
  rc=0
  # models adds a fourth argument: BenchmarkRunner then generates the models and the supporting files only.
  models_arg=""
  [ "$mode" = models ] && models_arg=models
  "$root/etc/ci-local.sh" java "${jvm_opts[@]}" -cp "$classpath" io.github.mridang.codegen.generators.BenchmarkRunner \
    "$lang" "$spec" "$out" $models_arg > "$log" 2>&1 || rc=$?
  gen_s=$(($(date +%s) - start))
  grep -iE 'warn' "$log" > "$work/logs/$lang.warnings.txt" || true

  generated=yes
  compiled=skipped
  build_col=skipped
  compile_s=0
  first_error=""
  if [ "$rc" -ne 0 ]; then
    generated=no
    crashed=$((crashed + 1))
    sed -n '/Exception in thread/,$p' "$log" > "$work/logs/$lang.crash.txt" || true
    first_error="$(grep -m1 'Caused by' "$log" || grep -m1 'Exception in thread' "$log" || true)"
    [ -n "$first_error" ] || first_error="generator exit $rc"
  elif [ "$mode" = compile ] || [ "$mode" = models ]; then
    profile "$lang"
    script="cp -a /src /work && cd /work"
    [ -n "$SETUP" ] && script="$script && ($SETUP)"
    # models runs every command of models_build to its end, so one failing check does not hide the others,
    # and makes one attempt: a compiler error is not transient, so a retry would repeat the same output.
    max_attempts="${COMPILE_ATTEMPTS:-3}"
    clog="$work/logs/$lang.compile.log"
    if [ "$mode" = models ]; then
      # Every check runs, and the step's exit status is the one that is kept: the container exits non-zero
      # when any check fails, including the setup, which is why the first failure does not end the chain.
      models_build "$lang"
      script="cp -a /src /work && cd /work || exit 1"
      [ -n "$SETUP" ] && script="$script && ($SETUP) || { echo SETUP_FAILED; exit 1; }"
      script="$script; fail=0"
      for step in "${MODELS_STEPS[@]}"; do
        script="$script; ($step) || fail=1"
      done
      script="$script; exit \$fail"
      max_attempts=1
      clog="$work/logs/$lang.models.log"
    else
      script="$script && ($BUILD)"
    fi
    start=$(date +%s)
    rc=0
    # One language at a time, each docker step under 600 seconds.
    attempts=0
    while [ "$attempts" -lt "$max_attempts" ]; do
      attempts=$((attempts + 1))
      rc=0
      # timeout stops only the docker client, so the container is named and removed when it runs out.
      cname="openapi-bench-$name-$lang-$$"
      timeout "${COMPILE_TIMEOUT:-600}" docker run --rm --name "$cname" --label com.mridang.openapi.benchmark=1 \
        -v "$out:/src:ro" "$IMAGE" sh -c "$script" > "$clog" 2>&1 || rc=$?
      [ "$rc" -eq 0 ] || docker rm -f "$cname" > /dev/null 2>&1 || true
      [ "$rc" -eq 0 ] && break
    done
    compile_s=$(($(date +%s) - start))
    if [ "$rc" -eq 0 ]; then
      compiled=yes
    else
      compiled=no
      first_error="$(grep -m1 -iE 'error|failed|fatal' "$clog" || true)"
      [ -n "$first_error" ] || first_error="compile exit $rc"
    fi
  elif [ "$mode" = smoke ]; then
    profile "$lang"
    compiled=PASS
    slog="$work/logs/$lang.smoke.log"
    if [ -z "$SMOKE_FILE" ]; then
      compiled=FAIL
      failed=$((failed + 1))
      first_error="no smoke program in profile()"
      : > "$slog"
    else
      # The build and the program run are reported separately: a build that the static check
      # rejects still runs the program, so the table says whether the SDK works at run time too.
      script="cp -a /src /work && cd /work"
      [ -n "$SETUP" ] && script="$script && ($SETUP)"
      script="$script; ($BUILD); echo BUILD_EXIT=\$?; ($SMOKE_RUN); echo SMOKE_EXIT=\$?"
      start=$(date +%s)
      rc=0
      timeout 900 docker run --rm --label com.mridang.openapi.benchmark=1 --network "$mock_net" \
        -e SMOKE_BASE_URL="http://$mock_name:4010" -e SMOKE_TOKEN=smoke-token \
        -v "$out:/src:ro" -v "$root/etc/benchmarks/$name/smoke:/smoke:ro" \
        "$IMAGE" sh -c "$script" > "$slog" 2>&1 || rc=$?
      compile_s=$(($(date +%s) - start))
      build_exit="$(sed -n 's/^BUILD_EXIT=//p' "$slog" | tail -1)"
      smoke_exit="$(sed -n 's/^SMOKE_EXIT=//p' "$slog" | tail -1)"
      build_state=ok
      [ "${build_exit:-1}" -eq 0 ] || build_state=FAIL
      run_state=PASS
      [ "${smoke_exit:-1}" -eq 0 ] || run_state=FAIL
      compiled="$run_state"
      if [ "$rc" -ne 0 ] || [ "$build_state" = FAIL ] || [ "$run_state" = FAIL ]; then
        compiled=FAIL
        failed=$((failed + 1))
        first_error="$(grep -m1 -E '^FAIL|rror|xception|failed|fatal|\.(rb|ts|go|py|php|java|kt|cs|rs|swift|dart|ex|exs):[0-9]+' "$slog" || true)"
        [ -n "$first_error" ] || first_error="build=$build_state run=$run_state (exit $rc)"
      fi
      build_col="$build_state"
    fi
  fi
  first_error="$(printf '%s' "$first_error" | tr '\t' ' ' | cut -c1-160)"
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$lang" "$generated" "$compiled" "$gen_s" "$compile_s" "${build_col:-skipped}" "$first_error" >> "$results"
  echo "done  $lang  generated=$generated result=$compiled"
done

echo
printf '%-9s %-10s %-8s %-8s %7s %9s  %s\n' language generated result build "gen s" "run s" "first error line"
while IFS="$(printf '\t')" read -r lang generated compiled gen_s compile_s build first_error; do
  printf '%-9s %-10s %-8s %-8s %7s %9s  %s\n' "$lang" "$generated" "$compiled" "$build" "$gen_s" "$compile_s" "$first_error"
done < "$results"
echo
echo "logs: $work/logs"
echo "generated SDKs: $work/sdk"

[ "$crashed" -eq 0 ] && [ "$failed" -eq 0 ]
