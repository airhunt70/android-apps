# android-apps

Three offline-first Android apps, each an independent Gradle project, sharing one repo:

| App | What it does | Engine |
|---|---|---|
| [`englishLessonApp/`](englishLessonApp/) | A0 English course for a Polish speaker: 50 micro-lessons (greetings → travel → everyday basics) read on screen and aloud | Kotlin + Compose, Room, SM-2 review, offline TTS, Markdown → `.plpack` content pipeline |
| [`polishLessonApp/`](polishLessonApp/) | Polish teacher-card lessons with a spaced-repetition review tab; shows the cards authored with the `polish-lesson-creator` skill | Same engine as above |
| [`reminderApp/`](reminderApp/) | Battery-friendly recurring reminders and a daily check-in checklist — built around "take the pills and actually follow through", plus a simple one-shot to-do backlog | Kotlin + Compose, alarms, Room |

No backend, no accounts, no network calls at runtime: all content ships inside the app and all
progress is stored locally in Room.

## Repository layout

```
android-apps/
├── englishLessonApp/   # own gradle wrapper, settings.gradle.kts, Dockerfile, content pipeline
├── polishLessonApp/    # own gradle wrapper, settings.gradle.kts, Dockerfile, content pipeline
└── reminderApp/        # own gradle wrapper, settings.gradle.kts, Dockerfile
```

There is no root Gradle build — each app is opened and built on its own. Each directory carries its
own `SPEC.md` (the design document) and the lesson apps carry `content/` (Markdown lessons plus the
`md2lesson` generator that produces the `.plpack` bundle shipped in `app/src/main/assets/packs/`).

## Build

JDK + Android SDK live in a Docker image, so the host only needs Docker:

```bash
cd englishLessonApp        # or polishLessonApp / reminderApp
scripts/docker-build.sh            # ./gradlew test assembleDebug
scripts/docker-build.sh test       # unit tests only
scripts/docker-build.sh assembleDebug
```

Without Docker, run `./gradlew` from the app directory with a local JDK 17+ and Android SDK.

The lesson apps build two flavors: `legacy` (minSdk 30) and `modern` (minSdk 34). Release signing
uses an optional local `keystore.properties`; without it the release build stays unsigned.
Keystores and signing properties are gitignored and are not part of this repository.

## Content pipeline (lesson apps only)

Lessons are authored as Markdown and compiled deterministically into a packed bundle:

```bash
cd englishLessonApp/content
python3 -m venv .venv
.venv/bin/pip install pytest jsonschema
.venv/bin/python -m md2lesson --pack lessons --out out/core.plpack
.venv/bin/python -m pytest tests -q
```

The generated `out/core.plpack` is copied to `app/src/main/assets/packs/core.plpack` and is
(re)installed on first run or when its version is newer than the installed one.
