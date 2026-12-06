"""Lesson schema loading and validation."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from jsonschema import Draft202012Validator

SCHEMA_PATH = Path(__file__).resolve().parent.parent / "lesson.schema.json"


def load_schema(path: str | Path | None = None) -> dict[str, Any]:
    return json.loads(Path(path or SCHEMA_PATH).read_text(encoding="utf-8"))


def validate_lesson(lesson: dict[str, Any], schema: dict[str, Any] | None = None) -> list[str]:
    """Return human-readable schema errors (empty list == valid)."""
    validator = Draft202012Validator(schema or load_schema())
    errors: list[str] = []
    for error in sorted(validator.iter_errors(lesson), key=lambda e: list(e.path)):
        location = "/".join(str(p) for p in error.path) or "<root>"
        errors.append(f"{location}: {error.message}")
    return errors
