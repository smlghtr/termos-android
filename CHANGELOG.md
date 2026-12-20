# Changelog

All notable changes to TermOS. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/);
versioning follows semver.

## [0.2.0] — 2026-12-20

### Added
* **Dashboard page** (page 0): built-in widgets — clock/date, battery, free RAM, `>_` shell shortcut — each toggleable, plus pinned app shortcuts and apps/terminal/settings buttons.
* **ASCII app pages** (page 2+): every installed app drawn as a blocky 3×5 block-glyph tile (`AsciiFont`, Canvas rects, no bitmaps), 16 per page; long-press → pin / launch / app info.
* **`PagerView`**: framework-only horizontal pager (drag, fling, snap, page counter).
* **`SettingsActivity`**: theme picker, terminal font size, keyboard mode (built-in / device IME), built-in keyboard height, start page, widget toggles, clear pinned shortcuts, Home app + Phone settings shortcuts, reset settings.
* **8 themes** (`Theme.kt` / `Colors.kt`): TermOS, Dracula, Nord, Gruvbox, Solarized Dark, Matrix, AMOLED Black, Paper (light) — applied to terminal, keyboard, chrome and tiles.
* **Keyboard rewrite**: lowercase by default, one-shot SHIFT + caps lock on double-tap, single-shot CTRL/ALT, long-press alternates, weighted keys (wide space bar), haptics, theme-aware colours, cleaner layout (`keyboard.conf` format updated).
* **Device IME mode**: `TerminalView` exposes an `InputConnection`; settings switch hides the built-in keyboard and lets the system keyboard type into the PTY (autocorrect disabled).
* **Menu**: TermOS settings, Home app (system), Phone settings.
* `Prefs` object centralising every setting key.
* `Keys` extracted to its own file with host tests; `AsciiFont` host tests.

### Changed
* `MainActivity` is now a pager host (dashboard / terminal / app pages); the built-in keyboard only shows on the terminal page.
* `windowSoftInputMode` is `adjustResize` so the IME resizes the terminal.
* Terminal redraws are coalesced (one frame per burst of output).
* Release APK 137 KB (was 120 KB), still no AndroidX.

### Fixed
* Keyboard typed only uppercase — keys now send lowercase unless SHIFT/caps is active.
* `DEL` moved to long-press on backspace; space bar is a real wide key.

## [0.1.0] — 2026-12-20

### Added

* Native PTY bridge (`libtermos_pty.so`): `createSubprocess` (open `/dev/ptmx` →
  `fork` → `setsid` → `TIOCSCTTY` → `execve`), `setWindowSize`, `readBytes`,
  `writeBytes`, `waitFor`, `closeFd`, `isExecutable`.
* Hand-written VT parser and screen model: cursor/erase/insert/delete, scroll
  regions, alt screen (1049/47/1047), SGR 16/256/truecolor, bold/italic/
  underline/strike/inverse/dim, UTF-8 + wide cells, 600-line scrollback, OSC
  titles, DSR/DA replies, `RIS`.
* `TerminalView`: Canvas renderer with style-batched `drawText`, drag-scroll
  history, translucent block cursor.
* `HackKeyboardView`: docked keyboard, long-press alternates, single-shot
  `CTRL`/`ALT`, `SHIFT` lock, layout loaded from `keyboard.conf`, `APPS`/`MENU`/`KB`
  keys.
* `AppIndex` + `AppDrawerDialog`: launcher-app scan, package-broadcast refresh,
  accent-insensitive fuzzy search, `!name` / `app name` command launching.
* Launcher support: `CATEGORY_HOME`, `singleTask`, config-change handling,
  `TermHolder` session survival across activity recreation.
* Chrome: always-visible system bars with manual insets, top bar (title, free
  RAM, clock, ☰).
* `CrashGuard`: 3 crashes in 60 s → safe-mode panel; 5 taps on the clock opens the
  system home-app picker.
* Host test harnesses: `tools/run_vt_tests.sh` (37 checks),
  `tools/run_pty_test.sh` (stub-`JNIEnv` PTY test).
* GitHub Actions workflow building the APK and running both harnesses.

### Known limitations

* Not yet exercised on a physical device or emulator.
* No reflow on resize; scrollback is not restored on resize.
* Shell dies with the app process (no service yet).
* Only the built-in keyboard: no IME, no clipboard paste, no text selection.
