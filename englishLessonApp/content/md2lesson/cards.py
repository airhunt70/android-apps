"""Offline SRS card derivation + atomic-card validator (SPEC "Card derivation")."""

from __future__ import annotations

import hashlib
import re
from typing import Any

CARD_TYPES = ("recognition", "production", "sentence-cloze", "audio-first")
BLANK = "___"

# Function words (pronouns, prepositions, conjunctions, particles, copulas) and
# measure/currency units. A cloze whose remaining words are *all* of these has no
# lexical context to disambiguate the blank, so it is reported as guessable.
FUNCTION_WORDS = {
    "a",
    "ale",
    "albo",
    "ani",
    "bardzo",
    "bez",
    "bo",
    "by",
    "być",
    "byl",
    "była",
    "było",
    "byli",
    "były",
    "będzie",
    "będą",
    "ci",
    "cię",
    "co",
    "coś",
    "czy",
    "dla",
    "do",
    "gdy",
    "go",
    "i",
    "ich",
    "ile",
    "im",
    "ja",
    "jak",
    "jeden",
    "jest",
    "jesteś",
    "jesteśmy",
    "jesteście",
    "jeszcze",
    "jego",
    "jej",
    "już",
    "ktoś",
    "ku",
    "lub",
    "lecz",
    "mi",
    "mną",
    "mnie",
    "mu",
    "my",
    "na",
    "nad",
    "nam",
    "nas",
    "nasz",
    "nie",
    "nic",
    "nim",
    "niż",
    "no",
    "o",
    "obok",
    "od",
    "on",
    "ona",
    "one",
    "oni",
    "ono",
    "oraz",
    "po",
    "pod",
    "ponieważ",
    "przed",
    "przez",
    "przy",
    "są",
    "się",
    "siebie",
    "swój",
    "tak",
    "tam",
    "te",
    "tego",
    "ten",
    "teraz",
    "to",
    "tu",
    "ty",
    "też",
    "także",
    "tylko",
    "u",
    "w",
    "was",
    "wasz",
    "we",
    "więc",
    "wśród",
    "wy",
    "z",
    "za",
    "ze",
    "że",
    "żeby",
}

MEASURE_WORDS = {
    "złoty",
    "złote",
    "złotych",
    "grosz",
    "grosze",
    "groszy",
    "kilo",
    "pół",
    "gram",
    "gramy",
    "litr",
    "litry",
    "metr",
    "metry",
}

# English function words (target language of this app). Kept alongside the Polish list so the
# shared validator stays conservative for both corpora.
FUNCTION_WORDS.update(
    {
        "am",
        "an",
        "and",
        "are",
        "as",
        "at",
        "be",
        "been",
        "but",
        "by",
        "can",
        "could",
        "did",
        "do",
        "does",
        "for",
        "from",
        "had",
        "has",
        "have",
        "he",
        "her",
        "here",
        "him",
        "his",
        "how",
        "i",
        "if",
        "in",
        "is",
        "it",
        "its",
        "me",
        "my",
        "no",
        "not",
        "of",
        "on",
        "or",
        "our",
        "she",
        "so",
        "than",
        "that",
        "the",
        "their",
        "them",
        "then",
        "there",
        "these",
        "they",
        "this",
        "those",
        "to",
        "too",
        "us",
        "was",
        "we",
        "were",
        "what",
        "when",
        "where",
        "which",
        "who",
        "will",
        "with",
        "would",
        "yes",
        "you",
        "your",
    }
)

MEASURE_WORDS.update(
    {"pound", "pounds", "euro", "euros", "dollar", "dollars", "kilo", "kilos", "litre", "litres"}
)

_WORD_RE = re.compile(r"[\w]+", re.UNICODE)


def _is_guessable_cloze(prompt: str) -> bool:
    """True when removing the blank leaves no lexical content word.

    Speaker labels, pronouns, particles and measure/currency units do not
    constrain the answer, so a sentence of only those is a guessable cloze
    (e.g. ``On: ___ złotych.``). Conservative: warnings only.
    """
    context = prompt.replace(BLANK, " ")
    tokens = _WORD_RE.findall(context.lower())
    if not tokens:
        return True
    content = [t for t in tokens if t not in FUNCTION_WORDS and t not in MEASURE_WORDS]
    return not content


def normalize(text: str) -> str:
    """Normalization for stable ids: trim, collapse whitespace, lowercase.

    Polish diacritics are preserved (they are content).
    """
    return " ".join(text.strip().split()).lower()


def stable_id(text: str) -> str:
    return hashlib.sha1(normalize(text).encode("utf-8")).hexdigest()


def _target_forms(word: dict[str, Any]) -> list[str]:
    raw = word.get("surface") or word.get("lemma", "")
    if " / " in raw:
        return [part.strip() for part in raw.split(" / ") if part.strip()]
    return [raw] if raw else []


def _contains_form(sentence: str, form: str) -> re.Match[str] | None:
    if not form:
        return None
    return re.search(r"(?<!\w)" + re.escape(form) + r"(?!\w)", sentence, re.IGNORECASE)


def _card(card_type: str, prompt: str, answer: str, source_id: str, **extra: Any) -> dict[str, Any]:
    card: dict[str, Any] = {
        "type": card_type,
        "prompt": prompt,
        "answer": answer,
        "sourceId": source_id,
    }
    card.update(extra)
    return card


def _has_context(sentence: str, match: re.Match[str]) -> bool:
    """True when a cloze sentence has word(s) left besides the blanked span."""
    remainder = sentence[: match.start()] + sentence[match.end() :]
    return re.search(r"\w", remainder) is not None


def derive_cards(lesson: dict[str, Any], warnings: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Derive the SPEC's source -> card mapping for one lesson.

    ``practice`` is intentionally not a source.  The optional authored
    ``cards`` array, when present, wins outright (SPEC decision #9).
    """
    if lesson.get("cards"):
        return list(lesson["cards"])

    cards: list[dict[str, Any]] = []

    # newWords[] -> recognition (PL->EN) + production (EN->PL), one pair per word.
    # `(review)` entries are recycled vocabulary: no new cards are derived for them.
    for word in lesson.get("newWords", []):
        if word.get("review"):
            continue
        sid = stable_id(word["lemma"])
        cards.append(_card("recognition", word["lemma"], word.get("gloss", ""), sid))
        cards.append(
            _card("production", word.get("gloss", ""), word.get("surface") or word["lemma"], sid)
        )

    # grammar.examples[] -> recognition; production only for a single canonical form
    skipped_no_gloss = 0
    for example in lesson.get("grammar", {}).get("examples", []):
        gloss = example.get("gloss", "")
        sid = stable_id(example["pl"])
        if not gloss:
            skipped_no_gloss += 1
            continue
        cards.append(_card("recognition", example["pl"], gloss, sid))
        speak = example.get("speakable", {}).get("speak")
        is_pattern = bool(speak) and speak != [example["pl"]]
        if is_pattern and len(speak) == 1:
            cards.append(_card("production", gloss, speak[0], sid))
    if skipped_no_gloss:
        warnings.append(
            {
                "code": "card_skipped_missing_gloss",
                "message": (
                    f"{skipped_no_gloss} grammar example(s) have no English gloss; "
                    "no recognition cards derived for them"
                ),
                "detail": {"count": skipped_no_gloss},
            }
        )

    # story.sentences[] + talk[].pl -> sentence-cloze (<= 1 per word, 1 per sentence)
    candidates: list[dict[str, str]] = []
    for sentence in lesson.get("story", {}).get("sentences", []):
        candidates.append({"text": sentence["pl"], "source": "story"})
    for line in lesson.get("talk", []):
        candidates.append({"text": line["pl"], "source": "talk"})

    used_candidates: set[int] = set()
    for word in lesson.get("newWords", []):
        if word.get("review"):
            continue
        for form in _target_forms(word):
            match_index = None
            match = None
            for idx, candidate in enumerate(candidates):
                if idx in used_candidates:
                    continue
                found = _contains_form(candidate["text"], form)
                if found and _has_context(candidate["text"], found):
                    match_index, match = idx, found
                    break
            if match_index is None or match is None:
                continue
            used_candidates.add(match_index)
            sentence = candidates[match_index]["text"]
            cloze = sentence[: match.start()] + BLANK + sentence[match.end() :]
            cards.append(_card("sentence-cloze", cloze, match.group(0), stable_id(sentence)))
            break

    # talk[] dialogue lines -> audio-first (in addition to any cloze)
    for line in lesson.get("talk", []):
        cards.append(
            _card("audio-first", "", line["pl"], stable_id(line["pl"]), audioText=line["pl"])
        )

    return cards


def validate_cards(cards: list[dict[str, Any]]) -> tuple[list[str], list[dict[str, Any]]]:
    """Atomic-card validation.

    Returns ``(errors, warnings)``.  Errors are objective rule violations that
    would collide on ``cardKey`` or break the app; warnings flag degenerate but
    legal cards (e.g. a cognate whose PL and EN sides coincide).
    """
    errors: list[str] = []
    warnings: list[dict[str, Any]] = []
    seen: set[tuple[str, str]] = set()
    for card in cards:
        card_type = card.get("type", "")
        source_id = card.get("sourceId", "")
        key = (card_type, source_id)
        if key in seen:
            errors.append(f"duplicate card key (type, stableId)={key}")
        seen.add(key)

        if card_type not in CARD_TYPES:
            errors.append(f"unknown card type {card_type!r}")
        prompt = card.get("prompt", "")
        answer = card.get("answer", "")
        if card_type == "sentence-cloze":
            if prompt.count(BLANK) != 1:
                errors.append(f"card {key}: sentence-cloze must have exactly one blank")
            if answer and answer in prompt:
                errors.append(f"card {key}: cloze answer leaks into its prompt")
            if prompt.count(BLANK) == 1 and _is_guessable_cloze(prompt):
                warnings.append(
                    {
                        "code": "cloze_guessable",
                        "message": (
                            f"card {key}: the blank is the only content word left in the "
                            "sentence; the answer is likely guessable"
                        ),
                    }
                )
        elif card_type in ("recognition", "production"):
            if not prompt:
                errors.append(f"card {key}: empty prompt")
            if not answer:
                errors.append(f"card {key}: empty answer")
        elif card_type == "audio-first":
            if not card.get("audioText"):
                errors.append(f"card {key}: audio-first without audioText")
            if answer == "":
                errors.append(f"card {key}: audio-first without answer text")
        if prompt and answer and normalize(prompt) == normalize(answer):
            warnings.append(
                {
                    "code": "card_prompt_equals_answer",
                    "message": f"card {key}: prompt and answer are identical (cognate or authoring gap)",
                }
            )
    return errors, warnings
