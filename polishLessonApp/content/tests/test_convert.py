"""Markdown -> JSON field mapping, mechanics, and expected warnings."""

from conftest import codes

from md2lesson.parser import _parse_speak, parse_lesson
from md2lesson.pipeline import convert_markdown


def test_lsn1_header_fields(lsn1):
    lesson = lsn1.lesson
    assert lesson["schemaVersion"] == 1
    assert lesson["lessonKey"] == "lsn1"
    assert lesson["number"] == 1
    assert lesson["title"] == "Poproszę chleb i mleko"
    assert lesson["level"] == "A1+"
    assert lesson["block"] == 3
    assert lesson["cefrBlock"] == "A1.3"
    assert lesson["timeMinutes"] == 15  # lower bound of "15-20 min"
    assert lesson["grammarJob"].get("case") is None  # lsn1's job names no case


def test_lsn2_header_fields(lsn2):
    lesson = lsn2.lesson
    assert lesson["lessonKey"] == "lsn2"
    assert lesson["number"] == 2
    assert lesson["level"] == "A2"
    assert lesson["block"] == 4  # pinned legacy block via level fallback
    assert lesson["cefrBlock"] == "A2.1"
    assert lesson["timeMinutes"] == 30  # "30 min"
    assert lesson["grammarJob"]["case"] == "GEN"  # accusative ... genitive -> last


def test_new_words_mechanics(lsn1):
    words = {w["lemma"]: w for w in lsn1.lesson["newWords"]}
    assert len(lsn1.lesson["newWords"]) == 8
    assert words["woda"]["surface"] == "wodę"
    assert words["woda"]["gender"] == "f"
    assert words["woda"]["gloss"] == "water"
    assert words["chleb"]["gender"] == "m"
    assert words["chleb"]["gloss"] == "bread"
    assert words["ile to kosztuje"]["gloss"] == "how much is it (chunk)"


def test_recycle_list(lsn1, lsn2):
    assert lsn1.lesson["recycle"] == ["proszę", "dzień dobry", "to wszystko"]
    assert "poproszę" in lsn2.lesson["recycle"]
    assert "pięć złotych" in lsn2.lesson["recycle"]


def test_bold_pattern_capture(lsn1):
    sentences = lsn1.lesson["story"]["sentences"]
    patterned = [s for s in sentences if s["pattern"]]
    assert patterned
    good = next(s for s in sentences if s["pl"] == "Mówi: Poproszę chleb i mleko.")
    assert good["pattern"] is True
    assert good["speakable"]["speak"] == ["Poproszę chleb i mleko"]

    plain = next(s for s in sentences if s["pl"] == "Ona jest w sklepie.")
    assert plain["pattern"] is False
    assert plain["speakable"]["speak"] == ["Ona jest w sklepie."]  # never empty


def test_talk_bold_capture(lsn1):
    line = next(t for t in lsn1.lesson["talk"] if t["speaker"] == "Żona" and "wodę" in t["pl"])
    assert line["speakable"]["speak"] == ["Poproszę jeszcze wodę", "Ile to kosztuje?"]
    assert "pattern" not in line  # talk items have no pattern field in the schema


def test_choose_splits_options(lsn1, lsn2):
    choose1 = next(p for p in lsn1.lesson["practice"] if p["type"] == "choose")
    assert choose1["options"] == ["Poproszę woda", "Poproszę wodę"]
    assert choose1["answer"] == "Poproszę wodę"

    choose2 = next(p for p in lsn2.lesson["practice"] if p["type"] == "choose")
    assert choose2["options"] == ["kilo ser", "kilo sera"]
    assert choose2["answer"] == "kilo sera"

    # options only exist for choose and order cards
    assert all(
        "options" not in p for p in lsn1.lesson["practice"] if p["type"] not in ("choose", "order")
    )


def test_practice_types_and_key_alignment(lsn1, lsn2):
    types1 = [p["type"] for p in lsn1.lesson["practice"]]
    assert types1 == ["gap", "gap", "choose", "fix", "gap", "order"]
    assert [p["answer"] for p in lsn1.lesson["practice"]] == [
        "i",
        "jeszcze",
        "Poproszę wodę",
        "Poproszę chleb i ser",
        "Ile to kosztuje?",
        "poproszę chleb i mleko → ile to kosztuje? → dziękuję",
    ]

    # lsn2 has no "order" item and one open item (key "(her truth)")
    assert [p["type"] for p in lsn2.lesson["practice"]] == [
        "gap",
        "gap",
        "gap",
        "gap",
        "choose",
        "fix",
        "gap",
        "open",
    ]


def test_order_item_emits_options_and_canonical_answer(lsn1):
    order = next(p for p in lsn1.lesson["practice"] if p["type"] == "order")
    assert order["prompt"] == "Put in order."
    assert order["options"] == ["poproszę chleb i mleko", "ile to kosztuje?", "dziękuję"]
    assert order["answer"] == "poproszę chleb i mleko → ile to kosztuje? → dziękuję"
    assert order["open"] is False


def test_speak_items_are_objects_with_text_and_model(lsn1, lsn2):
    speak1 = lsn1.lesson["speak"]
    assert len(speak1) == 5
    assert all(set(item) == {"text", "model"} for item in speak1)
    assert speak1[0] == {
        "text": "Two things from a real shop: Poproszę ___ i ___ .",
        "model": "Poproszę chleb i wodę.",
    }
    assert speak1[1]["model"] is None
    assert speak1[1]["text"] == "Coś jeszcze? (she answers with Poproszę jeszcze…)"

    speak2 = lsn2.lesson["speak"]
    assert len(speak2) == 5
    assert all(isinstance(item, dict) and item["model"] is None for item in speak2)
    assert all(item["text"] for item in speak2)


def test_lsn1_gap_prompts_do_not_spell_the_answer(lsn1):
    # N5: lsn1 #1/#2 used to carry `(i)` / `(jeszcze)` — the literal answer — in the
    # learner-visible prompt. The prompt is now a hint that does not spell the answer. The 1-char
    # answer ("i") cannot be substring-guarded, so assert the specific leaked form is gone; the
    # multi-char answers are covered by test_gap_items_do_not_spell_their_answer_in_the_prompt.
    prompts = {p["answer"]: p["prompt"] for p in lsn1.lesson["practice"] if p["type"] == "gap"}
    assert "(i)" not in prompts["i"]
    assert "jeszcze" not in prompts["jeszcze"]


def test_gap_items_do_not_spell_their_answer_in_the_prompt(lsn1, lsn2):
    # Multi-character answers must never appear verbatim in the learner-visible gap prompt.
    # Single-character answers (e.g. lsn1 #1 "i") cannot be substring-guarded reliably and are
    # checked via the specific leaked form "(i)" in test_lsn1_gap_prompts_do_not_spell_the_answer.
    for lesson in (lsn1.lesson, lsn2.lesson):
        for item in lesson["practice"]:
            if item["type"] != "gap":
                continue
            answer = item["answer"] or ""
            if len(answer) <= 1:
                continue
            assert answer not in item["prompt"], (lesson["lessonKey"], item)


def _practice_only_card(practice_lines, key_line):
    return "\n".join(
        [
            "# Lesson 7 — Test",
            "**Time:** 15 min",
            "**Level:** A1",
            "**Block:** 1",
            "**Grammar job (one):** *x* — job",
            "**New words (max 8):** a — A; b — B; c — C; d — D; e — E; f — F",
            "**Recycle:** none",
            "## 4. Practice",
            *practice_lines,
            key_line,
        ]
    )


def test_practice_prompt_leak_warning_fires_for_a_leaking_gap():
    # Item 1 spells its answer ("sera" appears in "(sera)") -> warning. Item 2's answer is a
    # single character ("i"), which is skipped by the 1-char guard (a substring check on one
    # letter would match nearly any prompt), so it must not warn.
    _, warnings = parse_lesson(
        _practice_only_card(
            [
                "1. *Chciałabym kilo ___ (sera).*",
                "2. *Poproszę chleb ___ mleko. (i).*",
            ],
            "**Key:** 1 sera  2 i",
        ),
        "lsn7",
    )
    leaks = [w for w in warnings if w["code"] == "practice_prompt_leaks_answer"]
    assert len(leaks) == 1
    assert leaks[0]["detail"]["index"] == 1
    assert leaks[0]["detail"]["answer"] == "sera"


def test_practice_prompt_leak_warning_absent_on_current_lessons(lsn1, lsn2):
    assert not any(w["code"] == "practice_prompt_leaks_answer" for w in lsn1.warnings)
    assert not any(w["code"] == "practice_prompt_leaks_answer" for w in lsn2.warnings)


def test_order_few_tokens_warning():
    _, warnings = parse_lesson(
        _practice_only_card(
            ["1. Put in order: *a*"],
            "**Key:** 1 a",
        ),
        "lsn7",
    )
    assert any(w["code"] == "order_few_tokens" for w in warnings)


def test_speak_model_with_blank_warns():
    warnings: list = []
    items = _parse_speak(["1. *Poproszę ___ .* → *Poproszę ___ .*"], warnings)
    assert items == [{"text": "Poproszę ___ .", "model": "Poproszę ___ ."}]
    assert any(w["code"] == "speak_model_has_blank" for w in warnings)


def test_open_ended_detection(lsn2):
    open_item = lsn2.lesson["practice"][7]
    assert open_item["type"] == "open"
    assert open_item["open"] is True
    assert open_item["answer"] is None


def test_grammar_mapping(lsn1, lsn2):
    g1 = lsn1.lesson["grammar"]
    assert g1["meaning"]
    assert len(g1["form"]) == 1
    assert g1["enToPl"]
    assert len(g1["examples"]) == 3

    g2 = lsn2.lesson["grammar"]
    assert len(g2["form"]) == 3  # two Form lines + the Prices chunk
    assert g2["form"][0].startswith("take it as it is (accusative):")
    assert g2["enToPl"]
    # grammar examples have no pattern key (schema forbids it) but speakable fallback
    assert "pattern" not in g2["examples"][0]
    assert g2["examples"][0]["speakable"]["speak"] == [g2["examples"][0]["pl"]]


def test_teacher_notes(lsn1, lsn2):
    t1 = lsn1.lesson["teacher"]
    assert len(t1["pronunciation"]) == 2
    assert t1["pronunciation"][0] == {"word": "poproszę", "respelling": "po-PRO-sheh"}
    assert t1["errorNote"].startswith("woda → wodę")
    assert t1["doNot"]

    t2 = lsn2.lesson["teacher"]
    assert t2["pronunciation"][0]["word"] == "chciałabym"
    assert "never" in t2["errorNote"]


def test_teacher_notes_preserved(lsn1, lsn2):
    # lsn1: the "If she asks the price…" sentence from a do-not bullet is kept.
    assert lsn1.lesson["teacher"]["notes"] == [
        "If she asks the price, you always answer pięć złotych today."
    ]

    notes2 = lsn2.lesson["teacher"]["notes"]
    assert (
        "One job: a thing you take as-is (poproszę wodę) vs a thing you weigh (chciałabym kilo sera)."
        in notes2
    )
    assert (
        "Prices: only the shop rule 2–4 złote / 5+ złotych. You sell at dwa złote, "
        "pięć złotych, or dziesięć złotych. No other amounts today." in notes2
    )
    assert (
        "Shop: ty at home in Speak if you are “husband”; in the role-play you are staff, "
        "she does not need pani on every line." in notes2
    )


def test_warm_up_cues_preserved(lsn1, lsn2):
    cues2 = {item["pl"]: item.get("cue") for item in lsn2.lesson["warmUp"]}
    assert cues2["Ile to kosztuje?"] == "you: Pięć złotych."
    assert cues2["Woda czy wodę?"] == "she should choose wodę after poproszę"
    # lines without a trailing parenthetical carry no cue key
    assert all("cue" not in item for item in lsn1.lesson["warmUp"])


def test_close_mapping(lsn1):
    close = lsn1.lesson["close"]
    assert close["ruleEn"].startswith("Poproszę + thing")
    assert close["homework"] == "Poproszę chleb i mleko. Poproszę jeszcze wodę. Ile to kosztuje?"


def test_expected_warnings_lsn1(lsn1):
    assert lsn1.errors == []
    assert codes(lsn1) == {"block_missing", "story_count_soft", "card_skipped_missing_gloss"}
    story_warning = next(w for w in lsn1.warnings if w["code"] == "story_count_soft")
    assert story_warning["detail"]["count"] == 8


def test_expected_warnings_lsn2(lsn2):
    assert lsn2.errors == []
    assert {
        "block_missing",
        "time_over_target",
        "story_count_soft",
        "talk_count_soft",
        "card_skipped_missing_gloss",
        "card_prompt_equals_answer",
        "cloze_guessable",
    } <= codes(lsn2)
    time_warning = next(w for w in lsn2.warnings if w["code"] == "time_over_target")
    assert time_warning["detail"]["timeMinutes"] == 30


def test_a0_word_band_warning():
    text = "\n".join(
        [
            "# Lesson 7 — Test A0",
            "**Time:** 15 min",
            "**Level:** A0",
            "**Block:** 1",
            "**Grammar job (one):** *x* — sounds",
            "**New words (max 8):** a (m) — A; b (m) — B; c (m) — C; d (m) — D; e (m) — E; f (m) — F; g (m) — G; h (m) — H",
            "**Recycle:** none",
            "## 0. Teacher notes",
            "- Scene: test. Do not over-teach. Pronunciation (30 s): a ≈ ah.",
            "## 1. Warm-up",
            "1. *Tak.*",
            "## 2. Story + talk",
            "### Story",
            "A. B. C. D. E.",
            "### Circle",
            "1. *A?* (tak)",
            "2. *B?* (nie)",
            "3. *C?* (tak)",
            "### Talk",
            "Mąż: *A.*",
            "Żona: *B.*",
            "Mąż: *C.*",
            "Żona: *D.*",
            "Gloss: test.",
            "## 3. Grammar",
            "**Meaning:** m",
            "**Form:** f",
            "**EN → PL:** e",
            "**Her examples:**",
            "1. *A.*",
            "2. *B.*",
            "3. *C.*",
            "## 4. Practice",
            "1. *A ___ (a).*",
            "2. *B ___ (b).*",
            "3. *C ___ (c).*",
            "4. *D ___ (d).*",
            "5. *E ___ (e).*",
            "6. *F ___ (f).*",
            "**Key:** 1 a  2 b  3 c  4 d  5 e  6 f",
            "## 5. Speak",
            "1. *A.*",
            "2. *B.*",
            "3. *C.*",
            "4. *D.*",
            "## 6. Close",
            "- Rule in English: rule",
            "- Homework: hw",
        ]
    )
    conversion = convert_markdown(text, "lsn7")
    assert any(w["code"] == "new_words_band" for w in conversion.warnings)


def test_level_block_mismatch_warning():
    text = [
        "# Lesson 9 — Test",
        "**Time:** 20 min",
        "**Level:** A1",
        "**Block:** 7",
        "**Grammar job (one):** *x* — job",
        "**New words (max 8):** a — A; b — B; c — C; d — D; e — E; f — F",
        "**Recycle:** none",
        "## 0. Teacher notes",
        "- Scene: s. Do not: x. Pronunciation (30 s): a ≈ ah.",
        "## 1. Warm-up",
        "1. *A.*",
        "## 2. Story + talk",
        "### Story",
        "A. B. C. D. E.",
        "### Circle",
        "1. *A?* (tak)",
        "2. *B?* (nie)",
        "3. *C?* (tak)",
        "### Talk",
        "Mąż: *A.*",
        "Żona: *B.*",
        "Mąż: *C.*",
        "Żona: *D.*",
        "Gloss: g.",
        "## 3. Grammar",
        "**Meaning:** m",
        "**Form:** f",
        "**EN → PL:** e",
        "**Her examples:**",
        "1. *A.*",
        "2. *B.*",
        "3. *C.*",
        "## 4. Practice",
        "1. *A ___ (a).*",
        "2. *B ___ (b).*",
        "3. *C ___ (c).*",
        "4. *D ___ (d).*",
        "5. *E ___ (e).*",
        "6. *F ___ (f).*",
        "**Key:** 1 a  2 b  3 c  4 d  5 e  6 f",
        "## 5. Speak",
        "1. *A.*",
        "2. *B.*",
        "3. *C.*",
        "4. *D.*",
        "## 6. Close",
        "- Rule in English: r",
        "- Homework: h",
    ]
    conversion = convert_markdown("\n".join(text), "lsn9")
    assert any(w["code"] == "level_block_mismatch" for w in conversion.warnings)
