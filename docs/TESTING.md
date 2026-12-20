# Testing

Nothing here needs an emulator. The two host harnesses compile the real sources
against a JVM / a stub `JNIEnv` and assert behaviour.

## 1. VT parser + screen model — `tools/run_vt_tests.sh`

Compiles `app/src/main/java/dev/termos/app/TerminalEmulator.kt` plus
`tools/VtTests.kt` with the Kotlin compiler from the Gradle cache and runs 52
checks:

| Group | Checks |
| --- | --- |
| Output | plain text, cursor advance, CRLF, autowrap at the right margin |
| Cursor / erase | `CUP`, `CHA`, `EL0`, `ED2`, backspace, tabs |
| SGR | red fg, reset, 256-colour, truecolor, bold/italic/inverse flags |
| Scrollback | size, content, visible rows after scroll |
| Alt screen | enters, restores, restores content |
| Editing | `ICH`, `DCH`, `IL`, `DL` (via escaping) |
| Regions | `DECSTBM` + line feed scrolls only inside the region |
| Text | UTF-8 multibyte, wide CJK cell + cursor width |
| Protocol | OSC title, DSR `\e[6n` reply |
| Resize | keeps top-left content, updates dims |
| Reset | `RIS` (`ESC c`) |
| Key encoding | lowercase/uppercase, `CTRL`+key (incl. uppercase letters), `ALT`+key, arrows, `CTRL`/`ALT` arrow modifiers, `ENTER`, `BKSP`, `DEL`, action keys return null |
| ASCII font | 15-char glyphs, initial-letter pick, fallback, bit lookup |

Run it after touching `TerminalEmulator.kt`. The harness has no Android
dependency by design — keep it that way (no `android.*` imports in the emulator).

## 2. Native PTY — `tools/run_pty_test.sh`

`tools/jni.h` is a ~40-line fake `JNIEnv`; `tools/ptytest.c` drives the real
`termos_pty.c` on a Linux host and checks:

* `createSubprocess` returns a live fd and pid,
* the child sees a tty (`tty` prints `/dev/pts/N`),
* `TIOCSWINSZ` took effect (`stty size` → `24 80`),
* output crosses the master fd,
* exit status 7 propagates through `waitFor`.

This catches the classic failures (missing `setsid`, wrong `TIOCSCTTY`, losing
the controlling terminal, broken `winsize`) without a device.

## 3. Build checks

```bash
./build.sh
# or
./gradlew assembleDebug assembleRelease
```

Both must stay warning-clean for Kotlin errors, and after R8 the dex must still
contain the JNI entry points:

```bash
$ANDROID_HOME/build-tools/35.0.0/dexdump app/build/outputs/apk/release/app-release-unsigned.apk \
  | grep -A2 "NativePty"
$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-nm -D --defined-only \
  app/build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib/arm64-v8a/libtermos_pty.so \
  | grep Java_
```

Expected: 7 `Java_dev_termos_app_NativePty_*` symbols.

## 4. On-device checklist (not yet automated)

These have **not** been exercised on real hardware yet — no KVM/device in the
build sandbox. Work through it after the first `adb install`:

- [ ] `/system/bin/sh` prompt shows; `tty` says `/dev/pts/N`
- [ ] `stty size` matches the visible rows/cols; rotate → prompt still alive, size updates
- [ ] `vi`/`less`/`top` render, `Ctrl+C`, `Ctrl+Z`/`fg` work
- [ ] long `ls --color` scrolls; drag back shows history; typing snaps to bottom
- [ ] `!wa` / `app wa` launches an app; `app` opens the drawer; unknown name prints the error
- [ ] keyboard: long-press alts, `CTRL` one-shot, `SHIFT` lock, `APPS`/`MENU`
- [ ] edit `keyboard.conf`, restart, layout changes
- [ ] set as home app; press Home from another app → same session, no new shell
- [ ] status bar pull-down + Recents still work while TermOS is home
- [ ] 5 taps on the clock opens Android's home-app picker; switch back to stock launcher
- [ ] `adb shell am force-stop dev.termos.app`; relaunch → clean start, new shell
- [ ] crash loop simulation (e.g. temporary `throw` in `onCreate`) → safe-mode panel appears
- [ ] `dumpsys meminfo dev.termos.app` → PSS in the low tens of MB

## CI

`.github/workflows/build.yml` installs JDK 17 + SDK 35 + NDK + CMake, runs both
host harnesses, then builds the debug APK and uploads it as an artifact.
