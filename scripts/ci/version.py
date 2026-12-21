#!/usr/bin/env python3
"""Compute the next app version from the published GitHub releases.

Versioning contract (see AGENTS.md):
  * every release is tagged  vMAJOR.MINOR.PATCH
  * versionCode = MAJOR*1_000_000 + MINOR*1_000 + PATCH   (always increasing)
  * first release is v1.0.0 / versionCode 1000000

Prints a JSON object on stdout:
  {"version_name": "...", "version_code": 1000000, "tag": "v1.0.0",
   "prev_tag": "", "bump": "patch"}
"""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys

TAG_RE = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")


def gh_json(args: list[str]):
    result = subprocess.run(
        ["gh", *args],
        capture_output=True,
        text=True,
        env=os.environ.copy(),
    )
    if result.returncode != 0:
        print(f"gh {' '.join(args)} failed: {result.stderr}", file=sys.stderr)
        return []
    text = result.stdout.strip()
    return json.loads(text) if text else []


def latest_version() -> tuple[tuple[int, int, int], str]:
    releases = gh_json(
        ["release", "list", "--limit", "200", "--exclude-drafts", "--json", "tagName,isDraft,isPrerelease"]
    )
    best: tuple[int, int, int] | None = None
    best_tag = ""
    for release in releases:
        tag = (release.get("tagName") or "").strip()
        match = TAG_RE.match(tag)
        if not match:
            continue
        version = tuple(int(part) for part in match.groups())
        if best is None or version > best:
            best = version
            best_tag = tag
    return (best or (0, 0, 0)), best_tag  # type: ignore[return-value]


def bump(version: tuple[int, int, int], kind: str) -> tuple[int, int, int]:
    major, minor, patch = version
    if version == (0, 0, 0):
        return (1, 0, 0)
    if kind == "major":
        return (major + 1, 0, 0)
    if kind == "minor":
        return (major, minor + 1, 0)
    return (major, minor, patch + 1)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--bump", default="patch", choices=["patch", "minor", "major"])
    parser.add_argument("--force", default="", help="Explicit version name (skips detection)")
    args = parser.parse_args()

    current, prev_tag = latest_version()

    if args.force:
        match = TAG_RE.match(args.force if args.force.startswith("v") else f"v{args.force}")
        if not match:
            print(f"invalid --force version: {args.force}", file=sys.stderr)
            return 2
        target = tuple(int(part) for part in match.groups())
    else:
        target = bump(current, args.bump)

    major, minor, patch = target
    payload = {
        "version_name": f"{major}.{minor}.{patch}",
        "version_code": major * 1_000_000 + minor * 1_000 + patch,
        "tag": f"v{major}.{minor}.{patch}",
        "prev_tag": prev_tag,
        "bump": args.bump,
        "previous_version": ".".join(str(part) for part in current),
    }
    print(json.dumps(payload, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
