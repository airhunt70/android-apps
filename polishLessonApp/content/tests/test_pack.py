"""`.plpack` assembly, checksums, aggregate hash, and fail-closed verification."""

import json
import zipfile

import pytest

from md2lesson.pack import (
    aggregate_sha256,
    assemble_pack,
    build_manifest,
    lesson_bytes,
    sha256_hex,
    verify_pack,
)

from conftest import deep_copy


def test_manifest_shape(lessons):
    manifest = build_manifest(lessons)
    assert manifest["schemaVersion"] == 1
    assert manifest["minAppSchemaVersion"] == 1
    assert manifest["packId"] == "core"
    assert manifest["packVersion"] == "1.0.0"
    assert manifest["lessonCount"] == 2
    assert [e["lessonKey"] for e in manifest["lessons"]] == ["lsn1", "lsn2"]
    assert [e["number"] for e in manifest["lessons"]] == [1, 2]
    for lesson, entry in zip(lessons, manifest["lessons"]):
        assert entry["file"] == f"lessons/{lesson['lessonKey']}.json"
        assert entry["sha256"] == sha256_hex(lesson_bytes(lesson))


def test_aggregate_hash_is_order_sensitive(lessons):
    manifest = build_manifest(lessons)
    assert manifest["packSha256"] == aggregate_sha256(manifest["lessons"])
    flipped = list(reversed(manifest["lessons"]))
    assert aggregate_sha256(flipped) != manifest["packSha256"]


def test_assemble_and_verify(lessons, tmp_path):
    out = tmp_path / "core.plpack"
    manifest = assemble_pack(lessons, out)
    with zipfile.ZipFile(out) as zf:
        assert zf.namelist() == ["manifest.json", "lessons/lsn1.json", "lessons/lsn2.json"]
        assert zf.testzip() is None
    result = verify_pack(out)
    assert [entry["lessonKey"] for entry in result["lessons"]] == ["lsn1", "lsn2"]
    assert result["manifest"]["packSha256"] == manifest["packSha256"]


def test_assemble_is_deterministic(lessons, tmp_path):
    first = tmp_path / "a.plpack"
    second = tmp_path / "b.plpack"
    assemble_pack(lessons, first)
    assemble_pack(lessons, second)
    assert first.read_bytes() == second.read_bytes()


def test_verify_detects_checksum_mismatch(lessons, tmp_path):
    out = tmp_path / "core.plpack"
    assemble_pack(lessons, out)
    # rewrite the lesson payload without updating the manifest hash
    with zipfile.ZipFile(out) as zf:
        entries = {name: zf.read(name) for name in zf.namelist()}
    tampered = json.loads(entries["lessons/lsn1.json"].decode("utf-8"))
    tampered["title"] = "tampered"
    entries["lessons/lsn1.json"] = (json.dumps(tampered) + "\n").encode("utf-8")
    with zipfile.ZipFile(out, "w") as zf:
        for name, data in entries.items():
            zf.writestr(name, data)
    with pytest.raises(ValueError, match="sha256 mismatch"):
        verify_pack(out)


def test_verify_rejects_path_traversal(tmp_path):
    bad = tmp_path / "bad.plpack"
    manifest = {"schemaVersion": 1, "lessons": [], "lessonCount": 0}
    with zipfile.ZipFile(bad, "w") as zf:
        zf.writestr("manifest.json", json.dumps(manifest))
        zf.writestr("../evil.json", "{}")
    with pytest.raises(ValueError, match="unsafe zip entry"):
        verify_pack(bad)


def test_verify_rejects_unknown_schema_version(lessons, tmp_path):
    out = tmp_path / "core.plpack"
    assemble_pack(lessons, out)
    with zipfile.ZipFile(out) as zf:
        entries = {name: zf.read(name) for name in zf.namelist()}
    manifest = json.loads(entries["manifest.json"])
    manifest["schemaVersion"] = 99
    entries["manifest.json"] = json.dumps(manifest).encode("utf-8")
    with zipfile.ZipFile(out, "w") as zf:
        for name, data in entries.items():
            zf.writestr(name, data)
    with pytest.raises(ValueError, match="unknown pack schemaVersion"):
        verify_pack(out)


def test_verify_rejects_duplicate_number_within_pack(lessons, tmp_path):
    duplicated = [lessons[0], deep_copy(lessons[1])]
    duplicated[1]["number"] = 1
    out = tmp_path / "dup.plpack"
    assemble_pack(duplicated, out)
    with pytest.raises(ValueError, match="duplicate number"):
        verify_pack(out)


def test_verify_rejects_bad_lesson_schema(lessons, tmp_path):
    broken = deep_copy(lessons[0])
    broken["level"] = "C2"
    out = tmp_path / "broken.plpack"
    assemble_pack([broken], out)
    with pytest.raises(ValueError, match="schema errors"):
        verify_pack(out)
