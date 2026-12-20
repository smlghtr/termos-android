#!/usr/bin/env bash
# Build TermOS: debug APK + (optionally signed) release APK into dist/
#
# Toolchain resolution: uses JAVA_HOME / ANDROID_HOME if already exported,
# otherwise falls back to the standard sandbox install under /workspace/android_build.
set -euo pipefail

SANDBOX=/workspace/android_build
if [ -z "${JAVA_HOME:-}" ] && [ -x "$SANDBOX/jdk/bin/java" ]; then export JAVA_HOME="$SANDBOX/jdk"; fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$SANDBOX/sdk" ]; then export ANDROID_HOME="$SANDBOX/sdk"; fi
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
export PATH="${JAVA_HOME:-}/bin:${ANDROID_HOME:-}/platform-tools:$PATH"

cd "$(dirname "$0")"

[ -n "${ANDROID_HOME:-}" ] || { echo "ANDROID_HOME is not set" >&2; exit 1; }
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew --console=plain --no-daemon assembleDebug

BT="${ANDROID_HOME}/build-tools/${BUILD_TOOLS_VERSION:-35.0.0}"
KS="keystore/termos-release.jks"
STOREPASS="${TERMOS_STOREPASS:-termos123}"
VERSION="${TERMOS_VERSION:-0.2.0}"

mkdir -p dist
if [ -f "$KS" ]; then
  ./gradlew --console=plain --no-daemon assembleRelease
  "$BT/apksigner" sign \
    --ks "$KS" --ks-pass "pass:$STOREPASS" --key-pass "pass:$STOREPASS" --ks-key-alias termos \
    --out "dist/TermOS-$VERSION-release.apk" \
    app/build/outputs/apk/release/app-release-unsigned.apk
  "$BT/apksigner" verify "dist/TermOS-$VERSION-release.apk"
else
  echo "note: $KS not found — skipping signed release build" >&2
fi

cp app/build/outputs/apk/debug/app-debug.apk "dist/TermOS-$VERSION-debug.apk"

ls -l dist/
echo "BUILD_OK"
