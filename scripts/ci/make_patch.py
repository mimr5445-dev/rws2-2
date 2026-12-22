#!/usr/bin/env python3
"""Build a delta patch between two APKs (previous release -> new release).

Why: Android always installs a complete, signed APK — it cannot apply a partial
update. So the phone reconstructs the *exact* new APK locally from the installed
APK plus a small patch, then hands that file to the system installer. This is
the same trick Google Play uses ("File-by-File patching").

Format (RKDP v1)
    magic  4 bytes  b"RKDP"
    version 1 byte  0x01
    header u32 LE   length of the JSON header
    header          UTF-8 JSON:
                    {format, oldSha256, newSha256, newSize, ops:[[0,off,len]| [1,len], ...]}
    payload         concatenation of the literal blobs referenced by ops

ops walk the NEW file from byte 0 to EOF:
    [0, oldOffset, length]  copy `length` bytes from the OLD apk at `oldOffset`
    [1, length]             copy the next `length` payload bytes

Unchanged ZIP entries are copied straight out of the installed APK (assets,
sounds, fonts, images...), which is where almost all of the size lives; only
changed parts (dex, resources, the v2/v3 signature block, central directory)
travel in the patch.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path

MAGIC = b"RKDP"
VERSION = 1
COPY = 0
LITERAL = 1


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def entry_map(path: Path) -> dict[str, tuple[int, int, int]]:
    """name -> (dataOffset, dataLength, crc) for each local entry."""
    result: dict[str, tuple[int, int, int]] = {}
    with path.open("rb") as raw, zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            raw.seek(info.header_offset)
            header = raw.read(30)
            if len(header) < 30 or header[:4] != b"PK\x03\x04":
                continue
            name_len, extra_len = struct.unpack("<HH", header[26:30])
            data_offset = info.header_offset + 30 + name_len + extra_len
            result[info.filename] = (data_offset, info.compress_size, info.CRC)
    return result


def build_patch(old: Path, new: Path) -> tuple[bytes, dict]:
    old_entries = entry_map(old) if old.exists() else {}
    new_size = new.stat().st_size

    ops: list[list[int]] = []
    payload = bytearray()

    def add_copy(offset: int, length: int) -> None:
        if length <= 0:
            return
        if ops and ops[-1][0] == COPY and ops[-1][1] + ops[-1][2] == offset:
            ops[-1][2] += length  # merge contiguous copies
        else:
            ops.append([COPY, offset, length])

    def add_literal(blob: bytes) -> None:
        if not blob:
            return
        payload.extend(blob)
        if ops and ops[-1][0] == LITERAL:
            ops[-1][1] += len(blob)
        else:
            ops.append([LITERAL, len(blob)])

    with new.open("rb") as new_file, zipfile.ZipFile(new) as new_zip:
        cursor = 0
        # Walk local headers in *file order* — the central directory order can differ.
        for info in sorted(new_zip.infolist(), key=lambda item: item.header_offset):
            new_file.seek(info.header_offset)
            header = new_file.read(30)
            if len(header) < 30 or header[:4] != b"PK\x03\x04":
                continue
            name_len, extra_len = struct.unpack("<HH", header[26:30])
            data_offset = info.header_offset + 30 + name_len + extra_len
            data_end = data_offset + info.compress_size

            # everything since the previous entry (headers, padding, extras)
            if info.header_offset > cursor:
                new_file.seek(cursor)
                add_literal(new_file.read(info.header_offset - cursor))

            new_file.seek(info.header_offset)
            head_blob = new_file.read(data_offset - info.header_offset)
            match = old_entries.get(info.filename)
            if match and match[1] == info.compress_size and match[2] == info.CRC:
                add_literal(head_blob)          # local header (small)
                add_copy(match[0], match[1])    # unchanged data, straight from the old APK
            else:
                new_file.seek(data_offset)  # read the payload, not the header again
                add_literal(head_blob + new_file.read(info.compress_size))

            cursor = max(cursor, data_end)

        # central directory, signing block tail, EOCD
        if cursor < new_size:
            new_file.seek(cursor)
            add_literal(new_file.read(new_size - cursor))

    header = {
        "format": VERSION,
        "oldSha256": sha256_of(old) if old.exists() else "",
        "newSha256": sha256_of(new),
        "newSize": new_size,
        "ops": ops,
    }
    header_bytes = json.dumps(header, separators=(",", ":")).encode("utf-8")
    blob = MAGIC + bytes([VERSION]) + struct.pack("<I", len(header_bytes)) + header_bytes + bytes(payload)
    stats = {
        "oldSize": old.stat().st_size if old.exists() else 0,
        "newSize": new_size,
        "patchSize": len(blob),
        "copyOps": sum(1 for op in ops if op[0] == COPY),
        "literalOps": sum(1 for op in ops if op[0] == LITERAL),
        "ratio": round(len(blob) / new_size, 4) if new_size else 0,
    }
    return blob, stats


def apply_patch(old: Path, patch: Path, out: Path) -> None:
    """Reference applier — mirrors the on-device Kotlin implementation."""
    blob = patch.read_bytes()
    if blob[:4] != MAGIC or blob[4] != VERSION:
        raise SystemExit("bad patch magic/version")
    (header_len,) = struct.unpack("<I", blob[5:9])
    header = json.loads(blob[9:9 + header_len].decode("utf-8"))
    payload = memoryview(blob)[9 + header_len:]

    old_bytes = old.read_bytes()
    if header["oldSha256"] and hashlib.sha256(old_bytes).hexdigest() != header["oldSha256"]:
        raise SystemExit("old APK does not match the patch base")

    output = bytearray()
    cursor = 0
    for op in header["ops"]:
        if op[0] == COPY:
            _, offset, length = op
            output += old_bytes[offset:offset + length]
        else:
            _, length = op
            output += payload[cursor:cursor + length]
            cursor += length

    if len(output) != header["newSize"]:
        raise SystemExit(f"size mismatch: {len(output)} != {header['newSize']}")
    if hashlib.sha256(output).hexdigest() != header["newSha256"]:
        raise SystemExit("sha256 mismatch after apply")
    out.write_bytes(output)


def main() -> int:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)

    make = sub.add_parser("make")
    make.add_argument("--old", required=True)
    make.add_argument("--new", required=True)
    make.add_argument("--out", required=True)

    apply_cmd = sub.add_parser("apply")
    apply_cmd.add_argument("--old", required=True)
    apply_cmd.add_argument("--patch", required=True)
    apply_cmd.add_argument("--out", required=True)

    args = parser.parse_args()
    if args.command == "make":
        blob, stats = build_patch(Path(args.old), Path(args.new))
        Path(args.out).write_bytes(blob)
        print(json.dumps(stats, ensure_ascii=False))
    else:
        apply_patch(Path(args.old), Path(args.patch), Path(args.out))
        print("patch applied and verified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
