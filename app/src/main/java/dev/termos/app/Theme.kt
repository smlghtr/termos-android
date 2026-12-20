package dev.termos.app

/**
 * Colour scheme for the whole app: terminal palette + chrome (bar, keys, cards).
 * `ansi` is the 16-colour palette; 16..255 are derived (6x6x6 cube + grayscale).
 */
class Theme(
    val id: String,
    val label: String,
    val bg: Int,
    val fg: Int,
    val cursor: Int,
    val bar: Int,
    val accent: Int,
    val card: Int,
    val keyBg: Int,
    val keyDown: Int,
    val keyLatch: Int,
    val ansi: IntArray
)

object Themes {
    private fun c(v: Int) = 0xFF000000.toInt() or v

    val ALL: List<Theme> = listOf(
        Theme(
            id = "termos", label = "TermOS",
            bg = c(0x0D1117), fg = c(0xE6EDF3), cursor = c(0x58D68D),
            bar = c(0x161B22), accent = c(0x58D68D), card = c(0x161B22),
            keyBg = c(0x1C2128), keyDown = c(0x30363D), keyLatch = c(0x2EA043),
            ansi = intArrayOf(
                0x000000, 0xCD3131, 0x0DBC79, 0xE5E510, 0x2472C8, 0xBC3FBC, 0x11A8CD, 0xE5E5E5,
                0x666666, 0xF14C4C, 0x23D18B, 0xF5F543, 0x3B8EEA, 0xD670D6, 0x29B8DB, 0xFFFFFF
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "dracula", label = "Dracula",
            bg = c(0x282A36), fg = c(0xF8F8F2), cursor = c(0xFF79C6),
            bar = c(0x21222C), accent = c(0xBD93F9), card = c(0x2E303E),
            keyBg = c(0x343746), keyDown = c(0x44475A), keyLatch = c(0x6272A4),
            ansi = intArrayOf(
                0x21222C, 0xFF5555, 0x50FA7B, 0xF1FA8C, 0xBD93F9, 0xFF79C6, 0x8BE9FD, 0xF8F8F2,
                0x6272A4, 0xFF6E6E, 0x69FF94, 0xFFFFA5, 0xD6ACFF, 0xFF92DF, 0xA4FFFF, 0xFFFFFF
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "nord", label = "Nord",
            bg = c(0x2E3440), fg = c(0xD8DEE9), cursor = c(0x88C0D0),
            bar = c(0x272C36), accent = c(0x88C0D0), card = c(0x3B4252),
            keyBg = c(0x3B4252), keyDown = c(0x434C5E), keyLatch = c(0x5E81AC),
            ansi = intArrayOf(
                0x3B4252, 0xBF616A, 0xA3BE8C, 0xEBCB8B, 0x81A1C1, 0xB48EAD, 0x88C0D0, 0xE5E9F0,
                0x4C566A, 0xBF616A, 0xA3BE8C, 0xEBCB8B, 0x81A1C1, 0xB48EAD, 0x8FBCBB, 0xECEFF4
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "gruvbox", label = "Gruvbox",
            bg = c(0x282828), fg = c(0xEBDBB2), cursor = c(0xFE8019),
            bar = c(0x1D2021), accent = c(0xFABD2F), card = c(0x32302F),
            keyBg = c(0x3C3836), keyDown = c(0x504945), keyLatch = c(0x98971A),
            ansi = intArrayOf(
                0x282828, 0xCC241D, 0x98971A, 0xD79921, 0x458588, 0xB16286, 0x689D6A, 0xA89984,
                0x928374, 0xFB4934, 0xB8BB26, 0xFABD2F, 0x83A598, 0xD3869B, 0x8EC07C, 0xEBDBB2
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "solarized", label = "Solarized Dark",
            bg = c(0x002B36), fg = c(0x93A1A1), cursor = c(0x268BD2),
            bar = c(0x073642), accent = c(0x268BD2), card = c(0x073642),
            keyBg = c(0x0A3F4C), keyDown = c(0x586E75), keyLatch = c(0x268BD2),
            ansi = intArrayOf(
                0x073642, 0xDC322F, 0x859900, 0xB58900, 0x268BD2, 0xD33682, 0x2AA198, 0xEEE8D5,
                0x002B36, 0xCB4B16, 0x586E75, 0x657B83, 0x839496, 0x6C71C4, 0x93A1A1, 0xFDF6E3
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "matrix", label = "Matrix",
            bg = c(0x000000), fg = c(0x00FF41), cursor = c(0x00FF41),
            bar = c(0x001100), accent = c(0x00FF41), card = c(0x0A160A),
            keyBg = c(0x0F240F), keyDown = c(0x1B3A1B), keyLatch = c(0x1E7A32),
            ansi = intArrayOf(
                0x000000, 0x00AA00, 0x00FF41, 0x99FF99, 0x00CCCC, 0x00AAFF, 0x00FFCC, 0xD0FFD0,
                0x404040, 0x00CC33, 0x33FF66, 0xCCFFCC, 0x33E6E6, 0x66CCFF, 0x99FFE6, 0xFFFFFF
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "amoled", label = "AMOLED Black",
            bg = c(0x000000), fg = c(0xE6EDF3), cursor = c(0x58D68D),
            bar = c(0x0A0A0A), accent = c(0x58D68D), card = c(0x101010),
            keyBg = c(0x141414), keyDown = c(0x2A2A2A), keyLatch = c(0x1F6F3D),
            ansi = intArrayOf(
                0x1A1A1A, 0xE5484D, 0x30A46C, 0xF5D90A, 0x3E63DD, 0xC95BD8, 0x2BA8C4, 0xCCCCCC,
                0x666666, 0xFF6369, 0x4CC38A, 0xFFE629, 0x5A7BFF, 0xE26BE0, 0x4DC8E6, 0xFFFFFF
            ).map { c(it) }.toIntArray()
        ),
        Theme(
            id = "paper", label = "Paper (light)",
            bg = c(0xF7F4EA), fg = c(0x2A2A2A), cursor = c(0x0A7B4F),
            bar = c(0xE8E3D3), accent = c(0x0A7B4F), card = c(0xEFEBDD),
            keyBg = c(0xE4E0D2), keyDown = c(0xCFCAB8), keyLatch = c(0x9DDFC0),
            ansi = intArrayOf(
                0x1A1A1A, 0xC91B00, 0x00A600, 0x9A6F00, 0x005CC5, 0xB400B7, 0x00A0A8, 0xBDBDBD,
                0x5C5C5C, 0xE5484D, 0x2E9E4F, 0xB58900, 0x2F6FEB, 0xC400B7, 0x1A8A96, 0x2A2A2A
            ).map { c(it) }.toIntArray()
        )
    )

    fun byId(id: String?): Theme = ALL.firstOrNull { it.id == id } ?: ALL[0]
}
