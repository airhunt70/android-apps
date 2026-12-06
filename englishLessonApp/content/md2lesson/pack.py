"""`.plpack` assembly and verification (SPEC sec. `.plpack` pack format`)."""

from __future__ import annotations

import hashlib
import json
import zipfile
from pathlib import Path
from typing import Any

from .schema import load_schema, validate_lesson

DEFAULT_PACK_ID = "core"
DEFAULT_PACK_VERSION = "1.0.0"
DEFAULT_PACK_TITLE = "English core lessons"
DEFAULT_CREATED_AT = "2026-09-14T00:00:00Z"
DEFAULT_MIN_APP_SCHEMA_VERSION = 1

# A fixed ZIP timestamp keeps the artifact byte-for-byte reproducible.
FIXED_ZIP_DATE = (1980, 1, 1, 0, 0, 0)
ZIP_MODE = 0o100644


def lesson_bytes(lesson: dict[str, Any]) -> bytes:
    return (json.dumps(lesson, ensure_ascii=False, indent=2, sort_keys=False) + "\n").encode(
        "utf-8"
    )


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def aggregate_sha256(entries: list[dict[str, Any]]) -> str:
    """Pack-level digest over the ordered ``lessonKey:sha256`` pairs."""
    material = "".join(f"{e['lessonKey']}:{e['sha256']}\n" for e in entries)
    return sha256_hex(material.encode("utf-8"))


def build_manifest(
    lessons: list[dict[str, Any]],
    *,
    pack_id: str = DEFAULT_PACK_ID,
    pack_version: str = DEFAULT_PACK_VERSION,
    title: str = DEFAULT_PACK_TITLE,
    created_at: str = DEFAULT_CREATED_AT,
    min_app_schema_version: int = DEFAULT_MIN_APP_SCHEMA_VERSION,
) -> dict[str, Any]:
    entries: list[dict[str, Any]] = []
    for lesson in lessons:
        entries.append(
            {
                "lessonKey": lesson["lessonKey"],
                "number": lesson["number"],
                "file": f"lessons/{lesson['lessonKey']}.json",
                "sha256": sha256_hex(lesson_bytes(lesson)),
            }
        )
    manifest: dict[str, Any] = {
        "schemaVersion": 1,
        "minAppSchemaVersion": min_app_schema_version,
        "packId": pack_id,
        "packVersion": pack_version,
        "title": title,
        "createdAt": created_at,
        "lessonCount": len(entries),
        "lessons": entries,
        "packSha256": aggregate_sha256(entries),
    }
    return manifest


def assemble_pack(
    lessons: list[dict[str, Any]],
    out_path: str | Path,
    *,
    pack_id: str = DEFAULT_PACK_ID,
    pack_version: str = DEFAULT_PACK_VERSION,
    title: str = DEFAULT_PACK_TITLE,
    created_at: str = DEFAULT_CREATED_AT,
    min_app_schema_version: int = DEFAULT_MIN_APP_SCHEMA_VERSION,
) -> dict[str, Any]:
    manifest = build_manifest(
        lessons,
        pack_id=pack_id,
        pack_version=pack_version,
        title=title,
        created_at=created_at,
        min_app_schema_version=min_app_schema_version,
    )
    out_path = Path(out_path)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    files: list[tuple[str, bytes]] = [
        (
            "manifest.json",
            (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8"),
        )
    ]
    for lesson in lessons:
        files.append((f"lessons/{lesson['lessonKey']}.json", lesson_bytes(lesson)))

    with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for name, data in files:
            info = zipfile.ZipInfo(name, date_time=FIXED_ZIP_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = ZIP_MODE << 16
            zf.writestr(info, data)
    return manifest


def _is_safe_name(name: str) -> bool:
    if name.startswith("/") or "\\" in name:
        return False
    if ".." in Path(name).parts:
        return False
    return True


def verify_pack(path: str | Path, schema: dict[str, Any] | None = None) -> dict[str, Any]:
    """Verify a ``.plpack``: structure, per-lesson sha256, schema, aggregate."""
    schema = schema or load_schema()
    path = Path(path)
    result: dict[str, Any] = {"path": str(path), "lessons": [], "errors": []}
    with zipfile.ZipFile(path) as zf:
        names = zf.namelist()
        for name in names:
            if not _is_safe_name(name):
                raise ValueError(f"unsafe zip entry: {name!r}")
            info = zf.getinfo(name)
            if info.external_attr >> 16 & 0o170000 == 0o120000:
                raise ValueError(f"symlink entry rejected: {name!r}")
        if "manifest.json" not in names:
            raise ValueError("missing manifest.json")
        manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
        if manifest.get("schemaVersion") != 1:
            raise ValueError(f"unknown pack schemaVersion {manifest.get('schemaVersion')!r}")
        seen_numbers: set[int] = set()
        entries = manifest.get("lessons", [])
        for entry in entries:
            file_name = entry["file"]
            if file_name not in names:
                raise ValueError(f"manifest references missing file {file_name!r}")
            data = zf.read(file_name)
            actual = sha256_hex(data)
            if actual != entry["sha256"]:
                raise ValueError(f"sha256 mismatch for {file_name}")
            lesson = json.loads(data.decode("utf-8"))
            errors = validate_lesson(lesson, schema)
            if errors:
                raise ValueError(f"{file_name} schema errors: {errors}")
            number = entry["number"]
            if number in seen_numbers:
                raise ValueError(f"duplicate number {number} within pack")
            seen_numbers.add(number)
            result["lessons"].append(
                {"lessonKey": entry["lessonKey"], "number": number, "sha256": actual}
            )
        if manifest.get("lessonCount") != len(entries):
            raise ValueError("lessonCount does not match lessons[] length")
        expected = aggregate_sha256(entries)
        if manifest.get("packSha256") and manifest["packSha256"] != expected:
            raise ValueError("packSha256 aggregate mismatch")
        result["manifest"] = manifest
    return result
