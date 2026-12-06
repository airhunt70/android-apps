"""Card derivation (SPEC source -> card table) and the atomic-card validator."""

from md2lesson.cards import (
    derive_cards,
    normalize,
    stable_id,
    validate_cards,
)


def by_type(cards, card_type):
    return [c for c in cards if c["type"] == card_type]


def test_new_words_yield_recognition_production_pairs(lsn2):
    cards = lsn2.lesson["cards"]
    recognition = by_type(cards, "recognition")
    production = by_type(cards, "production")
    vocab_rec = [
        c for c in recognition if c["prompt"] in {w["lemma"] for w in lsn2.lesson["newWords"]}
    ]
    vocab_prod = [c for c in production if c["sourceId"] in {c2["sourceId"] for c2 in vocab_rec}]
    assert len(vocab_rec) == 8
    assert len(vocab_prod) == 8


def test_recognition_production_share_stable_id(lsn2):
    cards = lsn2.lesson["cards"]
    for word in lsn2.lesson["newWords"]:
        sid = stable_id(word["lemma"])
        types = {c["type"] for c in cards if c["sourceId"] == sid}
        assert types == {"recognition", "production"}, word["lemma"]


def test_production_uses_surface_form(lsn1):
    card = next(
        c for c in lsn1.lesson["cards"] if c["type"] == "production" and c["prompt"] == "water"
    )
    assert card["answer"] == "wodę"


def test_practice_is_not_a_card_source(lsn1, lsn2):
    prompts = {p["prompt"] for p in lsn1.lesson["practice"]}
    for card in lsn1.lesson["cards"]:
        assert card["prompt"] not in prompts
    # a practice-only token would not produce a card; sanity check source count
    assert all(c["type"] != "practice" for c in lsn2.lesson["cards"])


def test_sentence_cloze_one_blank_and_target(lsn1):
    cloze = by_type(lsn1.lesson["cards"], "sentence-cloze")
    assert cloze
    for card in cloze:
        assert card["prompt"].count("___") == 1
        assert card["answer"] not in card["prompt"]
        assert card["sourceId"] == stable_id(card["prompt"].replace("___", card["answer"]))
    # at most one cloze per new word (implied by unique sourceId per sentence)
    assert len({c["sourceId"] for c in cloze}) == len(cloze)


def test_audio_first_from_talk(lsn2):
    audio = by_type(lsn2.lesson["cards"], "audio-first")
    talk_lines = [t["pl"] for t in lsn2.lesson["talk"]]
    assert len(audio) == len(talk_lines)
    for card, line in zip(audio, talk_lines):
        assert card["audioText"] == line
        assert card["answer"] == line
        assert card["sourceId"] == stable_id(line)


def test_grammar_example_with_gloss_derives_cards():
    lesson = {
        "newWords": [],
        "story": {"sentences": []},
        "talk": [],
        "grammar": {
            "examples": [
                {
                    "pl": "Chciałabym kilo sera.",
                    "gloss": "I'd like a kilo of cheese.",
                    "pattern": True,
                    "speakable": {"speak": ["Chciałabym kilo sera"]},
                }
            ]
        },
    }
    warnings = []
    cards = derive_cards(lesson, warnings)
    types = {c["type"] for c in cards}
    assert types == {"recognition", "production"}
    assert warnings == []


def test_grammar_example_without_gloss_is_skipped():
    lesson = {
        "newWords": [],
        "story": {"sentences": []},
        "talk": [],
        "grammar": {
            "examples": [{"pl": "Poproszę wodę.", "speakable": {"speak": ["Poproszę wodę."]}}]
        },
    }
    warnings = []
    cards = derive_cards(lesson, warnings)
    assert cards == []
    assert [w["code"] for w in warnings] == ["card_skipped_missing_gloss"]


def test_duplicate_type_stable_id_is_an_error():
    cards = [
        {"type": "recognition", "prompt": "a", "answer": "b", "sourceId": "same"},
        {"type": "recognition", "prompt": "c", "answer": "d", "sourceId": "same"},
    ]
    errors, warnings = validate_cards(cards)
    assert any("duplicate card key" in e for e in errors)


def test_recognition_production_pair_is_exempt():
    cards = [
        {"type": "recognition", "prompt": "a", "answer": "b", "sourceId": "same"},
        {"type": "production", "prompt": "b", "answer": "a", "sourceId": "same"},
    ]
    errors, warnings = validate_cards(cards)
    assert errors == []


def test_atomic_validator_objective_rules():
    bad_cloze = [
        {"type": "sentence-cloze", "prompt": "a ___ b ___ c", "answer": "x", "sourceId": "1"},
        {"type": "sentence-cloze", "prompt": "a ___ b", "answer": "a", "sourceId": "2"},
        {"type": "recognition", "prompt": "", "answer": "y", "sourceId": "3"},
        {"type": "recognition", "prompt": "z", "answer": "", "sourceId": "4"},
        {"type": "audio-first", "prompt": "", "answer": "q", "sourceId": "5"},
    ]
    errors, warnings = validate_cards(bad_cloze)
    joined = "\n".join(errors)
    assert "exactly one blank" in joined
    assert "leaks into its prompt" in joined
    assert "empty prompt" in joined
    assert "empty answer" in joined
    assert "without audioText" in joined


def test_cognate_prompt_equals_answer_is_a_warning():
    cards = [{"type": "recognition", "prompt": "kilo", "answer": "kilo", "sourceId": "x"}]
    errors, warnings = validate_cards(cards)
    assert errors == []
    assert any(w["code"] == "card_prompt_equals_answer" for w in warnings)


def test_guessable_cloze_is_a_warning():
    cards = [
        {
            "type": "sentence-cloze",
            "prompt": "On: ___ złotych.",
            "answer": "dziesięć",
            "sourceId": "x",
        }
    ]
    errors, warnings = validate_cards(cards)
    assert errors == []
    assert any(w["code"] == "cloze_guessable" for w in warnings)


def test_well_scaffolded_cloze_does_not_warn():
    cards = [
        {
            "type": "sentence-cloze",
            "prompt": "Poproszę ___ i mleko.",
            "answer": "chleb",
            "sourceId": "x",
        },
        {
            "type": "sentence-cloze",
            "prompt": "Ona: Poproszę jeszcze ___.",
            "answer": "wodę",
            "sourceId": "y",
        },
    ]
    errors, warnings = validate_cards(cards)
    assert errors == []
    assert not any(w["code"] == "cloze_guessable" for w in warnings)


def test_stable_id_normalization_preserves_diacritics():
    assert normalize("  Poproszę   Wodę  ") == "poproszę wodę"
    assert stable_id("Wodę") == stable_id("  wodę  ")
    assert stable_id("wodę") != stable_id("wode")
    assert len(stable_id("wodę")) == 40


def test_authored_cards_take_precedence():
    authored = [{"type": "recognition", "prompt": "p", "answer": "a", "sourceId": "authored"}]
    lesson = {"cards": authored, "newWords": [{"lemma": "x", "gloss": "y"}]}
    warnings = []
    assert derive_cards(lesson, warnings) == authored


def test_derived_cards_are_unique_per_type_and_stable_id(lsn1, lsn2):
    for conversion in (lsn1, lsn2):
        cards = conversion.lesson["cards"]
        keys = [(c["type"], c["sourceId"]) for c in cards]
        assert len(keys) == len(set(keys))
        errors, _ = validate_cards(cards)
        assert errors == []
