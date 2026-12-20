# Changelog

All notable changes to TermOS. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/);
versioning follows semver.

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
