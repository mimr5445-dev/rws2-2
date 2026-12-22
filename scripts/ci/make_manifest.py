#!/usr/bin/env python3
"""Build the `update.json` manifest consumed by the in-app update center.

The manifest is published as an asset of every release, so the app can always
read the newest one from the stable URL
    https://github.com/<owner>/<repo>/releases/latest/download/update.json

Shape (must stay in sync with app/.../update/UpdateModels.kt):
{
  "schema": 1,
  "generatedAt": "...",
  "latest": { versionCode, versionName, tag, publishedAt, sizeBytes,
              sha256, apkUrl, minSdk, title, notes[] },
  "history": [ ...same objects, newest first... ]
}
"""
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

MAX_HISTORY = 30


def load_notes(notes_file: str, tag: str, prev_tag: str) -> tuple[str, list[str]]:
    """Curated notes from release-notes.json win; otherwise fall back to git log."""
    path = Path(notes_file) if notes_file else None
    if path and path.exists():
        data = json.loads(path.read_text(encoding="utf-8"))
        entry = data.get(tag) or {}
        notes = [str(item).strip() for item in entry.get("notes", []) if str(item).strip()]
        if notes:
            return str(entry.get("title", "")).strip(), notes
    return "", []


def git_notes(prev_tag: str) -> list[str]:
    import subprocess

    rev = f"{prev_tag}..HEAD" if prev_tag else "HEAD"
    result = subprocess.run(
        ["git", "log", rev, "--pretty=format:%s", "--no-merges"],
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        return []
    skip_prefixes = ("ci:", "chore(ci)", "Merge ", "docs: ci")
    notes: list[str] = []
    for line in result.stdout.splitlines():
        subject = line.strip()
        if not subject or subject.startswith(skip_prefixes):
            continue
        if subject not in notes:
            notes.append(subject)
    return notes[:20]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--apk-url", required=True)
    parser.add_argument("--apk-size", required=True, type=int)
    parser.add_argument("--sha256", default="")
    parser.add_argument("--prev-tag", default="")
    parser.add_argument("--notes-file", default="release-notes.json")
    parser.add_argument("--prev-manifest", default="")
    parser.add_argument("--min-sdk", default="26", type=int)
    parser.add_argument("--patch-url", default="")
    parser.add_argument("--patch-size", default=0, type=int)
    parser.add_argument("--patch-sha256", default="")
    parser.add_argument("--patch-from-version-code", default=0, type=int)
    parser.add_argument("--patch-from-sha256", default="")
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    title, notes = load_notes(args.notes_file, args.tag, args.prev_tag)
    if not notes:
        notes = git_notes(args.prev_tag)
    if not notes:
        notes = ["تحديثات صيانة وتحسينات داخلية."]

    release = {
        "versionCode": args.version_code,
        "versionName": args.version_name,
        "tag": args.tag,
        "publishedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "sizeBytes": args.apk_size,
        "sha256": args.sha256,
        "apkUrl": args.apk_url,
        "minSdk": args.min_sdk,
        "title": title or f"إصدار {args.version_name}",
        "notes": notes,
        # Delta update: enough for the app to rebuild this exact APK from the
        # build that is currently installed.
        "patchUrl": args.patch_url,
        "patchSize": args.patch_size if args.patch_url else 0,
        "patchSha256": args.patch_sha256,
        "patchFromVersionCode": args.patch_from_version_code if args.patch_url else 0,
        "patchFromSha256": args.patch_from_sha256,
    }

    history: list[dict] = []
    prev_path = Path(args.prev_manifest) if args.prev_manifest else None
    if prev_path and prev_path.exists():
        try:
            previous = json.loads(prev_path.read_text(encoding="utf-8"))
            for entry in [*(previous.get("history") or [])]:
                if not isinstance(entry, dict):
                    continue
                if int(entry.get("versionCode", 0)) >= args.version_code:
                    continue
                history.append(entry)
        except (json.JSONDecodeError, ValueError) as error:  # pragma: no cover
            print(f"ignoring unreadable previous manifest: {error}", file=sys.stderr)

    seen = {args.version_code}
    deduped = []
    for entry in sorted(history, key=lambda item: int(item.get("versionCode", 0)), reverse=True):
        code = int(entry.get("versionCode", 0))
        if code in seen:
            continue
        seen.add(code)
        deduped.append(entry)

    manifest = {
        "schema": 1,
        "generatedAt": release["publishedAt"],
        "latest": release,
        "history": [release, *deduped][:MAX_HISTORY],
    }
    Path(args.out).write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "out": args.out,
        "versions": len(manifest["history"]),
        "notes": len(notes),
        "patch": args.patch_size if args.patch_url else 0,
    }))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
