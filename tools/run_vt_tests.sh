#!/usr/bin/env bash
# Compile TerminalEmulator.kt + VtTests.kt on the JVM and run the VT checks.
set -euo pipefail
cd "$(dirname "$0")"
JAVA=/workspace/android_build/jdk/bin/java
GRADLE_CACHE=/opt/data/.gradle/caches/modules-2/files-2.1
KC=$(find "$GRADLE_CACHE/org.jetbrains.kotlin/kotlin-compiler-embeddable" -name "kotlin-compiler-embeddable-2.0.21.jar" | head -1)
KS=$(find "$GRADLE_CACHE/org.jetbrains.kotlin/kotlin-stdlib" -name "kotlin-stdlib-2.0.21.jar" | head -1)
COR=$(find "$GRADLE_CACHE" -name "kotlinx-coroutines-core-jvm-*.jar" | head -1)
TROVE=$(find "$GRADLE_CACHE" -name "trove4j-*.jar" | head -1)
ANN=$(find "$GRADLE_CACHE" -name "annotations-*.jar" | grep -i jetbrains | head -1)
rm -rf build && mkdir -p build
"$JAVA" -cp "$KC:$KS:$COR:$TROVE:$ANN" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  ../app/src/main/java/dev/termos/app/TerminalEmulator.kt VtTests.kt -no-stdlib -cp "$KS" -d build
"$JAVA" -cp "build:$KS" VtTestsKt
