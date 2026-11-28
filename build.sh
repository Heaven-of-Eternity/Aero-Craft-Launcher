#!/usr/bin/env bash
# 构建可分发包（Linux / macOS）：产物在 build/install/MinecraftLauncher
set -e
cd "$(dirname "$0")"
./gradlew installDist --console=plain
echo "构建完成：$(pwd)/build/install/MinecraftLauncher/bin/MinecraftLauncher"
