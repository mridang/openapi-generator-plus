#!/usr/bin/env python3
"""Fill Composer's file cache from git, for sandboxes where GitHub zip downloads are blocked.

Composer asks api.github.com/repos/<owner>/<repo>/zipball/<sha> for every package; that returns 403
here, while `git fetch` of the same commit works. This builds the same archive with `git archive`
and stores it under the exact name Composer looks up (<cache>/files/<vendor>/<package>/<sha1(url)>.zip),
so `composer install` finds it in its cache and never makes the request.

usage: composer-prefetch.py <composer.lock> <composer-cache-dir> [jobs]
"""
import concurrent.futures as cf
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

URL = re.compile(r"^https://api\.github\.com/repos/([^/]+)/([^/]+)/zipball/([0-9a-f]{40})$")


def targets(lock_path, cache_dir):
    lock = json.load(open(lock_path))
    for section in ("packages", "packages-dev"):
        for pkg in lock.get(section, []):
            url = (pkg.get("dist") or {}).get("url", "")
            m = URL.match(url)
            if not m:
                continue
            owner, repo, sha = m.groups()
            key = hashlib.sha1(url.encode()).hexdigest()
            yield pkg["name"], owner, repo, sha, os.path.join(cache_dir, "files", pkg["name"], key + ".zip")


def build(job):
    name, owner, repo, sha, dest = job
    if os.path.exists(dest):
        return name, "cached"
    work = tempfile.mkdtemp(prefix="cprefetch-")
    try:
        env = dict(os.environ, GIT_TERMINAL_PROMPT="0")
        run = lambda *a: subprocess.run(["git", "-C", work, *a], env=env, check=True, capture_output=True, text=True)
        run("init", "-q")
        run("fetch", "-q", "--depth", "1", f"https://github.com/{owner}/{repo}.git", sha)
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        tmp = dest + ".part"
        run("archive", "--format=zip", f"--prefix={owner}-{repo}-{sha[:7]}/", "-o", tmp, "FETCH_HEAD")
        os.replace(tmp, dest)
        return name, "fetched"
    except subprocess.CalledProcessError as e:
        return name, "FAILED: " + (e.stderr or "").strip().splitlines()[-1:][0] if e.stderr else "FAILED"
    finally:
        shutil.rmtree(work, ignore_errors=True)


def main():
    lock, cache = sys.argv[1], sys.argv[2]
    jobs = int(sys.argv[3]) if len(sys.argv) > 3 else 6
    todo = list(targets(lock, cache))
    counts = {}
    with cf.ThreadPoolExecutor(jobs) as ex:
        for name, state in ex.map(build, todo):
            counts[state.split(":")[0]] = counts.get(state.split(":")[0], 0) + 1
            if state.startswith("FAILED"):
                print(f"{name}: {state}", file=sys.stderr)
    print(f"{len(todo)} github archives: " + ", ".join(f"{v} {k}" for k, v in sorted(counts.items())))
    sys.exit(1 if counts.get("FAILED") else 0)


if __name__ == "__main__":
    main()
