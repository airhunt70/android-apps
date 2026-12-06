"""Parse -> derive -> validate pipeline shared by the CLI and the tests."""

from __future__ import annotations

from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from .cards import derive_cards, validate_cards
from .parser import ParseError, parse_lesson
from .schema import load_schema, validate_lesson


@dataclass
class Conversion:
    lesson: dict[str, Any]
    warnings: list[dict[str, Any]] = field(default_factory=list)
    errors: list[str] = field(default_factory=list)

    @property
    def ok(self) -> bool:
        return not self.errors


def convert_markdown(
    markdown: str, lesson_key: str, schema: dict[str, Any] | None = None
) -> Conversion:
    try:
        lesson, warnings = parse_lesson(markdown, lesson_key)
    except ParseError as exc:
        return Conversion(lesson={}, warnings=[], errors=[f"parse: {exc}"])
    cards = derive_cards(lesson, warnings)
    lesson["cards"] = cards
    errors = validate_lesson(lesson, schema or load_schema())
    card_errors, card_warnings = validate_cards(cards)
    errors.extend(f"card: {e}" for e in card_errors)
    warnings.extend(card_warnings)
    return Conversion(lesson=lesson, warnings=warnings, errors=errors)


def convert_file(path: str | Path, schema: dict[str, Any] | None = None) -> Conversion:
    path = Path(path)
    return convert_markdown(path.read_text(encoding="utf-8"), path.stem, schema)
