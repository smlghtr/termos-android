package dev.termos.app

/**
 * Active colour table. Terminal, keyboard, chrome and home page all read from
 * here, so switching [Themes] is a single [apply] call + invalidate.
 */
object Colors {

    @Volatile var theme: Theme = Themes.ALL[0]

    val palette = IntArray(256)

    val fg: Int get() = theme.fg
    val bg: Int get() = theme.bg
    val cursor: Int get() = theme.cursor
    val bar: Int get() = theme.bar
    val accent: Int get() = theme.accent
    val card: Int get() = theme.card
    val keyBg: Int get() = theme.keyBg
    val keyDown: Int get() = theme.keyDown
    val keyLatch: Int get() = theme.keyLatch

    init {
        apply(Themes.ALL[0])
    }

    fun apply(t: Theme) {
        theme = t
        for (i in 0 until 16) palette[i] = t.ansi[i]
        val levels = intArrayOf(0, 95, 135, 175, 215, 255)
        var idx = 16
        for (r in 0 until 6) for (g in 0 until 6) for (b in 0 until 6) {
            palette[idx++] = 0xFF000000.toInt() or (levels[r] shl 16) or (levels[g] shl 8) or levels[b]
        }
        for (i in 0 until 24) {
            val v = 8 + i * 10
            palette[idx++] = 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
        }
    }

    /** Encoded colour: 0 = default, 1..256 = palette, 0x01RRGGBB = truecolor. */
    fun resolve(c: Int, def: Int): Int = when {
        c == 0 -> def
        c <= 256 -> palette[c - 1]
        else -> (0xFF000000.toInt()) or (c and 0xFFFFFF)
    }
}
