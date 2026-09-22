"""``md2lesson`` command-line interface."""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

from .pack import (
    DEFAULT_CREATED_AT,
    DEFAULT_PACK_ID,
    DEFAULT_PACK_TITLE,
    DEFAULT_PACK_VERSION,
    assemble_pack,
)
from .pipeline import convert_file

LESSON_FILE_RE = re.compile(r"^lsn(\d+)\.md$")


def _warnings_report(conversions: list[tuple[str, Any]]) -> dict[str, Any]:
    lessons: list[dict[str, Any]] = []
    total_warnings = 0
    total_errors = 0
    for lesson_key, conversion in conversions:
        warnings = conversion.warnings
        errors = conversion.errors
        total_warnings += len(warnings)
        total_errors += len(errors)
        entry: dict[str, Any] = {
            "lessonKey": lesson_key,
            "number": conversion.lesson.get("number"),
            "warnings": warnings,
        }
        if errors:
            entry["errors"] = errors
        lessons.append(entry)
    return {
        "tool": "md2lesson",
        "schemaVersion": 1,
        "lessons": lessons,
        "totals": {
            "lessons": len(lessons),
            "warnings": total_warnings,
            "errors": total_errors,
        },
    }


def _emit_report(report: dict[str, Any], warnings_out: str | None) -> None:
    text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    if warnings_out:
        Path(warnings_out).write_text(text, encoding="utf-8")
    sys.stderr.write(text)


def _discover_lessons(directory: Path) -> list[Path]:
    found: list[tuple[int, Path]] = []
    for path in directory.iterdir():
        m = LESSON_FILE_RE.match(path.name)
        if m:
            found.append((int(m.group(1)), path))
    found.sort(key=lambda item: (item[0], item[1].name))
    return [path for _, path in found]


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="md2lesson",
        description="Deterministic Markdown -> lesson JSON converter (offline, no LLM).",
    )
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--lesson", metavar="FILE.md", help="convert a single lesson card")
    source.add_argument("--pack", metavar="DIR", help="convert every lsnN.md in DIR into a .plpack")
    parser.add_argument("--out", metavar="FILE.plpack", help="output path for --pack")
    parser.add_argument(
        "--check", action="store_true", help="validate only; do not print or write output"
    )
    parser.add_argument(
        "--warnings-out", metavar="FILE.json", help="write the warnings report here"
    )
    parser.add_argument(
        "--pack-id", default=DEFAULT_PACK_ID, help="manifest packId (default: core)"
    )
    parser.add_argument("--pack-version", default=DEFAULT_PACK_VERSION, help="manifest SemVer")
    parser.add_argument("--title", default=DEFAULT_PACK_TITLE, help="manifest title")
    parser.add_argument("--created-at", default=DEFAULT_CREATED_AT, help="manifest createdAt (UTC)")
    return parser


def main(argv: list[str] | None = None) -> int:
    args = _build_parser().parse_args(argv)

    if args.lesson:
        path = Path(args.lesson)
        try:
            conversion = convert_file(path)
        except OSError as exc:
            sys.stderr.write(f"error: {path}: {exc.strerror or exc}\n")
            return 1
        report = _warnings_report([(path.stem, conversion)])
        _emit_report(report, args.warnings_out)
        if not conversion.ok:
            return 1
        if not args.check:
            sys.stdout.write(
                json.dumps(conversion.lesson, ensure_ascii=False, indent=2, sort_keys=False) + "\n"
            )
        return 0

    directory = Path(args.pack)
    if not directory.is_dir():
        sys.stderr.write(f"error: {directory} is not a directory\n")
        return 1
    paths = _discover_lessons(directory)
    if not paths:
        sys.stderr.write(f"error: no lsnN.md files found in {directory}\n")
        return 1
    try:
        conversions = [(path.stem, convert_file(path)) for path in paths]
    except OSError as exc:
        sys.stderr.write(f"error: {exc.strerror or exc}\n")
        return 1
    report = _warnings_report(conversions)
    _emit_report(report, args.warnings_out)

    if any(not conversion.ok for _, conversion in conversions):
        return 1
    if args.check:
        return 0
    if not args.out:
        sys.stderr.write("error: --pack requires --out FILE.plpack\n")
        return 1

    lessons = [conversion.lesson for _, conversion in conversions]
    assemble_pack(
        lessons,
        args.out,
        pack_id=args.pack_id,
        pack_version=args.pack_version,
        title=args.title,
        created_at=args.created_at,
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
