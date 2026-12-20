package dev.termos.app

/** 256-colour palette + defaults, resolved once at startup. */
object Colors {
    const val DEFAULT_FG = 0xFFE6EDF3.toInt()
    const val DEFAULT_BG = 0xFF0D1117.toInt()
    const val CURSOR = 0xFF58D68D.toInt()

    val PALETTE = IntArray(256)

    init {
        val base = intArrayOf(
            0x000000, 0xCD3131, 0x0DBC79, 0xE5E510, 0x2472C8, 0xBC3FBC, 0x11A8CD, 0xE5E5E5,
            0x666666, 0xF14C4C, 0x23D18B, 0xF5F543, 0x3B8EEA, 0xD670D6, 0x29B8DB, 0xFFFFFF
        )
        for (i in 0 until 16) PALETTE[i] = 0xFF000000.toInt() or base[i]

        val levels = intArrayOf(0, 95, 135, 175, 215, 255)
        var idx = 16
        for (r in 0 until 6) for (g in 0 until 6) for (b in 0 until 6) {
            PALETTE[idx++] = 0xFF000000.toInt() or (levels[r] shl 16) or (levels[g] shl 8) or levels[b]
        }
        for (i in 0 until 24) {
            val v = 8 + i * 10
            PALETTE[idx++] = 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
        }
    }

    /** Encoded colour: 0 = default, 1..256 = palette, 0x01RRGGBB = truecolor. */
    fun resolve(c: Int, def: Int): Int = when {
        c == 0 -> def
        c <= 256 -> PALETTE[c - 1]
        else -> (0xFF000000.toInt()) or (c and 0xFFFFFF)
    }
}

class Line(val cp: IntArray, val fg: IntArray, val bg: IntArray, val fl: ByteArray)

class Cells(rows: Int, cols: Int) {
    var cp = IntArray(rows * cols)
    var fg = IntArray(rows * cols)
    var bg = IntArray(rows * cols)
    var fl = ByteArray(rows * cols)
}

/**
 * Compact VT100/xterm-ish screen model. Bytes in -> grid + scrollback.
 * Covers what sh/mksh, vim, less, htop and git actually use.
 */
class TerminalEmulator(rowsIn: Int, colsIn: Int) {

    var rows = rowsIn; private set
    var cols = colsIn; private set

    var main = Cells(rowsIn, colsIn)
    var alt = Cells(rowsIn, colsIn)
    var cells: Cells = main
    var onAlt = false

    val scrollback = ArrayDeque<Line>()
    var scrollbackMax = 600

    // cursor + pen
    var cx = 0; private set
    var cy = 0; private set
    var cursorVisible = true; private set
    var title: String = "termos"; private set
    private var wrapPending = false

    private var penFg = 0
    private var penBg = 0
    private var penFl = 0

    private var savedX = 0
    private var savedY = 0
    private var savedFg = 0
    private var savedBg = 0
    private var savedFl = 0

    private var scrollTop = 0
    private var scrollBottom = rowsIn - 1
    private var autowrap = true

    /** Callback for terminal-generated replies (DSR/DA). */
    var respond: ((String) -> Unit)? = null

    // ---- parser state ----
    private var state = ST_GROUND
    private val params = IntArray(24)
    private var nParams = 0
    private var privMarker = 0
    private val oscBuf = StringBuilder()
    private var utfNeed = 0
    private var utfCp = 0

    companion object {
        const val ST_GROUND = 0
        const val ST_ESC = 1
        const val ST_CSI = 2
        const val ST_OSC = 3
        const val ST_OSC_ESC = 4
        const val ST_STRING = 5
        const val ST_STRING_ESC = 6
        const val ST_ESC_INT = 7

        const val FL_BOLD = 1
        const val FL_ITALIC = 2
        const val FL_UNDERLINE = 4
        const val FL_INVERSE = 8
        const val FL_DIM = 16
        const val FL_INVISIBLE = 32
        const val FL_STRIKE = 64
        const val FL_WIDE = 128
    }

    // ------------------------------------------------------------------ input

    fun write(data: ByteArray, len: Int) {
        var i = 0
        while (i < len) {
            val b = data[i].toInt() and 0xFF
            if (utfNeed > 0) {
                if ((b and 0xC0) == 0x80) {
                    utfCp = (utfCp shl 6) or (b and 0x3F)
                    utfNeed--
                    if (utfNeed == 0) emitCodepoint(utfCp)
                    i++
                    continue
                }
                utfNeed = 0
                emitCodepoint(0xFFFD)
                // fall through and re-handle this byte
            }
            if (b < 0x80) {
                asciiByte(b)
                i++
            } else {
                collectUtf8(b)
                i++
            }
        }
    }

    private fun collectUtf8(b: Int) {
        utfNeed = when {
            b >= 0xF0 -> 3
            b >= 0xE0 -> 2
            b >= 0xC0 -> 1
            else -> { utfNeed = 0; emitCodepoint(0xFFFD); return }
        }
        utfCp = when {
            b >= 0xF0 -> b and 0x07
            b >= 0xE0 -> b and 0x0F
            else -> b and 0x1F
        }
    }

    private fun emitCodepoint(cp: Int) {
        if (state == ST_GROUND) putChar(cp)
        else if (state == ST_OSC) oscBuf.appendCodePoint(cp)
    }

    private fun asciiByte(b: Int) {
        when (state) {
            ST_GROUND -> groundByte(b)
            ST_ESC -> escByte(b)
            ST_CSI -> csiByte(b)
            ST_OSC -> {
                if (b == 0x07) { finishOsc() }
                else if (b == 0x1B) state = ST_OSC_ESC
                else if (b == 0x20 || b in 0x21..0x7E) oscBuf.append(b.toChar())
                else if (b == 0x0D || b == 0x0A) { /* ignore */ }
            }
            ST_OSC_ESC -> {
                if (b == '\\'.code) finishOsc()
                else if (b == 0x1B) { /* stay */ }
                else state = ST_OSC
            }
            ST_STRING -> if (b == 0x1B) state = ST_STRING_ESC
            ST_STRING_ESC -> state = if (b == '\\'.code) ST_GROUND else ST_STRING
            ST_ESC_INT -> state = ST_GROUND
        }
    }

    private fun finishOsc() {
        val s = oscBuf.toString()
        val sep = s.indexOf(';')
        val code = if (sep < 0) s else s.substring(0, sep)
        if ((code == "0" || code == "2") && sep >= 0) title = s.substring(sep + 1)
        oscBuf.setLength(0)
        state = ST_GROUND
    }

    private fun groundByte(b: Int) {
        when (b) {
            0x1B -> { state = ST_ESC; return }
            0x07 -> return
            0x08 -> { if (cx > 0) cx--; wrapPending = false; return }
            0x09 -> {
                val nc = (cx / 8 + 1) * 8
                cx = if (nc >= cols) cols - 1 else nc
                wrapPending = false
                return
            }
            0x0A, 0x0B, 0x0C -> { lineFeed(); wrapPending = false; return }
            0x0D -> { cx = 0; wrapPending = false; return }
            in 0x0E..0x1A -> return
            else -> putChar(b)
        }
    }

    private fun escByte(b: Int) {
        state = ST_GROUND
        when (b) {
            '['.code -> {
                state = ST_CSI; nParams = 0; privMarker = 0
                for (i in params.indices) params[i] = -1
            }
            ']'.code -> { state = ST_OSC; oscBuf.setLength(0) }
            'P'.code, 'X'.code, '^'.code, '_'.code -> state = ST_STRING
            '('.code, ')'.code, '*'.code, '+'.code, '#'.code -> state = ST_ESC_INT
            '7'.code -> saveCursor()
            '8'.code -> restoreCursor()
            'D'.code -> lineFeed()
            'E'.code -> { cx = 0; lineFeed() }
            'M'.code -> reverseIndex()
            'c'.code -> hardReset()
            else -> {}
        }
    }

    private fun csiByte(b: Int) {
        when {
            b in '0'.code..'9'.code -> {
                if (nParams == 0) { params[0] = b - '0'.code; nParams = 1 }
                else if (nParams <= params.size) {
                    val i = nParams - 1
                    val v = params[i]
                    params[i] = if (v < 0) b - '0'.code else minOf(v * 10 + (b - '0'.code), 65535)
                }
            }
            b == ';'.code -> {
                if (nParams == 0) { params[0] = -1; nParams = 1 }
                if (nParams < params.size) params[nParams++] = -1
            }
            b == '?'.code || b == '>' .code || b == '!'.code -> privMarker = b
            b == ':'.code -> { if (nParams < params.size) params[nParams++] = -1 }
            b in 0x40..0x7E -> {
                dispatchCsi(b.toChar())
                state = ST_GROUND
                return
            }
            else -> {} // intermediates 0x20-0x2F: ignored
        }
    }

    private fun p(i: Int, def: Int): Int {
        if (i >= nParams) return def
        val v = params[i]
        return if (v < 0) def else v
    }

    // ---------------------------------------------------------------- dispatch

    private fun dispatchCsi(f: Char) {
        val isPriv = privMarker == '?'.code
        when (f) {
            'A' -> moveCursor(0, -p(0, 1))
            'B' -> moveCursor(0, p(0, 1))
            'C' -> moveCursor(p(0, 1), 0)
            'D' -> moveCursor(-p(0, 1), 0)
            'E' -> { moveCursor(0, p(0, 1)); cx = 0 }
            'F' -> { moveCursor(0, -p(0, 1)); cx = 0 }
            'G' -> setCursorCol(p(0, 1) - 1)
            'H', 'f' -> setCursorPos(p(0, 1) - 1, p(1, 1) - 1)
            'd' -> setCursorPos(p(0, 1) - 1, cx)
            'J' -> eraseDisplay(p(0, 0))
            'K' -> eraseLine(p(0, 0))
            'L' -> insertLines(p(0, 1))
            'M' -> deleteLines(p(0, 1))
            '@' -> insertChars(p(0, 1))
            'P' -> deleteChars(p(0, 1))
            'X' -> eraseChars(p(0, 1))
            'S' -> scrollUp(p(0, 1))
            'T' -> scrollDown(p(0, 1))
            'm' -> sgr()
            'r' -> {
                val t = p(0, 1) - 1
                val b = p(1, rows) - 1
                if (t in 0 until rows && b in 0 until rows && t < b) { scrollTop = t; scrollBottom = b }
                setCursorPos(0, 0)
            }
            's' -> saveCursor()
            'u' -> restoreCursor()
            'c' -> {
                if (privMarker == '>'.code) respond?.invoke("\u001b[>0;10;1c") else respond?.invoke("\u001b[?1;2c")
            }
            'n' -> {
                when (p(0, 0)) {
                    5 -> respond?.invoke("\u001b[0n")
                    6 -> respond?.invoke("\u001b[${cy + 1};${cx + 1}R")
                }
            }
            'h' -> if (isPriv) setMode(true) else if (p(0, 0) == 4) autowrap = true
            'l' -> if (isPriv) setMode(false) else if (p(0, 0) == 4) autowrap = false
            else -> {}
        }
    }

    private fun setMode(on: Boolean) {
        var i = 0
        while (i < nParams) {
            when (params[i]) {
                25 -> cursorVisible = on
                7 -> autowrap = on
                47, 1047 -> switchAlt(on, clear = on && params[i] == 1047)
                1049 -> { if (on) { saveCursor(); switchAlt(true, clear = true) } else { switchAlt(false, clear = false); restoreCursor() } }
                1048 -> if (on) saveCursor() else restoreCursor()
                else -> {}
            }
            i++
        }
    }

    private fun switchAlt(on: Boolean, clear: Boolean) {
        if (on == onAlt) return
        onAlt = on
        cells = if (on) alt else main
        if (clear) clearAll()
    }

    private fun sgr() {
        if (nParams == 0) { penFg = 0; penBg = 0; penFl = 0; return }
        var i = 0
        while (i < nParams) {
            val raw = params[i]
            val v = if (raw < 0) 0 else raw
            when {
                v == 0 -> { penFg = 0; penBg = 0; penFl = 0 }
                v == 1 -> penFl = penFl or FL_BOLD
                v == 2 -> penFl = penFl or FL_DIM
                v == 3 -> penFl = penFl or FL_ITALIC
                v == 4 || v == 21 -> penFl = penFl or FL_UNDERLINE
                v == 7 -> penFl = penFl or FL_INVERSE
                v == 8 -> penFl = penFl or FL_INVISIBLE
                v == 9 -> penFl = penFl or FL_STRIKE
                v == 22 -> penFl = penFl and FL_BOLD.inv() and FL_DIM.inv()
                v == 23 -> penFl = penFl and FL_ITALIC.inv()
                v == 24 -> penFl = penFl and FL_UNDERLINE.inv()
                v == 27 -> penFl = penFl and FL_INVERSE.inv()
                v == 28 -> penFl = penFl and FL_INVISIBLE.inv()
                v == 29 -> penFl = penFl and FL_STRIKE.inv()
                v in 30..37 -> penFg = 1 + (v - 30)
                v in 40..47 -> penBg = 1 + (v - 40)
                v in 90..97 -> penFg = 1 + 8 + (v - 90)
                v in 100..107 -> penBg = 1 + 8 + (v - 100)
                v == 38 || v == 48 -> {
                    val isFg = v == 38
                    val mode = if (i + 1 < nParams) params[i + 1] else -1
                    if (mode == 5) {
                        val c = if (i + 2 < nParams) params[i + 2] else 0
                        val enc = 1 + c.coerceIn(0, 255)
                        if (isFg) penFg = enc else penBg = enc
                        i += 2
                    } else if (mode == 2) {
                        val r = if (i + 2 < nParams) params[i + 2].coerceIn(0, 255) else 0
                        val g = if (i + 3 < nParams) params[i + 3].coerceIn(0, 255) else 0
                        val b = if (i + 4 < nParams) params[i + 4].coerceIn(0, 255) else 0
                        val enc = 0x01000000 or (r shl 16) or (g shl 8) or b
                        if (isFg) penFg = enc else penBg = enc
                        i += 4
                    }
                }
                v == 39 -> penFg = 0
                v == 49 -> penBg = 0
            }
            i++
        }
    }

    // ------------------------------------------------------------------ output

    private fun putChar(cp: Int) {
        val w = wcwidth(cp)
        if (w == 0) return
        if (wrapPending && autowrap) { cx = 0; lineFeed(); wrapPending = false }
        if (cx + w > cols) { cx = 0; lineFeed() }
        val c = cells
        val idx = cy * cols + cx
        c.cp[idx] = cp
        c.fg[idx] = penFg
        c.bg[idx] = penBg
        c.fl[idx] = penFl.toByte()
        if (w == 2 && cx + 1 < cols) {
            c.cp[idx + 1] = 0
            c.fg[idx + 1] = penFg
            c.bg[idx + 1] = penBg
            c.fl[idx + 1] = (penFl or FL_WIDE).toByte()
        }
        cx += w
        if (cx >= cols) { cx = cols - 1; wrapPending = true }
    }

    private fun wcwidth(cp: Int): Int {
        if (cp == 0) return 0
        if (cp < 0x20) return 0
        // combining marks: ignored in v1
        if (cp in 0x0300..0x036F || cp in 0x1AB0..0x1AFF || cp in 0x20D0..0x20FF || cp == 0x200B || cp == 0xFE0F) return 0
        if (cp in 0x1100..0x115F || cp in 0x2E80..0x303E || cp in 0x3041..0x33FF ||
            cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF || cp in 0xA000..0xA4CF ||
            cp in 0xAC00..0xD7A3 || cp in 0xF900..0xFAFF || cp in 0xFE30..0xFE6F ||
            cp in 0xFF00..0xFF60 || cp in 0xFFE0..0xFFE6 || cp in 0x1F300..0x1FAFF ||
            cp in 0x20000..0x3FFFD
        ) return 2
        return 1
    }

    private fun lineFeed() {
        if (cy == scrollBottom) scrollUp(1) else if (cy < rows - 1) cy++
    }

    private fun reverseIndex() {
        if (cy == scrollTop) scrollDown(1) else if (cy > 0) cy--
    }

    fun scrollUp(n0: Int) {
        val n = n0.coerceIn(1, scrollBottom - scrollTop + 1)
        val c = cells
        if (!onAlt && scrollTop == 0) {
            for (k in 0 until n) pushScrollback(0)
        }
        for (y in scrollTop..scrollBottom - n) {
            System.arraycopy(c.cp, (y + n) * cols, c.cp, y * cols, cols)
            System.arraycopy(c.fg, (y + n) * cols, c.fg, y * cols, cols)
            System.arraycopy(c.bg, (y + n) * cols, c.bg, y * cols, cols)
            System.arraycopy(c.fl, (y + n) * cols, c.fl, y * cols, cols)
        }
        for (y in scrollBottom - n + 1..scrollBottom) fillRow(y)
    }

    fun scrollDown(n0: Int) {
        val n = n0.coerceIn(1, scrollBottom - scrollTop + 1)
        val c = cells
        for (y in scrollBottom downTo scrollTop + n) {
            System.arraycopy(c.cp, (y - n) * cols, c.cp, y * cols, cols)
            System.arraycopy(c.fg, (y - n) * cols, c.fg, y * cols, cols)
            System.arraycopy(c.bg, (y - n) * cols, c.bg, y * cols, cols)
            System.arraycopy(c.fl, (y - n) * cols, c.fl, y * cols, cols)
        }
        for (y in scrollTop until scrollTop + n) fillRow(y)
    }

    private fun pushScrollback(y: Int) {
        val c = cells
        val start = y * cols
        val line = Line(
            c.cp.copyOfRange(start, start + cols),
            c.fg.copyOfRange(start, start + cols),
            c.bg.copyOfRange(start, start + cols),
            c.fl.copyOfRange(start, start + cols)
        )
        scrollback.addLast(line)
        while (scrollback.size > scrollbackMax) scrollback.removeFirst()
    }

    private fun fillRow(y: Int) {
        val c = cells
        val start = y * cols
        for (i in start until start + cols) {
            c.cp[i] = 0
            c.fg[i] = 0
            c.bg[i] = 0
            c.fl[i] = 0
        }
    }

    private fun clearAll() {
        val c = cells
        for (i in c.cp.indices) { c.cp[i] = 0; c.fg[i] = 0; c.bg[i] = 0; c.fl[i] = 0 }
    }

    // ------------------------------------------------------------------ cursor

    private fun clampCursor() {
        if (cx < 0) cx = 0
        if (cx >= cols) cx = cols - 1
        if (cy < 0) cy = 0
        if (cy >= rows) cy = rows - 1
    }

    private fun moveCursor(dx: Int, dy: Int) {
        wrapPending = false
        cx += dx
        val newY = cy + dy
        cy = if (newY < scrollTop) scrollTop else if (newY > scrollBottom) scrollBottom else newY
        clampCursor()
    }

    private fun setCursorCol(col: Int) { wrapPending = false; cx = col; clampCursor() }

    private fun setCursorPos(row: Int, col: Int) {
        wrapPending = false
        cy = row; cx = col
        clampCursor()
    }

    private fun saveCursor() { savedX = cx; savedY = cy; savedFg = penFg; savedBg = penBg; savedFl = penFl }
    private fun restoreCursor() { cx = savedX; cy = savedY; penFg = savedFg; penBg = savedBg; penFl = savedFl; clampCursor() }

    // ------------------------------------------------------------------ erasing

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            0 -> {
                eraseRange(cy * cols + cx, rows * cols)
            }
            1 -> eraseRange(0, cy * cols + cx + 1)
            2 -> { clearAll() }
            3 -> if (!onAlt) { scrollback.clear(); clearAll() }
        }
    }

    private fun eraseLine(mode: Int) {
        val base = cy * cols
        when (mode) {
            0 -> eraseRange(base + cx, base + cols)
            1 -> eraseRange(base, base + cx + 1)
            2 -> eraseRange(base, base + cols)
        }
    }

    private fun eraseRange(from: Int, to: Int) {
        val c = cells
        val lim = minOf(to, c.cp.size)
        for (i in from.coerceAtLeast(0) until lim) {
            c.cp[i] = 0; c.fg[i] = 0; c.bg[i] = 0; c.fl[i] = 0
        }
    }

    private fun eraseChars(n: Int) {
        eraseRange(cy * cols + cx, cy * cols + cx + n)
    }

    private fun insertChars(n0: Int) {
        val n = n0.coerceIn(1, cols)
        val c = cells
        val base = cy * cols
        val cnt = cols - cx - n
        if (cnt > 0) {
            System.arraycopy(c.cp, base + cx, c.cp, base + cx + n, cnt)
            System.arraycopy(c.fg, base + cx, c.fg, base + cx + n, cnt)
            System.arraycopy(c.bg, base + cx, c.bg, base + cx + n, cnt)
            System.arraycopy(c.fl, base + cx, c.fl, base + cx + n, cnt)
        }
        eraseRange(base + cx, base + cx + n)
    }

    private fun deleteChars(n0: Int) {
        val n = n0.coerceIn(1, cols)
        val c = cells
        val base = cy * cols
        val cnt = cols - cx - n
        if (cnt > 0) {
            System.arraycopy(c.cp, base + cx + n, c.cp, base + cx, cnt)
            System.arraycopy(c.fg, base + cx + n, c.fg, base + cx, cnt)
            System.arraycopy(c.bg, base + cx + n, c.bg, base + cx, cnt)
            System.arraycopy(c.fl, base + cx + n, c.fl, base + cx, cnt)
        }
        eraseRange(base + cols - n, base + cols)
    }

    private fun insertLines(n0: Int) {
        if (cy < scrollTop || cy > scrollBottom) return
        val n = n0.coerceIn(1, scrollBottom - cy + 1)
        val c = cells
        for (y in scrollBottom downTo cy + n) {
            System.arraycopy(c.cp, (y - n) * cols, c.cp, y * cols, cols)
            System.arraycopy(c.fg, (y - n) * cols, c.fg, y * cols, cols)
            System.arraycopy(c.bg, (y - n) * cols, c.bg, y * cols, cols)
            System.arraycopy(c.fl, (y - n) * cols, c.fl, y * cols, cols)
        }
        for (y in cy until cy + n) fillRow(y)
        cx = 0
    }

    private fun deleteLines(n0: Int) {
        if (cy < scrollTop || cy > scrollBottom) return
        val n = n0.coerceIn(1, scrollBottom - cy + 1)
        val c = cells
        for (y in cy..scrollBottom - n) {
            System.arraycopy(c.cp, (y + n) * cols, c.cp, y * cols, cols)
            System.arraycopy(c.fg, (y + n) * cols, c.fg, y * cols, cols)
            System.arraycopy(c.bg, (y + n) * cols, c.bg, y * cols, cols)
            System.arraycopy(c.fl, (y + n) * cols, c.fl, y * cols, cols)
        }
        for (y in scrollBottom - n + 1..scrollBottom) fillRow(y)
        cx = 0
    }

    // ------------------------------------------------------------------- reset

    fun hardReset() {
        scrollTop = 0
        scrollBottom = rows - 1
        penFg = 0; penBg = 0; penFl = 0
        cx = 0; cy = 0
        savedX = 0; savedY = 0
        onAlt = false
        cells = main
        autowrap = true
        cursorVisible = true
        wrapPending = false
        clearAll()
    }

    fun reset() {
        hardReset()
        scrollback.clear()
    }

    /** Clear the visible screen but keep the scrollback (Ctrl+L-ish helper). */
    fun clearScreen() {
        clearAll()
        cx = 0; cy = 0
    }

    /** Reflow is not implemented in v1: we keep the top-left content and clamp. */
    fun resize(newRows: Int, newCols: Int) {
        if (newRows == rows && newCols == cols) return
        val r = newRows.coerceAtLeast(2)
        val c = newCols.coerceAtLeast(8)
        val old = cells
        val newMain = Cells(r, c)
        val newAlt = Cells(r, c)
        val copyR = minOf(rows, r)
        val copyC = minOf(cols, c)
        for (y in 0 until copyR) {
            System.arraycopy(old.cp, y * cols, newMain.cp, y * c, copyC)
            System.arraycopy(old.fg, y * cols, newMain.fg, y * c, copyC)
            System.arraycopy(old.bg, y * cols, newMain.bg, y * c, copyC)
            System.arraycopy(old.fl, y * cols, newMain.fl, y * c, copyC)
        }
        main = newMain
        alt = newAlt
        cells = if (onAlt) alt else main
        rows = r; cols = c
        scrollBottom = r - 1
        scrollTop = 0
        clampCursor()
    }
}
