package dev.termos.app

/**
 * 3x5 block font used for launcher tiles. Each glyph is 15 chars: 5 rows of 3
 * bits, '1' = filled block. Rendered as Canvas rects, so it stays crisp at any
 * size and costs nothing (no bitmaps).
 */
object AsciiFont {
    const val GW = 3
    const val GH = 5

    private val GLYPHS: Map<Char, String> = mapOf(
        'A' to "010101111101101", 'B' to "110101110101110", 'C' to "011100100100011",
        'D' to "110101101101110", 'E' to "111100110100111", 'F' to "111100110100100",
        'G' to "011100101101011", 'H' to "101101111101101", 'I' to "111010010010111",
        'J' to "001001001101010", 'K' to "101101110101101", 'L' to "100100100100111",
        'M' to "101111111101101", 'N' to "101111111111101", 'O' to "010101101101010",
        'P' to "110101110100100", 'Q' to "010101101111011", 'R' to "110101110101101",
        'S' to "011100010001110", 'T' to "111010010010010", 'U' to "101101101101011",
        'V' to "101101101101010", 'W' to "101101101111101", 'X' to "101101010101101",
        'Y' to "101101010010010", 'Z' to "111001010100111",
        '0' to "111101101101111", '1' to "010110010010111", '2' to "110001010100111",
        '3' to "110001010001110", '4' to "101101111001001", '5' to "111100110001110",
        '6' to "011100111101111", '7' to "111001010010010", '8' to "111101111101111",
        '9' to "111101111001110", '?' to "110001010000010", '-' to "000000111000000",
        '.' to "000000000000010", ' ' to "000000000000000"
    )

    fun glyph(ch: Char): String = GLYPHS[ch.uppercaseChar()] ?: GLYPHS['?']!!

    /** First drawable letter/digit of an app label (skips symbols/emoji). */
    fun initial(label: String): Char {
        for (c in label) {
            val u = c.uppercaseChar()
            if (u in 'A'..'Z' || u in '0'..'9') return u
        }
        return label.firstOrNull()?.uppercaseChar() ?: '?'
    }

    fun isOn(glyph: String, col: Int, row: Int): Boolean =
        glyph.isNotEmpty() && glyph[row * GW + col] == '1'
}
