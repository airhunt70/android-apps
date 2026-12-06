# English Lessons (englishLessonApp)

An offline Android app for learning English from scratch (A0), built on the same engine as
`polishLessonApp`: Kotlin + Jetpack Compose UI, Room, SM-2 review, offline TTS, and a deterministic
Markdown → `.plpack` content pipeline.

The learner is a Polish speaker; the UI, teacher notes, and grammar explanations are in Polish,
while the lesson sentences and vocabulary are English.

## What ships

- **50 A0 lessons** in one bundled `core` pack (`content/lessons/lsn1.md` … `lsn50.md`):
  - 1–8: greetings, introductions, names, age, where you are from
  - 9–30: travel — airport, security, passport control, baggage, hotel, taxi, train, bus,
    directions, restaurant, café, shop, pharmacy, doctor, sightseeing
  - 31–50: everyday basics — numbers, time, days, dates, family, home, food, clothes, weather,
    seasons, routine, jobs, hobbies, `can`, supermarket, money, small talk
- Offline audio through the system **English** TTS voice.
- Daily reminder, progress export/import, and Anki TSV export.

## Build

The host needs Docker; the JDK and Android SDK live in the image.

```bash
scripts/docker-build.sh                 # ./gradlew test assembleDebug
scripts/docker-build.sh test            # unit tests only
scripts/docker-build.sh assembleDebug   # debug APKs for both flavors
```

Two flavors: `legacy` (minSdk 30) and `modern` (minSdk 34). Release signing uses an optional local
`keystore.properties`; without it the release APK stays unsigned.

## Content pipeline

```bash
cd content
python3 -m venv .venv
.venv/bin/pip install pytest jsonschema
.venv/bin/python -m md2lesson --pack lessons --out out/core.plpack
.venv/bin/python -m pytest tests -q
```

The generated `content/out/core.plpack` is copied to
`app/src/main/assets/packs/core.plpack`; it is reinstalled on first run or when its version is
newer than the installed one.

## Actors in lessons

Dialogues use neutral labels: `Ona` (the learner) and `Ty` (the person leading the practice), or a
service role such as `Sprzedawca`, `Kelner`, `Recepcjonista`, `Kierowca`, `Urzędnik`, `Lekarz`.
The parser and schema accept any short speaker label.
