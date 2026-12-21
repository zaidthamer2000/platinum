#!/usr/bin/env bash
# Generate the official Gradle Wrapper files when gradle-wrapper.jar is absent.
# Run from any directory: bash scripts/bootstrap-gradle-wrapper.sh
set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd -- "${SCRIPT_DIR}/.." && pwd)"
PROPERTIES="${ROOT}/gradle/wrapper/gradle-wrapper.properties"

for cmd in curl unzip awk grep sed; do
  command -v "$cmd" >/dev/null 2>&1 || {
    echo "ERROR: Required command not found: $cmd" >&2
    exit 1
  }
done

if [[ ! -f "$PROPERTIES" ]]; then
  echo "ERROR: Missing ${PROPERTIES}" >&2
  exit 1
fi

# Read the distribution URL from the project's existing wrapper configuration.
DISTRIBUTION_URL="$(awk -F= '$1 == "distributionUrl" { sub(/^[^=]*=/, ""); print; exit }' "$PROPERTIES")"
if [[ -z "$DISTRIBUTION_URL" ]]; then
  echo "ERROR: distributionUrl is missing from ${PROPERTIES}" >&2
  exit 1
fi
# Java properties files escape the colon in https\://; normalize it for shell use.
DISTRIBUTION_URL="${DISTRIBUTION_URL//\\:/ :}"
DISTRIBUTION_URL="${DISTRIBUTION_URL// :/:}"

if [[ "$DISTRIBUTION_URL" =~ gradle-([0-9][0-9A-Za-z.+-]*)-(bin|all)\.zip ]]; then
  GRADLE_VERSION="${BASH_REMATCH[1]}"
  DISTRIBUTION_TYPE="${BASH_REMATCH[2]}"
else
  echo "ERROR: Cannot extract Gradle version/type from distributionUrl: ${DISTRIBUTION_URL}" >&2
  exit 1
fi

WORK="$(mktemp -d)"
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT

GRADLE_BIN=""
if command -v gradle >/dev/null 2>&1; then
  PATH_VERSION="$(gradle --version 2>/dev/null | awk '/^Gradle / { print $2; exit }' || true)"
  if [[ "$PATH_VERSION" == "$GRADLE_VERSION" ]]; then
    GRADLE_BIN="$(command -v gradle)"
  else
    echo "Gradle on PATH is ${PATH_VERSION:-unknown}; project requires ${GRADLE_VERSION}."
  fi
fi

if [[ -z "$GRADLE_BIN" ]]; then
  echo "Downloading the project's configured Gradle ${GRADLE_VERSION} distribution..."
  curl --fail --location --silent --show-error --retry 3 \
    "$DISTRIBUTION_URL" -o "$WORK/gradle-distribution.zip"
  unzip -q "$WORK/gradle-distribution.zip" -d "$WORK/gradle-dist"
  GRADLE_BIN="$WORK/gradle-dist/gradle-${GRADLE_VERSION}/bin/gradle"
  if [[ ! -x "$GRADLE_BIN" ]]; then
    echo "ERROR: Downloaded Gradle executable not found: ${GRADLE_BIN}" >&2
    exit 1
  fi
fi

# Gradle 9 requires a recognizable build. Create a minimal temporary project,
# rather than invoking the wrapper task from an empty directory.
TEMP_PROJECT="$WORK/wrapper-project"
mkdir -p "$TEMP_PROJECT"
cat > "$TEMP_PROJECT/settings.gradle" <<'GRADLE'
rootProject.name = 'gradle-wrapper-bootstrap'
GRADLE
cat > "$TEMP_PROJECT/build.gradle" <<'GRADLE'
// Minimal build used only to generate the Gradle Wrapper.
GRADLE

(
  cd "$TEMP_PROJECT"
  "$GRADLE_BIN" wrapper \
    --gradle-version "$GRADLE_VERSION" \
    --distribution-type "$DISTRIBUTION_TYPE" \
    --no-daemon \
    --console=plain
)

GENERATED="$TEMP_PROJECT/gradle/wrapper/gradle-wrapper.jar"
for file in "$GENERATED" "$TEMP_PROJECT/gradlew" "$TEMP_PROJECT/gradlew.bat"; do
  if [[ ! -s "$file" ]]; then
    echo "ERROR: Gradle did not generate a required wrapper file: $file" >&2
    exit 1
  fi
done

# Install only the wrapper JAR and launchers. Keep the repository's original
# gradle-wrapper.properties intact, including any checksum or custom settings.
mkdir -p "$ROOT/gradle/wrapper"
install -m 0644 "$GENERATED" "$ROOT/gradle/wrapper/gradle-wrapper.jar"
install -m 0755 "$TEMP_PROJECT/gradlew" "$ROOT/gradlew"
install -m 0644 "$TEMP_PROJECT/gradlew.bat" "$ROOT/gradlew.bat"

# Confirm the committed properties still point to the same distribution.
FINAL_URL="$(awk -F= '$1 == "distributionUrl" { sub(/^[^=]*=/, ""); print; exit }' "$PROPERTIES")"
if [[ "$FINAL_URL" != "${DISTRIBUTION_URL//:/\\:}" && "$FINAL_URL" != "$DISTRIBUTION_URL" ]]; then
  echo "ERROR: Existing gradle-wrapper.properties changed unexpectedly." >&2
  exit 1
fi

echo "Gradle Wrapper generated successfully."
echo "Gradle version: ${GRADLE_VERSION} (${DISTRIBUTION_TYPE})"
echo "Wrapper JAR: ${ROOT}/gradle/wrapper/gradle-wrapper.jar"
echo "Existing gradle-wrapper.properties was preserved."
