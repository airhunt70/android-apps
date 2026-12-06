# polishLessonApp — Specification

- **Status:** Draft
- **Date:** 2026-09-14
- **Owner:** monter70

## Purpose

An **offline** Android study app for a single English-speaking learner of Polish, built around ~100
pre-authored micro-lessons and a spaced-repetition review tab. The learner's teacher (a native
Polish speaker) runs the lessons from cards authored with the
`internal_skills/polish-lesson-creator` skill; this app puts those cards **on screen**, reads the
Polish aloud (TTS), and schedules review.

The app is a **standalone Android project**, a sibling of `android/reminderApp/`. It is unrelated
to the Python BTC trading bot at the repo root: nothing from that project — its `backend/` package,
APIs, Python conventions, or tooling — applies here. It must not touch the trading bot or reuse its
APIs.

**This document is the design/spec only. No app code exists yet.**

## Scope

**In scope**

- A leveled ladder of pre-authored lessons (target **A0/A1 → B1**) presented as an interactive lesson
  reader, plus **USB-importable add-on lesson packs**.
- Polish text-to-speech for pronunciation practice: replay, slow (0.75×), sentence-level playback.
- A spaced-repetition **Review** tab (4 grades, SM-2 behind a `Scheduler` seam).
- Local-only persistence: bundles lessons + progress + review history. **No accounts, no sync, no
  network.**
- Import/export by USB: `.plpack` packs in, JSON progress backup, TSV export for Anki.
- A single daily study reminder (mirrors `reminderApp`'s WorkManager reminder).

**Out of scope (for now)**

- Online / LLM lesson **generation** (deferred by user; check early October 2026). The
  `LessonSource` seam is kept so it can be added later without reshaping the app.
- Cloud sync, accounts, multi-device profiles, analytics, ads.
- `INTERNET` permission of any kind, API keys, proxies, BYO-key paths.
- Mandatory A4/PDF output (optional share only — the skill still makes PDFs for teaching).
- Pronunciation **scoring / ASR** (deferred; possible Vosk-pl later).
- FSRS **optimizer** (v1 stores FSRS-shaped logs so a swap needs no migration).
- `.apkg` import/export (NO unless audio-to-Anki forces reconsideration; fragile SQLite schema).
- iOS or web clients; any dependency on the trading bot or its data.

---

## Design decisions (locked)

1. **Separate subproject, no reuse of the trading bot.** Everything lives under
   `android/polishLessonApp/`. `backend/` and its APIs are off-limits. The only sibling reused is
   `android/reminderApp/` **tooling** (build/CI/Docker/flavors/test patterns), never its app logic.
2. **Fully offline.** No `INTERNET` permission, no API keys, no proxy, no analytics, no accounts.
   Every feature — lessons, TTS, SRS, import/export — works with the radio off. WorkManager merges a
   read-only `ACCESS_NETWORK_STATE` (connectivity state only) plus `FOREGROUND_SERVICE`,
   `RECEIVE_BOOT_COMPLETED`, and `WAKE_LOCK` for the daily reminder worker; no component opens a
   connection.
3. **Content model:** ~100 pre-authored lessons on a leveled ladder (target A0/A1 → B1) + USB-importable
   add-on packs. Bundled packs **core** (lsn1–2) and **a2b1** (lsn38–100, the A2→B1 ladder) ship in
   APK assets; further add-on packs import the same way through the same validator/installer
   (recommendation: **Option C** — identical pipeline for bundled and imported content).
   **First-run install:** on app start, a **repository initializer**
   (the only install path — there is **no Room `onCreate` install hook**) installs each bundled pack
   in `assets/packs/` if **no `Pack` row exists for its `packId`**, or if the bundled
   `packVersion` is **higher** than the installed one (SemVer compare, see `.plpack`).
   It runs through the **exact same validator/installer** as USB imports; failures are surfaced
   **non-fatally** (the app still opens, with a clear message) rather than crashing.
4. **English UI, English grammar explanations; Polish is the target language.** Teacher notes are
   English; Polish is what the learner produces.
5. **TTS is required.** On-screen is primary; a mandatory PDF is de-scoped. Content reaches the
   phone by **USB** through the Storage Access Framework (SAF) file picker.
6. **Single `:app` module, package-split** (`data/` content+overlay, `srs/`, `tts/`, `packs/`,
   `ui/`, `platform/`). Reuse `reminderApp` tooling: Kotlin + Compose M3, Room + KSP with exported
   schemas, DataStore, Gradle KTS + version catalog, Docker toolchain, `legacy`/`modern` flavors,
   Robolectric, and the `SPEC.md` workflow. **No DI framework.** WorkManager is used **only** for
   the one daily reminder (mirroring `reminderApp`) — never for SRS/lesson logic. The content
   pipeline calls **no external services and no LLMs**: lessons are user-authored and imported
   offline.
7. **SRS engine (resolved conflict):** v1 uses a hand-rolled **SM-2 behind a `Scheduler`
   interface**, but with **4 grades Again / Hard / Good / Easy** and the **next interval shown on
   each button**, and an **FSRS-shaped `ReviewLog`** (grade, timestamp, prior/next interval, ease,
   plus spare `stability`/`difficulty` fields) so FSRS can be swapped in later with **no migration**.
   Do **not** build an FSRS optimizer now.
8. **`.apkg` is NO unless audio-to-Anki forces reconsideration.** Anki export is **TSV only**, with
   a `#guid column:4` header and **UTF-8 without BOM**.
9. **Cards are auto-derived offline** from lesson JSON (`newWords`, `talk`, `story`,
   `grammar.examples`) — no LLM. An optional additive `cards[]` array may be authored later;
   derivation is the default when it is absent.
10. **Content and user state are separate Room stores.** Pack **content** tables are replaced on
     re-import; **overlay** tables (progress, card state, review log) are never destroyed. Stable
     `lessonKey` / `cardKey` are what make that safe. Overlay/state tables (`CardState`, `ReviewLog`,
     `LessonProgress`, `LessonNote`) have **no foreign keys and no cascades into content tables**
     (`onDelete = NO_ACTION`). Content replacement is a **single Room `@Transaction`** that first
     **deletes that pack's content rows children-first** (cards/bodies/glosses/lesson summaries) and
     then **inserts the new set parents-first** (Pack → Lesson → LessonBody → Gloss/Card);
     **`@Upsert`** handles updates. SQLite `REPLACE` is **never** used
     (its delete-then-insert semantics can trip foreign keys). See `.plpack` and Data model.
11. **Lazy local-day boundary + absolute `Instant` dues.** `today = LocalDate.now(zone)` is resolved
    at read time; there is **no midnight job**. Dues are stored as absolute `Instant` so DST and
    travel cannot corrupt them.
12. **Never `fallbackToDestructiveMigration()`.** Explicit migrations + `exportSchema = true` +
    checked-in schemas + a migration test.

---

## Content & curriculum

The curriculum is the dominant cost (~100–200 h for 100 lessons), not the app. The design below
freezes the **shape** so code and content can proceed in parallel.

### Per-lesson rules (from the `polish-lesson-creator` skill, hardened)

- **One grammar job** per lesson; the job declares which **ladder block/case** it belongs to.
- **New items — hard rule (skill):** **6–8 new words at A1 / A1+ / A2 / B1**, **5–7 at A0**,
  authored as **chunks / word-families** (e.g. *poproszę X i Y*, *kilo sera*), not isolated
  words. `lsn1` (A1+, 8 words) **passes** the 6–8 band; the old "A1 = 5–7" reading is removed
  and no longer rejects it. The research stream suggested **7–9 at A2/B1**; **not adopted** —
  the skill's **6–8** (`SKILL.md:55`) is the binding contract for the app course.
- **Frequency-ranked vocabulary**, ranked against **SUBTLEX-PL**; `freqRank` and `pos` are optional
  schema fields but are **not yet produced by the authoring pipeline** (backlog) — later authoring
  can add them to verify coverage.
- **Cases as trigger chunks, in this order:** **NOM → ACC → GEN → LOC → INSTR → DAT → VOC.** Never
  a full 7-case table; each case arrives attached to a phrase that triggers it.
- **Explicit English grammar pop-up per lesson** — a short EN→PL contrast box, exactly the skill's
  "one job" explanation surfaced in-app.
- **Recycle 30–40%** of the items from earlier lessons (the skill already builds recycle lessons).
- **Per-lesson English-speaker error note** — the recurring slip for that job (e.g. *poproszę woda*
  → *wodę*; *chciałbym* from a feminine speaker).
- **Thesis:** one scene, 15–20 min of card, feminine speaker forms, *ty* at home and *pan/pani* in
  shops, English explanations — exactly as the skill defines.

### 8-block, 100-lesson ladder (v1 shape)

Exact numbering is owned by the content track; each lesson still declares its job and block in JSON.
The ladder runs **A0/A1 → B1** in 8 CEFR-aligned blocks (roughly 12–13 lessons each).

| Block | Lessons | CEFR | Focus (cases arrive as chunks) |
| ----- | ------- | ---- | ------------------------------ |
| 1 | 1–12 | A1.1 | Sounds & stress, greetings, identity (*nazywam się / jestem*), *być*, *to jest* + gender, *mam* (no GEN job here) |
| 2 | 13–25 | A1.2 | ACC fem *-ę*, *lubić / chcieć*, numbers 1–10, food & drink, family, shop chunks |
| 3 | 26–37 | A1.3 | GEN of absence (*nie ma*, *do*), time words, *idę / jadę*, *ty* vs *pan/pani*, question words |
| 4 | 38–50 | A2.1 | Past tense (*byłam / byłem*), LOC with *w / na*, INSTR with *z* |
| 5 | 51–62 | A2.2 | DAT (*daję / pomagam*), aspect introduced as pairs, comparatives |
| 6 | 63–75 | A2.3 | Future (*będę*), modal chunks, plural NOM/ACC, VOC |
| 7 | 76–88 | B1.1 | Aspect system, conditional (*bym*), relative clauses, verbs of motion |
| 8 | 89–100 | B1.2 | Cases in discourse, impersonal/formal, idioms, reading-level texts |

**Case order is NOM → ACC → GEN → LOC → INSTR → DAT → VOC:** the first case a lesson meets is
**ACC** (block 2, feminine `-ę`); **GEN** arrives next (block 3, *nie ma* / *do* + genitive) and
**LOC** only afterwards (block 4, *w / na*), so no block ever teaches LOC before GEN. No block 1
lesson introduces a case job. **Single interleave anchor:** interleaving begins **from block 3
onward**, once the first case contrast (NOM → ACC) has landed, so later lessons mix two jobs; this
one statement is the only interleave anchor. Recycle lessons keep their own number; a recycle check
every 4th lesson is the skill's default.

**The SPEC ladder supersedes the skill spine for the app course (decision, owner-confirmed
2026-09-14).** This 100-lesson table is the app's curriculum and the content track authors against
it. `a1-spine.md` remains the **authoring tool**, but it does **not** bind the app course where it
differs. **Decision 1 (case order), owner-confirmed 2026-09-14:** the app ladder's first formal case
job is **ACC** (block 2, feminine `-ę`), with **GEN** second (block 3, *nie ma* / *do* + genitive),
superseding the spine's order (GEN item **05**, *nie mam*, before feminine ACC item **06**, `-ę`).
Refinement: frozen `nie ma` / `nie mam` chunks may appear earlier as **vocabulary**, but never as
the **declared case job**. **Decision 2 (block placement), owner-confirmed 2026-09-14:** placement
of the legacy lessons is **by level** — `lsn1` → **block 3**, `lsn2` → **block 4**. For app lessons,
follow the block order above.

**Level enum ↔ block mapping:** `level` is one of `A0 | A1 | A1+ | A2 | B1`; `block` is an
**authored** integer **1–8** carried explicitly in the lesson JSON — it is **never derived from
`number`** (legacy `lsn1`/`lsn2` predate the ladder's per-block lesson ranges, so number and block
are independent). Every lesson declares both, and the **content converter** checks them against this
table at authoring/CI time (a mismatch is a **`level_block_mismatch` warning**, not a schema error).
The in-app `PackInstaller` runs only the strict schema validator and never re-checks or surfaces this
warning. The table documents the intended level and theme of each block:

| `level` | `block`(s) | CEFR ladder label |
| ------- | ---------- | ----------------- |
| `A0` | 1 | pre-A1 (sounds & stress only) |
| `A1` | 1–2 | A1.1–A1.2 |
| `A1+` | 3 | A1.3 |
| `A2` | 4–6 | A2.1–A2.3 |
| `B1` | 7–8 | B1.1–B1.2 |

**Pinned blocks for the existing lessons:** `lsn1` (A1+) → **block 3**; `lsn2` (A2) → **block 4**.
Both are legacy trial cards whose `number` (1, 2) does **not** place them in blocks 1–2; they are
intentionally pinned **by level**, so their `level` and `block` **match** the level↔block table
above and **the converter emits no `level_block_mismatch` warning**. (`number` and `block` remain
independent for them.)

### Content pipeline — Markdown → JSON converter (Phase 0 artifact)

The skill currently emits **Markdown + PDF**. The app consumes **strict JSON**. Phase 0 adds a
deterministic **Markdown → lesson-JSON converter**, run from the content track, that validates every
lesson against the schema below and assembles the `.plpack` — **no LLM in the loop**.

**Interface:** `md2lesson --pack <dir> --out <file.plpack>` (also `--lesson <file.md>` for a single
lesson and `--check` to validate without writing). **Inputs:** one or more `lessons/lsnN.md` cards in
the skill template. **Outputs:** strict lesson JSON per card (stdout/`--check`, or inside the
`.plpack` zip) plus a machine-readable **report of warnings**; exit code is non-zero only on hard
schema failures. The converter runs **only in content CI** (offline, on the authoring machine).
The Android `PackInstaller` runs **only** the strict JSON/schema validator + per-lesson `sha256`
checks — it **never** runs `md2lesson`/the converter. The app never runs the converter.

**Per-section field mapping** (the `lsnN.md` headings are the parse anchors):

| Markdown source | JSON field |
| --------------- | ---------- |
| `**Time:**` | `timeMinutes` (range **15–30**; hard 15–30, pedagogical target 15–20) |
| `**Level:**` | `level` (enum) |
| `**Block:**` (authored) | `block` (1–8) — authored, **never derived from `number`**; if the line is absent the converter falls back to the level→block mapping and emits a warning |
| `**Grammar job (one):**` | `grammarJob.pattern` / `grammarJob.name`; `grammarJob.case` from the named case |
| `**New words (max 8):**` | `newWords[]` (`lemma`, `gloss`, `pos`, `gender`); count checked against B3 |
| `**Recycle:**` | `recycle[]` |
| `## 0. Teacher notes` → Scene / Do not / Pronunciation / other bullets | `teacher.scene`, `teacher.doNot[]`, `teacher.pronunciation[]` (`word` + `respelling`), `teacher.errorNote`, `teacher.notes[]` (remaining teacher-facing bullets, kept verbatim) |
| `## 1. Warm-up` numbered lines | `warmUp[]` (`pl`, optional `gloss`, optional `cue` — the trailing parenthetical teacher aside) |
| `## 2. ### Story` sentences | `story.sentences[]` (`pl`, optional `en`, `pattern`) |
| `### Circle` Q / (tak\|nie) | `circle[]` (`pl`, `answer: Boolean`) |
| `### Talk` `Mąż:` / `Żona:` lines | `talk[]` (`speaker`, `pl`, optional `en`) |
| `Gloss:` | `gloss` (string) |
| `## 3. Grammar` Meaning / Form / EN → PL / Her examples | `grammar.meaning`, `grammar.form[]`, `grammar.enToPl`, `grammar.examples[]` (`pl`, optional `gloss`) |
| `## 4. Practice` numbered items + `**Key:**` | `practice[]` (see below) |
| `## 5. Speak` numbered prompts (optional trailing `→ model`) | `speak[]` (`text`, optional `model`) |
| `## 6. Close` Rule / Homework | `close.ruleEn`, `close.homework` |

**Bold-pattern capture:** the `**…**` spans the skill bolds (today's pattern in Story / Talk /
Grammar) are captured verbatim into `speakable.speak` on the affected sentences, so the reader/TTS
knows what to emphasise. If the Markdown carries no bold, `speakable.speak` falls back to the full
`pl` text (never empty).

**Converter mechanics (deterministic, no LLM):**

- **`timeMinutes`:** parse the first integer from `**Time:**` and use the **lower bound** of any
  range (`15–20 min` → `15`, `15–30` → `15`, `30 min` → `30`).
- **`newWords[]`:** each entry is `<lemma> (<gender>) → <surface> — <gloss>` (fields optional).
  `lemma` = leading token; `gender` = the parenthesised `(m|f|n)`; `surface` = the bold/`→` target
  form; `gloss` = text after the last `—`. E.g. `woda (f) → **wodę** — water` →
  `{ "lemma": "woda", "gender": "f", "surface": "wodę", "gloss": "water" }`.
- **`choose` options:** a `Choose:` item splits its candidate forms on the **` / ` delimiter**
  (space-slash-space); surrounding `*`/`_` emphasis and whitespace are stripped into `options[]`.
  The `**Key:**` answer is the chosen option.
- **`order` options:** a `Put in order:` item authors its tokens in **canonical order**, separated
  by ` / `. The token list is stripped from the learner-visible `prompt` (which becomes just the
  instruction `"Put in order."`), and the tokens are carried as `options[]` in that canonical order;
  the `answer` is the human-readable canonical sequence `"A → B → C"` (teacher display). A
  `Put in order:` item with fewer than 2 tokens emits a warning. `options[]` is emitted **only** for
  `choose` and `order`.
- **`speak` items:** a Speak line becomes `{ "text", "model" }`. An optional trailing `→ …` segment
  is stripped from `text` into `model`; without it, `model` is `null`. `text` keeps its `___` blanks
  and any parenthetical aside. A `model` containing `___` emits a warning (a model must be the
  filled-in sentence).
- **`pattern` / `speakable`:** any story sentence, talk line, or grammar example containing at
  least one `**…**` span sets `pattern: true` and captures each span verbatim into
  `speakable.speak`; otherwise `pattern: false` and `speakable` falls back to the full `pl`.

**Practice + answer-key extraction:** each numbered practice item is split into `prompt` + scored
`answer`; `Choose:`/`Fix:`/`Put in order:` prefixes map to `type` (`choose`/`fix`/`order`), gaps to
`gap`. The `**Key:**` line is aligned positionally to the items. An item whose key is a
non-verifiable placeholder — e.g. `8 (her truth)` in `lsn2` and `6 (her truth)` in the example
lesson — is emitted as **open-ended** with its own type: **`type: "open"`**, `prompt`,
**`answer: null`**, **`open: true`**. `type: "open" ⇔ open: true` and `open: true ⇒ answer: null`
are schema invariants (see the schema below). An **`order`** item is always closed: its `answer` is
the canonical sequence derived from its token list (not the `**Key:**`), so it is authored
`type: "order", open: false` with a string `answer`.

**Warnings, never failures, for out-of-contract ranges:** prose-card extremes that exceed the
pedagogical targets (e.g. `lsn2`'s 30-minute A2 "extended" card, longer story/talk/practice counts)
do **not** fail the build: the converter and validator emit **warnings** and the lesson still
validates against the hard 15–30 / 5–13 / 4–8 / 6–10 bounds. `lsn2` is the explicit A2 "extended"
exception; the pedagogical targets (story 5–7, talk 4–6, 15–20 min) are soft rules.

---

## Lesson JSON schema (strict, derived from lsn2)

Lessons are strict JSON: **`"additionalProperties": false`** at every object; unknown keys are a
validation error. The schema is the contract between the content track and the app. It is derived
from the lsn2 card structure (Time / Level / Grammar job / New words / Recycle / Teacher notes /
Warm-up / Story + Circle + Talk + Gloss / Grammar / Practice + Key / Speak / Close).

### JSON Schema (draft 2020-12, condensed)

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "https://kimi.local/polish/lesson.schema.json",
  "title": "PolishLesson",
  "type": "object",
  "additionalProperties": false,
  "required": [
    "schemaVersion",
    "lessonKey",
    "number",
    "title",
    "level",
    "block",
    "grammarJob",
    "newWords",
    "recycle",
    "teacher",
    "warmUp",
    "story",
    "circle",
    "talk",
    "grammar",
    "practice",
    "speak",
    "close"
  ],
  "properties": {
    "schemaVersion": {
      "const": 1
    },
    "lessonKey": {
      "type": "string",
      "pattern": "^lsn[0-9]+$"
    },
    "number": {
      "type": "integer",
      "minimum": 1
    },
    "title": {
      "type": "string"
    },
    "titleEn": {
      "type": "string"
    },
    "level": {
      "enum": [
        "A0",
        "A1",
        "A1+",
        "A2",
        "B1"
      ]
    },
    "block": {
      "type": "integer",
      "minimum": 1,
      "maximum": 8
    },
    "cefrBlock": {
      "type": "string"
    },
    "timeMinutes": {
      "type": "integer",
      "minimum": 15,
      "maximum": 30
    },
    "grammarJob": {
      "type": "object",
      "additionalProperties": false,
      "required": [
        "id",
        "pattern",
        "name"
      ],
      "properties": {
        "id": {
          "type": "string"
        },
        "pattern": {
          "type": "string"
        },
        "name": {
          "type": "string"
        },
        "case": {
          "enum": [
            "NOM",
            "ACC",
            "GEN",
            "LOC",
            "INSTR",
            "DAT",
            "VOC",
            null
          ]
        }
      }
    },
    "newWords": {
      "type": "array",
      "minItems": 5,
      "maxItems": 8,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "lemma",
          "gloss"
        ],
        "properties": {
          "lemma": {
            "type": "string"
          },
          "gloss": {
            "type": "string"
          },
          "review": {
            "type": "boolean"
          },
          "surface": {
            "type": "string"
          },
          "pos": {
            "type": "string"
          },
          "gender": {
            "enum": [
              "m",
              "f",
              "n",
              null
            ]
          },
          "freqRank": {
            "type": "integer",
            "minimum": 0
          }
        }
      }
    },
    "recycle": {
      "type": "array",
      "items": {
        "type": "string"
      },
      "minItems": 0
    },
    "teacher": {
      "type": "object",
      "additionalProperties": false,
      "required": [
        "scene",
        "pronunciation",
        "errorNote"
      ],
      "properties": {
        "scene": {
          "type": "string"
        },
        "doNot": {
          "type": "array",
          "items": {
            "type": "string"
          }
        },
        "pronunciation": {
          "type": "array",
          "minItems": 1,
          "maxItems": 2,
          "items": {
            "type": "object",
            "additionalProperties": false,
            "required": [
              "word",
              "respelling"
            ],
            "properties": {
              "word": {
                "type": "string"
              },
              "respelling": {
                "type": "string"
              }
            }
          }
        },
        "errorNote": {
          "type": "string"
        },
        "notes": {
          "type": "array",
          "items": {
            "type": "string"
          }
        }
      }
    },
    "warmUp": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "pl"
        ],
        "properties": {
          "pl": {
            "type": "string"
          },
          "gloss": {
            "type": "string"
          },
          "cue": {
            "type": [
              "string",
              "null"
            ]
          }
        }
      }
    },
    "story": {
      "type": "object",
      "additionalProperties": false,
      "required": [
        "sentences"
      ],
      "properties": {
        "sentences": {
          "type": "array",
          "minItems": 5,
          "maxItems": 13,
          "items": {
            "type": "object",
            "additionalProperties": false,
            "required": [
              "pl"
            ],
            "properties": {
              "pl": {
                "type": "string"
              },
              "en": {
                "type": "string"
              },
              "pattern": {
                "type": "boolean"
              },
              "speakable": {
                "type": "object",
                "additionalProperties": false,
                "required": [
                  "speak"
                ],
                "properties": {
                  "speak": {
                    "type": "array",
                    "items": {
                      "type": "string"
                    },
                    "minItems": 1
                  }
                }
              }
            }
          }
        }
      }
    },
    "circle": {
      "type": "array",
      "minItems": 3,
      "maxItems": 3,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "pl",
          "answer"
        ],
        "properties": {
          "pl": {
            "type": "string"
          },
          "answer": {
            "type": "boolean"
          },
          "gloss": {
            "type": "string"
          }
        }
      }
    },
    "talk": {
      "type": "array",
      "minItems": 4,
      "maxItems": 8,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "speaker",
          "pl"
        ],
        "properties": {
          "speaker": {
            "type": "string",
            "minLength": 1,
            "maxLength": 30
          },
          "pl": {
            "type": "string"
          },
          "en": {
            "type": "string"
          },
          "speakable": {
            "type": "object",
            "additionalProperties": false,
            "required": [
              "speak"
            ],
            "properties": {
              "speak": {
                "type": "array",
                "items": {
                  "type": "string"
                },
                "minItems": 1
              }
            }
          }
        }
      }
    },
    "gloss": {
      "type": "string"
    },
    "grammar": {
      "type": "object",
      "additionalProperties": false,
      "required": [
        "meaning",
        "form",
        "enToPl",
        "examples"
      ],
      "properties": {
        "meaning": {
          "type": "string"
        },
        "form": {
          "type": "array",
          "items": {
            "type": "string"
          }
        },
        "enToPl": {
          "type": "string"
        },
        "examples": {
          "type": "array",
          "minItems": 3,
          "items": {
            "type": "object",
            "additionalProperties": false,
            "required": [
              "pl"
            ],
            "properties": {
              "pl": {
                "type": "string"
              },
              "gloss": {
                "type": "string"
              },
              "speakable": {
                "type": "object",
                "additionalProperties": false,
                "required": [
                  "speak"
                ],
                "properties": {
                  "speak": {
                    "type": "array",
                    "items": {
                      "type": "string"
                    },
                    "minItems": 1
                  }
                }
              }
            }
          }
        }
      }
    },
    "practice": {
      "type": "array",
      "minItems": 6,
      "maxItems": 10,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "type",
          "prompt",
          "answer",
          "open"
        ],
        "properties": {
          "type": {
            "enum": [
              "gap",
              "choose",
              "fix",
              "order",
              "open"
            ]
          },
          "prompt": {
            "type": "string"
          },
          "options": {
            "type": "array",
            "items": {
              "type": "string"
            }
          },
          "answer": {
            "type": [
              "string",
              "null"
            ]
          },
          "open": {
            "type": "boolean"
          }
        },
        "allOf": [
          {
            "if": {
              "properties": {
                "open": {
                  "const": true
                }
              }
            },
            "then": {
              "properties": {
                "answer": {
                  "type": "null"
                },
                "type": {
                  "const": "open"
                }
              }
            },
            "else": {
              "properties": {
                "answer": {
                  "type": "string"
                }
              }
            }
          },
          {
            "if": {
              "properties": {
                "type": {
                  "const": "open"
                }
              }
            },
            "then": {
              "properties": {
                "open": {
                  "const": true
                }
              }
            }
          },
          {
            "if": {
              "properties": {
                "type": {
                  "enum": [
                    "choose",
                    "order"
                  ]
                }
              }
            },
            "then": {
              "required": [
                "options"
              ]
            },
            "else": {
              "properties": {
                "options": false
              }
            }
          }
        ]
      }
    },
    "speak": {
      "type": "array",
      "minItems": 4,
      "maxItems": 6,
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "text"
        ],
        "properties": {
          "text": {
            "type": "string"
          },
          "model": {
            "type": [
              "string",
              "null"
            ]
          },
          "gloss": {
            "type": "string"
          }
        }
      }
    },
    "close": {
      "type": "object",
      "additionalProperties": false,
      "required": [
        "ruleEn",
        "homework"
      ],
      "properties": {
        "ruleEn": {
          "type": "string"
        },
        "homework": {
          "type": "string"
        }
      }
    },
    "cards": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "type",
          "prompt",
          "answer"
        ],
        "properties": {
          "type": {
            "enum": [
              "recognition",
              "production",
              "sentence-cloze",
              "audio-first"
            ]
          },
          "prompt": {
            "type": "string"
          },
          "answer": {
            "type": "string"
          },
          "audioText": {
            "type": "string"
          },
          "sourceId": {
            "type": "string",
            "pattern": "^[a-z0-9._-]+$"
          }
        }
      }
    }
  }
}
```

**Hard bounds vs pedagogical targets.** The schema's hard bounds are what the app accepts:
`newWords` 5–8, `story.sentences` **5–13**, `talk` **4–8**, `practice` **6–10**, `timeMinutes`
**15–30**. The **pedagogical targets** (skill defaults) are softer — **new words 6–8 at A1/A1+ →
B1** (5–7 at A0; A2/B1 stay **6–8**, not 7–9), **story 5–7**, **talk 4–6**, **15–20 min** — and are
enforced by the atomic-card/pedagogy validator as **warnings, not schema errors**. `lsn2` (A2,
30 min, longer sections) is the explicit **A2 "extended" exception** and validates against the hard
bounds while emitting pedagogy warnings. `newWords` is additionally checked against the B3 per-level
band. **Word bands:** A0 **5–7**, A1/A1+/A2/B1 **6–8**; the research's 7–9 at A2/B1 was **considered
and not adopted** because the skill (`SKILL.md:55`) is the binding contract.

**Open-ended practice:** an item is `{ type, prompt, answer, open }`; an open item is
**`type: "open"` with `open: true ⇒ answer: null`**, and a closed item must carry a string `answer`
and a `type` other than `open` (the schema's `if/then/else` encodes both directions). Items whose
key is a placeholder such as `lsn2` item 8 "her truth" and the example-lesson item 6 "her truth"
are authored `type: "open", open: true, answer: null` (see the worked mapping below).

**`speakable`:** `story.sentences[]`, `talk[]`, and `grammar.examples[]` items carry an optional
`speakable: { speak: string[] }` — the spans the skill bolded, captured by the Markdown converter
(see **Content pipeline**). It tells the reader/TTS what to emphasise; when absent the `pl` text is
emphasised in full. `speakable` is the only extra data shadowing needs, so **shadowing stays in v1**.

`cards[]` is optional and additive; when absent, cards are derived (see below). An authored
`cards[]` entry may carry an optional `sourceId` (pattern **`[a-z0-9._-]+`**) to pin its `cardKey`
(see **Stable keys**). The `practice` answer key is `answer` per item (the skill prints it under the
set).

### Example (non-validating, abridged for readability, from lsn2)

> This example is **abridged for readability** and intentionally violates some schema bounds
> (e.g. `newWords.minItems`, `story.sentences.minItems`, `practice.minItems`). It illustrates shape
> only; the real lesson must validate fully.

```json
{
  "schemaVersion": 1,
  "lessonKey": "lsn2",
  "number": 2,
  "title": "Chciałabym kilo sera",
  "titleEn": "I'd like a kilo of cheese",
  "level": "A2",
  "block": 4,
  "cefrBlock": "A2.1",
  "timeMinutes": 30,
  "grammarJob": { "id": "gram.acc-vs-gen-kilo", "case": "GEN",
                  "pattern": "whole item vs measured item",
                  "name": "accusative vs genitive after kilo / pół kilo" },
  "newWords": [
    { "lemma": "chciałabym", "gloss": "I would like (feminine)", "pos": "phrase" },
    { "lemma": "sera", "gloss": "cheese (after kilo)", "pos": "noun", "gender": "m", "freqRank": 1420 }
  ],
  "recycle": ["poproszę", "wodę", "jeszcze", "ile to kosztuje"],
  "teacher": {
    "scene": "Same grocery scene as lsn1; the teacher plays the shop.",
    "doNot": ["do not teach the whole genitive", "do not teach aspect"],
    "pronunciation": [{ "word": "chciałabym", "respelling": "chya-WA-bim" }],
    "errorNote": "She may say *kilo ser*; recast to *kilo sera* once.",
    "notes": ["Prices: only the shop rule 2–4 złote / 5+ złotych.", "Shop: ty at home in Speak."]
  },
  "warmUp": [
    { "pl": "Dzień dobry." },
    { "pl": "Ile to kosztuje?", "cue": "you: Pięć złotych." }
  ],
  "story": { "sentences": [{ "pl": "Ona jest w sklepie.", "pattern": false }] },
  "circle": [{ "pl": "Czy ona chce kilo sera?", "answer": true }],
  "talk": [{ "speaker": "Ona", "pl": "Chciałabym kilo sera i pół kilo masła." }],
  "gloss": "She buys water and a roll as whole items, then cheese and butter by weight.",
  "grammar": {
    "meaning": "Chciałabym = I would like (her form). Kilo / pół kilo = a kilo / half a kilo.",
    "form": ["take as-is (accusative): wodę, bułkę", "weigh it (genitive): kilo sera, pół kilo masła"],
    "enToPl": "I'd like a kilo of cheese → Chciałabym kilo sera. Not *kilo ser*.",
    "examples": [{ "pl": "Chciałabym kilo sera.", "gloss": "I'd like a kilo of cheese." }]
  },
  "practice": [
    { "type": "gap", "prompt": "Chciałabym kilo ___ (ser).", "answer": "sera", "open": false },
    { "type": "open", "prompt": "Two true orders from her kitchen: one whole item, one kilo / pół kilo.",
      "answer": null, "open": true }
  ],
  "speak": [
    { "text": "Whole item: Poproszę… (water or a roll)", "model": null },
    { "text": "Poproszę ___ i ___ .", "model": "Poproszę chleb i wodę." }
  ],
  "close": { "ruleEn": "A thing I take: wodę, bułkę. A kilo of something: kilo sera.",
             "homework": "Chciałabym kilo sera. Poproszę bułkę i wodę." }
}
```

> In the example practice item above, the trailing `(ser)` is a **hint** — the Polish base form —
> not the answer: the learner must produce the declined `sera`, which is carried only in the
> teacher-visible `answer` key.

---

## `.plpack` pack format

A `.plpack` is a **ZIP** with a manifest and strict-JSON lessons. The same installer handles the
bundled core pack (in `assets/`) and USB-imported add-ons, so there is exactly one code path.

```
core.plpack (zip)
├── manifest.json
├── lessons/
│   ├── lsn1.json
│   └── lsn2.json
└── audio/            (reserved; unused in v1 — on-device TTS only)
```

`manifest.json`:

```json
{
  "schemaVersion": 1,
  "minAppSchemaVersion": 1,
  "packId": "core",
  "packVersion": "1.0.0",
  "title": "Polish core lessons",
  "createdAt": "2026-09-14T00:00:00Z",
  "lessonCount": 2,
  "packSha256": "…",
  "lessons": [
    { "lessonKey": "lsn1", "number": 1, "file": "lessons/lsn1.json",
      "sha256": "…" },
    { "lessonKey": "lsn2", "number": 2, "file": "lessons/lsn2.json",
      "sha256": "…" }
  ]
}
```

Rules:

- `manifest.json` is validated first; `schemaVersion` must be known, else the whole pack is
  rejected (no partial import). The pack `schemaVersion` is a **separate contract version from the
  Room database version**: the Room DB starts at **version 1** and migrates independently; packing
  more lessons does not bump Room, and a Room migration does not bump the pack contract.
- **Zip path safety (fail closed):** only an **allow-list** is read — `manifest.json`,
  `lessons/*.json`, and the reserved `audio/*`. Any entry with an **absolute path**, a `..`
  segment, a **backslash**, or a **symlink** is rejected with a clear error and the whole import
  aborts (no partial write). The importer never extracts to a path derived from an archive entry
  name without validating it.
- **`audio/` is reserved and unused in v1** (pronunciation is on-device TTS), so **no media
  checksums are required yet**. If bundled audio files are used later, per-file checksums become
  required and the allow-list/validation is extended.
- Every lesson file is validated against the strict lesson schema **and** its `sha256` is checked
  against the manifest **before** any row is written.
- **`packVersion` is SemVer and compared numerically** (parse MAJOR.MINOR.PATCH to ints; never a
  string compare, so `1.10.0 > 1.9.0`). Version semantics:
  - **higher** `packVersion` (same `packId`) → **reconcile content, keep overlays**;
  - **equal** `packVersion` → re-import **reconciles content idempotently** (safe no-op when
    unchanged);
  - **lower** `packVersion` → **refused** ("a newer version is installed"); no content churn.
- **`minAppSchemaVersion`:** if the pack's `minAppSchemaVersion` is **greater** than the app's known
  pack `schemaVersion`, the pack is **refused** with an "update the app" message (the app cannot
  parse a newer contract).
- `packId` + `packVersion` identify the pack. A re-import of the same `packId` **replaces that
  pack's content rows but never overlay rows**.
- **`packId` charset and reserved id:** `packId` must match **`^[a-z0-9._-]+$`**. **`core` is
  reserved** for the bundled pack; an imported pack claiming **`packId: "core"` is rejected** (only
  the bundled asset may use it).
- **Re-import is one Room transaction (B5):** within an `@Transaction`, **delete that pack's content
  rows children-first** — `CardEntity`, `LessonBodyEntity`, `GlossEntity`, then `LessonEntity`,
  then `PackEntity` — and **insert the new set parents-first** — `PackEntity` → `LessonEntity` →
  `LessonBodyEntity` → `GlossEntity`/`CardEntity`; **`@Upsert`** handles in-place updates. SQLite
  `REPLACE` is **never** used (its delete-then-insert can trip FKs). If any row fails, the
  transaction rolls back and the old content remains.
- **Removed-lesson semantics:** a lesson present before and absent from the new pack has its cards
  removed from content by the transaction, leaving their overlay `CardState` rows with no matching
  `CardEntity`. Those rows are marked **`orphaned = true`**, have their current `state` saved to
  **`priorState`**, and are set **`SUSPENDED`** (state and history retained) and surface in the
  **"changed/orphaned cards"** list. If the card reappears (same `cardKey`) in a later import, it is
  **un-orphaned and unsuspended**, `state` is restored from `priorState` (or `REVIEW` if null), and
  its schedule reattaches. Overlay tables have **no FK and no cascade** into content, so an import
  can never delete state.
- **Uninstall semantics (S5):** uninstalling a pack **deletes its content rows** (same children-first
  transaction) but **never silently deletes progress**. The user is offered an explicit choice —
  **"keep progress"** (overlay rows retained as orphans) vs **"delete progress"** (overlay rows for
  that pack's cards are removed) — behind a **confirm dialog**. "Keep progress" is the default.
- **Key identity (B6):** every content entity is keyed by the composite **`(packId, lessonKey)`**
  (never bare `lessonKey`); a card is
  `cardKey = "<packId>/<lessonKey>/<type>/<stableId>"` (see **Stable keys**). **Add-on packs are
  namespaces:** the **core pack owns the global `lsnN` sequence**; an add-on pack uses its own
  `(packId, number)` and displays as **"PackName · Lsn N"**. A duplicate `number` **across packs is
  allowed** (disambiguated by pack name); a duplicate `number` **within one pack is rejected** at
  import. `lessonKey` is unique within a pack; a `lessonKey` colliding across packs is disambiguated
  by `packId`, not rejected.
- The zip is size-capped and streamed; a corrupt/truncated zip aborts the transaction.

---

## Data model

Two clearly separated stores in one Room database. **Content** is disposable and pack-owned;
**overlay** is durable user state that no import may delete.

### Content tables (replaced on pack import)

| Table | Key | Notable fields |
| ----- | --- | -------------- |
| `PackEntity` | `packId` | `packVersion`, `minAppSchemaVersion`, `installedAt`, `manifestJson`, `isBundled` |
| `LessonEntity` | **(`packId`, `lessonKey`)** | `number`, `title`, `level`, `block`, `cefrBlock`, `timeMinutes`, `grammarJobId`, `ordinal` |
| `LessonBodyEntity` | **(`packId`, `lessonKey`)** | `body: String` — the **full validated lesson JSON**, replaced on pack re-import, plus convenience indexed columns (`title`, `level`, `block`, `number`, `ordinal`) for listing/sorting without parsing the body |
| `CardEntity` | `cardKey` | `packId` + `lessonKey`, `type` (`recognition`/`production`/`sentence-cloze`/`audio-first`), `prompt`, `answer`, `audioText`, `sourceId`, `ordinal` |
| `GlossEntity` | **(`packId`, `lessonKey`, `glossKey`)** | `kind` (`word`/`grammar`/`error-note`), `body`, `freqRank` |

**`LessonBodyEntity` is the single source of lesson content:** on install the validated JSON is
written to the body row **first**, then cards are derived from it. Both the **lesson reader** and
**`CardDeriver`** read from `LessonBodyEntity` (never from a re-parsed file or the manifest). It is
keyed by the composite `(packId, lessonKey)` and is **never referenced by overlay tables**.

Content rows are written in a single transaction per pack: **delete children-first, then insert
parents-first** (see `.plpack`). All content entities use the composite **`(packId, lessonKey)`**
identity (cards use the derived `cardKey`, which already embeds both), so a re-import recreates the
**same keys** and overlay state reattaches instead of orphaning.

**`GlossEntity` derivation (defined, not implied):** glosses are derived on install from the
validated lesson JSON and replaced with content:

| Lesson JSON source | `kind` | `glossKey` | `body` | `freqRank` |
| ------------------ | ------ | ---------- | ------ | ---------- |
| `newWords[i]` | `word` | `<stableId of lemma>` | `gloss` | from `freqRank` |
| `grammar` | `grammar` | `"grammar"` | `grammar.meaning` | `null` |
| `teacher.errorNote` | `error-note` | `"error-note"` | `teacher.errorNote` | `null` |

`glossKey` is unique within `(packId, lessonKey)`; `word` keys reuse the same `stableId` scheme as
cards so a re-import matches the same rows.

**Ordering & collision rule:** `number` is the **display-order authority within a pack**;
`(packId, lessonKey)` is **identity**. The core pack owns the global `lsnN` sequence and add-on
packs are namespaces (`(packId, number)`, displayed **"PackName · Lsn N"**). Duplicate `number`
values **across different packs are allowed** and disambiguated by pack name; a duplicate `number`
**within a single pack is rejected** at import (a hard failure).

### Overlay tables (never destroyed by import)

Overlay/state tables (`CardState`, `ReviewLog`, `LessonProgress`, `LessonNote`) have **no foreign
keys and no cascades into content tables** (`onDelete = NO_ACTION`), so replacing content on
re-import can never delete user state. Content replacement is a **single transaction that deletes
children-first and then inserts parents-first, using `@Upsert`**, as described in locked decision
#10 and `.plpack`; **SQLite `REPLACE` is never used**.

| Table | Key | Notable fields |
| ----- | --- | -------------- |
| `CardState` | `cardKey` | `state` (`NEW`/`LEARNING`/`REVIEW`/`RELEARNING`/`SUSPENDED`), `priorState` (`NEW`/`LEARNING`/`REVIEW`/`RELEARNING`/`null` — restored on unsuspend), `orphaned: Boolean`, `due: Instant` (epoch-millis `Long`), `intervalDays: Double`, `ease: Double`, `stability: Double?`, `difficulty: Double?`, `elapsedDays: Int`, `scheduledDays: Int`, `reps: Int`, `lapses: Int`, `learningStep: Int`, `lastReviewedAt: Instant?` (epoch-millis `Long`) |
| `ReviewLog` | `id` (`Long`, autogen) | `cardKey`, `grade` (`AGAIN`/`HARD`/`GOOD`/`EASY`), `reviewedAt: Instant` (epoch-millis `Long`), `priorIntervalDays: Double`, `nextIntervalDays: Double`, `ease: Double`, `elapsedDays: Int`, `scheduledDays: Int`, `stability: Double?`, `difficulty: Double?`, `isNewCard: Boolean` |
| `LessonProgress` | **(`packId`, `lessonKey`)** | `status` (`NOT_STARTED`/`IN_PROGRESS`/`DONE`), `completedAt: Instant?` (epoch-millis `Long`), `lastViewedAt: Instant?` (epoch-millis `Long`) |
| `LessonNote` | **(`packId`, `lessonKey`)** | `body: String`, `updatedAt: Instant` (epoch-millis `Long`) |

Kotlin types are named here explicitly (not SQLite affinities): intervals/ease/stability/difficulty
are `Double`; timestamps are `Instant` persisted as epoch-millis `Long`; counts/ids are `Int`/`Long`;
flags are `Boolean`. `LessonNote` is optional overlay state but is included here because it must
survive content replacement like the others (see locked decision #10).

`state` is the full SM-2 machine (**`NEW`/`LEARNING`/`REVIEW`/`RELEARNING`/`SUSPENDED`**);
`SUSPENDED` covers leeches and **orphaned cards** (see `.plpack`). `stability`/`difficulty` are the
**spare FSRS fields**: v1 leaves them null (or writes the naive SM-2-derived values) and a future
FSRS scheduler fills them. `ReviewLog` is **append-only**; the only mutation allowed is the
within-session **undo** that deletes the just-appended entry (see **S6**).

### Stable keys

- **`lessonKey`** = `lsnN` (from the lesson's `lessonKey`), e.g. `lsn2`; identity **within its
  pack**. The composite **`(packId, lessonKey)`** is the content key everywhere; the core pack owns
  the global `lsnN` sequence, add-on packs use their own `(packId, number)` namespace (displayed
  "PackName · Lsn N") and may reuse an `lsnN` name.
- **`cardKey`** = `"<packId>/<lessonKey>/<type>/<stableId>"` — globally unique across packs and
  derived from **content identity, never from list position**. Reordering a lesson, or re-importing
  a pack, preserves progress. There are **no positional-index schemes** (`talk:<index>`,
  `story:<index>`, `grammar:<index>` are removed).
  - `stableId` is (a) the authored optional **`sourceId`** when the lesson JSON provides one (e.g. on
    a `cards[]` entry), otherwise (b) **`sha1(normalized source text)`**. Authored `sourceId`s are
    restricted to **`[a-z0-9._-]+`**; the derived `sha1` is lowercase hex. Normalization = trim,
    collapse internal whitespace, lowercase; **Polish diacritics are preserved** (they are content).
  - The derived `sourceId` for a card is the **lemma** for a vocabulary card, the `pl` sentence for a
    talk line, a story sentence, or a `grammar.examples` item.
- **Production ↔ recognition pairing key:** the production and recognition cards derived from the
  **same source item share the same `stableId`** and differ only by `type`; this is how
  production-staging finds "the matching recognition card" (see **Derivation**).
- **Uniqueness is per `(type, stableId)` within one lesson.** Cards that share a `stableId` must
  differ in `type`; that is exactly the intentional recognition↔production pair, which is
  **exempt** from the duplicate check. A second card with the same `(type, stableId)` is an
  **import error** (it would collide on `cardKey`). This is what keeps the pairing key and the
  duplicate rule in agreement.
- **Tradeoff (documented consequence):** editing a card's **source text** changes its `cardKey` and
  **orphans that one card's schedule** (the old `CardState` is kept, `SUSPENDED`, and the orphan is
  listed — see **S6**). Unchanged keys are updated in place; authored `sourceId`s let authors pin a
  key so text edits do not orphan state.
- Keys are ASCII, lowercase, and stable across regeneration.

### Preferences (DataStore)

`newCapPerDay` (default **10**), `reviewsCapPerDay` (default **100**), `dailyReminderEnabled`
(default **true**) + `reminderTime` (local `HH:mm`, default **`19:00`**), `role`
(`TEACHER`/`LEARNER`, default **`LEARNER`**) + `onboardingComplete` (false until the role is chosen,
so onboarding never re-shows), `preferredPolishVoice`, `slowRate` (0.75×), `keepScreenOn`
(default **true** — lessons keep the screen on until the user turns it off),
`reduceMotion` (follows system by default), `throttleActive`,
`throttleEvaluatedOn` (last local date the auto-throttle stepped),
`wordsKnownMinIntervalDays` (default **21**), and `studySecondsToday`/`studySecondsDate`
(local-day foreground study time behind the Home "minutes studied" tile). No secrets, ever.

---

## SRS engine

### `Scheduler` seam

```kotlin
interface Scheduler {
    fun initial(now: Instant): CardState
    fun grade(state: CardState, grade: Grade, now: Instant): ScheduleResult
}

enum class Grade { AGAIN, HARD, GOOD, EASY }

data class ScheduleResult(
    val next: CardState,
    val reviewLog: ReviewLogEntry,
    val intervalDays: Double,
    val label: String,   // e.g. "<10 min", "1 d", "3 d" — shown on the button
)
```

`ReviewLogEntry` is the **in-memory result of `grade()`**, not a Room entity: it is
`ScheduleResult.reviewLog` and carries every `ReviewLog` field **except the autogenerated `id`**.

```kotlin
data class ReviewLogEntry(
    val cardKey: String,
    val grade: Grade,
    val reviewedAt: Instant,
    val priorIntervalDays: Double,
    val nextIntervalDays: Double,
    val ease: Double,
    val elapsedDays: Int,
    val scheduledDays: Int,
    val stability: Double?,   // null in v1
    val difficulty: Double?,  // null in v1
    val isNewCard: Boolean,
)
```

**Mapping:** committing a grade appends the `ReviewLogEntry` as a `ReviewLog` Room row (the DB
assigns `id`); every other field copies **1:1**. Undo deletes the just-appended `ReviewLog` row
**by its primary key `id`** (carried on the outcome; never by `cardKey` + `reviewedAt`, so a
same-millisecond duplicate is never removed with it) and restores the prior `CardState`.

- v1 implementation: `Sm2Scheduler` (hand-rolled) implementing the full state machine below.
- The **next interval is computed and shown on each button** before the learner grades.
- Swapping in FSRS later = a new `Scheduler` + writing `stability`/`difficulty`; `ReviewLog` and
  `CardState` are already shaped for it — **no migration**.

### SM-2 state machine (implementable v1)

**States:** `NEW | LEARNING | REVIEW | RELEARNING | SUSPENDED`. `SUSPENDED` is set for leeches
(≥ 8 lapses) and for orphaned cards; a suspended card never enters the queue until unsuspended.

**Constants (v1, tunable):** learning steps **`[1 min, 10 min]`**; graduating interval **`1 d`**;
easy interval **`4 d`**; ease start **`2.50`**, min **`1.30`**, max **`2.80`** (clamped after **every**
change); interval clamp **`1–730` days**; `learningStep` is the index into the steps list (`0`→1 min,
`1`→10 min; `-1` when not learning).

FSRS-ready fields required now: `state`, `due`, `intervalDays(Double)`, `ease(Double)`,
`stability(Double?)`, `difficulty(Double?)`, `elapsedDays(Int)`, `scheduledDays(Int)`, `reps`,
`lapses`, `learningStep`. `elapsedDays` = whole days since the prior review; `scheduledDays` = the
interval that was scheduled for this review (both `0` on a first/new review).

**Transitions** (`now` is the grading instant; `round` = round to nearest whole day, then clamp):

| State | Grade | Effect |
| ----- | ----- | ------ |
| `NEW` | Again | → `LEARNING`, `learningStep = 0`, `due = now + 1 min` |
| `NEW` | Hard | → `LEARNING`, `learningStep = 1`, `due = now + 10 min`; ease unchanged |
| `NEW` | Good | → `LEARNING`, `learningStep = 1`, `due = now + 10 min` |
| `NEW` | Easy | → `REVIEW`, `intervalDays = 4`, `due = now + 4 d` |
| `LEARNING` / `RELEARNING` | Again | reset `learningStep = 0`, `due = now + 1 min` |
| `LEARNING` / `RELEARNING` | Hard | **stay** in the current state; repeat the current step (`due = now + steps[learningStep]`); ease unchanged |
| `LEARNING` | Good | advance step; past the last step → graduate `REVIEW`, `intervalDays = 1`, `due = now + 1 d` |
| `LEARNING` | Easy | graduate immediately → `REVIEW`, `intervalDays = 4`, `due = now + 4 d` |
| `RELEARNING` | Good / Easy | **exit RELEARNING** → `REVIEW` at the **reduced interval** stored on entry; `due = now + intervalDays` (see same-day floor) |
| `REVIEW` | Again | `lapses++`; → `RELEARNING`, `learningStep = 1`; `intervalDays = max(1, round(prior × 0.20))`; `ease −= 0.20` |
| `REVIEW` | Hard | `intervalDays = round(prior × 1.20)`; `ease −= 0.15` |
| `REVIEW` | Good | `intervalDays = round(prior × ease)`; ease unchanged |
| `REVIEW` | Easy | `intervalDays = round(prior × ease × 1.30)`; `ease += 0.15` |
| `SUSPENDED` | any | **not gradeable** (never in the queue); unsuspend restores `state = priorState` (or `REVIEW` if `priorState` is null), keeping `due` and history |

**Explicit `Hard` rule (single statement):** for `NEW`, `Hard` behaves like `Good` — graduate to
`LEARNING` step `1`, `due = now + 10 min` — with **no ease change**; for `LEARNING`/`RELEARNING`,
`Hard` **stays in the current state and repeats the current step** (`due = now + steps[learningStep]`),
with **no ease change**. Ease is only ever changed in `REVIEW`.

**SUSPENDED entry/exit (explicit):** suspending a card (leech at `lapses >= 8`, or orphan on content
removal) stores its current `state` in `CardState.priorState` and keeps `due`, `intervalDays`,
`ease`, `reps`, `lapses`, `learningStep` and history. Unsuspending (manual, or auto on un-orphan)
restores `state = priorState`, falling back to `REVIEW` when `priorState` is null — so "the state
reattaches on un-orphan" is implementable from the actual columns.

Every `REVIEW` interval is clamped to `1–730 d`; ease is clamped to `1.30–2.80` after every change.
`reps` increments on every graded review; `isNewCard` is true only when the prior state was `NEW`.
`stability`/`difficulty` are written `null` in v1 (spare FSRS fields).

**RELEARNING entry and exit (explicit):** entering `RELEARNING` (Review→Again) stores the reduced
interval `max(1, round(prior × 0.20))` and the `−0.20` ease change. Passing the relearn pass
(`Good`/`Easy`) graduates to `REVIEW` at **that reduced interval** (never back to the pre-lapse
interval); `Again` resets `learningStep` to `0`. The generic "graduate to `1 d`/`4 d`" rule applies
to `LEARNING` only.

**Same-day conflict — one floor rule vs "no same-day re-grinding" (resolved):**

A **session** is one continuous Review sitting (queue built at entry, ends when it empties or the
learner leaves). A card is shown **at most twice per session** (initial + one relearn/again pass).

**The single rule:** *any due produced on or after the card's second show is floored to the next
local-day start* — `due = max(computedDue, nextLocalDayStart)`. This covers **every** post-second-show
schedule — a learning step (including `NEW → Again → LEARNING → Good`, which would otherwise yield
`now + 10 min`), a `Hard` step repeat, a `RELEARNING` step, or an `Again` reset. The learning-step
delays (`1 min`/`10 min`) schedule the second show **inside the current session** (in-session
re-insertion); if the session ends before the second show, the pending step takes the same floor.
Graduation intervals are already ≥ 1 d, so they are unaffected. The step delays therefore never
schedule a third appearance — exactly how the relearn steps coexist with "no same-day re-grinding".

### Queue rules (leeches, throttle, caps, day boundary)

- **Leech detection:** `lapses >= 8` → `state = SUSPENDED`, listed under **"needs redesign"**
  (Settings/Review); excluded from the queue and from "words known" until unsuspended. Queue
  exclusion is by `state == SUSPENDED` (or orphaned), **never by `lapses`** — once unsuspended the
  card returns to the queue even though `lapses` stays at `>= 8`, and it then leaves the
  "needs redesign" list.
- **Auto-throttle (tunable constants):** if **24h recall < 80%** measured over **≥ 20 reviews** in
  the trailing 24 h window, reduce the new-card cap toward zero (`throttleActive`, min `0` new/day)
  and continue reviews; recovery is **+1 new/day once trailing recall is ≥ 80%** (see
  **Defaults (v1 constants)**). The transition is **per local day**: the date of the last evaluation
  is persisted (`throttleEvaluatedOn`) and **at most one ±1 step is applied per local day**, so
  re-entering the Review tab (same day) cannot shift the cap again. A **7-day** window is tracked for
  trend only.
- **Caps:** **new ≈ 10/day (configurable)**, **reviews ≈ 100/day**; caps are per local day. The
  review cap counts **review-lane reps** (cards already introduced); first-time introductions are
  governed solely by the new-card cap.
- **Lazy local-day boundary:** `today = LocalDate.now(zone)` at read/queue-build time. No midnight
  job, no midnight write.
- **DST-safe dues:** `CardState.due` is an absolute `Instant`; a day boundary is derived, never
  stored as wall-clock.
- **Progress metric = "words known"**: cards in `REVIEW` with `intervalDays >= 21`
  (`wordsKnownMinIntervalDays`, v1 constant) and **not** suspended (leeches excluded), **not XP**.
  Streaks use a forgiving weekly quest, never shame.

### Card derivation (source → card)

Cards are derived offline from `LessonBodyEntity` (or an optional authored `cards[]` when present).
`practice` is **not** a card source. The mapping is:

| Lesson source | Card type(s) |
| ------------- | ------------ |
| `newWords[]` | **recognition** (PL→EN) **and** **production** (EN→PL), one pair per word |
| `grammar.examples[]` | **recognition**; add a **production** card only when the example has a single canonical target form |
| `story.sentences[]` and `talk[].pl` | **sentence-cloze**, targeting a `newWords` token — **≤ 1 cloze per word per lesson** |
| `talk[]` dialogue lines | **audio-first** (in addition to any cloze) |

- **Pairing key:** the recognition and production cards from the same source item share the **same
  `stableId`** and differ only by `type`; the deriver uses that to stage production.
- **Duplicate check is per `(type, stableId)`:** the intentional recognition↔production pair is
  **exempt** (they differ by `type`); any other same-`(type, stableId)` card within the lesson is a
  hard import error.
- **Production staging (concrete):** a production card is withheld from the queue until its paired
  recognition card (`same stableId`, `type = recognition`) is in `REVIEW` (or `LEARNING` past the
  first step); before then the production card is not enqueued. The pairing is by key, never by
  list position. If the recognition partner can never unlock the production card — it is **absent**
  from the content entirely, or it exists but is **`SUSPENDED`** (leech) or **orphaned** (and so is
  excluded from the queue and can never advance) — the production card is still withheld but is
  **surfaced as "stranded production" in the needs-redesign view** rather than being silently
  unreachable; if the partner exists and is merely **not yet eligible** (`NEW`, or `LEARNING` at
  step 0) it stays staged normally.

**Card types:**

- **recognition** — PL → EN meaning.
- **production** — EN → PL, staged as above.
- **sentence-cloze** — a single blank from `story`/`talk`.
- **audio-first** — from a `talk[]` line: hear the Polish line, then reveal the same Polish line
  (listening/shadowing). Meaning production would need an English gloss, which the dialogue source
  does not carry yet (backlog); see **Audio / TTS**.

**Atomic-card validator** (runs at pack install and in content CI):

- exactly **one fact** per card;
- **≤ 1 cloze** per card;
- card keys are unique per **`(type, stableId)`** within a lesson (the recognition↔production pair
  sharing a `stableId` is exempt); any other duplicate is rejected;
- blank must **not be guessable** (not the only plausible word, not recoverable from surrounding
  text or a unique/duplicated token); the converter emits a **`cloze_guessable`** warning when the
  blank is the only content word left in the sentence (warnings only, never a hard failure);
- no ambiguity: one intended answer; alternative accepted answers must be declared;
- no card that leaks its own answer in the prompt or in metadata.

### Deck extras

- **Shadowing mode** (v1) — play a sentence, learner repeats, play again; no scoring (ASR deferred).
  Needs only the dialogue's `speakable` / `audioText`, which already exists. The Talk section
  explains it inline ("Shadowing: listen, repeat aloud, then play it again.") and steps through
  **Listen → Repeat aloud → Play again**; there is no separate plain Play button next to it.
- **Minimal-pair listening deck — DEFERRED to post-v1 (v1.1 candidate).** Pairs English speakers
  conflate (`czy/ci`, `sz/ś`, `ż/rz`, `ą/ę`, `ł/w`) are **not** in the v1 locked scope and are
  removed from the v1 deck-extras list. Reason: the lesson schema has **no content data path** for
  minimal pairs yet; adding one is a schema + content-track change, so it ships in v1.1.

---

## Audio / TTS

**Audio placement is defined per card type.** The general rule is that audio lives on the
answer/reveal side, never auto-blasting every card front; **audio-first / listening cards are the
explicit exception** (audio is the prompt) and keep their text **hidden until the learner taps**.

| Card type | Front | Answer / reveal side |
| --------- | ----- | -------------------- |
| `recognition` | text prompt (PL) | text answer (EN) + optional audio |
| `production` | text prompt (EN) | text answer (PL) + optional audio |
| `sentence-cloze` | cloze sentence (text only) | filled sentence + optional audio |
| `audio-first` / listening | **audio plays on the front; text hidden until tap** | text revealed on tap |

- The learner can always replay, and slow to **0.75×**.
- **Sentence-level clips preferred** over word-by-word; the derived `audioText` is the whole
  sentence where the source has one.
- **Manifest `<queries>` (required for `targetSdk 36`):** declare the TTS service intent so
  engine/voice discovery is allowed under package visibility —
  `<queries><intent><action android:name="android.intent.action.TTS_SERVICE"/></intent></queries>`.
  Without it, `TextToSpeech` engine/voice discovery can **silently fail** (no voices found, no
  error) on API 30+, degrading to silence for a reason unrelated to the offline rule.
- **Offline Polish voice resolution (tightened):** pick a `Voice` with `locale.language == "pl"`
  **and** **`!voice.isNetworkConnectionRequired`**; **reject** any voice advertising
  **`KEY_FEATURE_NETWORK_SYNTHESIS`**; **prefer** a voice advertising
  **`KEY_FEATURE_EMBEDDED_SYNTHESIS`** and `!isNetworkConnectionRequired`, then the highest quality.
  If none exists, the app **degrades gracefully** (silent, with a clear notice and a deep link to the
  system TTS settings via the literal action `"com.android.settings.TTS_SETTINGS"`, with
  `Settings.ACTION_ACCESSIBILITY_SETTINGS` as a fallback — there is no public
  `Settings.ACTION_TTS_SETTINGS` constant in `android-36`) rather than failing.
- **Pre-synthesis + cache (full parameter tuple):** on first view of a card/sentence, call
  `TextToSpeech.synthesizeToFile(...)` and cache the file under **`cacheDir/tts/`** keyed by the
  **full tuple `(voiceName, rate, pitch, text)`**, e.g. `hash(voiceName + "|" + rate + "|" + pitch + "|" + text)`.
  Playback is via **`MediaPlayer` from the cached file** (or live synthesis when no cache exists).
- **TTS cache location (primary vs engine-readable):** `cacheDir/tts/` is the **preferred** primary
  location, but the synthesized file must live where the **TTS engine process can read it** —
  **validate cross-process readability on the target devices (A70 / Pixel)** before relying on it. If
  it fails (ROM/SELinux), use **`getExternalFilesDir(...)`** (app-specific external storage) or
  **live synthesis**, and degrade gracefully rather than losing audio. The same cross-process
  readability constraint applies to any `addSpeech` files.
- **`addSpeech` is NOT wired in v1 (reserved/optional):** `addSpeech(text, file)` maps **text only**,
  so it **cannot carry voice or rate** and collides across `(voice, rate)` variants. No runtime path
  registers an `addSpeech` mapping in v1, so playback can never be served by a text-only entry. If it
  is ever enabled it may be used **only** for the single **default `(voice, 1.0×)`** combination, and
  slow playback must never be served by an `addSpeech` entry. **"Slow (0.75×)" must use its own cached
  file** (keyed by the full tuple) **or live re-synthesis**.
- **Word-highlight is best-effort only:** use `UtteranceProgressListener.onRangeStart` when the
  engine supports it; do not promise per-word highlighting.
- Audio never leaves the device; no network voice is used even if present.

---

## UX / visual design

### Theme & type

- **Custom static Material 3 Expressive (M3E) theme**, **no dynamic color** (no Monet), **blue
  seed (`#1E6FCB`)**. Light and dark are both designed, not auto-inverted.
- **Per-block accent:** five hues (blocks 4–8, `BlockAccent.kt`) tint a lesson row's edge bar and a
  block header's marker. **Joyful pastel surfaces:** the lesson **list** colors each block's row card
  with a pastel background — a designed light pastel and a separate designed dark pastel per block
  (`Color.kt` `BlockSurfaceLight`/`BlockSurfaceDark`) — carrying **dark text** (>= 4.5:1); the
  **reader** colors each section with its own pastel (see "Reader cards & accents"). The edge bar
  uses a **theme-aware accent** — the same hue family, lifted in dark mode (`BlockAccentDark`) so it
  still clears 3:1 on the dark pastel instead of vanishing. The colorblind-safe grade palette is
  unchanged.
- **Reader cards & accents:** the lesson reader wraps each section in a **per-section pastel card**
  (`SectionColors.kt` — Teacher notes, New words, Warm-up, Story, Circle, Talk, Grammar, Practice,
  Speak, Close: ten designed light pastels and ten designed dark pastels, one per section type, so
  different sections read as different colors instead of one grey slab). Each card keeps a primary
  accent dot on its header, and each **Talk** line becomes a speaker-tinted row (blue for Mąż, pink
  for Żona) with a visible speaker label and its English gloss. New-word chips stay on
  **`primaryContainer`**. The **Polish reading text stays on the pastel at its matching
  `onSectionSurface` color (>= 4.5:1)** — color goes into cards, headers, chips and row backgrounds,
  never under the reading text. Play is a compact **▶ icon button** and the Talk shadowing steps are
  tonal buttons, all >= 48dp and >= 4.5:1 in light and dark.
- **Type scale: Lato (display) + Inter (body).** Both must be verified to contain **all 18 Polish
  diacritics** — lowercase `ą ć ę ł ń ó ś ź ż` and uppercase `Ą Ć Ę Ł Ń Ó Ś Ź Ż`. A
  `FontCoverageTest` asserts every glyph is present so no lesson renders a tofu box.
- **Optional Literata reading face:** a serif (Literata) may be used for **long-form reading**
  (story / reading-level texts) as a reader comfort option; it is optional and, if enabled, also
  covered by the same diacritics `FontCoverageTest`.
- **Reduced motion** honored: respect the system animation scale and a Settings toggle; disable
  card-flip/swipe animations when on.

### Navigation

- Single Activity, Compose. **Bottom nav: Home (Lessons) · Review · Settings.**
- **Home dashboard:** a **due-today hero** (cards/lessons due) — counting never-studied cards
  (synthesized `NEW` states) up to the remaining new-card cap so it mirrors the actual queue —
  **stat tiles** ("words known", weekly quest, minutes studied), and a **Continue** card for the
  in-progress lesson. The installed lessons are grouped **pack → block**; a **done** lesson
  (overlay `LessonProgress.status = DONE`) carries a green completion tick in its row, and the
  learner's place in a lesson is retained when they leave and reopen it. "Minutes studied" counts
  real foreground study only: it accrues while a lesson
  or Review is on screen and the Activity is started, and never counts background, screen-off, or
  deep-sleep time.
- No separate "Review" destination beyond the tab; the daily-reminder notification deep-links to
  the **Review** tab (the due queue).

### Habit layer

- **Forgiving weekly 5/7 quest** — a soft weekly target of studying 5 of 7 days; partial progress
  is shown positively and never framed as failure. A day counts when the learner reviews a card
  **or** opens/completes a lesson (a reading-only day is a study day).
- **Gentle streak** — a low-pressure consecutive-day counter; it breaks quietly and can be resumed
  without shame mechanics, penalties, or loss-aversion copy.
- **One daily reminder** (WorkManager) supports the habit; there are no other gamification systems,
  no XP, and no leaderboards. The schedule is re-armed whenever the app returns to the foreground,
  so granting notification permission or re-enabling the channel in system settings takes effect
  without a restart.

### Lesson reader

- **Progressive disclosure:** sections (Warm-up → Story/Talk → Grammar → Practice → Speak → Close)
  revealed one at a time; the next section unlocks when the learner taps Continue.
- **Sticky "Mark done"** action bar at the bottom; its surface stays full-bleed behind the system
  navigation bar while the content is padded above it via the bottom `WindowInsets.safeDrawing`
  inset (which also keeps it clear of the soft keyboard), so it stays tappable on edge-to-edge
  devices.
- Teacher notes are **hidden in Learner role** and visible in **Teacher role** (answer keys,
  pronunciation, "do not teach").
- An inline **English grammar pop-up** per lesson (the one-job explanation + the error note).

### Interactive practice (fill-in-the-blank)

Practice **`gap`** items whose `prompt` contains the authored blank `___` are interactive in the
lesson reader (**Learner** role). Each blank renders as an **underlined inline field** (≥ 48dp,
TalkBack "Fill in blank N of M"). Tapping focuses it and raises the on-screen keyboard
(`KeyboardType.Text` — no autocorrect restriction, so Polish diacritics are typeable). Submitting
— the **IME Done** action on the last blank or the per-item **Check** button — evaluates every
blank. The interaction is discoverable without instructions: the blank is visibly underlined and
the Check button is always present.

- **Answer normalisation:** trim, strip leading/trailing sentence punctuation (`.,;!?…`), collapse
  internal whitespace, case-fold (locale-insensitive). Internal punctuation is preserved.
- **Diacritics:** an exact match is **correct**; an answer differing only by diacritics (e.g.
  `masla` for `masła`) is **close** and revealed as "Close — the correct spelling is X"; anything
  else is **incorrect** and the correct form is revealed. Feedback is **color + glyph + text**
  (green ✓ / amber ≈ / red ✗), never color alone.
- **Multi-blank:** a gap item may carry several `___` (e.g. `Bułka: 2 zł → ___ złote. …`); its
  `answer` is split on the ` / ` delimiter into one expected form per blank (positional). Every
  blank is independently answerable and checked. **Authoring constraint:** the ` / ` delimiter is
  reserved — a gap `answer` must not itself contain ` / `.
- **Hint convention:** a trailing parenthetical in a gap `prompt` is a **hint** (an English gloss
  or the Polish lemma/base form), never the answer. A gap prompt must not spell its own answer —
  the converter flags such a prompt with a `practice_prompt_leaks_answer` warning at authoring/CI
  time.
- **Answer leak:** the `answer` key is revealed **only after the Learner submits** (via the
  per-blank reveal on a wrong/close answer, or the "Correct!" state). A **Teacher** keeps today's
  revealed answer keys.
- **`order` items are interactive:** the reader renders `options[]` (authored in canonical order) as
  tappable tokens and the learner taps them into sequence (tap-to-number); tapping a placed token
  removes it and renumbers the rest, and each token carries a TalkBack state ("Position N" / "Not
  placed yet"). The per-item **Check** compares the tapped sequence with the canonical options order
  and reveals the authored `answer` on a mismatch.
- **`choose` items are interactive:** the reader renders `options[]` as a single-choice radio list
  (`Role.RadioButton`, 48dp rows); the learner picks one option and the per-item **Check** (disabled
  until a pick is made) marks the choice, highlighting the option matching the authored `answer`
  green and a wrong pick red and revealing the answer text only on a wrong pick. The `answer` is
  never shown before submit. If no option matches the authored `answer`, the item falls back to the
  static renderer.
- **Other non-gap types (`fix`/`open`)** keep their current static rendering (`fix` is free-form and
  `open` has no keyed answer).
- **Speak ("say it")** renders each `speak[]` item as its `text`. When the item carries a non-null
  `model`, its `___` blanks are typeable and the per-item **Check** (enabled only once every blank is
  filled) scores the reconstructed sentence against `model`; because `text` may carry a leading
  instruction/gloss (e.g. `Two things from a real shop: Poproszę ___ i ___ .`) while `model` is only
  the filled-in sentence, the match is a **suffix** match on the normalised strings (an exact match
  is **correct**, a diacritic-only suffix difference is **close**, otherwise **incorrect**). The
  **Play** button is shown for a modelled item only **after** the learner submits, so the model is
  never leaked before submit. A modelled item **without** blanks just shows Play (there is no blank
  to answer, so nothing is gated). When `model` is `null` the item has no answer key: it is rendered as a
  plain **say-it-aloud** prompt (any `___` stays a visual cue and the parenthetical is a suggestion,
  not an answer) with **no typeable blanks, no Check and no Play** — `text` carries `___`/English
  cues and is not a Polish sentence to synthesize.
- **A11y / UX:** 48dp targets, TalkBack labels per blank (with its state after submit), light +
  dark, reduce-motion (no new animation), and **no new permissions** — the app stays fully offline.

### Review screen (rebuilt)

- **The whole card is the reveal affordance** — tap anywhere to flip, not a tiny button.
- **Grade row in the thumb zone** at the bottom: Again / Hard / Good / Easy, each showing its
  **next-interval label**. The label reflects the due this show will actually schedule: the
  same-day floor is applied only from the card's **second show**, so a first-show learning step
  shows its `min` label rather than a premature `1 d`.
- **Colorblind-safe grading:** every grade is encoded by **color + icon + label**, never color
  alone.
- Optional **swipe to grade** plus **undo** (within-session undo of the last grade — see **S6**;
  deletes the just-appended `ReviewLog` entry and restores the prior `CardState`; no cross-session
  undo).
- Audio replay + 0.75× slow affordances on the answer side.

### Onboarding & roles

- **Two-role onboarding:** **Teacher** (native speaker: sees teacher notes/keys, manages packs,
  marks lessons done) and **Learner** (studies only). Role is stored in DataStore and switchable in
  Settings.

### Accessibility

- TalkBack labels on every actionable element; 48dp minimum targets; sufficient contrast — including
  the pastel list surfaces and the per-section reader pastels, which keep text >= 4.5:1; dynamic
  type; no color-only status.

### Keep screen on

- Optional `FLAG_KEEP_SCREEN_ON` while a lesson/review session is active (Settings toggle,
  default on for lessons).

---

## Platform / offline behavior

### Daily reminder

- **Honors the chosen `reminderTime`:** a `PeriodicWorkRequest` started at install fires 24h later,
  **not** at the user's clock time, so the reminder is instead scheduled to the **next occurrence of
  `reminderTime`** (initial delay to the next occurrence, then reschedule daily). A **one-shot `Work`
  rescheduled on completion** is acceptable and **preferred** for honoring the time.
- **Doze caveat (documented):** WorkManager is **inexact under Doze**; firing **within ~1h** of
  `reminderTime` is acceptable.
- Its own notification channel and a fixed notification ID.
- **Gated** on `dailyReminderEnabled` (DataStore, v1 honors it: `false` ⇒ never scheduled/posted)
  **and** `POST_NOTIFICATIONS` (API 33+ runtime) **and** channel-enabled state; if any is off, the
  reminder is simply not posted and the app stays fully usable. Settings shows the real status with
  a route to the exact system screen (app notifications vs. the channel).
- Skip posting if the learner already studied today.
- WorkManager is used for this **only** — never to drive SRS/lesson logic.

### Room

- **Explicit migrations**, `exportSchema = true`, **`room.schemaLocation = app/schemas`** (checked-in
  schemas under `android/polishLessonApp/app/schemas/`), and a **migration test**.
- **Room DB version starts at 1** and is **independent of the pack `schemaVersion`**, which is a
  separate contract version for the lesson/pack JSON (see `.plpack` rules).
- **Never `fallbackToDestructiveMigration()`.**

### Backup & portability (USB / SAF)

- **SAF backup (portable write path):** the learner picks a destination with
  `ACTION_CREATE_DOCUMENT`. **Primary path = write the final document in a single `CreateDocument`
  write.** `DocumentsContract.renameDocument` is **optional and unsupported by many providers**, so
  tmp-then-rename is attempted **only when `renameDocument` returns non-null**; otherwise fall back
  to the direct write. An interrupted backup must leave the prior file intact with **no data loss**,
  and the chosen behavior is documented (not assumed). v1 wires only the **single-write** path from
  the UI; the tmp-then-rename path exists and is unit-tested against injected provider contracts,
  but is not selected by the UI.
- **Bound reads (SAF).** Both imports read through a **bounded stream** that aborts with a
  `SIZE_CAP`-equivalent failure (pack) as soon as the file exceeds the cap, **before** the whole file
  is allocated in memory, so an oversized/hostile file cannot OOM the app. Pack import uses the
  `.plpack` **32 MB** cap; progress JSON uses a separate **16 MB** cap.
- **File-type gate.** Import validation is by **extension (when a display name is exposed) and zip
  header, never MIME type**. A **null filename bypasses only the extension check**; the mandatory
  zip-header check and the bounded read still apply.
- **JSON progress export/import** covers **overlay tables only** (`CardState`, `ReviewLog`,
  `LessonProgress`, `LessonNote`, prefs) — content is re-derivable from packs. The file carries a
  top-level **`schemaVersion` (integer, starts at `1`, independent of the Room DB version and the
  pack `schemaVersion`)**. On import: unknown/newer `schemaVersion` → **refuse** with a clear
  message; equal or lower → accept (migrate if needed). Two explicit modes:
  - **Merge (default):** per `cardKey`, the record with the **newer `lastReviewAt` wins** (an exact
    tie prefers the **incoming** record, i.e. `>=`); `ReviewLog` entries are de-duplicated on
    `(cardKey, reviewedAt, grade)`; `LessonProgress` fields merge **independently** — the max of
    `completedAt` and of `lastViewedAt` plus the **most-complete `status`** (`DONE` beats
    `IN_PROGRESS` beats `NOT_STARTED`), so a newer view can never downgrade a completion;
    `LessonNote` newest `updatedAt` wins (ties prefer incoming).
  - **Merge keeps local preferences.** A merge never rewrites `role`, voice, or the slow rate; the
    file's preferences are applied **only on Override**.
  - **Override (user-confirmed replace):** an explicit second action replaces the overlay with the
    file exactly (including the file's preferences); it **requires a confirm dialog** and is never
    the default.
  - **Orphaned-card state is backed up**: the `CardState` row plus its orphaned/`SUSPENDED` flag are
    exported, so a restore re-creates it; on merge an orphan newer than a live card stays orphaned.
  - **Two-store non-atomicity:** the Room overlay replace and the DataStore preference write are
    **separate commits** and cannot be atomic. If the preference write fails after the overlay
    commit, the import reports a **partial failure** ("progress imported, settings not saved")
    rather than a success; in Merge this can only happen on the (kept) local prefs, which are not
    rewritten.
- **Key-change & data-loss taxonomy** (what changes a key, and the consequence):
  - **lesson rename / move** → the lesson's `(packId, lessonKey)` changes → **all its cards
    orphaned**;
  - **edited source text** → `sha1(normalized text)` changes → **that one card orphaned**;
  - **duplicate `(type, stableId)` within one lesson**, other than the intentional
    recognition↔production pair → **rejected at import** (same `cardKey`);
  - orphaned cards are **never dropped**: retained (`SUSPENDED`), listed in the **"changed/orphaned
    cards"** view (Settings / pack status), and can be un-orphaned/unsuspended if the key returns.
- **Undo vs append-only `ReviewLog`:** `ReviewLog` is append-only. **Within a session**, undo deletes
  the **just-appended `ReviewLog` entry** and restores the prior `CardState` from an in-memory
  snapshot; there is **no cross-session undo** (the log is the durable record).
- **TSV export for Anki:** first line is `#separator:tab`, `#html:false`, and a **`#guid column:4`**
  header; **UTF-8 without BOM**; tabs/newlines escaped in fields. No `.apkg`.

---

## Data flow (ASCII)

```text
  Authoring (skill)                     USB (SAF)
  lessons/*.md                          *.plpack file
        |                                    |
        v                                    |
  [Phase 0] md -> lesson JSON <--------------+
  (strict schema)                            |
        |                                    |
        v                                    v
  bundled core.plpack (assets) --->  PackInstaller
  (first start: repository init --    (zip -> manifest -> schema + sha256 verify;
   install if Pack row missing /       allow-list only: manifest.json, lessons/*.json,
   bundled version HIGHER; same        reserved audio/*; reject absolute/../backslash/symlink;
   validator+installer as USB)         transaction: delete content children-first,
                                       insert parents-first)
                                              |
                                              v
                                      Content tables (Room)
                                      Pack / LessonBody / Lesson / Card / Gloss
                                      keyed by (packId, lessonKey) / cardKey
                                      (install: write LessonBodyEntity FIRST,
                                       then derive cards from it)
                                              |
                        +---------------------+---------------------+
                        |                                           |
                        v                                           v
                 CardDeriver (offline)                      Lesson reader (UI)
                 reads LessonBodyEntity;                     reads LessonBodyEntity;
                 newWords / grammar.examples /               progressive disclosure,
                 story / talk -> cards                       sticky Mark done
                 (practice is NOT a source)
                        |                                           |
                        v                                           v
                  SRS Engine                                  TTS engine
                  Scheduler (SM-2, 4 grades)                  synthesizeToFile -> cacheDir/tts/
                        |            |                        key = voice+rate+pitch+text
                        v            v                        playback via MediaPlayer
                 CardState       ReviewLog                     (addSpeech only for default 1.0x;
                        |            |                         cross-process fail -> live synth)
                        +-----+------+                             ^
                              v                                    |
                     Room Flow -> Home / Review -------------------+
                              |
                              +--> JSON progress export/import (overlay only)
                              +--> TSV export (Anki, #guid column:4, UTF-8 no BOM)
                              +--> changed/orphaned cards list (Settings)
                              +--> WorkManager daily reminder (honors reminderTime, gated)
```

---

## Failure modes

| Area | Failure | Behavior |
| ---- | ------- | -------- |
| Pack import | Corrupt/truncated zip | Reject atomically; keep installed content; show the reason. |
| Pack import | Unknown `schemaVersion` | Reject the whole pack (no partial import). |
| Pack import | `sha256` mismatch / malformed lesson JSON | Reject; report the offending file. |
| Pack import | Imported pack claims `packId: "core"` or a `packId` outside `^[a-z0-9._-]+$` | Reject; `core` is reserved for the bundled pack. |
| Pack import | Cross-pack `lessonKey` / `number` collision | Allowed: disambiguated by `packId` / pack name (add-on namespaces). Only an **intra-pack** duplicate `number` or duplicate `(type, stableId)` is rejected (the recognition↔production pair is exempt). |
| Pack import | `minAppSchemaVersion` newer than the app's known schema | Refuse with "update the app"; no content churn. |
| Pack import | Lower `packVersion` than installed (downgrade) | Refused; installed content kept. |
| Pack import | Zero matching lessons | Reject as empty; no content churn. |
| Pack import | Unsafe zip entry (absolute path / `..` / backslash / symlink) | Reject the whole pack (fail closed) with a clear error; nothing extracted or written. |
| Content re-import | Progress would be lost | Overlay tables are untouched; `cardKey`s stable so state reattaches; orphaned state retained. |
| Content re-import | Lesson removed from the pack | Its cards are **orphaned**; each `CardState` is set **`SUSPENDED`** (state retained). Listed in **"changed/orphaned cards"**; un-orphaned/unsuspended if the key returns. |
| Content re-import | Source text edited / lesson renamed → `cardKey` changes | That card's (or lesson's) schedule is orphaned and listed in **"changed/orphaned cards"** (Settings); never silently dropped. |
| Content re-import | Duplicate `(type, stableId)` within one lesson (other than the recognition↔production pair) | Rejected at import (same `cardKey`). |
| SRS | Clock/timezone change or DST | Dues are absolute `Instant`; lazy local-day boundary recomputed; no corruption. |
| SRS | Rapid duplicate grading | Grade is single-flighted and verified against the displayed card key; a duplicate/stale tap cannot double-apply or advance to the next card. |
| SRS | Low 24h recall (< 80% over ≥ 20 reviews) | `throttleActive`: new-card introduction paused / cap reduced toward zero; reviews continue. |
| TTS | No Polish voice installed | Silent degrade + notice; Settings deep-link to TTS settings; no crash. |
| TTS | Voice requires network / `KEY_FEATURE_NETWORK_SYNTHESIS` | Rejected as a candidate (offline rule); falls back to another offline voice or silent. |
| TTS | `synthesizeToFile` fails / engine dies | Card still shows; audio disabled for that item; retry on next view; no crash. |
| TTS | Cache not readable cross-process (ROM/SELinux) | Use `getExternalFilesDir(...)` as cache, else fall back to live synthesis; degrade gracefully; no lost audio. |
| TTS | Cache grows | Bounded LRU by size; cache files are disposable. |
| DataStore | Corrupt prefs | Read falls back to defaults; writes guarded against `IOException`. |
| Backup | Interrupted SAF write | If tmp-then-rename is unsupported, direct `CreateDocument` write is used; prior file preserved where the provider allows; no data loss. |
| Backup | Low disk / revoked SAF grant | Export fails with a clear message; nothing partially overwritten. |
| Backup | Oversized/hostile chosen file | Bounded read aborts at the cap (32 MB pack / 16 MB progress) before full allocation; import rejected, no OOM. |
| Backup | Pref write fails after the Room overlay commit | Import reports a partial failure ("progress imported, settings not saved"); the two stores are separate and non-atomic. |
| Reminder | `dailyReminderEnabled` off / `POST_NOTIFICATIONS` denied / channel off | No reminder posted; app fully usable; Settings shows honest status + route. |
| Room | Schema drift | Explicit migration + migration test in CI; destructive fallback forbidden. |

---

## Testing

**Seams and fakes.** The logic is kept behind pure, injectable seams so it is testable on the JVM:
a **fake clock / `ZoneId`** (due/clamp/same-day-floor decisions are pure functions of `now`), a
**fake pack** (in-memory `.plpack`/lesson set), and a **fake TTS engine** (a `TextToSpeech`-shaped
double that records calls and can be told to fail). Hilt/DI is not used; construct the seams
directly in tests.

**Test layers:**

- **Pure JVM / table-driven:** `Sm2Scheduler` (every state × grade transition, ease/interval clamps,
  same-day floor, RELEARNING entry/exit), the **atomic-card/pedagogy validator** (hard bounds vs
  soft-target warnings, open-ended `answer:null`, duplicate `(type, stableId)` with the
  recognition↔production pair exempt), the **deriver**
  (source→card mapping, one-cloze-per-word, pairing key, production staging), and **pack SemVer
  compare** (numeric, `1.10.0 > 1.9.0`). Run under both flavors' unit-test tasks.
- **Robolectric:** Room (content replace: delete children-first, insert parents-first; overlay
  survivability including `ReviewLog` retention/removal on uninstall, migration test), pack import
  end-to-end (bad zip / checksum / path traversal / unknown schema / downgrade / size cap / null
  filename), and SAF backup (`CreateDocument` + optional tmp-then-rename with injected provider
  contracts).
- **Device smoke (A70 `legacy` + Pixel `modern`):** TTS voice selection + cross-process cache
  readability, `.plpack` import from USB, reminder firing, and the rebuilt Review flow.

**Definition of Done for the project:** the pure + Robolectric suites are green for **both
`legacy` and `modern`** flavors, lint has no errors, and the device smoke checklist has been run on
both devices with no blocking defects.

---

## Delivery phases

**Phase 0 — Content track (runs in parallel, blocking only content, never code).**
Author core lessons with the skill; freeze the lesson JSON schema; build the deterministic
Markdown → JSON converter + atomic-card validator; produce lsn1/lsn2 as JSON plus the first authored
lessons as the bundled core pack. Code does **not** wait for 100 lessons.
**Definition of Done:** the converter round-trips lsn1/lsn2 (lsn2 emits expected warnings, no hard
errors), the validator enforces the hard bounds + B3 word bands + open-ended invariant, **`lsn1`
carries the authored `block: 3` and `lsn2` `block: 4`** (legacy pre-ladder numbers; the block field
is authored, not derived from `number`), and the assembled `core.plpack` validates with checksums.

1. **Phase 1 — Scaffold + pack + viewer.** Gradle project (tooling from `reminderApp`), Room
   content tables, `.plpack` format + installer + validator (single path for bundled and USB), the
   **first-run bundled core-pack install**, content store, lesson reader with progressive
   disclosure, Home dashboard (reading only, no SRS), `legacy`/`modern` flavors, Robolectric tests.
   **Definition of Done:** bundled pack installs via the repository initializer (no Room `onCreate`
   hook) and writes `LessonBodyEntity` before deriving cards; reader renders lsn1/lsn2
   (`lsn1` under authored `block: 3`, `lsn2` under authored `block: 4`); Robolectric import + Room
   tests green on both flavors.
2. **Phase 2 — TTS.** Offline Polish voice resolution + graceful degrade, pre-synthesis/cache keyed
   by `(voice, rate, pitch, text)` (validate cross-process readability; fall back to
   `getExternalFilesDir`/live synthesis) with `MediaPlayer` playback (`addSpeech` reserved, not wired
   in v1), per-type audio placement (audio-first front audio with text hidden until
   tap), replay + 0.75× slow, **shadowing mode**, best-effort word highlight.
   **Definition of Done:** offline voice selected (network voices rejected), audio plays on the
   correct side per card type, slow rate works, graceful degrade verified; device smoke on both
   devices. (Minimal-pair deck is **deferred to v1.1**.)
3. **Phase 3 — Import + merge + backup.** USB/SAF pack import UX, re-import merge/downgrade/refusal
   semantics (transactional: delete children-first, insert parents-first), uninstall "keep progress" vs "delete progress",
   JSON progress export/import (`schemaVersion` + merge vs override), TSV export, explicit Room
   migrations + checked-in schemas + migration test.
   **Definition of Done:** re-import preserves overlays and orphans removed lessons as `SUSPENDED`;
   higher/equal/lower version behavior + `minAppSchemaVersion` verified; backup/restore round-trips
   in Robolectric; migration test passes on both flavors.
4. **Phase 4 — SRS Review tab.** `Scheduler` seam + `Sm2Scheduler` implementing the full state
   machine, `CardState`/`ReviewLog`, 4 grades with interval labels, leech detection + "needs
   redesign" list, 24h-recall throttle, new/review caps, lazy day boundary, same-day floor, "words
   known", rebuilt Review screen, colorblind-safe grading, swipe + undo.
   **Definition of Done:** table-driven scheduler + deriver + validator tests green, each state ×
   grade transition and the same-day rule covered, undo restores prior `CardState`; UI device smoke.
5. **Phase 5 — Teaching flow + polish.** Two-role onboarding (default role `LEARNER`, v1 constant),
   teacher-mode answer keys, weekly quest/streak, dark mode, reduce-motion, keep-screen-on,
   accessibility pass, daily reminder polish (honors `dailyReminderEnabled`), final Home dashboard.
   **Definition of Done:** accessibility pass (TalkBack, 48dp, contrast), role switch persists,
   reminder honors its gate; device smoke on both flavors.

Phase 0 is deliberately decoupled: the app is useful for reading and audio before the SRS lands,
and the SRS is useful for any pack size, so neither blocks the other.

---

## Defaults (v1 constants)

The user said "go with your recommendation"; these are pinned as **v1 constants** (change requires a
deliberate revision, not a Phase-1 tweak).

**Pinned operational constants:**

- **Throttle:** `throttleActive` when **24h recall < 80% over ≥ 20 reviews**; while active the new
  cap reduces **toward zero** (min `0` new/day) and reviews continue. **Recovery:** once trailing
  24h recall is **≥ 80%** (or 24h passes with no qualifying reviews), restore the cap **+1 per local
  day** up to `newCapPerDay` — never a jump.
- **"Words known" threshold:** `intervalDays >= 21` (`wordsKnownMinIntervalDays`), `state = REVIEW`,
  suspended/leeches excluded.
- **Default role:** `LEARNER` (onboarding lets the user switch to `TEACHER`).
- **Reminder honors `dailyReminderEnabled`:** yes — `false` ⇒ never scheduled or posted (plus the
  `POST_NOTIFICATIONS` / channel gates).

1. **v1 lesson count: a small core pack**, not 100. Ship `lsn1`, `lsn2`, and the first authored
   lessons in the APK; the full 100 is the **content-track target** and ships as an **importable
   pack** as it is authored. **Do not block code on 100 lessons.**
2. **Level range: A0/A1 → B1** across the 8 blocks above; the **default band starts at A1** (the
   learner's profile says the A2 grocery lesson was a trial; A1 stays the default).
3. **Spine confinement (#8):** every lesson **declares its grammar job and ladder block** in JSON;
   free-topic or generated lessons are deferred (generation itself is deferred), so the app never
   has to render an unbounded lesson shape.
4. **One device:** v1 is a **single learner on her own phone**; **no sync**. JSON export/import is
   the interim transfer mechanism. Add a `profileId` only if a second device/profile is ever needed.
5. **Audio-to-Anki: open.** TSV cannot carry audio, so the exported Anki deck is text-only. Whether
   audio must travel to Anki is unresolved (the only honest reason to reconsider `.apkg`, which is
   otherwise a **NO unless audio-to-Anki forces reconsideration**).

---

## Identifiers (v1 constants)

| Item | Value | Status |
| ---- | ----- | ------ |
| App label | `legacy` = `Polish – A70`; `modern` = `Polish – Pixel` | v1 constant |
| Namespace / `R` class | `com.kimi.englishlessonapp` | v1 constant |
| `applicationId` | `legacy` = `com.kimi.englishlessonapp`; `modern` = `com.kimi.englishlessonapp.modern` | v1 constant |
| `minSdk` | `legacy` = 30 (A70); `modern` = 34 (Pixel) | v1 constant (mirrors `reminderApp`) |
| `compileSdk` / `targetSdk` | 36 | v1 constant |
| Build flavors | `device` dimension: `legacy` / `modern` | v1 constant (locked tooling reuse) |
| `versionCode` / `versionName` | `versionCode` = monotonically increasing `Int`; `versionName` = `MAJOR.MINOR.PATCH` (start `1.0.0`) | v1 constant |
| Signing | **Sideload only (not Play):** debug builds sign with the debug keystore; release builds sign with a **local release keystore** (kept out of the repo; secrets never committed) | v1 constant |
| `minifyEnabled` / R8 | **R8 enabled for release** (`minifyEnabled true`, `shrinkResources true`); debug is never minified. **Intentional deviation from the `reminderApp` baseline** — requires **keep rules** (Room/Kotlin metadata/reflection) and a **release smoke test** | v1 constant |
| `allowBackup` | `false` (offline personal app; no cloud/ADB backup of user state) | v1 constant |
| `room.schemaLocation` | `app/schemas` (checked-in Room schemas) | v1 constant |
| Distribution | Private / sideload only (no Play) | v1 constant |
| Test command | `./gradlew test`; `testLegacyDebugUnitTest` / `testModernDebugUnitTest` | v1 constant |

Toolchain is reused from `android/reminderApp/` (Docker JDK 21 + Android SDK, Gradle KTS + version
catalog, Room + KSP, DataStore, Robolectric). The host needs no JDK/Android SDK; builds run through
the container as in `reminderApp`.

---

## Open questions

- Audio-to-Anki (see Defaults #5) — reopen `.apkg` only if the answer is "audio must travel".
- Exact per-block lesson counts in the 100-lesson ladder — proposal above, content track owns it.
- Whether the core pack should be enlargeable by the user marking bundled packs as optional.
- Deferred online/LLM generation: **remind the user in early October 2026**; keep the
  `LessonSource` seam (`BundledAssetSource` / `ImportedPackSource` → future `GeneratedSource`).
- Pronunciation scoring / ASR (Vosk-pl) — deferred to a possible later phase.

---

## Sources

- `internal_skills/polish-lesson-creator/` — skill, lesson template, `a1-spine`, `lsn1`, `lsn2`.
- `android/reminderApp/SPEC.md` and `CLAUDE.md` — sibling tooling, flavors, Room/migration and
  WorkManager-reminder patterns, `SPEC.md` workflow.
- `memories/repo/polish-lesson-app.md` — locked architecture decisions, SRS addendum, research
  findings → planned P0 updates.
- Research streams (2026-09-14): learning science (FSRS vs SM-2 benchmarks), mobile UX/visual,
  Android implementation, Polish curriculum — summarized in the memory file.
