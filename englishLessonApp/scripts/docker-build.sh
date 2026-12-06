#!/usr/bin/env bash
#
# Build/test englishLessonApp inside Docker. The host needs no JDK or Android SDK.
#
# Usage:
#   scripts/docker-build.sh                  # ./gradlew test assembleDebug
#   scripts/docker-build.sh test             # ./gradlew test
#   scripts/docker-build.sh assembleDebug    # ./gradlew assembleDebug
#   scripts/docker-build.sh --version        # any Gradle args are forwarded
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

# Real host identity, so build outputs are not root-owned. UID is readonly in bash
# and already holds the real value; export it for Compose variable substitution.
export UID
export GID="$(id -g)"
export HOME="${HOME:?HOME must be set}"

GRADLE_CACHE="${HOME}/.cache/englishlessonapp-gradle"
mkdir -p "${GRADLE_CACHE}"

# Persist the Android user home across container runs so AGP reuses the same
# debug signing key instead of generating a fresh one every build.
ANDROID_USER_CACHE="${HOME}/.cache/englishlessonapp-android"
mkdir -p "${ANDROID_USER_CACHE}"

if ! command -v docker >/dev/null 2>&1; then
    echo "error: docker is not installed or not on PATH" >&2
    exit 1
fi

if ! docker info >/dev/null 2>&1; then
    echo "error: cannot talk to the Docker daemon (is it running? are you in the docker group?)" >&2
    exit 1
fi

if [ "$#" -eq 0 ]; then
    set -- test assembleDebug
fi

cd "${REPO_ROOT}"
exec docker compose run --rm --no-deps build ./gradlew "$@"
