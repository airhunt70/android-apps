# englishLessonApp — content pipeline

Offline, deterministic Markdown → lesson-JSON converter, atomic-card validator, and `.plpack`
assembler for the englishLessonApp (SPEC §Content pipeline, §Lesson JSON schema, §SRS derivation,
§`.plpack`). **No LLM, no network.** This directory is self-contained; it does not import anything
from `backend/` or the Android app.

## Layout

```
content/
├── lesson.schema.json      # authoritative draft-2020-12 schema (extracted from SPEC.md)
├── md2lesson/              # the CLI package
│   ├── parser.py           # Markdown card -> lesson dict (per-section field mapping)
│   ├── cards.py            # SRS card derivation + atomic-card validator
│   ├── schema.py           # schema loading / jsonschema validation
│   ├── pack.py             # manifest + `.plpack` zip assembly + verification
│   ├── pipeline.py         # parse -> derive -> validate
│   └── cli.py              # `md2lesson`
├── lessons/                # the 50 A0 English lesson cards (inputs)
├── out/core.plpack         # produced artifact (all 50 lessons)
└── tests/                  # pytest suite
```

## Environment

`pytest` and `jsonschema` live in a **local venv** at `content/.venv` (never system-wide; PEP 668
on this machine forbids `--break-system-packages`). Recreate it with:

```bash
cd android/polishLessonApp/content
python3 -m venv .venv
.venv/bin/pip install pytest jsonschema
.venv/bin/pip install -e .        # optional: exposes the `md2lesson` console script
```

The CLI also runs without installation via `python -m md2lesson`.

## Commands

```bash
# single lesson -> JSON on stdout; warnings report (JSON) on stderr
.venv/bin/python -m md2lesson --lesson lessons/lsn1.md

# validate only (exit 0 = schema-valid, 1 = hard failure)
.venv/bin/python -m md2lesson --lesson lessons/lsn2.md --check

# convert every lsnN.md in a directory and assemble the pack
.venv/bin/python -m md2lesson --pack lessons --out out/core.plpack

# write the machine-readable warnings report to a file
.venv/bin/python -m md2lesson --pack lessons --out out/core.plpack --warnings-out out/core.warnings.json

# tests
.venv/bin/python -m pytest tests -q
```

Exit code is **non-zero only on hard schema/card failures** (or usage errors). Pedagogical-target
violations are warnings and never fail the build.

## Polish glosses (learner support)

Every learner-facing English line may carry a Polish explanation after the last ` — `:

- Story: one sentence per line, e.g. `Anna is at the door. — Anna jest przy drzwiach.`
- Talk: `Ona: **Hello!** — Cześć!`
- Warm-up: `1. Hello! — Cześć!`
- Circle: gloss goes before the yes/no marker: `1. Does Anna say hello? — Czy Anna mówi cześć? (yes)`
- Speak: `1. Greet me in English. — Przywitaj się ze mną po angielsku.`

The converter strips the gloss from `pl`/`text`, stores it in `en` (story/talk) or `gloss`
(warm-up/circle/speak), and never sends it to TTS or card derivation. The UI renders it in
parentheses under the English line.

## Warning codes

| Code | Meaning |
| ---- | ------- |
| `block_missing` | no `**Block:**` line; level→block fallback used |
| `level_block_mismatch` | `block` not in the level's allowed blocks |
| `new_words_band` | word count outside the per-level band (A0 5–7, else 6–8) |
| `time_over_target` | `timeMinutes` > 20 (hard cap is 30) |
| `story_count_soft` | > 7 story sentences (hard cap 13) |
| `talk_count_soft` | > 6 talk lines (hard cap 8) |
| `card_skipped_missing_gloss` | grammar examples with no English gloss produced no cards |
| `card_prompt_equals_answer` | cognate/degenerate card (e.g. `kilo — kilo`) |
| `cloze_guessable` | sentence-cloze whose blank is the only content word left (function/measure words excluded) |
| `practice_prompt_leaks_answer` | a `gap` practice prompt spells its own answer (the trailing parenthetical is a hint, never the answer) |
| `order_few_tokens` | a `Put in order:` item parsed fewer than 2 tokens |
| `speak_model_has_blank` | a Speak `→ model` still contains `___` (a model must be the filled-in sentence) |
| `grammar_job_unparsed`, `error_note_missing`, `pronunciation_missing`, `practice_key_mismatch`, `practice_type_defaulted`, `number_lessonkey_mismatch`, `close_rule_missing`, `close_homework_missing`, `teacher_note_unroutable` | structural/authoring notices |

**Authoring constraint (reserved delimiter):** the ` / ` delimiter separates multi-blank gap
answers positionally (SPEC "Interactive practice"). A gap `answer` must **not** itself contain
` / ` — the app and converter both split on it and cannot disambiguate a literal ` / `.

**Authoring constraint (hint ≠ answer):** a trailing parenthetical in a practice `prompt` is a
*hint* (a Polish translation or an English lemma/base form), never the answer. A `gap` prompt must not
spell its own answer — the converter warns `practice_prompt_leaks_answer` when one does.

**Authoring rule (`order`):** a `Put in order:` item lists its tokens in **canonical order**, ` / `-
separated, with at least 2 tokens. The converter strips the token list from the learner-visible
`prompt` (leaving `"Put in order."`), emits the tokens as `options[]` in that canonical order, and
derives the `answer` as the human-readable `"A → B → C"` sequence. The `**Key:**` entry for an
`order` item is not read — keep it matching the derived sequence for the teacher.

**Authoring rule (`speak` model):** a Speak line may end with an optional ` → *model*` segment (the
filled-in sentence). The converter stores `{ "text": <line without the model>, "model": <model> | null }`.
`text` keeps its `___` blanks and any parenthetical aside; only the trailing `→ …` is stripped into
`model`. A line without `→` gets `model: null`. A `model` must not contain `___` — the converter
warns `speak_model_has_blank`.

**Authoring rule (recycled words):** a New-words gloss ending in `(review)` marks recycled vocabulary.
The converter strips the marker, sets `"review": true`, and derives **no** recognition/production
cards for that entry (the word is already scheduled from the lesson that introduced it). Without the
marker the gloss reaches the learner verbatim, so never put teacher metadata in it.

**Authoring rule (grammar-example gloss):** a `Her examples:` line may carry an optional trailing
`— English gloss` (em/en dash or ` -- `). The converter splits it into `pl` + `gloss`; a glossed
example derives a recognition card, an unglossed one is skipped with `card_skipped_missing_gloss`.

## SPEC ambiguities resolved (Phase 0)

1. **`block` fallback when `**Block:**` is absent.** The SPEC says to fall back to the level→block
   mapping but that table maps levels to block *ranges* (e.g. `A2 → 4–6`). We take the **lowest**
   block in the range, which yields `lsn1` (A1+) → **3** and `lsn2` (A2) → **4**, exactly the pins
   the SPEC's Definition of Done requires.
2. **`lsn1`/`lsn2` "level/block mismatch" warning.** The SPEC says a mismatch warning is expected
   for these legacy cards, but by its own level↔block table `A1+ → 3` and `A2 → 4` are consistent.
   We implement the check strictly against the table; the legacy divergence is `number` vs `block`,
   and `number` is explicitly independent of `block`, so neither lesson emits the warning.
3. **`grammarJob.case` with two named cases.** `lsn2` names accusative *and* genitive; the SPEC
   example uses `GEN`. We select the **last** case keyword to appear, which reproduces `GEN`.
4. **`grammarJob.id`.** Not present in the source Markdown; derived deterministically as
   `gram.<slug of the English job name>` (Polish diacritics transliterated).
5. **`newWords` "leading token".** The SPEC's mechanics say `lemma` = leading token, but chunks
   such as `ile to kosztuje` / `pół kilo` are multi-word. We treat `lemma` as the headword chunk
   before any `(gender)`, `→`, or gloss dash.
6. **Grammar-example cards.** The SPEC maps `grammar.examples[]` to recognition cards, but the
   `lsn1`/`lsn2` examples carry no English gloss, so no meaningful `answer` exists. We **skip**
   those and emit one `card_skipped_missing_gloss` warning; a glossed example derives a recognition
   card, and a production card only when it carries exactly one bold target (`speakable.speak`).
7. **Sentence-cloze.** One cloze per sentence (the sentence is the `stableId`, so a second cloze
   from the same sentence would collide on `cardKey`); the blank must leave context words, which
   drops degenerate `___ .` cards. `≤ 1` cloze per word is enforced by consuming each word once. A
   cloze whose remaining words are all function/measure words (no content word) is kept but flagged
   `cloze_guessable` — a warning, never an error (e.g. `On: ___ złotych.`).
8. **Audio-first answer.** `talk[]` lines have no per-line English, so the card stores the English
   line as both `answer` and `audioText` (text revealed on tap) with an empty prompt.
9. **`timeMinutes`.** First integer in `**Time:**`, i.e. the lower bound of a range.
10. **`cefrBlock`.** Optional in the schema; derived from `block` via the SPEC's 8-block ladder.
11. **`packSha256`.** The SPEC pins per-lesson `sha256` only. The manifest additionally carries an
    aggregate `packSha256` over the ordered `lessonKey:sha256` pairs (the importer ignores it); the
    per-lesson hashes remain the contract.
12. **Determinism.** `createdAt` defaults to a fixed timestamp and ZIP entries use a fixed
    timestamp, so the assembled `.plpack` is byte-for-byte reproducible (`--created-at` overrides).

## Not part of Phase 0

The Android `PackInstaller` (schema + `sha256` verification on device) lives in `app/`; it never
runs this converter. `md2lesson` runs only in content CI, offline, on the authoring machine.
