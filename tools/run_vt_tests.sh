#!/usr/bin/env bash
# Compile TerminalEmulator.kt + VtTests.kt on the JVM and run the VT checks.
# Needs a JDK and a Gradle cache that already contains the Kotlin 2.0.21 compiler
# (i.e. run ./gradlew assembleDebug once first).
set -euo pipefail
cd "$(dirname "$0")"

JAVA_BIN="${JAVA_HOME:-/usr}/bin/java"
[ -x "$JAVA_BIN" ] || JAVA_BIN=java
GRADLE_CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
KT_VERSION="${KT_VERSION:-2.0.21}"

find_jar() { find "$GRADLE_CACHE" -name "$1" 2>/dev/null | head -1; }

KC=$(find_jar "kotlin-compiler-embeddable-$KT_VERSION.jar")
KS=$(find_jar "kotlin-stdlib-$KT_VERSION.jar")
[ -n "$KC" ] && [ -n "$KS" ] || {
  echo "Kotlin $KT_VERSION jars not found in $GRADLE_CACHE" >&2
  echo "Run ./gradlew assembleDebug first (or set GRADLE_USER_HOME)." >&2
  exit 1
}
COR=$(find_jar "kotlinx-coroutines-core-jvm-*.jar")
TROVE=$(find_jar "trove4j-*.jar")
ANN=$(find "$GRADLE_CACHE" -name "annotations-*.jar" 2>/dev/null | grep -i jetbrains | head -1)

rm -rf build && mkdir -p build
"$JAVA_BIN" -cp "$KC:$KS:$COR:$TROVE:$ANN" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  ../app/src/main/java/dev/termos/app/TerminalEmulator.kt ../app/src/main/java/dev/termos/app/Theme.kt ../app/src/main/java/dev/termos/app/Colors.kt ../app/src/main/java/dev/termos/app/Keys.kt ../app/src/main/java/dev/termos/app/AsciiFont.kt VtTests.kt -no-stdlib -cp "$KS" -d build
"$JAVA_BIN" -cp "build:$KS" VtTestsKt
