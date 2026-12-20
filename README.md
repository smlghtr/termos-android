# TermOS

A tiny Android terminal **and** home-screen launcher. One activity, one native
library, no AndroidX/Compose, ~118 KB APK.

```
APK (release):  117 KB
dex:             74 KB
native lib:      ~10 KB per ABI (arm64-v8a, armeabi-v7a, x86_64)
minSdk 26 (Android 8) / targetSdk 35
```

## What v1 actually does

| Area | Implementation |
| --- | --- |
| Shell | Real PTY via `/dev/ptmx` + `fork`/`setsid`/`TIOCSCTTY` in `libtermos_pty.so`, runs `/system/bin/sh` (mksh) with `HOME`, `PREFIX`, `TERM=xterm-256color`, `PATH`, `ENV` |
| VT engine | Own compact parser (`TerminalEmulator.kt`): cursor/erase/insert/delete, scroll regions, alt screen (1049), SGR 16/256/truecolor, bold/italic/underline/strike/inverse, UTF-8 + wide chars, scrollback ring (600 lines), OSC titles, DSR/DA replies |
| Renderer | Custom `Canvas` view (`TerminalView.kt`), run-batched `drawText`, zero-allocation per frame, drag to scroll history |
| Keyboard | Built-in docked `HackKeyboardView`: per-key long-press alternates, single-shot CTRL/ALT latches, SHIFT lock, file-driven layout (`files/keyboard.conf`), APPS / MENU / KB keys |
| App launcher | `AppIndex` scans `CATEGORY_LAUNCHER` apps (+ package add/remove broadcasts), fuzzy search, `!spot` / `app spot` in the shell, ☰/APPS app drawer with icons |
| Launcher role | `CATEGORY_HOME` + `DEFAULT`, `launchMode=singleTask`, config-change handling so rotation never kills the shell, session kept in `TermHolder` across activity recreation |
| Escape hatch | `CrashGuard` (3 crashes in 60 s -> safe-mode panel with "Change home app", "Android settings", "Show last crash", "Clear & continue"); 5 taps on the clock opens Android home-app settings; Back hides keyboard then sends ESC |
| Always-available chrome | System status/nav bars stay visible (no immersive mode), insets applied manually, slim top bar with window title, free RAM, clock and ☰ menu |

## Install

```bash
adb install -r dist/TermOS-0.1.0-release.apk
```

Then open **TermOS**, use ☰ -> *Set as home app* if you want it as the launcher.
To go back to the stock launcher: press the ☰ menu (or 5-tap the clock)
-> *Set as home app* -> pick the old launcher. `adb uninstall dev.termos.app`
always works too.

## Build

```bash
./build.sh          # debug + signed release APK into dist/
```

Requires JDK 17, Android SDK platform 35, build-tools 35.0.0, NDK 28.2.13676358,
CMake 3.22.1 (all under `/workspace/android_build` in this sandbox).
Release signing uses `keystore/termos-release.jks` (alias `termos`, pass
`termos123`) — replace it with your own key before publishing anything.

## Keyboard layout

`app/src/main/assets/keyboard.conf` is copied to
`Android/data/dev.termos.app/files/keyboard.conf` on first run; edit it there
(one line per row, `LABEL` or `LABEL=ALT` for long-press).

```
ESC CTRL ALT TAB APPS MENU
Q=1 W=2 E=3 R=4 T=5 Y=6 U=7 I=8 O=9 P=0
A=~ S=! D=@ F=# G=$ H=% J=^ K=& L=* BKSP
SHIFT Z=( X=) C=- V=_ B=+ N={ M=} /=\ ENTER
LEFT DOWN UP RIGHT HOME END PGUP PGDN DEL
```

## Shell helpers

* `!spot` or `app spot` -> launch Spotify; `!` or `app` alone opens the app drawer.
* `~/.mkshrc` (seeded from assets) holds the aliases (`ll`, `la`, `..`, `home`, `cls`).

## Verified

* `./gradlew assembleDebug` / `assembleRelease` (R8) both clean; JNI symbols and
  `NativePty` native methods survive shrinking.
* VT engine: 32 host-side checks (wrap, CRLF, SGR 16/256/truecolor, scrollback,
  alt screen, ED/EL/ICH/DCH/IL/DL, scroll regions, UTF-8, wide chars, OSC title,
  DSR reply, resize, tabs, backspace, flags, RIS) — all pass.
* Native PTY: host build of `termos_pty.c` with a stub JNIEnv spawns `/bin/sh`
  on a real pty, applies window size (`stty size` -> `24 80`), echoes output and
  reports exit code 7 — passes.
* Not yet run on a physical device/emulator in this sandbox (no KVM).

## Next (v2 ideas)

* Foreground service + separate `:pty` process so the shell survives process death
  (and a "Android-side kill switch" for it).
* true `wm size` / font reflow, kitty keyboard protocol, mouse reporting.
* on-demand `proot` distro installer (`distro install alpine|debian|arch`).
* modifier remap for hardware keys, notification-stream command.
