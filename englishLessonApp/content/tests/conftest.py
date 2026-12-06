import json
from pathlib import Path

import pytest

from md2lesson.pipeline import convert_file
from md2lesson.schema import load_schema

CONTENT_DIR = Path(__file__).resolve().parent.parent
LESSONS_DIR = CONTENT_DIR / "tests" / "fixtures"


@pytest.fixture(scope="session")
def schema():
    return load_schema()


@pytest.fixture(scope="session")
def lsn1():
    return convert_file(LESSONS_DIR / "lsn1.md")


@pytest.fixture(scope="session")
def lsn2():
    return convert_file(LESSONS_DIR / "lsn2.md")


@pytest.fixture(scope="session")
def lessons(lsn1, lsn2):
    return [lsn1.lesson, lsn2.lesson]


def codes(conversion) -> set[str]:
    return {w["code"] for w in conversion.warnings}


def deep_copy(obj):
    return json.loads(json.dumps(obj))
