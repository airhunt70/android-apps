# CLAUDE.md — reminderApp

> Scoped orientation for the `android/reminderApp/` subproject. Keep this short — depth lives in
> [SPEC.md](SPEC.md).

## What this is

A greenfield, standalone Android app: a lightweight, battery-friendly recurring-reminder /
checklist app (primary use case: taking pills) with a secondary "To Do" backlog. Kotlin +
Jetpack Compose + Material 3 + Room. No network, no backend, no database server.

## This app is NOT the Python trading bot

The root [`CLAUDE.md`](../../CLAUDE.md) describes a Python BTC trading bot. **None of it applies
here.** In particular, the following are **explicitly not applicable** to this subproject:

- `black`, `flake8`, `mypy`, `pytest`, and the `backend/` package
- Python conventions, the trading bot's `bot/` package, prompts, or JSON-file state
- Any dependency or command from the Python project

Do not apply root Python tooling or conventions to this app. When the two conflict, this file and
[SPEC.md](SPEC.md) win for anything under `android/reminderApp/`.

## Repo-wide rules that DO still apply

- **Memory:** repo-local memory lives in `memories/repo/` — one topic per file, kebab-case
  filename, no frontmatter. Do not write project memory to the harness's global user-level store.
- **Workflow:** user stories → spec → implementation → review. Skills live in
  [`.claude/skills/`](../../.claude/skills/). Invoke the relevant skill rather than improvising.
- **Permissions:** the root [`rkInstructions.md`](../../rkInstructions.md) rules apply — always
  ask before editing files; no destructive commands; never touch secrets; ask before adding a
  dependency; do not commit or push unless explicitly asked.

## Commands

The host needs no JDK or Android SDK — the toolchain runs in Docker (JDK 21 + Android SDK).
Build the image once, then run Gradle through the container:

- `docker compose build` — build the toolchain image (once, or after Dockerfile changes)
- `scripts/docker-build.sh` — `./gradlew test assembleDebug` (default)
- `scripts/docker-build.sh test` — unit tests
- `scripts/docker-build.sh assembleDebug` — build the debug APK

Any arguments are forwarded to `./gradlew`, e.g. `scripts/docker-build.sh --version`.
The Gradle cache persists in `~/.cache/reminderapp-gradle`.

The app itself is described in [SPEC.md](SPEC.md).
