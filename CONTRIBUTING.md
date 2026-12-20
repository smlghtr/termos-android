# Contributing

Small project, few rules: keep it small.

## Golden rules

1. **Size matters.** Don't add a dependency without saying what it buys and what
   it costs in APK bytes. The whole app is 120 KB; a library that adds 500 KB is a
   design discussion, not a PR.
2. **No AndroidX / Compose in v0.x.** The terminal, keyboard and chrome are plain
   `View`s on purpose (footprint + startup time).
3. **No `android.*` imports in `TerminalEmulator.kt`.** It is host-testable and
   must stay that way — `tools/run_vt_tests.sh` compiles it on a plain JVM.
4. **No allocations in `onDraw`.** Reuse buffers; see `TerminalView.kt`.
5. **JNI names stay stable.** `NativePty` keeps `@JvmStatic external fun` with the
   exact names matched by `Java_dev_termos_app_NativePty_*` in `termos_pty.c`.
   If you must rename, update both sides and the `llvm-nm` check in
   `docs/TESTING.md`.
6. **Never brick the phone.** Anything that changes launch/Home behaviour needs a
   working path back to the stock launcher (menu, 5-tap clock, safe mode, or
   `adb uninstall`).

## Workflow

```bash
git checkout -b feat/short-name
# hack
./tools/run_vt_tests.sh      # after touching the emulator/parser
./tools/run_pty_test.sh      # after touching native code
./build.sh                   # must stay green
git commit -m "feat(scope): short description"
```

Commit style: `feat|fix|perf|refactor|docs|test|chore(scope): summary`
(see Conventional Commits). One logical change per commit.

## Where things go

| Change | File |
| --- | --- |
| VT sequence support | `TerminalEmulator.kt` (+ a case in `tools/VtTests.kt`) |
| Rendering | `TerminalView.kt` |
| Key encoding / layout | `HackKeyboardView.kt` (`Keys.sequence`) |
| App launching / fuzzy match | `AppIndex.kt` |
| Chrome, menus, input pipeline | `MainActivity.kt` |
| PTY / syscalls | `app/src/main/cpp/termos_pty.c` |
| Behaviour keys | `MainActivity.PREFS` (`"termos"` shared prefs) |

## Reporting bugs

Please include: device + Android version, what you typed, what you expected, what
happened, and (if it crashed) the trace from ☰ → *About* / the safe-mode *Show last
crash* screen or `adb logcat -s AndroidRuntime:E`.
