# englishLessonApp — Specification

- **Status:** Implemented
- **Date:** 2026-09-14 (content), 2026-12-06 (this rewrite)
- **Owner:** airhunt70

## Purpose

An **offline** Android app that teaches beginner English (A0) to a single Polish-speaking learner,
built on the same engine as `polishLessonApp`: Kotlin + Jetpack Compose UI, Room storage, SM-2
spaced repetition, system TTS for audio, and a deterministic Markdown → `.plpack` content pipeline.

The learner is a Polish speaker. **Lesson sentences and vocabulary are English; teacher notes,
glosses and grammar explanations are Polish.** The app has no backend, no account and makes no
network calls at runtime.

## Content

- **50 lessons** authored as Markdown in `content/lessons/lsn1.md … lsn50.md`, delivered as one
  bundled `core` pack:
  - **Block 1 (1–8):** greetings, introductions, names, age, where you are from.
  - **Block 2 (9–30):** travel — airport, security, passport control, baggage, hotel, taxi, train,
    bus, directions, restaurant, café, shop, pharmacy, doctor, sightseeing.
  - **Block 3 (31–50):** everyday basics — numbers, time, days, dates, family, home, food, clothes,
    weather, seasons, routine, jobs, hobbies, `can`, supermarket, money, small talk.
- Every lesson follows the same section order: **Teacher notes → Warm-up → Story → Circle → Talk →
  Grammar → Practice → Speak → Close**. `Circle` questions carry their expected answer (`(yes)` /
  `(no)`); `Talk` lines are speaker-labelled with the English line and its Polish gloss.
- Header fields (`Level`, `Block`, `Grammar job`, `New words (max 8)`, `Recycle`) are part of the
  authoring contract and validated by the schema.

## Content pipeline

`content/md2lesson` compiles the Markdown lessons into a single `core.plpack` bundle, checked by
`lesson.schema.json` and a pytest suite:

```bash
cd content
python3 -m venv .venv && .venv/bin/pip install pytest jsonschema
.venv/bin/python -m md2lesson --pack lessons --out out/core.plpack
.venv/bin/python -m pytest tests -q
```

The bundle is copied to `app/src/main/assets/packs/core.plpack` and is installed on first run, or
re-installed when its version is newer than the installed one. Compilation is deterministic — the
same sources always produce the same bundle.

## App surface

| Area | Behaviour |
|---|---|
| Onboarding | First-run introduction, lesson pack install, reminder opt-in |
| Reader (`ui/reader`) | Section-per-card lesson reading, per-block and per-section colours, per-line TTS playback, compact play control |
| Review (`ui/review`, `srs/`) | SM-2 scheduling of new words, graded answers, due-today queue |
| Settings (`ui/settings`) | Text size, theme (custom static Material 3 theme, light and dark, no dynamic colour), reminder time, progress export/import |
| Study timer | Per-session timing surfaced to the learner |
| Accessibility | TalkBack labels on every actionable element, 48dp minimum targets, contrast-verified palettes, no colour-only status |

## Data & audio

- **Storage:** Room (`data/local`) holds lessons, per-lesson progress and review state; the app is
  fully usable offline and without any pack reinstall.
- **Audio:** the system **English** TTS voice, invoked per line; nothing is pre-recorded, so the app
  stays small and works with the voice already installed on the device.
- **Backup/export:** progress can be exported and re-imported (JSON), and vocabulary can be exported
  as Anki TSV.
- **Reminder:** one daily study reminder via AlarmManager, with a battery-optimisation hint on first
  run.

## Build & test

- Two flavors: `legacy` (minSdk 30, `com.kimi.englishlessonapp`) and `modern` (minSdk 34,
  `com.kimi.englishlessonapp.modern`); `targetSdk` 36.
- JDK and Android SDK live in the Docker image: `scripts/docker-build.sh [test|assembleDebug]`.
- Unit tests live under `app/src/test*` (67 test files) and cover the lesson parser and pack
  validator, pack install/uninstall/migration, SM-2 scheduling and the review queue, TTS voice
  selection and cache keys, reminder scheduling and re-arming, SAF-backed export/import with zip
  safety checks, theme palettes and contrast, and accessibility labels.
- Release signing is optional via a local `keystore.properties`; without it the release APK is
  unsigned. Neither keystores nor signing properties are committed.

## Out of scope

- No accounts, sync, cloud backup or telemetry.
- No authoring UI — lessons are authored in Markdown and compiled on a workstation.
- No speaking assessment: TTS reads the model lines, but the learner's pronunciation is not scored.

## Relationship to the other apps in this repository

`englishLessonApp` and `polishLessonApp` share the engine (reader, SRS, packs, backup, theme
system) but are separate Gradle projects with separate application IDs and content. `reminderApp`
is unrelated to either.
