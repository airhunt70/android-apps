"""lesson.schema.json is a real draft-2020-12 schema that enforces the hard bounds."""

import json
import re
from pathlib import Path

import pytest
from jsonschema import Draft202012Validator

from md2lesson.schema import load_schema, validate_lesson

from conftest import deep_copy

SHIPPED_SCHEMA_PATH = Path(__file__).resolve().parent.parent / "lesson.schema.json"
SPEC_PATH = Path(__file__).resolve().parent.parent.parent / "SPEC.md"


def _spec_fenced_schema() -> dict:
    text = SPEC_PATH.read_text(encoding="utf-8")
    match = re.search(r"```json\n(.*?)\n```", text, re.DOTALL)
    assert match is not None, "SPEC.md has no JSON schema fence"
    return json.loads(match.group(1))


def test_schema_is_valid_draft_2020_12(schema):
    Draft202012Validator.check_schema(schema)
    assert schema["$schema"] == "https://json-schema.org/draft/2020-12/schema"
    assert schema["additionalProperties"] is False
    assert schema["$id"].endswith("lesson.schema.json")


def test_shipped_schema_matches_the_spec_fence():
    assert _spec_fenced_schema() == load_schema(SHIPPED_SCHEMA_PATH)


def test_shipped_schema_accepts_valid_lesson_and_rejects_bad_document(lsn1, lsn2):
    shipped = load_schema(SHIPPED_SCHEMA_PATH)
    # known-good: the real converted lessons validate against the shipped file
    assert validate_lesson(lsn1.lesson, shipped) == []
    assert validate_lesson(lsn2.lesson, shipped) == []
    # known-bad: an unknown root key and a missing required section are rejected
    bad = deep_copy(lsn1.lesson)
    bad["totallyUnknown"] = True
    assert validate_lesson(bad, shipped)
    bad = deep_copy(lsn1.lesson)
    del bad["close"]
    assert validate_lesson(bad, shipped)


def test_converted_lessons_validate(lsn1, lsn2, schema):
    assert validate_lesson(lsn1.lesson, schema) == []
    assert validate_lesson(lsn2.lesson, schema) == []
    assert lsn1.ok and lsn2.ok


@pytest.mark.parametrize(
    "mutate, needle",
    [
        (lambda d: d.update(unknownKey=1), "unknownKey"),
        (lambda d: d.pop("title"), "title"),
        (lambda d: d.__setitem__("story", {"sentences": d["story"]["sentences"][:4]}), "story"),
        (lambda d: d.__setitem__("circle", d["circle"][:2]), "circle"),
        (lambda d: d.__setitem__("talk", d["talk"][:3]), "talk"),
        (lambda d: d.__setitem__("practice", d["practice"][:5]), "practice"),
        (lambda d: d.__setitem__("speak", d["speak"][:3]), "speak"),
        (lambda d: d["grammar"].__setitem__("examples", d["grammar"]["examples"][:2]), "examples"),
        (lambda d: d.__setitem__("newWords", d["newWords"][:4]), "newWords"),
        (lambda d: d["teacher"]["pronunciation"].clear(), "pronunciation"),
        (lambda d: d.__setitem__("timeMinutes", 14), "less than the minimum"),
        (lambda d: d.__setitem__("timeMinutes", 31), "greater than the maximum"),
        (lambda d: d.__setitem__("level", "C2"), "C2"),
        (lambda d: d.__setitem__("block", 9), "greater than the maximum"),
        (lambda d: d.__setitem__("block", 0), "less than the minimum"),
        (lambda d: d["grammarJob"].__setitem__("case", "ABLATIVE"), "ABLATIVE"),
        (lambda d: d["newWords"][0].__setitem__("gender", "x"), "x"),
    ],
)
def test_schema_rejects_hard_bound_violations(lsn2, schema, mutate, needle):
    lesson = deep_copy(lsn2.lesson)
    mutate(lesson)
    errors = validate_lesson(lesson, schema)
    assert errors, f"expected a schema error mentioning {needle}"
    assert any(needle in e for e in errors)


def test_story_and_talk_and_practice_hard_bounds(schema, lsn2):
    lesson = deep_copy(lsn2.lesson)
    # 13 story sentences is allowed, 14 is not
    while len(lesson["story"]["sentences"]) < 13:
        lesson["story"]["sentences"].append({"pl": "Zdanie.", "speakable": {"speak": ["Zdanie."]}})
    assert validate_lesson(lesson, schema) == []
    lesson["story"]["sentences"].append({"pl": "Zdanie.", "speakable": {"speak": ["Zdanie."]}})
    assert validate_lesson(lesson, schema)

    lesson = deep_copy(lsn2.lesson)
    lesson["talk"] = lesson["talk"][:3]
    assert validate_lesson(lesson, schema)

    lesson = deep_copy(lsn2.lesson)
    lesson["practice"] = lesson["practice"][:5]
    assert validate_lesson(lesson, schema)


def test_open_ended_invariant(schema, lsn2):
    # open: true => answer: null and type: "open"
    lesson = deep_copy(lsn2.lesson)
    item = next(i for i in lesson["practice"] if i["type"] == "open")
    item["answer"] = "text"
    assert validate_lesson(lesson, schema)

    lesson = deep_copy(lsn2.lesson)
    item = next(i for i in lesson["practice"] if i["type"] == "open")
    item["open"] = False
    assert validate_lesson(lesson, schema)

    # closed item must carry a string answer
    lesson = deep_copy(lsn2.lesson)
    lesson["practice"][0]["answer"] = None
    assert validate_lesson(lesson, schema)

    # type open must set open true
    lesson = deep_copy(lsn2.lesson)
    closed = next(i for i in lesson["practice"] if i["type"] == "gap")
    closed["type"] = "open"
    assert validate_lesson(lesson, schema)


def test_speakable_must_be_non_empty(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    lesson["story"]["sentences"][0]["speakable"]["speak"] = []
    assert validate_lesson(lesson, schema)


def test_order_requires_options(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    order = next(i for i in lesson["practice"] if i["type"] == "order")
    del order["options"]
    assert validate_lesson(lesson, schema)


def test_non_choose_order_forbids_options(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    gap = next(i for i in lesson["practice"] if i["type"] == "gap")
    gap["options"] = ["x"]
    assert validate_lesson(lesson, schema)


def test_speak_items_must_be_objects(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    lesson["speak"][0] = "plain string"
    assert validate_lesson(lesson, schema)


def test_speak_item_rejects_unknown_keys(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    lesson["speak"][0]["extra"] = "x"
    assert validate_lesson(lesson, schema)


def test_circle_must_be_exactly_three(schema, lsn1):
    lesson = deep_copy(lsn1.lesson)
    lesson["circle"].append({"pl": "Czy?", "answer": True})
    assert validate_lesson(lesson, schema)
