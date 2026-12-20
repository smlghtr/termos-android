# Commands & keyboard reference

Everything here works in v0.2.0.

## 1. In-app commands (typing in the terminal)

TermOS watches the line you type before the shell sees `Enter`. Two prefixes are
intercepted:

| You type | What happens |
| --- | --- |
| `!spot` | fuzzy-match installed apps → launches Spotify, the line is cleared in the shell |
| `app spot` | same thing, explicit |
| `!` or `app` | opens the icon app drawer |
| anything else | sent to `/system/bin/sh` untouched |

Matching ignores case and accents: `!wa` → WhatsApp, `!yt` → YouTube, `!cam` →
Camera. If nothing matches you get `termos: no app matches "xyz"` and your line
is cleared.

The interception only fires when the shadow line is trustworthy — after `Tab`,
arrow keys or a `^C`, TermOS stops guessing and sends the line to the shell.

## 2. Built-in keyboard

```
ESC CTRL ALT SHIFT TAB APPS KB
q=1  w=2  e=3  r=4  t=5  y=6  u=7  i=8  o=9  p=0
a=~  s=!  d=@  f=#  g=$  h=%  j=^  k=&  l=*  BKSP=DEL
z=(  x=)  c=-  v=_  b=+  n={  m=}  ,=<  .=/? ENTER
SPACE*4  LEFT=HOME  DOWN=PGDN  UP=PGUP  RIGHT=END
```

| Key | Tap | Long-press |
| --- | --- | --- |
| letters | lowercase | the alt symbol printed in the corner (`q` → `1`, `s` → `!`, …) |
| `SHIFT` (⇧) | next letter is uppercase (one-shot) | double-tap = caps lock (⇧⇧) |
| `CTRL` | latch for the next key: `CTRL` + `c` = `^C` | — |
| `ALT` | latch for the next key: `ALT` + `b` = `ESC b` (word back) | — |
| `BKSP` (⌫) | `0x7f` | `DEL` = `ESC [ 3 ~` |
| `LEFT`/`RIGHT` | `ESC[D` / `ESC[C` | `HOME` / `END` |
| `UP`/`DOWN` | `ESC[A` / `ESC[B` | `PGUP` / `PGDN` |
| `ENTER` (⏎) | `\r` | — |
| `SPACE` | space (wide key) | — |
| `TAB` | `\t` | — |
| `ESC` | `ESC` | — |
| `APPS` | app drawer | — |
| `KB` | hide / show the built-in keyboard | — |
| `MENU` | ☰ menu | — |

Modifiers combine with arrows: `CTRL`+`LEFT` → `ESC[1;5D`, `ALT`+`UP` → `ESC[1;3A`,
`CTRL`+`ALT`+`UP` → `ESC[1;7A`. `CTRL`/`ALT` are single-shot; `SHIFT` is one-shot
for letters.

Custom layout: edit
`Android/data/dev.termos.app/files/keyboard.conf` (one row per line, `LABEL`,
`LABEL=ALT`, `LABEL*WEIGHT`). It is seeded from `assets/keyboard.conf` on first
run. Restart the app after editing.

Special names: `ESC CTRL ALT SHIFT TAB ENTER BKSP DEL INS SPACE UP DOWN LEFT RIGHT
HOME END PGUP PGDN F1..F12 APPS MENU KB`.

### Device keyboard (IME) mode

Settings → Keyboard → **Device keyboard / IME** hides the built-in keyboard and
lets the system keyboard type into the terminal. Tap the terminal to raise it;
`Enter` sends `\r`, backspace sends `0x7f`. Autocorrect is disabled on purpose
(`TYPE_TEXT_FLAG_NO_SUGGESTIONS`).

### Hardware keyboards

On the terminal page: letters/digits/symbols, `Enter`, `Del`, `Tab`, `Esc`,
arrows, `Home`/`End`, `PgUp`/`PgDn` and `Ctrl`/`Alt` combinations are forwarded
to the PTY.

## 3. Shell environment

The shell is `/system/bin/sh` (mksh) on a real PTY. On start:

| Variable | Value |
| --- | --- |
| `HOME` | `…/files/home` |
| `PREFIX` | `…/files/usr` |
| `PATH` | `…/files/usr/bin:/system/bin:/system/xbin:/vendor/bin:/product/bin` |
| `TERM` / `COLORTERM` | `xterm-256color` / `truecolor` |
| `LANG` / `LC_ALL` | `en_US.UTF-8` |
| `TMPDIR` | `…/files/tmp` |
| `ENV` | `…/files/home/.mkshrc` (source file for interactive shells) |
| `TERMOS` | `1` |

Aliases seeded into `.mkshrc`: `ll` (`ls -la`), `la`, `l`, `..`, `home`, `cls`,
and an `app` hint.

Files live under `/data/data/dev.termos.app/files/` (visible over adb:
`adb shell run-as dev.termos.app ls files`).

## 4. Commands that work in the shell

Guaranteed (part of Android / toybox, present on every device):

```sh
pwd; ls -la; cd; cat; echo; printf; grep; sed; awk; sort; uniq; head; tail
wc; find; stat; chmod; ln; mkdir; rm; cp; mv; touch; date; sleep; true; false
id; whoami (alias); ps -A; top -n 1; kill <pid>; df -h; du -sh .; free (if present)
getprop; uptime; uname -a; nproc; dmesg (may be denied)
pm list packages; pm path <pkg>; am start -n <pkg>/<activity>
dumpsys battery; dumpsys meminfo dev.termos.app
settings get global <key>; settings list global
input keyevent 26; input text hello
logcat -d -t 200        # your own app's logs; other apps need READ_LOGS
curl (Android 12+ ships curl)
```

Device-dependent / may be denied for a normal app (no root):

```sh
pm install foo.apk       # needs user confirmation
am start -a android.intent.action.VIEW -d https://example.com   # usually works
settings put …           # usually needs WRITE_SECURE_SETTINGS / root
screencap -p             # needs permission
```

Notes:

* There is **no `apt`/`pacman`** in v0.2 — the shell is just Android's own
  `/system/bin` plus your private `files/usr/bin`. A `proot` distro installer is
  on the roadmap.
* `termos` itself does not add commands to `PATH`; ``!app`` / `app <name>`
  launching is handled by the UI.
* Everything you create under `$HOME` survives app updates and reboots.

## 5. Menu (☰)

| Item | Action |
| --- | --- |
| Terminal | jump to the terminal page |
| Apps | icon app drawer (search field + list) |
| TermOS settings | theme, keyboard, home page, widgets, pinned shortcuts, system shortcuts |
| New shell | kill the current shell and start a fresh one |
| Home app (system) | Android's *home app* picker |
| Phone settings | Android's main Settings |
| About | version + cheat sheet |

Quick escape hatches: **5 taps on the status text** (top-right clock/RAM) opens
the system home-app picker; **Back** hides the built-in keyboard, then returns to
the dashboard, then sends `ESC`.

## 6. Settings (☰ → TermOS settings)

| Setting | Pref key | Values |
| --- | --- | --- |
| Theme | `theme` | `termos`, `dracula`, `nord`, `gruvbox`, `solarized`, `matrix`, `amoled`, `paper` |
| Terminal font size | `font` | 9–20 sp |
| Keyboard | `kb_mode` | `builtin` \| `ime` |
| Built-in keyboard height | `kb_scale` | 0.8–1.4× |
| Start page | `start_page` | `home` \| `terminal` |
| Widgets | `widgets` | csv of `clock,battery,memory,term` |
| Pinned shortcuts | `pinned` | newline-separated package names |
| Built-in keyboard shown | `kb` | `true`/`false` |

All stored in the `termos` shared-preference file. "Reset all TermOS settings"
clears them.

## 7. Home page gestures

| Gesture | Result |
| --- | --- |
| swipe left / right | dashboard ↔ terminal ↔ app pages |
| tap an ASCII tile | launch the app |
| long-press a tile on an app page | Pin to home / Launch / App info |
| long-press a tile on the dashboard | Unpin from home / Launch |
| tap `terminal ›` or the `>_` widget | go to the terminal page |
| tap `apps ▸` | first app page |
| tap the status text 5× | system home-app picker |
