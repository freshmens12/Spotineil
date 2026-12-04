#!/bin/bash
# Ready check - verify the project can build

set -e

./gradlew tasks --quiet | grep -i "assemble\|test" > /dev/null && echo "Build system ready" || echo "Build system issues"