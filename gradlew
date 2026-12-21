#!/usr/bin/env sh
# Gradle 8.7 bootstrap launcher; uses Gradle from PATH or downloads a verified distribution.
set -eu
GRADLE_VERSION="8.7"
if command -v gradle >/dev/null 2>&1; then exec gradle "$@"; fi
if printenv GRADLE_USER_HOME >/dev/null 2>&1; then
    GRADLE_HOME_DIR="$(printenv GRADLE_USER_HOME)"
else
    GRADLE_HOME_DIR="$HOME/.gradle"
fi
CACHE_DIR="$GRADLE_HOME_DIR/wrapper/dists/no-cubes-sky-gradle-$GRADLE_VERSION"
INSTALL_DIR="$CACHE_DIR/gradle-$GRADLE_VERSION"
ZIP_FILE="$CACHE_DIR/gradle-$GRADLE_VERSION-bin.zip"
CHECKSUM_FILE="$ZIP_FILE.sha256"
DIST_URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
if [ ! -x "$INSTALL_DIR/bin/gradle" ]; then
    command -v curl >/dev/null 2>&1 || { echo "ERROR: curl is required." >&2; exit 1; }
    command -v unzip >/dev/null 2>&1 || { echo "ERROR: unzip is required." >&2; exit 1; }
    mkdir -p "$CACHE_DIR"
    echo "Downloading Gradle $GRADLE_VERSION..."
    curl --fail --location --silent --show-error "$DIST_URL" --output "$ZIP_FILE"
    curl --fail --location --silent --show-error "$DIST_URL.sha256" --output "$CHECKSUM_FILE"
    EXPECTED="$(awk '{print $1}' "$CHECKSUM_FILE")"
    if command -v sha256sum >/dev/null 2>&1; then
        ACTUAL="$(sha256sum "$ZIP_FILE" | awk '{print $1}')"
    else
        ACTUAL="$(shasum -a 256 "$ZIP_FILE" | awk '{print $1}')"
    fi
    if [ -z "$EXPECTED" ] || [ "$EXPECTED" != "$ACTUAL" ]; then
        echo "ERROR: Gradle checksum verification failed." >&2
        rm -f "$ZIP_FILE" "$CHECKSUM_FILE"
        exit 1
    fi
    unzip -q "$ZIP_FILE" -d "$CACHE_DIR"
    rm -f "$ZIP_FILE" "$CHECKSUM_FILE"
fi
exec "$INSTALL_DIR/bin/gradle" "$@"
