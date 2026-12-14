#!/usr/bin/env bash
# Cloud sandboxes block GitHub zip downloads (api.github.com/repos/*/zipball/* answers 403) while
# `git fetch` works, so Composer cannot install the PHP SDK's ~130 packages. This resolves the
# generated composer.json the way the formatter and the spec do (no lock, latest versions), builds
# each pinned commit's archive from git, and stores it in Composer's file cache under the name
# Composer looks up, for both caches the build uses. Run it once before the PHP generator or specs:
#   etc/sandbox-composer-warm.sh
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
image="$(grep -o 'composer:2@sha256:[0-9a-f]*' "$root/src/spec/java/io/github/mridang/codegen/spec/php/PhpSpec.java" | head -1)"
volume=openapi-generator-plus-formatter-cache
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
cp "$root/src/spec/resources/generated/php/composer.json" "$work/"

# 1. Resolve only (metadata comes from repo.packagist.org, which is reachable); nothing is downloaded.
docker run --rm --label parity.guard=1 -v "$work":/app -w /app \
  -e COMPOSER_ALLOW_SUPERUSER=1 -e COMPOSER_HOME=/tmp/ch "$image" \
  composer update --no-install --no-scripts --no-interaction --ignore-platform-reqs >/dev/null

# 2. Build the archives from git into both caches: the formatter's named volume and the spec's COMPOSER_HOME.
docker volume create "$volume" >/dev/null
formatter_cache="$(docker volume inspect "$volume" --format '{{.Mountpoint}}')/composer"
spec_cache=/root/.cache/php/composer/cache
mkdir -p "$formatter_cache" "$spec_cache"
python3 "$here/sandbox-composer-prefetch.py" "$work/composer.lock" "$formatter_cache"
python3 "$here/sandbox-composer-prefetch.py" "$work/composer.lock" "$spec_cache"
