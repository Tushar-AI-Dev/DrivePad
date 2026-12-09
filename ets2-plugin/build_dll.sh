#!/bin/zsh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

mkdir -p dist

if command -v x86_64-w64-mingw32-g++ >/dev/null 2>&1; then
    COMPILER="x86_64-w64-mingw32-g++"
    "$COMPILER" -O2 -shared -static \
        -I sdk/include \
        src/drivepad_ets2_plugin.cpp \
        src/drivepad_ets2.def \
        -lws2_32 \
        -o dist/drivepad_ets2.dll
elif command -v zig >/dev/null 2>&1; then
    zig c++ -target x86_64-windows-gnu -O2 -shared \
        -I sdk/include \
        src/drivepad_ets2_plugin.cpp \
        src/drivepad_ets2.def \
        -lws2_32 \
        -o dist/drivepad_ets2.dll
else
    echo "Error: install mingw-w64 (brew install mingw-w64) or zig (brew install zig) to rebuild drivepad_ets2.dll."
    exit 1
fi

echo "Built $SCRIPT_DIR/dist/drivepad_ets2.dll"
