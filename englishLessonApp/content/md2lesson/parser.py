"""Deterministic Markdown -> lesson-JSON parser for the polishLessonApp.

This module operationalises the SPEC's "Content pipeline" per-section field
mapping and converter mechanics.  It is intentionally line-oriented and makes
no network calls and no LLM calls.
"""

from __future__ import annotations

import re
from pathlib import Path
from typing import Any

# --------------------------------------------------------------------------- #
# Constants pinned by the SPEC
# --------------------------------------------------------------------------- #

EM = "\u2014"  # em dash
ARROW = "\u2192"  # rightwards arrow
APPROX = "\u2248"  # almost-equal-to (pronunciation respelling)

# level -> blocks allowed by the SPEC's level/block mapping table
LEVEL_BLOCKS: dict[str, list[int]] = {
    "A0": [1],
    "A1": [1, 2],
    "A1+": [3],
    "A2": [4, 5, 6],
    "B1": [7, 8],
}

# block -> CEFR ladder label (SPEC's 8-block ladder table)
BLOCK_CEFR: dict[int, str] = {
    1: "A1.1",
    2: "A1.2",
    3: "A1.3",
    4: "A2.1",
    5: "A2.2",
    6: "A2.3",
    7: "B1.1",
    8: "B1.2",
}

# new-word hard bands (B3): A0 = 5-7, everything else 6-8
LEVEL_WORD_BAND: dict[str, tuple[int, int]] = {
    "A0": (5, 7),
    "A1": (6, 8),
    "A1+": (6, 8),
    "A2": (6, 8),
    "B1": (6, 8),
}

# pedagogical soft targets (warnings only)
SOFT_STORY_MAX = 7
SOFT_TALK_MAX = 6
SOFT_TIME_MAX = 20

CASE_KEYWORDS: list[tuple[str, str]] = [
    ("nominative", "NOM"),
    ("accusative", "ACC"),
    ("genitive", "GEN"),
    ("locative", "LOC"),
    ("instrumental", "INSTR"),
    ("dative", "DAT"),
    ("vocative", "VOC"),
]

_POLISH_TRANSLIT = str.maketrans(
    {
        "ą": "a",
        "ć": "c",
        "ę": "e",
        "ł": "l",
        "ń": "n",
        "ó": "o",
        "ś": "s",
        "ź": "z",
        "ż": "z",
        "Ą": "a",
        "Ć": "c",
        "Ę": "e",
        "Ł": "l",
        "Ń": "n",
        "Ó": "o",
        "Ś": "s",
        "Ź": "z",
        "Ż": "z",
    }
)

BOLD_RE = re.compile(r"\*\*(.+?)\*\*")
BOLD_LABEL_RE = re.compile(r"^\*\*(.+?):\*\*\s*(.*)$")
HEADING_RE = re.compile(r"^##\s*(\d+)\.\s*(.*)$")
SECTION3_RE = re.compile(r"^###\s+([A-Za-z][A-Za-z ]*)")
NUMBERED_RE = re.compile(r"^\s*(\d+)\.\s+(.*)$")
TALK_RE = re.compile(r"^\s*([^:\n]{1,30}):\s*(.*)$")


class ParseError(Exception):
    """Raised when a card is structurally unparseable (missing required bits)."""


def _warn(warnings: list[dict[str, Any]], code: str, message: str, **detail: Any) -> None:
    entry: dict[str, Any] = {"code": code, "message": message}
    if detail:
        entry["detail"] = detail
    warnings.append(entry)


# --------------------------------------------------------------------------- #
# Text helpers
# --------------------------------------------------------------------------- #


def strip_emphasis(text: str) -> str:
    """Remove Markdown bold/italic/backtick markers, preserving ``___`` blanks."""
    text = BOLD_RE.sub(r"\1", text)
    text = text.replace("*", "").replace("`", "")
    return text.strip()


def strip_quotes(text: str) -> str:
    text = text.strip()
    for left, right in (("\u201c", "\u201d"), ('"', '"'), ("'", "'")):
        if text.startswith(left) and text.endswith(right) and len(text) >= 2:
            text = text[1:-1].strip()
    return text


def split_gloss(text: str) -> tuple[str, str | None]:
    """Split an authored line into (body, gloss) on the last `` — `` separator.

    The gloss is the Polish explanation shown under the line; it never reaches
    TTS or card derivation.
    """
    m = re.search(r"\s+\u2014\s+([^\u2014]+)$", text)
    if not m:
        return text.strip(), None
    return text[: m.start()].strip(), m.group(1).strip()


def split_sentences(text: str) -> list[str]:
    """Split plain (emphasis-free) text into sentences."""
    text = " ".join(text.split())
    if not text:
        return []
    parts = re.split(r"(?<=[.!?])\s+", text)
    return [p.strip() for p in parts if p.strip()]


def _assign_bold(sentences: list[str], spans: list[str]) -> list[tuple[str, bool, list[str]]]:
    """Return (sentence, pattern, speak) pairs, assigning each bold span once."""
    used: set[int] = set()
    out: list[tuple[str, bool, list[str]]] = []
    for sentence in sentences:
        hits: list[str] = []
        for idx, span in enumerate(spans):
            if idx in used or not span:
                continue
            if span in sentence:
                hits.append(span)
                used.add(idx)
        if hits:
            out.append((sentence, True, hits))
        else:
            out.append((sentence, False, [sentence]))
    return out


def _speakable(speak: list[str]) -> dict[str, list[str]]:
    return {"speak": speak}


def slugify(text: str) -> str:
    text = text.translate(_POLISH_TRANSLIT).lower()
    text = re.sub(r"[^a-z0-9]+", "-", text)
    return text.strip("-")


def _first_int(text: str) -> int | None:
    m = re.search(r"\d+", text)
    return int(m.group()) if m else None


# --------------------------------------------------------------------------- #
# Header
# --------------------------------------------------------------------------- #


def _parse_new_words(value: str, warnings: list[dict[str, Any]]) -> list[dict[str, Any]]:
    words: list[dict[str, Any]] = []
    for raw in value.split(";"):
        entry = raw.strip()
        if not entry:
            continue
        # gloss = text after the last dash (em/en/ASCII double-hyphen)
        dash_positions = [entry.rfind(d) for d in (EM, "\u2013", " -- ")]
        dash = max(dash_positions)
        if dash == -1:
            left, gloss = entry, ""
            _warn(warnings, "new_word_no_gloss", f"new-word entry without a gloss: {entry!r}")
        else:
            left, gloss = entry[:dash], entry[dash:].lstrip(" \u2013\u2014-")
        gloss = strip_emphasis(gloss).strip()

        review = False
        if re.search(r"\(\s*review\s*\)\s*$", gloss, re.IGNORECASE):
            review = True
            gloss = re.sub(r"\s*\(\s*review\s*\)\s*$", "", gloss, flags=re.IGNORECASE).strip()

        gender = None
        gm = re.search(r"\(([mfn])\)", left)
        if gm:
            gender = gm.group(1)
            left = left[: gm.start()] + left[gm.end() :]

        surface = None
        if ARROW in left:
            lemma_part, surface_part = left.split(ARROW, 1)
            surface = strip_emphasis(surface_part).strip() or None
            left = lemma_part

        lemma = strip_emphasis(left).strip()
        if not lemma:
            _warn(warnings, "new_word_no_lemma", f"new-word entry without a lemma: {entry!r}")
            continue
        item: dict[str, Any] = {"lemma": lemma, "gloss": gloss}
        if review:
            item["review"] = True
        if surface:
            item["surface"] = surface
        if gender:
            item["gender"] = gender
        words.append(item)
    return words


def _parse_recycle(value: str) -> list[str]:
    # Only the first ';' segment is the list; later segments are teacher notes.
    first = value.split(";", 1)[0]
    items: list[str] = []
    for raw in first.split(","):
        item = strip_emphasis(raw).strip()
        if not item:
            continue
        if item.lower() in {"none", "brak"}:
            continue
        items.append(item)
    return items


def _parse_header(lines: list[str], warnings: list[dict[str, Any]]) -> dict[str, Any]:
    if not lines:
        raise ParseError("empty lesson file")
    title_m = re.match(r"^#\s*Lesson\s+(\d+)\s*[\u2014\u2013-]\s*(.+)$", lines[0].strip())
    if not title_m:
        raise ParseError(f"first line is not a lesson title: {lines[0]!r}")
    number = int(title_m.group(1))
    title = strip_emphasis(title_m.group(2)).strip()

    fields: dict[str, str] = {}
    for line in lines[1:]:
        m = BOLD_LABEL_RE.match(line.strip())
        if m:
            fields[m.group(1).strip()] = m.group(2).strip()

    def field(key: str) -> str:
        return fields.get(key, "")

    level_raw = field("Level")
    lm = re.search(r"(A1\+|A0|A1|A2|B1)(?![A-Za-z0-9+])", level_raw)
    if not lm:
        raise ParseError(f"missing or unrecognised **Level:** line: {level_raw!r}")
    level = lm.group(1)

    time_value = _first_int(field("Time"))
    if time_value is None:
        raise ParseError("missing **Time:** line")

    block: int | None = None
    block_raw = field("Block")
    if block_raw:
        bm = _first_int(block_raw)
        if bm is None or not (1 <= bm <= 8):
            raise ParseError(f"invalid **Block:** value: {block_raw!r}")
        block = bm
    else:
        block = min(LEVEL_BLOCKS[level])
        _warn(
            warnings,
            "block_missing",
            "no **Block:** line; fell back to the level->block mapping",
            level=level,
            block=block,
        )

    if block not in LEVEL_BLOCKS[level]:
        _warn(
            warnings,
            "level_block_mismatch",
            f"block {block} is not in level {level}'s allowed blocks {LEVEL_BLOCKS[level]}",
            level=level,
            block=block,
        )

    gj_raw = field("Grammar job (one)")
    if not gj_raw:
        raise ParseError("missing **Grammar job (one):** line")
    if EM in gj_raw:
        pattern_raw, name_raw = gj_raw.split(EM, 1)
    else:
        pattern_raw, name_raw = "", gj_raw
        _warn(warnings, "grammar_job_unparsed", "grammar job has no em-dash separator")
    pattern = strip_emphasis(pattern_raw).strip()
    name = strip_emphasis(name_raw).strip()

    # `case`: last case name to appear wins (lsn2: accusative ... genitive -> GEN).
    blob = f"{pattern} {name}".lower()
    case = None
    case_pos = -1
    for keyword, code in CASE_KEYWORDS:
        pos = blob.rfind(keyword)
        if pos > case_pos:
            case_pos = pos
            case = code

    grammar_job: dict[str, Any] = {
        "id": "gram." + (slugify(name) or slugify(pattern) or "job"),
        "pattern": pattern,
        "name": name,
    }
    if case:
        grammar_job["case"] = case

    new_words = _parse_new_words(field("New words (max 8)"), warnings)
    if not new_words:
        raise ParseError("missing **New words (max 8):** line")

    lo, hi = LEVEL_WORD_BAND[level]
    if len(new_words) < lo or len(new_words) > hi:
        _warn(
            warnings,
            "new_words_band",
            f"{len(new_words)} new words is outside the {level} band {lo}-{hi}",
            level=level,
            count=len(new_words),
            band=[lo, hi],
        )

    return {
        "number": number,
        "title": title,
        "level": level,
        "block": block,
        "timeMinutes": time_value,
        "grammarJob": grammar_job,
        "newWords": new_words,
        "recycle": _parse_recycle(field("Recycle")),
    }


# --------------------------------------------------------------------------- #
# Sections
# --------------------------------------------------------------------------- #


def _split_sections(lines: list[str]) -> dict[int, list[str]]:
    sections: dict[int, list[str]] = {}
    current: int | None = None
    for line in lines:
        m = HEADING_RE.match(line)
        if m:
            current = int(m.group(1))
            sections[current] = []
            continue
        if current is not None:
            sections[current].append(line)
    return sections


def _join_bullets(lines: list[str]) -> list[str]:
    bullets: list[str] = []
    current: str | None = None
    for line in lines:
        stripped = line.strip()
        if not stripped:
            continue
        if stripped.startswith("-"):
            if current is not None:
                bullets.append(current)
            current = stripped.lstrip("-").strip()
        elif current is not None:
            current += " " + stripped
        else:
            current = stripped
    if current is not None:
        bullets.append(current)
    return bullets


def _parse_teacher(lines: list[str], warnings: list[dict[str, Any]]) -> dict[str, Any]:
    scene = ""
    do_not: list[str] = []
    pronunciation: list[dict[str, str]] = []
    notes: list[str] = []
    error_candidates: list[tuple[int, str]] = []  # (priority, text)

    for bullet in _join_bullets(lines):
        low = bullet.lower()
        if "pronunciation" in low:
            pronunciation = _parse_pronunciation(bullet, warnings)
            continue
        if "do not" in low:
            # Keep "do not" sentences; route any other sentence in the same bullet
            # (e.g. "If she asks the price…") to notes instead of silently dropping it.
            for sent in split_sentences(bullet):
                if "do not" in sent.lower():
                    do_not.append(strip_emphasis(sent))
                else:
                    notes.append(strip_emphasis(sent))
            continue
        if "recast" in low:
            error_candidates.append((0, strip_emphasis(bullet)))
            continue
        if "never" in low:
            error_candidates.append((1, strip_emphasis(bullet)))
            continue
        if "may say" in low or "slip" in low or "error" in low:
            error_candidates.append((2, strip_emphasis(bullet)))
            continue
        if not scene:
            scene = strip_emphasis(bullet)
            continue
        text = strip_emphasis(bullet)
        if text:
            notes.append(text)
        else:
            _warn(
                warnings,
                "teacher_note_unroutable",
                "teacher bullet could not be classified and could not be routed to notes",
            )

    error_note = ""
    if error_candidates:
        error_candidates.sort(key=lambda item: item[0])
        error_note = error_candidates[0][1]
    else:
        _warn(
            warnings, "error_note_missing", "no English-speaker error note found in teacher notes"
        )

    if not pronunciation:
        _warn(warnings, "pronunciation_missing", "no pronunciation line found in teacher notes")

    teacher: dict[str, Any] = {
        "scene": scene or (strip_emphasis(lines[0]) if lines else ""),
        "pronunciation": pronunciation,
        "errorNote": error_note,
    }
    if do_not:
        teacher["doNot"] = do_not
    if notes:
        teacher["notes"] = notes
    return teacher


def _parse_pronunciation(bullet: str, warnings: list[dict[str, Any]]) -> list[dict[str, str]]:
    body = re.sub(r"(?i)pronunciation[^:]*:", "", strip_emphasis(bullet), count=1)
    # Drop the trailing "Stress on..." guidance.
    body = re.split(r"(?i)\bstress\b", body)[0]
    result: list[dict[str, str]] = []
    for chunk in body.split(";"):
        chunk = chunk.strip()
        if APPROX not in chunk:
            continue
        word_part, resp_part = chunk.split(APPROX, 1)
        word = word_part.strip(" ,.")
        respelling = re.split(r"\.\s", resp_part.strip())[0].strip(" ,.")
        if word and respelling:
            result.append({"word": word, "respelling": respelling})
    if len(result) > 2:
        _warn(
            warnings,
            "pronunciation_over_limit",
            f"{len(result)} pronunciation items; schema allows at most 2",
            count=len(result),
        )
        result = result[:2]
    return result


def _parse_warm_up(lines: list[str], warnings: list[dict[str, Any]]) -> list[dict[str, Any]]:
    items: list[dict[str, Any]] = []
    for line in lines:
        m = NUMBERED_RE.match(line)
        if not m:
            continue
        text = strip_emphasis(m.group(2))
        text, gloss = split_gloss(text)
        cue: str | None = None
        cm = re.search(r"\s*\(([^)]*)\)\s*$", text)
        if cm:
            cue = cm.group(1).strip() or None
            text = text[: cm.start()].strip()
        if text:
            item: dict[str, Any] = {"pl": text}
            if gloss:
                item["gloss"] = gloss
            if cue:
                item["cue"] = cue
            items.append(item)
    return items


def _parse_story_and_talk(
    lines: list[str], warnings: list[dict[str, Any]]
) -> tuple[list[dict[str, Any]], list[dict[str, Any]], list[dict[str, Any]], str]:
    subs: dict[str, list[str]] = {}
    order: list[str] = []
    current = "intro"
    for line in lines:
        m = SECTION3_RE.match(line)
        if m:
            current = m.group(1).strip().lower()
            subs.setdefault(current, [])
            order.append(current)
            continue
        subs.setdefault(current, []).append(line)
        if current == "talk" and line.strip().startswith("Gloss:"):
            # everything from Gloss onward is no longer talk
            subs[current].pop()
            subs.setdefault("gloss", []).append(line)
            current = "gloss"

    # Story
    sentences: list[dict[str, Any]] = []
    for raw_line in subs.get("story", []):
        line = raw_line.strip()
        if not line:
            continue
        body, gloss = split_gloss(line)
        spans = BOLD_RE.findall(body)
        plain = strip_emphasis(body)
        # Authored gloss lines carry exactly one sentence; un-glossed legacy
        # lines may carry several and are split as before.
        pieces = [plain] if gloss else split_sentences(plain)
        for piece, pattern, speak in _assign_bold(pieces, spans):
            sentence: dict[str, Any] = {
                "pl": piece,
                "pattern": pattern,
                "speakable": _speakable(speak),
            }
            if gloss:
                sentence["en"] = gloss
            sentences.append(sentence)

    # Circle
    circle: list[dict[str, Any]] = []
    for line in subs.get("circle", []):
        m = NUMBERED_RE.match(line)
        if not m:
            continue
        text = strip_emphasis(m.group(2))
        am = re.search(r"\(([^)]*)\)\s*$", text)
        if not am:
            _warn(warnings, "circle_answer_missing", f"circle item without (yes/no): {text!r}")
            answer = False
        else:
            marker = am.group(1).strip().lower()
            answer = marker in {"tak", "yes", "true", "y"}
            text = text[: am.start()].strip()
        text, gloss = split_gloss(text)
        circle_item: dict[str, Any] = {"pl": text, "answer": answer}
        if gloss:
            circle_item["gloss"] = gloss
        circle.append(circle_item)

    # Talk
    talk: list[dict[str, Any]] = []
    for line in subs.get("talk", []):
        m = TALK_RE.match(line)
        if not m:
            continue
        speaker, body = m.group(1), m.group(2)
        body, gloss = split_gloss(body)
        plain = strip_emphasis(body).strip()
        spans = BOLD_RE.findall(body)
        _, _, speak = _assign_bold([plain], spans)[0]
        line_obj: dict[str, Any] = {
            "speaker": speaker,
            "pl": plain,
            "speakable": _speakable(speak),
        }
        if gloss:
            line_obj["en"] = gloss
        talk.append(line_obj)

    gloss = ""
    for line in subs.get("gloss", []):
        if line.strip().lower().startswith("gloss:"):
            gloss = strip_emphasis(line.split(":", 1)[1]).strip()
            break

    return sentences, circle, talk, gloss


def _parse_grammar(lines: list[str], warnings: list[dict[str, Any]]) -> dict[str, Any]:
    meaning = ""
    form: list[str] = []
    en_to_pl = ""
    examples: list[dict[str, Any]] = []
    in_examples = False
    pending_label: str | None = None
    pending_value = ""

    def flush() -> None:
        nonlocal pending_label, pending_value
        if pending_label is None:
            return
        label, value = pending_label, pending_value.strip()
        nonlocal meaning, en_to_pl
        if label.lower() == "meaning":
            meaning = strip_emphasis(value)
        elif "EN" in label and "PL" in label:
            en_to_pl = strip_emphasis(value)
        elif label.lower().startswith("form"):
            sub = label[len("Form") :].lstrip(" \u2014\u2013-:").strip()
            entry = f"{sub}: {value}" if sub else value
            form.append(strip_emphasis(entry))
        else:
            form.append(strip_emphasis(f"{label}: {value}"))
        pending_label, pending_value = None, ""

    for line in lines:
        stripped = line.strip()
        if not stripped:
            continue
        m = BOLD_LABEL_RE.match(stripped)
        if m:
            flush()
            label = m.group(1).strip()
            if label.lower().startswith("her example"):
                in_examples = True
                continue
            in_examples = False
            pending_label, pending_value = label, m.group(2)
            continue
        nm = NUMBERED_RE.match(stripped)
        if in_examples and nm:
            raw = nm.group(2)
            # Optional trailing gloss: `*pl sentence* — English gloss` (em/en dash or ` -- `).
            split = max(raw.rfind(d) for d in (EM, "\u2013", " -- "))
            gloss = None
            if split != -1:
                gloss = strip_emphasis(raw[split:].lstrip(" \u2013\u2014-")).strip() or None
                raw = raw[:split]
            plain = strip_emphasis(raw).strip()
            spans = BOLD_RE.findall(raw)
            _, _, speak = _assign_bold([plain], spans)[0]
            # NOTE: grammar examples have no `pattern` field in the schema; bold
            # capture is preserved through `speakable` alone.
            example: dict[str, Any] = {"pl": plain, "speakable": _speakable(speak)}
            if gloss:
                example["gloss"] = gloss
            examples.append(example)
            continue
        if pending_label is not None:
            pending_value += " " + stripped
    flush()

    return {"meaning": meaning, "form": form, "enToPl": en_to_pl, "examples": examples}


def _gap_answer_leaks(prompt: str, answer: str) -> bool:
    """True when a ``gap`` prompt spells out one of its expected answers.

    Mirrors the atomic-card validator's cloze-answer leak check, adapted for
    practice gaps: a multi-blank answer is split on the reserved `` / `` delimiter
    and each part is checked. A single-character answer (e.g. ``i``) is skipped —
    a substring check on one letter matches nearly any prompt — so the warning
    only fires for answers of two or more characters.
    """
    for part in (answer or "").split(" / "):
        part = part.strip()
        if len(part) > 1 and part in prompt:
            return True
    return False


def _parse_practice(lines: list[str], warnings: list[dict[str, Any]]) -> list[dict[str, Any]]:
    prompts: list[str] = []
    key_text = ""
    for line in lines:
        stripped = line.strip()
        km = BOLD_LABEL_RE.match(stripped)
        if km and km.group(1).strip().lower() == "key":
            key_text = km.group(2).strip()
            continue
        nm = NUMBERED_RE.match(line)
        if nm:
            prompts.append((int(nm.group(1)), strip_emphasis(nm.group(2)).strip()))

    answers = _parse_key(key_text)

    items: list[dict[str, Any]] = []
    for idx, (_, prompt) in enumerate(prompts, start=1):
        low = prompt.lower()
        options = None
        if low.startswith("put in order"):
            # order: the ` / `-separated token list is authored in canonical order;
            # options carry that order, answer is the human-readable sequence.
            instruction, _, body = prompt.partition(":")
            tokens = [o.strip() for o in body.split(" / ") if o.strip()]
            options = tokens
            if len(tokens) < 2:
                _warn(
                    warnings,
                    "order_few_tokens",
                    f"practice item {idx}: 'Put in order' needs at least 2 tokens",
                    index=idx,
                    count=len(tokens),
                )
            final_answer: str | None = " → ".join(tokens)
            prompt = instruction.strip() + "."
            item_type = "order"
        else:
            answer = answers.get(idx)
            if answer is None:
                _warn(warnings, "practice_key_mismatch", f"no key answer for practice item {idx}")
                answer = ""
            if bool(re.fullmatch(r"\(.*\)", answer.strip())):
                item_type = "open"
                final_answer = None
            else:
                final_answer = answer
                if low.startswith("choose"):
                    item_type = "choose"
                    body = prompt[len("Choose:") :].strip()
                    options = [strip_emphasis(o).strip() for o in body.split(" / ")]
                    options = [o for o in options if o]
                elif low.startswith("fix"):
                    item_type = "fix"
                elif "___" in prompt:
                    item_type = "gap"
                else:
                    item_type = "gap"
                    _warn(
                        warnings,
                        "practice_type_defaulted",
                        f"practice item {idx} has no type prefix and no gap; defaulted to 'gap'",
                    )
        item = {
            "type": item_type,
            "prompt": prompt,
            "answer": final_answer,
            "open": item_type == "open",
        }
        if options is not None:
            item["options"] = options
        if item_type == "gap" and final_answer and _gap_answer_leaks(prompt, final_answer):
            _warn(
                warnings,
                "practice_prompt_leaks_answer",
                f"practice item {idx}: the learner-visible prompt spells its own answer",
                index=idx,
                answer=final_answer,
            )
        items.append(item)
    return items


def _parse_key(key_text: str) -> dict[int, str]:
    answers: dict[int, str] = {}
    if not key_text:
        return answers
    parts = re.split(r"\s(?=\d{1,3}\s)", key_text.strip())
    for part in parts:
        m = re.match(r"(\d{1,3})\s+(.*)", part.strip())
        if not m:
            continue
        answers[int(m.group(1))] = m.group(2).strip()
    return answers


def _parse_speak(lines: list[str], warnings: list[dict[str, Any]]) -> list[dict[str, Any]]:
    out: list[dict[str, Any]] = []
    for line in lines:
        m = NUMBERED_RE.match(line)
        if not m:
            continue
        raw = strip_emphasis(m.group(2)).strip()
        if not raw:
            continue
        raw, gloss = split_gloss(raw)
        text = raw
        model: str | None = None
        if ARROW in raw:
            text, model = raw.split(ARROW, 1)
            text = text.strip()
            model = model.strip() or None
            if model and "___" in model:
                _warn(
                    warnings,
                    "speak_model_has_blank",
                    f"speak model must be a filled-in sentence (no '___'): {model!r}",
                )
        speak_item: dict[str, Any] = {"text": text, "model": model}
        if gloss:
            speak_item["gloss"] = gloss
        out.append(speak_item)
    return out


def _parse_close(lines: list[str], warnings: list[dict[str, Any]]) -> dict[str, str]:
    rule = ""
    homework = ""
    for bullet in _join_bullets(lines):
        low = bullet.lower()
        if "rule in english" in low:
            value = re.sub(r"(?i)^rule in english\s*:\s*", "", bullet).strip()
            rule = strip_quotes(strip_emphasis(value))
        elif "homework" in low:
            value = re.sub(r"(?i)^homework\s*:\s*", "", bullet).strip()
            homework = strip_quotes(strip_emphasis(value))
    if not rule:
        _warn(warnings, "close_rule_missing", "no English rule found in the close section")
    if not homework:
        _warn(warnings, "close_homework_missing", "no homework found in the close section")
    return {"ruleEn": rule, "homework": homework}


# --------------------------------------------------------------------------- #
# Public entry point
# --------------------------------------------------------------------------- #


def parse_lesson(markdown: str, lesson_key: str) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    """Parse one Markdown card into a lesson dict plus a list of warnings."""
    warnings: list[dict[str, Any]] = []
    lines = markdown.splitlines()
    first_section = next((i for i, ln in enumerate(lines) if HEADING_RE.match(ln)), len(lines))
    header = _parse_header(lines[:first_section], warnings)
    sections = _split_sections(lines)

    story, circle, talk, gloss = _parse_story_and_talk(sections.get(2, []), warnings)
    grammar = _parse_grammar(sections.get(3, []), warnings)
    practice = _parse_practice(sections.get(4, []), warnings)

    if header["number"] != _first_int(lesson_key):
        _warn(
            warnings,
            "number_lessonkey_mismatch",
            f"title number {header['number']} does not match lesson key {lesson_key!r}",
            number=header["number"],
            lessonKey=lesson_key,
        )

    time_minutes = header["timeMinutes"]
    if time_minutes > SOFT_TIME_MAX:
        _warn(
            warnings,
            "time_over_target",
            f"{time_minutes} min exceeds the 15-20 min pedagogical target (hard cap 30)",
            timeMinutes=time_minutes,
        )
    if len(story) > SOFT_STORY_MAX:
        _warn(
            warnings,
            "story_count_soft",
            f"{len(story)} story sentences exceeds the 5-7 pedagogical target",
            count=len(story),
        )
    if len(talk) > SOFT_TALK_MAX:
        _warn(
            warnings,
            "talk_count_soft",
            f"{len(talk)} talk lines exceeds the 4-6 pedagogical target",
            count=len(talk),
        )

    lesson: dict[str, Any] = {
        "schemaVersion": 1,
        "lessonKey": lesson_key,
        "number": header["number"],
        "title": header["title"],
        "level": header["level"],
        "block": header["block"],
        "cefrBlock": BLOCK_CEFR.get(header["block"], ""),
        "timeMinutes": time_minutes,
        "grammarJob": header["grammarJob"],
        "newWords": header["newWords"],
        "recycle": header["recycle"],
        "teacher": _parse_teacher(sections.get(0, []), warnings),
        "warmUp": _parse_warm_up(sections.get(1, []), warnings),
        "story": {"sentences": story},
        "circle": circle,
        "talk": talk,
        "gloss": gloss,
        "grammar": grammar,
        "practice": practice,
        "speak": _parse_speak(sections.get(5, []), warnings),
        "close": _parse_close(sections.get(6, []), warnings),
    }
    return lesson, warnings


def load_lesson(path: str | Path) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    path = Path(path)
    markdown = path.read_text(encoding="utf-8")
    return parse_lesson(markdown, path.stem)
