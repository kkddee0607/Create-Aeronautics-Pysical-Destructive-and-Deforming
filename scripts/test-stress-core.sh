#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew test --tests 'com.physicaldestroydeform.stress.*' --no-daemon
