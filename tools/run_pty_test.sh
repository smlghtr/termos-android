#!/usr/bin/env bash
# Host-side check of the native PTY code using a stub JNIEnv (needs gcc).
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build && mkdir -p build
cp ../app/src/main/cpp/termos_pty.c build/
cp jni.h ptytest.c build/
cd build
gcc -O1 -D_GNU_SOURCE -Wall -Wno-unused-parameter -o ptytest ptytest.c -I. 2>/dev/null
./ptytest
