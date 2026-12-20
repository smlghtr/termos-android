# TermOS

A **~120 KB** Android terminal emulator that doubles as a home-screen launcher.
No AndroidX, no Compose, no WebView — one `Activity`, one `Canvas` terminal view,
one ~10 KB native library for the PTY.

```
release APK      120 KB
dex               74 KB
native lib    ~10 KB / ABI   (arm64-v8a, armeabi-v7a, x86_64)
minSdk 26  ·  targetSdk 35  ·  Kotlin 2.0 + C99  ·  MIT
```

[![build](https://github.com/smlghtr/termos-android/actions/workflows/build.yml/badge.svg)](https://github.com/smlghtr/termos-android/actions/workflows/build.yml)

## Why another terminal app?

* **Footprint first.** The whole app is smaller than most icon packs. Everything
  hot (grid, parser, renderer) is hand-written and allocation-free per frame; the
  shell runs on a real PTY owned by the app's own uid — no root, no Termux
  bootstrap, no `proot` on the default path.
* **Launcher, not a kiosk.** Registers as `CATEGORY_HOME`, but Android's status
  bar, notification shade, Recents and Back all keep working. You can always get
  back to the stock launcher (see *Safety*).
* **A keyboard built for shells.** Docked, zero-IME-lag, per-key long-press
  alternates, single-shot `CTRL`/`ALT` latches, and a plain-text layout file you
  can edit.
* **Apps from the prompt.** `!spot` or `app spot` launches Spotify; `app` alone
  opens an icon app drawer.

## Features (v0.1.0)

| Area | What you get |
| --- | --- |
| Terminal | Real PTY (`/dev/ptmx` + `fork`/`setsid`/`TIOCSCTTY`), `/system/bin/sh` (mksh), `TERM=xterm-256color`, `HOME`/`PREFIX`/`PATH`/`TMPDIR`/`ENV` wired to app-private dirs |
| VT engine | Cursor movement, `ED`/`EL`/`ICH`/`DCH`/`IL`/`DL`/`ECH`, scroll regions (`DECSTBM`), alt screen (`1049`/`47`), SGR 16/256/truecolor, bold/italic/underline/strike/inverse/dim, UTF-8 + wide (CJK/emoji) cells, 600-line scrollback, OSC 0/2 titles, DSR/DA replies |
| Rendering | Custom `Canvas` view; style-batched `drawText`; solid-block cursor; drag to scroll history, typing snaps back to live output |
| Keyboard | Docked `HackKeyboardView`: `ESC CTRL ALT TAB APPS MENU` toolbar, letters with long-press symbols, `SHIFT` lock, arrows/Home/End/PgUp/PgDn/Del, layout from `keyboard.conf` |
| App launching | Index of `CATEGORY_LAUNCHER` apps refreshed on package broadcasts, diacritic-insensitive fuzzy match, `!name` / `app name`, ☰ → Apps drawer with icons and search |
| Launcher | `HOME` + `DEFAULT`, `singleTask`, config-change handling so rotation never drops the shell, session held in `TermHolder` across activity recreation |
| Chrome | System bars never hidden; insets applied manually; top bar with window title, free RAM, clock and ☰ menu |
| Safety | `CrashGuard` safe-mode panel (3 crashes in 60 s), 5 taps on the clock → Android *home app* settings, `adb uninstall dev.termos.app` always works |

## Install

Grab the latest APK from **Releases**, or build it below.

```bash
adb install -r TermOS-0.1.0-release.apk
```

Open **TermOS**, then ☰ → **Set as home app** to make it your launcher.

### Safety: getting back to the stock launcher

1. ☰ → **Set as home app** (or tap the clock 5× quickly) → pick the old launcher.
2. If TermOS ever crashes 3× in a minute it boots into a **safe mode panel** with
   *Change home app*, *Open Android settings*, *Show last crash* and
   *Clear crash history & start terminal*.
3. Worst case from a PC: `adb uninstall dev.termos.app`.

## Using it

```sh
~ $ !wa            # launches WhatsApp (fuzzy: "wa" -> WhatsApp)
~ $ app spot       # same thing, explicit
~ $ app            # opens the app drawer
~ $ ls -la         # plain shell commands go to the shell
```

* Long-press a key for its alt symbol (`Q` → `1`, `S` → `!`, …).
* `CTRL` / `ALT` latch for the next keystroke only; `SHIFT` is a lock.
* Drag vertically on the terminal to scroll back.
* Back hides the keyboard, or sends `ESC` when the keyboard is already hidden.

### Keyboard layout

On first run `assets/keyboard.conf` is copied to
`Android/data/dev.termos.app/files/keyboard.conf` — edit it there and restart the
app. One row per line, `LABEL` or `LABEL=ALT` (long-press):

```
ESC CTRL ALT TAB APPS MENU
Q=1 W=2 E=3 R=4 T=5 Y=6 U=7 I=8 O=9 P=0
A=~ S=! D=@ F=# G=$ H=% J=^ K=& L=* BKSP
SHIFT Z=( X=) C=- V=_ B=+ N={ M=} /=\ ENTER
LEFT DOWN UP RIGHT HOME END PGUP PGDN DEL
```

Specials: `ESC CTRL ALT SHIFT TAB ENTER BKSP DEL INS SPACE UP DOWN LEFT RIGHT
HOME END PGUP PGDN F1..F12 APPS MENU KB`.

### Default rc

`assets/mkshrc` is seeded to `files/home/.mkshrc` and sourced via `$ENV`. It sets
`PS1` and the aliases `ll`, `la`, `l`, `..`, `home`, `cls`.

## Build

Requirements: JDK 17, Android SDK platform 35, build-tools 35.0.0, NDK
28.2.13676358, CMake 3.22.1.

```bash
./build.sh          # debug APK + signed release APK into dist/
```

or directly:

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

`build.sh` signs the release APK with `keystore/termos-release.jks` (alias
`termos`) when that file exists. **The keystore is not in the repo** — generate
your own before you publish builds:

```bash
keytool -genkeypair -v -keystore keystore/termos-release.jks -alias termos \
  -keyalg RSA -keysize 2048 -validity 10000
```

## Tests

```bash
./tools/run_vt_tests.sh    # 37 host-side VT parser/screen-model checks (JVM, no device)
./tools/run_pty_test.sh    # native PTY smoke test with a stub JNIEnv (needs gcc)
```

See [docs/TESTING.md](docs/TESTING.md) for coverage and the manual on-device
checklist.

## Docs

* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — modules, threading, memory budget, PTY lifecycle
* [docs/TESTING.md](docs/TESTING.md) — host tests + device checklist
* [docs/ROADMAP.md](docs/ROADMAP.md) — what v0.2 → v1.0 look like
* [CHANGELOG.md](CHANGELOG.md)

## License

MIT — see [LICENSE](LICENSE).
