# Features

## Pages

TermOS is a horizontal pager. Swipe left/right, or use the buttons on the
dashboard.

```
┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐
│   HOME   │ │ TERMINAL │ │  APPS 1  │ │  APPS 2  │ …
│ widgets  │ │ pty +    │ │ 16 ASCII │ │ 16 ASCII │
│ pinned   │ │ keyboard │ │  tiles   │ │  tiles   │
└──────────┘ └──────────┘ └──────────┘ └──────────┘
```

The current page is shown as `n/total` in the top bar. Set the start page in
Settings → Home → *Start page* (`home` or `terminal`).

## Dashboard (page 0)

Built-in widgets in a horizontal strip — toggle each one in Settings → Home:

| Widget | Shows | Tap |
| --- | --- | --- |
| date / clock | `Sat 20 Dec` + `14:32` | — |
| battery | percentage + ⚡ when charging | — |
| memory | free RAM (GB or MB) | — |
| shell | `>_` | opens the terminal page |

Below them: pinned app shortcuts (4 columns × 2 rows) and three buttons:
`apps ▸`, `terminal ›`, `settings`.

Pinned shortcuts are stored as package names, so they survive reboot and app
updates; if an app is uninstalled the entry is dropped silently on the next
bind. Pinning: long-press an app tile on any app page → **Pin to home**.
Unpinning: long-press on the dashboard → **Unpin from home**, or Settings →
Home → *Clear pinned shortcuts*.

## App pages (2…N)

Every installed launcher activity, 16 per page (4×4), sorted by label.

Icons are **blocky ASCII tiles**: a 3×5 block glyph (drawn as Canvas rects, no
bitmaps) of the app's first letter, in the theme accent colour, with the label
underneath. No icon loading, no `Drawable` cache, no memory spikes — the whole
page is one `View` drawing 16 tiles.

* tap a tile → launch
* long-press a tile → Pin to home / Launch / App info
* the list refreshes itself when packages are installed/removed (package
  broadcast receiver → rescan → pages rebuilt)

## Terminal page (page 1)

* real PTY, `/system/bin/sh`, 600-line scrollback, drag to scroll history
* own VT engine: 16/256/truecolor, bold/italic/underline/strike/inverse,
  scroll regions, alt screen, UTF-8 + wide chars, OSC titles, DSR replies
* top bar shows the shell's title (OSC 0/2), free RAM, clock and page counter
* built-in docked keyboard or the device IME (Settings → Keyboard)

Details of every key, shortcut and shell variable: [COMMANDS.md](COMMANDS.md).

## Themes

Eight colour schemes, applied to the terminal palette, the keyboard, the top bar,
the tiles and the dashboard cards at once:

| id | look |
| --- | --- |
| `termos` | GitHub-dark with green accent (default) |
| `dracula` | purple/pink classic |
| `nord` | cool blue-grey |
| `gruvbox` | warm retro |
| `solarized` | Solarized Dark |
| `matrix` | black + phosphor green |
| `amoled` | pure black, small battery saver on OLED |
| `paper` | light theme (dark text, cream background) |

Settings → Appearance → Theme. Switching restyles the whole app immediately
(the shell is not restarted — the session lives in `TermHolder`).

## Keyboard

**Built-in** (default): 5 rows, lowercase by default, one-shot SHIFT, caps lock on
double-tap, single-shot CTRL/ALT, per-key long-press alternates, weighted keys
(wide space bar), haptic feedback, layout from `keyboard.conf`.

**Device IME**: Settings → Keyboard → *Device keyboard / IME*. The built-in
keyboard hides; tapping the terminal raises the system keyboard and text is
forwarded through a plain `InputConnection` (multichar commits, backspace,
Enter, Tab, Esc). Autocorrect/suggestions are switched off.

Keyboard height is adjustable (Settings → Keyboard → *Built-in keyboard height*,
0.8–1.4×).

## Settings screen

☰ → **TermOS settings**, or the dashboard's `settings` button:

* **Appearance** — theme, terminal font size (9–20)
* **Keyboard** — built-in vs device IME, built-in keyboard height
* **Home** — start page, widget toggles, clear pinned shortcuts
* **System** — Home app picker, Phone settings, reset all settings

Changes are stored immediately in shared preferences (`termos`) and applied on
return; theme changes recreate the activity (the shell survives).

## Performance

* 137 KB release APK, 75 KB dex, ~10 KB native lib per ABI; zero AndroidX.
* Terminal drawing: one `View`, style-batched `drawText`, no allocation in
  `onDraw`; reader-thread invalidation is coalesced so a burst of output costs
  one frame, not one per 4 KB read.
* App tiles: no bitmaps/Drawable cache, 16 rects + 1 glyph per tile, drawn fresh.
* App index scan runs off the main thread at process start and on package
  broadcasts only.
* Scrollback is a ring of line arrays (600 lines max) — nothing unbounded.

## Safety

* `CrashGuard`: 3 crashes inside 60 s → safe-mode panel instead of the terminal.
* 5 taps on the status text → Android's home-app picker.
* Back: hide keyboard → dashboard → send ESC (never traps you).
* No kiosk/device-owner/lock-task: Recents, notification shade and `adb
  uninstall dev.termos.app` always work.
