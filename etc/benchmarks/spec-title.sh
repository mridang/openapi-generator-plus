#!/usr/bin/env bash
# spec_title <file>: prints info.title of an OpenAPI document, JSON or YAML, and nothing when the
# document has none. It reads the title under info, never a title nested in a schema, so a
# minified JSON document (one line) and a YAML document with a schema title first both give the
# API name. Sourced by run.sh; tested by spec-title.test.sh.

spec_title() {
  local file="$1"
  local first
  first="$(LC_ALL=C grep -m1 -o '[^[:space:]]' "$file" | head -n 1 || true)"
  if [ "$first" = "{" ]; then
    python3 -c 'import json, sys
with open(sys.argv[1], encoding="utf-8") as handle:
    print(json.load(handle).get("info", {}).get("title", ""))' "$file"
    return 0
  fi
  awk '
    /^info:[[:space:]]*(#.*)?$/ { in_info = 1; next }
    in_info && /^[^[:space:]#]/ { exit }
    in_info && /^  title:/ {
      sub(/^  title:[[:space:]]*/, "")
      sub(/[[:space:]]+#.*$/, "")
      gsub(/^[\042\047]|[\042\047]$/, "")
      print
      exit
    }
  ' "$file"
}
