#!/usr/bin/env bash
# Guards what reaches the pull request branch (AGENTS.md, Workflow).
#
# Runs before every Bash command and acts only on git commit and git push:
#
#   trailers  commit messages may not carry Co-Authored-By or any attribution line
#   push      no local check is required: CI is the only test
set -uo pipefail

input="$(cat)"
agent="$(jq -r '.agent_type // empty' <<< "$input")"
command="$(jq -r '.tool_input.command // empty' <<< "$input")"
cwd="$(jq -r '.cwd // empty' <<< "$input")"

deny() {
  jq -n --arg r "$1" '{hookSpecificOutput: {hookEventName: "PreToolUse", permissionDecision: "deny", permissionDecisionReason: $r}}'
  exit 0
}

grep -qE 'git[[:space:]].*(commit|push)' <<< "$command" || exit 0

if [[ "$command" =~ (^|[;&|[:space:]])cd[[:space:]]+([^[:space:];&|]+) ]]; then
  dir="${BASH_REMATCH[2]}"
  [[ "$dir" = /* ]] || dir="$cwd/$dir"
elif [[ "$command" =~ git[[:space:]]+-C[[:space:]]+([^[:space:];&|]+) ]]; then
  dir="${BASH_REMATCH[1]}"
  [[ "$dir" = /* ]] || dir="$cwd/$dir"
else
  dir="$cwd"
fi
git -C "$dir" rev-parse --git-dir > /dev/null 2>&1 || exit 0
common="$(cd "$dir" && cd "$(git rev-parse --git-common-dir)" && pwd)"

if grep -qiE 'co-authored-by|generated with \[?claude|noreply@anthropic' <<< "$command"; then
  deny "Commit messages carry no trailer and no attribution of any kind. Remove the Co-Authored-By / Generated-with line."
fi

exit 0
