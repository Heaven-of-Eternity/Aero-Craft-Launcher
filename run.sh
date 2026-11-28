#!/usr/bin/env bash
# 一键运行（Linux / macOS）：需要 JDK 21+
set -e
cd "$(dirname "$0")"
./gradlew run --console=plain
