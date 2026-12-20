# Architecture

TermOS is deliberately boring: one process, one activity, one native library, no
dependency injection, no coroutine framework, no AndroidX.

```
┌─────────────────────────────── app process (dev.termos.app) ───────────────────────────────┐
│                                                                                            │
│  TermApp (Application)          MainActivity (singleTask, CATEGORY_HOME + LAUNCHER)        │
│   ├─ CrashGuard.install()        ├─ top bar   title · free RAM · clock · ☰                  │
│   ├─ TermSession.prepare()       ├─ TerminalView   (Canvas renderer)                       │
│   ├─ AppIndex.scan() [bg]        ├─ HackKeyboardView (docked keyboard)                     │
│   └─ package broadcast receiver  └─ AlertDialogs / AppDrawerDialog                          │
│                │                          │                                                │
│                │            TermHolder (static, survives activity recreation)              │
│                │                          │                                                │
│                │                  TermSession ──reader thread──► TerminalEmulator           │
│                │                    │  fd/pid       (VT parser → Cells + scrollback)        │
│                │                    │                    │                                 │
│                ▼                    ▼                    ▼                                 │
│          AppIndex cache      NativePty (JNI)        TerminalView.invalidate()               │
└────────────────────────────────────┬───────────────────────────────────────────────────────┘
                                     │  read()/write()/ioctl(TIOCSWINSZ)
                            ┌────────▼────────┐
                            │ libtermos_pty.so│  fork() + setsid() + TIOCSCTTY
                            └────────┬────────┘
                                     │  slave side of /dev/ptmx
                            ┌────────▼────────┐
                            │ /system/bin/sh  │  (mksh, one per session)
                            └─────────────────┘
```

## Source map

| File | Role | ~LOC |
| --- | --- | --- |
| `app/src/main/cpp/termos_pty.c` | JNI PTY bridge: `createSubprocess`, `setWindowSize`, `readBytes`, `writeBytes`, `waitFor`, `closeFd`, `isExecutable` | 280 |
| `app/src/main/java/dev/termos/app/NativePty.kt` | `System.loadLibrary("termos_pty")` + `external fun` declarations (all static, so the JNI names are stable) | 25 |
| `TerminalEmulator.kt` | VT parser + screen model (`Cells`), scrollback ring, palette (`Colors`) | 700 |
| `TerminalView.kt` | Cell metrics, background/decoration pass, glyph runs, cursor, drag-scroll, IME `InputConnection` | 360 |
| `TermSession.kt` | Owns fd/pid/reader thread, env construction, dir seeding | 150 |
| `HackKeyboardView.kt` | Canvas keyboard: weighted layout, lowercase/one-shot SHIFT/caps, latches, long-press alts, haptics | 420 |
| `Keys.kt` | Key name → byte-sequence encoder (host-testable, no Android imports) | 90 |
| `AppIndex.kt` | Package scan, package-broadcast refresh, fuzzy search, icon LRU, launch, `version` counter | 140 |
| `AppDrawerDialog.kt` | Search field + `ListView` app picker | 140 |
| `AsciiFont.kt` | 3×5 block font (15-char glyphs) + initial-letter pick | 60 |
| `AppTileView.kt` | ASCII app grid: tiles, labels, tap/long-press, no bitmaps | 230 |
| `PagerView.kt` | Framework-only horizontal pager: drag/fling/snap, `computeScroll` | 190 |
| `HomeView.kt` | Dashboard page: widget cards (clock/battery/memory/shell), pinned tiles, action buttons | 250 |
| `Theme.kt` / `Colors.kt` | 8 themes; active palette + chrome colours, `apply()` rebuilds 16..255 | 180 |
| `SettingsActivity.kt` | Settings UI (radios, sliders, checkboxes, system shortcuts) | 220 |
| `Prefs.kt` | SharedPreferences keys + helpers (theme, font, kb mode/scale, start page, widgets, pinned) | 90 |
| `MainActivity.kt` | Pager host, chrome, insets, page/keyboard logic, input pipeline, app actions, menu, recovery UI | 640 |
| `CrashGuard.kt` | Crash-timestamp ring in `SharedPreferences` → safe mode | 60 |
| `TermApp.kt` | Wires the above at process start | 50 |

## Threading model

| Thread | Does | Never does |
| --- | --- | --- |
| main (UI) | input digits → `TermSession.write`, `onDraw`, dialogs | blocking reads |
| `termos-reader` | `readBytes()` loop → `emulator.write()` → `postInvalidate()` | touching views directly |
| `termos-appscan` | `AppIndex.scan()` (cold start + package broadcasts) | UI work |
| broadcast main thread | only dispatches the scan to a fresh thread | I/O |

`TermSession.write` is guarded by a lock and loops until every byte is handed to
`write(2)`. `onExit` fires once, on the reader thread, and `MainActivity` posts it
to the main thread.

## PTY lifecycle

1. `TermApp.onCreate` → `TermSession.prepare()` creates `files/home`, `files/tmp`,
   `files/usr/bin` and seeds `home/.mkshrc` from assets if missing.
2. `MainActivity.onCreate` → `attachSession()`: reuse `TermHolder.session` if it is
   still alive, otherwise create a `TermSession(TerminalEmulator(24, 80))` and
   `start()` it.
3. `NativePty.createSubprocess(argv, envp, cwd, rows, cols)`:
   * `open("/dev/ptmx")`, `grantpt()`, `unlockpt()`, `ptsname()`, open the slave,
   * `cfmakeraw` + `IUTF8` + `ISIG | IEXTEN`, `VERASE=0x7f`, `VINTR=^C`, … so job
     control works,
   * `ioctl(TIOCSWINSZ)` with rows/cols,
   * `fork()`; child does `setsid()`, `ioctl(TIOCSCTTY)`, `dup2` slave → 0/1/2,
     resets every signal to `SIG_DFL`, `chdir(cwd)`, `execve(argv[0], argv, envp)`.
     The child only calls async-signal-safe functions.
   * returns `int[]{masterFd, pid}`.
4. `TerminalView.onSizeChanged` → `onResize(rows, cols)` → `TermSession.resize()` →
   `TerminalEmulator.resize()` (content kept top-left) + `ioctl(TIOCSWINSZ)` (the
   kernel delivers `SIGWINCH` to the foreground process group for us).
5. Reader sees EOF/EIO when the child dies → `waitFor(pid)` → exit code →
   `MainActivity` prints a yellow `[shell exited: N]` line. ☰ → *New shell* closes
   the old session and spawns a fresh one.

Environment handed to the shell:

```
HOME=files/home   PREFIX=files/usr   PATH=files/usr/bin:/system/bin:/system/xbin:/vendor/bin:/product/bin
TERM=xterm-256color  COLORTERM=truecolor  LANG=en_US.UTF-8  LC_ALL=en_US.UTF-8
TMPDIR=files/tmp  SHELL=/system/bin/sh  PWD=<cwd>  TERMOS=1  ENV=files/home/.mkshrc
```

## VT parser

`TerminalEmulator.write(byte[], len)` is a byte state machine:

```
GROUND ──0x1B──► ESC ──'['──► CSI ──final 0x40..0x7E──► dispatch ──► GROUND
                   ├──']'──► OSC ──BEL | ESC \──► title ──► GROUND
                   ├──'P','X','^','_'──► STRING (ignored until ST)
                   └──'(',')','*','+','#'──► ESC_INT (consume one, back to GROUND)
UTF-8: lead byte sets utfNeed/utfCp, continuation bytes accumulate, invalid → U+FFFD
```

Supported CSI finals: `A B C D E F G H f d J K L M @ P X S T m r s u c n h l`.
DEC private modes: `?25` cursor, `?7` autowrap, `?1047/?47/?1049` alt screen,
`?1048` save/restore. SGR: `0-9`, `21-29`, `30-37/40-47`, `90-97/100-107`,
`38;5;n`, `38;2;r;g;b` (and `48`), `39`, `49`.

Screen storage: two `Cells` buffers (main + alt) of four flat arrays —
`cp: IntArray` (codepoint), `fg: IntArray`, `bg: IntArray`, `fl: ByteArray`
(bold 1, italic 2, underline 4, inverse 8, dim 16, invisible 32, strike 64,
wide-continuation 128). Colours are encoded as `0 = default`, `1..256 = palette`,
`0x01RRGGBB = truecolor`, and resolved once by `Colors.resolve`.

Scrolling moves rows with `System.arraycopy`; lines that leave the top go to the
`ArrayDeque<Line>` scrollback (600 lines, each line copies its own arrays — the
only allocation on the output path, and it only happens on scroll).

Resize is intentionally simple in v0.1: content is copied top-left, no reflow.

## Page host

`MainActivity` owns one `PagerView` with pages: `HomeView` (0), `TerminalView`
(1), then N `AppTileView`s (2…). Page 2+ content is rebuilt whenever
`AppIndex.version` changes; page count = `ceil(apps / 16)`. `onPageChanged` is the
single place that decides built-in keyboard visibility (terminal page + builtin
mode + user toggle) and hides the IME when leaving the terminal. Settings are read
from `Prefs` on every `onResume`; a theme change triggers `recreate()` (the PTY
survives in `TermHolder`).

## Renderer

`TerminalView` computes metrics from `Paint("M")` width and font metrics, derives
`rows/cols` from its own size, and asks the session to match. `onDraw` walks the
visible rows and for each row:

1. background pass — only cells with a non-default background or inverse flag
   produce a `drawRect`; underline/strike bars are drawn here too;
2. glyph pass — consecutive cells with equal (resolved fg, bold/italic) are packed
   into a reusable `CharArray` (surrogate pairs for non-BMP) and drawn with one
   `drawText`, so a full-screen `ls` costs a handful of draw calls per row.

Scrolling history only changes which source row is read; output resets the offset
to 0. Cursor is a translucent accent block, skipped while scrolled.

## Input pipeline

```
HackKeyboardView ──seq──► MainActivity.onUserInput ──► TermSession.write ──► pty
hardware keyboard ──KeyEvent► keyEventToSequence ─────┘
```

`onUserInput` also maintains a shadow copy of the current line. A printable byte
appends, backspace pops, `^U`/`^C` reset, and **any other sequence** (tab
completion, arrows, function keys) marks the shadow invalid — because those can
change the line invisibly. On `CR`:

* `!query` / `app query` → `AppIndex.search(query, 1)` → `AppIndex.launch` and the
  line is killed in the shell with `^U`; no match prints `termos: no app matches`
  and the line is still killed. Bare `!` / `app` opens the drawer.
* anything else → bytes go straight to the shell.

## App index

`PackageManager.queryIntentActivities(ACTION_MAIN + CATEGORY_LAUNCHER)` with
`QUERY_ALL_PACKAGES` (declared in the manifest), sorted by label. Refresh is
driven by `ACTION_PACKAGE_ADDED/REMOVED/REPLACED/CHANGED` broadcasts with the
`package` scheme, registered at runtime. Matching normalizes accents (NFD, strip
`\p{Mn}`), lowercases, and ranks: exact 0, prefix 1, word-start 2, substring 3,
package substring 4, subsequence 5+. Icons are cached in an `LruCache(120)`.

## Memory budget (rough)

| Item | Typical | Worst |
| --- | --- | --- |
| Cells: 40 × 60, 13 B/cell | 31 KB | — |
| Scrollback: 600 lines × 60 cols | 468 KB | 600 × 200 cols ≈ 1.5 MB |
| `Line`/char buffers, Paint, dialogs | < 100 KB | — |
| Kotlin runtime + R8'd dex image | ~1.5 MB | — |
| Native lib mapped | ~10 KB | — |

The app never allocates per frame in `onDraw`, and the reader loop reuses one
4 KB buffer. Nothing keeps a `Bitmap` of the screen.

## Launcher behaviour

* `intent-filter` #1: `MAIN` + `LAUNCHER` (app icon), #2: `MAIN` + `HOME` + `DEFAULT`.
* `launchMode="singleTask"` ⇒ Home always returns to the same instance.
* `configChanges` covers orientation/screen size/density/keyboard/uiMode, so
  rotation relayouts instead of recreating.
* If the activity *is* recreated (process-level config change), `TermHolder`
  hands the live `TermSession` to the new instance — the pty never dies.
* No `FLAG_FULLSCREEN`, no immersive flags: status/nav bars stay visible, insets
  are read in `setOnApplyWindowInsetsListener` and applied as padding.
* The terminal session lives in the app process. Process death takes the shell
  with it (on Android that is a fresh start, not a zombie) — v0.2 moves the shell
  into a foreground service + `:pty` process.

## Safety net

`CrashGuard.install()` wraps the uncaught-exception handler: it appends the crash
timestamp (and last trace) into `SharedPreferences` and rethrows to the platform.
On the next `MainActivity.onCreate`, ≥3 timestamps inside 60 s routes to
`showRecovery()` instead of the terminal. The recovery screen is plain Android
views and only offers: *Change home app*, *Open Android settings*, *Show last
crash*, *Clear crash history & start terminal*. `adb uninstall` works regardless
because nothing is a device-owner or kiosk app.
