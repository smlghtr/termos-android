#!/usr/bin/env bash
# Build TermOS: debug APK + signed release APK into dist/
set -euo pipefail

export JAVA_HOME=/workspace/android_build/jdk
export ANDROID_HOME=/workspace/android_build/sdk
export ANDROID_SDK_ROOT=/workspace/android_build/sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

cd "$(dirname "$0")"

echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew --console=plain --no-daemon assembleDebug

BT="$ANDROID_HOME/build-tools/35.0.0"
KS="keystore/termos-release.jks"
STOREPASS="${TERMOS_STOREPASS:-termos123}"

if [ -f "$KS" ]; then
  ./gradlew --console=plain --no-daemon assembleRelease
  mkdir -p dist
  "$BT/apksigner" sign \
    --ks "$KS" --ks-pass "pass:$STOREPASS" --key-pass "pass:$STOREPASS" --ks-key-alias termos \
    --out dist/TermOS-release.apk \
    app/build/outputs/apk/release/app-release-unsigned.apk
  "$BT/apksigner" verify dist/TermOS-release.apk
fi

mkdir -p dist
cp app/build/outputs/apk/debug/app-debug.apk dist/TermOS-debug.apk

ls -l dist/
echo "BUILD_OK"
