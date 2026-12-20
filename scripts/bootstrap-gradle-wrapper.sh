#!/usr/bin/env bash
# Generates the OFFICIAL Gradle wrapper files (gradlew, gradlew.bat, gradle/wrapper/gradle-wrapper.jar)
# when gradle-wrapper.jar is not committed yet. Used by CI; you can also run it locally once and commit the result.
#
#   scripts/bootstrap-gradle-wrapper.sh            # uses `gradle` from PATH, or downloads Gradle $GRADLE_VERSION
#
set -euo pipefail

GRADLE_VERSION="${GRADLE_VERSION:-8.11.1}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

if command -v gradle >/dev/null 2>&1; then
  GRADLE_BIN="$(command -v gradle)"
  echo "Using Gradle from PATH: $("$GRADLE_BIN" --version | grep -m1 '^Gradle')"
else
  echo "No gradle on PATH – downloading Gradle ${GRADLE_VERSION}"
  curl -fsSL "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" -o "$WORK/gradle.zip"
  unzip -q "$WORK/gradle.zip" -d "$WORK"
  GRADLE_BIN="$WORK/gradle-${GRADLE_VERSION}/bin/gradle"
fi

mkdir -p "$WORK/wrapper-project"
( cd "$WORK/wrapper-project" && "$GRADLE_BIN" wrapper --gradle-version "$GRADLE_VERSION" --no-daemon --console=plain )

mkdir -p "$ROOT/gradle/wrapper"
cp "$WORK/wrapper-project/gradle/wrapper/gradle-wrapper.jar" "$ROOT/gradle/wrapper/gradle-wrapper.jar"
cp "$WORK/wrapper-project/gradlew" "$ROOT/gradlew"
cp "$WORK/wrapper-project/gradlew.bat" "$ROOT/gradlew.bat"
chmod +x "$ROOT/gradlew"
# keep our pinned distribution URL
sed -i "s#^distributionUrl=.*#distributionUrl=https\\\\://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip#" "$ROOT/gradle/wrapper/gradle-wrapper.properties"
echo "Wrapper generated: $ROOT/gradle/wrapper/gradle-wrapper.jar"
