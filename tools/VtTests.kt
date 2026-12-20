import dev.termos.app.TerminalEmulator
import dev.termos.app.Colors
import dev.termos.app.Keys
import dev.termos.app.AsciiFont

var fails = 0
fun check(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("PASS  $name") else { fails++; println("FAIL  $name  $detail") }
}

fun em(rows: Int = 6, cols: Int = 20, input: String): TerminalEmulator {
    val e = TerminalEmulator(rows, cols)
    val b = input.toByteArray(Charsets.UTF_8)
    e.write(b, b.size)
    return e
}

fun rowText(e: TerminalEmulator, y: Int): String {
    val sb = StringBuilder()
    for (x in 0 until e.cols) {
        val c = e.cells.cp[y * e.cols + x]
        sb.append(if (c == 0) ' ' else c.toChar())
    }
    return sb.toString()
}

fun main() {
    // 1. plain text + cursor
    var e = em(input = "hello")
    check("plain text", rowText(e, 0) == "hello               ", rowText(e, 0))
    check("cursor advance", e.cx == 5 && e.cy == 0, "cx=${e.cx} cy=${e.cy}")

    // 2. newline / carriage return
    e = em(input = "ab\r\ncd")
    check("crlf", rowText(e, 0).trim() == "ab" && rowText(e, 1).trim() == "cd", rowText(e,0)+"|"+rowText(e,1))
    check("cursor row1", e.cy == 1 && e.cx == 2, "cx=${e.cx} cy=${e.cy}")

    // 3. wrap at col boundary
    e = em(cols = 10, input = "0123456789ab")
    check("autowrap", rowText(e, 0).trim() == "0123456789" && rowText(e, 1).trim() == "ab", rowText(e,0)+"|"+rowText(e,1))

    // 4. cursor movement + erase
    e = em(input = "hello world\u001b[1;6H\u001b[K")
    check("CHA + EL0", rowText(e, 0).trim() == "hello", rowText(e, 0))

    // 5. SGR colors
    e = em(input = "\u001b[31mred\u001b[0m plain")
    val fg0 = e.cells.fg[0]
    check("sgr red fg", fg0 == 2, "fg=$fg0")
    check("sgr reset fg", e.cells.fg[4] == 0, "fg=${e.cells.fg[4]}")
    check("sgr text", rowText(e, 0).trim() == "red plain", rowText(e, 0))

    // 6. 256 color + truecolor
    e = em(input = "\u001b[38;5;196mA\u001b[38;2;1;2;3mB")
    check("256 color", e.cells.fg[0] == 1 + 196, "fg=${e.cells.fg[0]}")
    check("truecolor", e.cells.fg[1] == (0x01000000 or (1 shl 16) or (2 shl 8) or 3), "fg=${Integer.toHexString(e.cells.fg[1])}")
    check("palette resolve", Colors.resolve(1 + 196, Colors.fg) == Colors.palette[196])

    // 7. scrollback
    e = em(rows = 3, cols = 10, input = "l1\r\nl2\r\nl3\r\nl4\r\nl5")
    check("scrollback size", e.scrollback.size == 2, "sb=${e.scrollback.size}")
    check("scrollback content", String(CharArray(2) { e.scrollback[0].cp[it].toChar() }).trim() == "l1")
    check("visible after scroll", rowText(e, 0).trim() == "l3" && rowText(e, 2).trim() == "l5", rowText(e,0)+"|"+rowText(e,2))

    // 8. alt screen save/restore
    e = em(input = "main\u001b[?1049h\u001b[H\u001b[2Jalt\u001b[?1049l")
    check("alt screen restored", rowText(e, 0).trim() == "main", rowText(e, 0))
    e = em(input = "main\u001b[?1049h\u001b[H\u001b[2Jalt")
    check("alt screen active", rowText(e, 0).trim() == "alt", rowText(e, 0))

    // 9. erase display
    e = em(input = "abc\r\ndef\u001b[2J")
    check("ED2", rowText(e, 0).isBlank() && rowText(e, 1).isBlank())

    // 10. insert/delete chars + lines
    e = em(input = "abcdef\u001b[1;3H\u001b[2@")
    check("ICH", rowText(e, 0).trim() == "ab  cdef", rowText(e, 0))
    e = em(input = "abcdef\u001b[1;3H\u001b[2P")
    check("DCH", rowText(e, 0).trim() == "abef", rowText(e, 0))

    // 10b. insert/delete lines
    e = em(rows = 3, cols = 6, input = "a\r\nb\r\nc\u001b[2;1H\u001b[L")
    check("IL", rowText(e, 0).trim() == "a" && rowText(e, 1).isBlank() && rowText(e, 2).trim() == "b",
        rowText(e,0)+"|"+rowText(e,1)+"|"+rowText(e,2))
    e = em(rows = 3, cols = 6, input = "a\r\nb\r\nc\u001b[2;1H\u001b[M")
    check("DL", rowText(e, 0).trim() == "a" && rowText(e, 1).trim() == "c" && rowText(e, 2).isBlank(),
        rowText(e,0)+"|"+rowText(e,1)+"|"+rowText(e,2))

    // 11. scroll region
    e = em(rows = 5, cols = 6, input = "a\r\nb\r\nc\r\nd\r\ne\u001b[2;4r\u001b[4;1H\nX")
    check("linefeed scrolls inside region", rowText(e, 0).trim() == "a" && rowText(e, 1).trim() == "c" && rowText(e, 2).trim() == "d" && rowText(e, 3).trim() == "X",
        rowText(e,0)+"|"+rowText(e,1)+"|"+rowText(e,2)+"|"+rowText(e,3))
    e = em(rows = 5, cols = 6, input = "a\r\nb\r\nc\r\nd\r\ne\u001b[2;4r\u001b[5;1HX")
    check("CUP can leave scroll region", rowText(e, 4).trim() == "X", rowText(e,4))

    // 12. utf-8 multi-byte
    e = em(input = "héllo→")
    check("utf8", rowText(e, 0).trim() == "héllo→", rowText(e, 0))
    check("utf8 cursor", e.cx == 6, "cx=${e.cx}")

    // 13. wide char (CJK) occupies two cells
    e = em(cols = 10, input = "中a")
    check("wide char", e.cells.cp[0] == 0x4E2D.toInt() && (e.cells.fl[1].toInt() and 128) != 0, "cp0=${e.cells.cp[0]}")
    check("wide cursor", e.cx == 3, "cx=${e.cx}")

    // 14. OSC title
    e = em(input = "\u001b]0;my title\u0007")
    check("osc title", e.title == "my title", e.title)

    // 15. DSR/DA reply
    var replies = ""
    e = em(input = "ab\u001b[6n")
    e.respond = { replies += it }
    e = TerminalEmulator(2, 10); e.respond = { replies += it }
    val b = "ab\u001b[6n".toByteArray(); e.write(b, b.size)
    check("DSR reply", replies == "\u001b[1;3R", replies)

    // 16. resize keeps content
    e = em(rows = 3, cols = 10, input = "hello\r\nworld")
    e.resize(6, 20)
    check("resize keeps rows", rowText(e, 0).trim() == "hello" && rowText(e, 1).trim() == "world", rowText(e,0)+"|"+rowText(e,1))
    check("resize dims", e.rows == 6 && e.cols == 20)

    // 17. tab stops
    e = em(input = "a\tb")
    check("tabs", e.cells.cp[8] == 'b'.code, "cx=${e.cx}")

    // 18. backspace
    e = em(input = "abc\u0008X")
    check("backspace", rowText(e, 0).trim() == "abX", rowText(e, 0))

    // 19. bold/italic/inverse flags
    e = em(input = "\u001b[1;3;7mX")
    val fl = e.cells.fl[0].toInt()
    check("flags", (fl and 1) != 0 && (fl and 2) != 0 && (fl and 8) != 0, "fl=$fl")

    // 20. DEC cursor hide/show + hard reset
    e = em(input = "\u001b[?25l")
    check("cursor hide", !e.cursorVisible)
    e = em(input = "abc\u001bc")
    check("RIS", rowText(e, 0).isBlank() && e.cx == 0 && e.cy == 0)

    // 21. key encoding (Keys)
    check("key lowercase", Keys.sequence("q", false, false) == "q")
    check("key uppercase", Keys.sequence("Q", false, false) == "Q")
    check("key ctrl-c", Keys.sequence("c", true, false) == "\u0003")
    check("key ctrl-shift-C", Keys.sequence("C", true, false) == "\u0003")
    check("key alt-q", Keys.sequence("q", false, true) == "\u001bq")
    check("key left", Keys.sequence("LEFT", false, false) == "\u001b[D")
    check("key ctrl-left", Keys.sequence("LEFT", true, false) == "\u001b[1;5D")
    check("key ctrl-alt-up", Keys.sequence("UP", true, true) == "\u001b[1;7A")
    check("key enter", Keys.sequence("ENTER", false, false) == "\r")
    check("key bksp", Keys.sequence("BKSP", false, false) == "\u007f")
    check("key del", Keys.sequence("DEL", false, false) == "\u001b[3~")
    check("key actions", Keys.sequence("MENU", false, false) == null && Keys.sequence("SHIFT", false, false) == null)

    // 22. ASCII tile font
    check("ascii glyph len", AsciiFont.glyph('A').length == 15 && AsciiFont.glyph('9').length == 15)
    check("ascii initial", AsciiFont.initial("Spotify") == 'S' && AsciiFont.initial("  \u00a5App") == 'A')
    check("ascii fallback", AsciiFont.glyph('%') == AsciiFont.glyph('?'))
    check("ascii on-bits", AsciiFont.isOn(AsciiFont.glyph('I'), 1, 1) && !AsciiFont.isOn(AsciiFont.glyph('I'), 0, 1))

    println(if (fails == 0) "ALL PASS" else "$fails FAILURES")
}
