"""CLI contract: --lesson/--pack, --check exit codes, warnings report."""

import json

import pytest

from md2lesson.cli import main

from conftest import LESSONS_DIR


def test_check_on_valid_lesson_exits_zero(capsys):
    assert main(["--lesson", str(LESSONS_DIR / "lsn1.md"), "--check"]) == 0
    report = json.loads(capsys.readouterr().err)
    assert report["totals"]["errors"] == 0
    assert report["lessons"][0]["lessonKey"] == "lsn1"


def test_lesson_prints_json_to_stdout(capsys):
    assert main(["--lesson", str(LESSONS_DIR / "lsn1.md")]) == 0
    captured = capsys.readouterr()
    lesson = json.loads(captured.out)
    assert lesson["lessonKey"] == "lsn1"
    report = json.loads(captured.err)
    assert report["totals"]["warnings"] >= 1


def test_check_on_schema_failure_exits_nonzero(tmp_path, capsys):
    bad = tmp_path / "lsn3.md"
    bad.write_text("# Lesson 3 — incomplete\n**Time:** 15 min\n", encoding="utf-8")
    assert main(["--lesson", str(bad), "--check"]) == 1
    report = json.loads(capsys.readouterr().err)
    assert report["totals"]["errors"] >= 1


def test_warnings_out_writes_report(tmp_path, capsys):
    out = tmp_path / "warnings.json"
    assert (
        main(["--lesson", str(LESSONS_DIR / "lsn2.md"), "--check", "--warnings-out", str(out)]) == 0
    )
    report = json.loads(out.read_text(encoding="utf-8"))
    assert report["tool"] == "md2lesson"
    assert any(w["code"] == "time_over_target" for w in report["lessons"][0]["warnings"])


def test_pack_check_writes_nothing(tmp_path, capsys):
    out = tmp_path / "core.plpack"
    assert main(["--pack", str(LESSONS_DIR), "--out", str(out), "--check"]) == 0
    assert not out.exists()


def test_pack_builds_and_verifies(tmp_path, capsys):
    from md2lesson.pack import verify_pack

    out = tmp_path / "core.plpack"
    assert main(["--pack", str(LESSONS_DIR), "--out", str(out)]) == 0
    assert out.exists()
    result = verify_pack(out)
    assert sorted(entry["lessonKey"] for entry in result["lessons"]) == ["lsn1", "lsn2"]
    report = json.loads(capsys.readouterr().err)
    assert report["totals"] == {"lessons": 2, "warnings": 11, "errors": 0}


def test_pack_without_out_is_an_error(tmp_path, capsys):
    assert main(["--pack", str(LESSONS_DIR)]) == 1
    assert "requires --out" in capsys.readouterr().err


def test_pack_with_no_lessons_is_an_error(tmp_path, capsys):
    assert main(["--pack", str(tmp_path), "--out", str(tmp_path / "x.plpack")]) == 1
    assert "no lsnN.md" in capsys.readouterr().err


def test_missing_lesson_file_is_a_clean_error(tmp_path, capsys):
    missing = tmp_path / "does_not_exist.md"
    assert main(["--lesson", str(missing)]) == 1
    captured = capsys.readouterr()
    assert captured.err.startswith("error:")
    assert "Traceback" not in captured.err


def test_lesson_path_that_is_a_directory_is_a_clean_error(tmp_path, capsys):
    assert main(["--lesson", str(tmp_path)]) == 1
    captured = capsys.readouterr()
    assert captured.err.startswith("error:")
    assert "Traceback" not in captured.err


def test_no_arguments_is_a_usage_error():
    with pytest.raises(SystemExit) as excinfo:
        main([])
    assert excinfo.value.code == 2
