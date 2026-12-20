# Roadmap

Shape of the thing: a sub-1 MB terminal that is also a usable launcher, with the
heavy Linux bits strictly opt-in.

## v0.1.0 — shipped

Terminal core (PTY + own VT engine + Canvas renderer), docked hacker keyboard,
app index + drawer + `!app` launching, launcher manifest + session survival across
recreation, `CrashGuard` safe mode, host test harnesses.

## v0.2.0 — shipped (launcher + keyboard overhaul)

Dashboard page with widgets and pinned shortcuts, multi-page ASCII app grid,
`PagerView`, `SettingsActivity`, 8 themes, keyboard rewrite (lowercase, one-shot
SHIFT, caps lock, weighted keys, haptics), device IME mode, menu shortcuts to
TermOS/Home/Phone settings, coalesced terminal redraws.

## v0.3 — the shell outlives the screen

* Foreground service (`specialUse`) owning the PTY, with a persistent notification
  and the unavoidable "Android can still kill this" honesty.
* `:pty` separate process + a tiny `LocalSocket` protocol (length-prefixed frames
  for data/resize/exit) so a UI crash cannot take the shell down.
* Session tabs (`Alt+1..9`), per-session scrollback, `renice` hint for the shell.
* Battery-optimisation exemption prompt + `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
  flow, plus the Shizuku-based phantom-process-killer toggle for Android 12+.

## v0.4 — terminal correctness

* Real reflow on resize/rotation (currently content is clipped top-left).
* Mouse reporting (`?1000`/`?1006`), bracketed paste (`?2004`), focus events.
* Kitty keyboard protocol + application cursor keys (`DECCKM`), keypad mode.
* `DECSET 1049` scrollback save/restore, `DECSLRM`, `REP`, `CSI 0 L/M` edge cases.
* Charset handling: combining marks, ZWJ emoji clusters, `wcwidth` table from a
  generated resource instead of ranges.
* Font: bundled mono-everything fallback, `MeasuredText` fast path for ligature-less
  runs, DPI-aware text scaling.

## v0.5 — Linux, opt-in

* `termos distro install alpine` (`apk`), `debian` (`apt`), `arch` (`pacman`) into
  `files/usr/rootfs` via a small bundled `proot` (`-0` fake root, `--link2symlink`).
* Detect root or `adb root`: switch to `chroot` for zero overhead.
* Static BusyBox tier-0 core (`ls`, `cat`, `grep`, …) so a fresh install is useful
  before any distro is pulled.
* Optional AVF/KVM backend on Android 14+ hardware that exposes pKVM.

## v0.6 — launcher polish

* App shortcuts/long-press actions, letter dialer, hidden-app list, icon pack
  support (read `appfilter.xml`), grid app drawer alongside the terminal.
* Status bar extras: battery, wifi, signal (only if readable without privileged
  permissions).
* Widget/app-search row that stays out of the terminal's way.

## v1.0 — daily-driver bar

* Boot-to-terminal (returns to the live session after reboot, `BOOT_COMPLETED`
  service start), no data loss on process death.
* Settings UI for colours/font/keyboard/behaviour, import/export of config.
* Signed release pipeline (CI + reproducible build notes), F-Droid friendly
  (no `QUERY_ALL_PACKAGES` fallback path for builds that refuse the permission).
* Accessibility: hardware-keyboard-only navigation, screen-reader pass on chrome.

## Non-goals

* Root-only features as the default path.
* Bundling a full distro in the APK.
* Sideloading a package manager that fights Play policies.
* Hiding from the system: the shell dies when the user force-stops the app, and
  the UI says so.
