#!/bin/sh
#
# Gradle start-up script for POSIX shells (minimal, standard-behaviour wrapper launcher).
# If gradle/wrapper/gradle-wrapper.jar is missing, the CI workflow (or scripts/bootstrap-gradle-wrapper.sh)
# generates the official wrapper files; see docs/GITHUB_BUILD.md.

# Resolve APP_HOME (follow symlinks).
app_path=$0
while [ -h "$app_path" ]; do
    ls=$( ls -ld "$app_path" )
    link=${ls#*' -> '}
    case $link in
        /*) app_path=$link ;;
        *) app_path=$( dirname "$app_path" )/$link ;;
    esac
done
APP_HOME=$( cd "$( dirname "$app_path" )" > /dev/null && pwd -P ) || exit

CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar
if [ ! -f "$CLASSPATH" ]; then
    echo "ERROR: $CLASSPATH is missing." >&2
    echo "Run scripts/bootstrap-gradle-wrapper.sh (needs a Gradle install) or let the GitHub Actions workflow generate it." >&2
    exit 1
fi

# Locate Java.
if [ -n "$JAVA_HOME" ]; then
    if [ -x "$JAVA_HOME/jre/sh/java" ]; then JAVACMD=$JAVA_HOME/jre/sh/java; else JAVACMD=$JAVA_HOME/bin/java; fi
    if [ ! -x "$JAVACMD" ]; then
        echo "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME" >&2
        exit 1
    fi
else
    JAVACMD=java
    if ! command -v java > /dev/null 2>&1; then
        echo "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH." >&2
        exit 1
    fi
fi

# Word-splitting of JAVA_OPTS / GRADLE_OPTS is intentional (same as the stock script for simple values).
# shellcheck disable=SC2086
exec "$JAVACMD" -Xmx64m -Xms64m $JAVA_OPTS $GRADLE_OPTS \
    "-Dorg.gradle.appname=gradlew" \
    -classpath "$CLASSPATH" \
    org.gradle.wrapper.GradleWrapperMain \
    "$@"
