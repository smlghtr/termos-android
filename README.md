# TermOS

A **~137 KB** Android terminal emulator that doubles as a home-screen launcher.
No AndroidX, no Compose, no WebView: plain `View`s, one native library for the
PTY, your own VT engine.

```
release APK      137 KB
dex               75 KB
native lib    ~10 KB / ABI   (arm64-v8a, armeabi-v7a, x86_64)
minSdk 26  ·  targetSdk 35  ·  Kotlin 2.0 + C99  ·  MIT
```

[![build](https://github.com/smlghtr/termos-android/actions/workflows/build.yml/badge.svg)](https://github.com/smlghtr/termos-android/actions/workflows/build.yml)

## What it looks like

A horizontal pager: **dashboard** (widgets + pinned shortcuts) → **terminal** →
**app pages** (blocky ASCII tiles, 16 per page).

```
│ termos                          1840MB · 14:32 · 1/4 │   ← top bar
│ ┌date──────┐ ┌battery┐ ┌memory┐ ┌shell┐                │
│ │Sat 20 Dec│ │ 84% ⚡ │ │3.1 GB│ │  >_  │                │   dashboard:
│ │   14:32  │ │       │ │      │ │      │                │   widgets
│ └──────────┘ └───────┘ └──────┘ └──────┘                │   + pinned
│ shortcuts                                               │   shortcuts
│ ┌────┐ ┌────┐ ┌────┐ ┌────┐                             │
│ │ ██ │ │ ██ │ │ ██ │ │ ██ │   3×5 block glyphs          │
│ │S ██│ │W ██│ │Y ██│ │C ██│   + label                   │
│ └────┘ └────┘ └────┘ └────┘                             │
│ apps ▸   terminal ›   settings                          │
└─────────────────────────────────────────────────────────┘
```

* **Dashboard** — clock/date, battery, free RAM and a `>_` shell widget (each
  toggleable), pinned app shortcuts, and buttons for apps/terminal/settings.
* **Terminal** — real PTY, own VT engine, 600-line scrollback, docked hacker
  keyboard (or your system IME).
* **App pages** — every installed app as a blocky ASCII tile, tap to launch,
  long-press to pin / app info.

## Features (v0.2.0)

| Area | What you get |
| --- | --- |
| Terminal | PTY via `/dev/ptmx` + `fork`/`setsid`/`TIOCSCTTY`, `/system/bin/sh` (mksh), `TERM=xterm-256color`; own parser: cursor/erase/insert/delete, scroll regions, alt screen, SGR 16/256/truecolor, bold/italic/underline/strike/inverse, UTF-8 + wide cells, 600-line scrollback, OSC titles, DSR/DA replies |
| Rendering | Custom `Canvas` view, style-batched `drawText`, coalesced redraws, drag to scroll history |
| Keyboard | Built-in docked keyboard: lowercase by default, one-shot SHIFT + caps lock on double-tap, single-shot CTRL/ALT, long-press alternates, weighted keys, haptics, layout from `keyboard.conf` — **or** your device IME (Settings → Keyboard) |
| Themes | 8 schemes (TermOS, Dracula, Nord, Gruvbox, Solarized, Matrix, AMOLED, Paper) for terminal + keyboard + chrome + tiles |
| Launcher | `HOME` + `DEFAULT`, `singleTask`, session survives rotation/recreation; home pages with built-in widgets, pinned shortcuts, multi-page ASCII app grid |
| App launching | `!spot` / `app spot` from the prompt, ☰ / `apps ▸` drawer with search, tiles with pin/unpin |
| Settings | ☰ → TermOS settings: theme, font size, keyboard mode + height, start page, widget toggles, clear pins, system shortcuts |
| Safety | `CrashGuard` safe-mode panel (3 crashes/60 s), 5 taps on the status text → Android home-app picker, `adb uninstall dev.termos.app` always works |

## Install

Grab the latest APK from **Releases**, or build it (below).

```bash
adb install -r TermOS-0.2.0-release.apk
```

Open **TermOS**, then ☰ → **Home app (system)** (or 5 taps on the status text) to
make it your launcher.

### Safety: getting back to the stock launcher

1. ☰ → **Home app (system)** → pick the old launcher (or tap the status text 5×).
2. Crash loop → **safe mode panel** with *Change home app*, *Open Android
   settings*, *Show last crash*, *Clear crash history & start terminal*.
3. From a PC: `adb uninstall dev.termos.app`.

## Using it

```sh
~ $ !wa            # launches WhatsApp (fuzzy)
~ $ app spot       # same, explicit
~ $ app            # apps drawer
~ $ ls -la         # shell command
```

* Swipe ↔ between dashboard, terminal and app pages.
* Long-press a key for its alt symbol; SHIFT once = one capital, twice = caps.
* Long-press a tile: pin / launch / app info.
* Back: hide keyboard → dashboard → send ESC.

Full references: **[docs/COMMANDS.md](docs/COMMANDS.md)** (keys, shell variables,
commands, settings) and **[docs/FEATURES.md](docs/FEATURES.md)** (pages, widgets,
tiles, themes).

## Build

Requirements: JDK 17, Android SDK platform 35, build-tools 35.0.0, NDK
28.2.13676358, CMake 3.22.1.

```bash
./build.sh          # debug APK + signed release APK into dist/
```

`build.sh` signs the release APK with `keystore/termos-release.jks` (alias
`termos`) when that file exists. **The keystore is not in the repo** — generate
your own before publishing:

```bash
keytool -genkeypair -v -keystore keystore/termos-release.jks -alias termos \
  -keyalg RSA -keysize 2048 -validity 10000
```

## Tests

```bash
./tools/run_vt_tests.sh    # 52 host-side checks (JVM, no device)
./tools/run_pty_test.sh    # native PTY smoke test with a stub JNIEnv (needs gcc)
```

See [docs/TESTING.md](docs/TESTING.md).

## Docs

* [docs/FEATURES.md](docs/FEATURES.md) — pages, widgets, ASCII tiles, themes, keyboard modes, settings
* [docs/COMMANDS.md](docs/COMMANDS.md) — every key, shortcut, shell variable, command and pref
* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — modules, threading, memory budget, PTY lifecycle
* [docs/TESTING.md](docs/TESTING.md) — host tests + device checklist
* [docs/ROADMAP.md](docs/ROADMAP.md) — what comes next
* [CHANGELOG.md](CHANGELOG.md)

## License

MIT — see [LICENSE](LICENSE).
