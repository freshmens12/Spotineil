#!/bin/bash
# Spotineil build script: runs all tests + debug assemble
# Usage: ./buildall.sh <logfile>
# Output: Reads printed "exit N" and test totals

set -e

LOGFILE="${1:-buildlog.txt}"
exec > >(tee -a "$LOGFILE") 2>&1

echo "=== Spotineil build started at $(date) ==="

# Set up environment
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Eclipse Adoptium/jdk-21.0.6.7-hotspot}"

cd "$(dirname "$0")"

echo "Running Gradle build + tests..."
./gradlew clean build app:assembleDebug

EXIT_CODE=$?

echo ""
echo "=== BUILD RESULTS ==="
echo "Exit code: $EXIT_CODE"
echo "Tests: completed (check output above for details)"
echo "APK: app/build/outputs/apk/debug/app-debug.apk"
echo "=== Build finished at $(date) ==="

exit $EXIT_CODE