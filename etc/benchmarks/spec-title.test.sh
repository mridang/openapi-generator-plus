#!/usr/bin/env bash
# Tests for etc/benchmarks/spec-title.sh: the title is info.title, in JSON and YAML, and never a
# nested title. Fixture documents are written to a temporary directory. Run it directly:
# etc/benchmarks/spec-title.test.sh
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=spec-title.sh
. "$here/spec-title.sh"
work="$(mktemp -d "${TMPDIR:-/tmp}/spec-title-test.XXXXXX")"
trap 'rm -rf "$work"' EXIT
failures=0

check() {
  local label="$1" expected="$2" file="$3" actual
  actual="$(spec_title "$file")"
  if [ "$actual" = "$expected" ]; then
    echo "ok   $label"
  else
    echo "FAIL $label: expected '$expected', got '$actual'"
    failures=$((failures + 1))
  fi
}

# A minified JSON document (one line) whose first "title" pair is a schema title, as Stripe's is.
printf '%s\n' '{"components":{"schemas":{"x":{"title":"Polymorphic"}}},"info":{"title":"Stripe API","version":"1"}}' > "$work/minified.json"
check "minified JSON reads info.title, not the first nested title" "Stripe API" "$work/minified.json"

# A pretty JSON document with a schema title before info.
cat > "$work/pretty.json" <<'JSON'
{
  "openapi": "3.1.0",
  "components": { "schemas": { "x": { "title": "Nested" } } },
  "info": { "title": "Pretty API", "version": "1" }
}
JSON
check "pretty JSON reads info.title" "Pretty API" "$work/pretty.json"

# YAML with a schema title before info, and a quoted info title.
cat > "$work/spec.yaml" <<'YAML'
openapi: 3.1.0
components:
  schemas:
    Thing:
      title: Nested Thing
info:
  title: "OpenAI API"  # the API name
  version: 2.3.0
YAML
check "YAML reads the quoted info.title, not a nested title" "OpenAI API" "$work/spec.yaml"

# YAML with an unquoted title.
cat > "$work/plain.yaml" <<'YAML'
info:
  title: Plain Name
  version: 1
YAML
check "YAML reads an unquoted info.title" "Plain Name" "$work/plain.yaml"

# A document with no info.title leaves the title empty.
cat > "$work/none.yaml" <<'YAML'
openapi: 3.1.0
components:
  schemas:
    Thing:
      title: Only Nested
YAML
check "a document with no info.title gives an empty title" "" "$work/none.yaml"

if [ "$failures" -ne 0 ]; then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all spec-title checks passed"
