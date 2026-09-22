"""Guards for the shipped corpus and the review/gloss authoring conventions.

Two classes of regression are covered here:
- every authored lesson in *both* lesson directories converts without hard errors;
- the checked-in `.plpack` artifacts rebuild byte-for-byte from the current sources.
"""

from pathlib import Path

import pytest

from conftest import CONTENT_DIR
from md2lesson.pack import assemble_pack
from md2lesson.parser import _parse_grammar, _parse_new_words
from md2lesson.pipeline import convert_file

LESSON_DIRS = [CONTENT_DIR / "lessons", CONTENT_DIR / "lessons-a2b1"]


def _lesson_files() -> list[Path]:
    return sorted(
        (p for d in LESSON_DIRS for p in d.glob("lsn*.md")),
        key=lambda p: (p.parent.name, int(p.stem[3:])),
    )


def _assemble_from(directory: Path, out: Path, **kwargs) -> None:
    paths = sorted(directory.glob("lsn*.md"), key=lambda p: int(p.stem[3:]))
    lessons = [convert_file(p).lesson for p in paths]
    assemble_pack(lessons, out, **kwargs)


@pytest.mark.parametrize("path", _lesson_files(), ids=lambda p: f"{p.parent.name}/{p.stem}")
def test_every_authored_lesson_converts_without_errors(path):
    conversion = convert_file(path)
    assert conversion.ok, conversion.errors


@pytest.mark.parametrize(
    ("directory", "pack", "kwargs"),
    [
        ("lessons", "core.plpack", {}),
        (
            "lessons-a2b1",
            "a2b1.plpack",
            {"pack_id": "a2b1", "pack_version": "1.0.0", "title": "Polish A2–B1 lessons"},
        ),
    ],
)
def test_shipped_pack_rebuilds_byte_identically(directory, pack, kwargs, tmp_path):
    out = tmp_path / pack
    _assemble_from(CONTENT_DIR / directory, out, **kwargs)
    assert out.read_bytes() == (CONTENT_DIR / "out" / pack).read_bytes()


def test_review_marker_is_stripped_and_flagged():
    words = _parse_new_words("jutro — tomorrow (review); rano — morning", [])

    assert words[0] == {"lemma": "jutro", "gloss": "tomorrow", "review": True}
    assert words[1] == {"lemma": "rano", "gloss": "morning"}


def test_grammar_example_gloss_is_optional():
    grammar = _parse_grammar(
        [
            "**Meaning:** m",
            "**Form:** f",
            "**EN → PL:** x",
            "**Her examples:**",
            "1. *Ala ma kota.* — Ala has a cat.",
            "2. *Ala ma psa.*",
        ],
        [],
    )

    assert grammar["examples"][0]["pl"] == "Ala ma kota."
    assert grammar["examples"][0]["gloss"] == "Ala has a cat."
    assert grammar["examples"][1]["pl"] == "Ala ma psa."
    assert "gloss" not in grammar["examples"][1]
