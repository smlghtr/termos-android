package dev.termos.app

/** Maps a key name to the byte sequence a terminal expects. */
object Keys {
    val ACTIONS = setOf("MENU", "APPS", "KB", "CTRL", "ALT", "SHIFT")

    private val SPECIAL = mapOf(
        "ESC" to "\u001b", "TAB" to "\t", "ENTER" to "\r", "BKSP" to "\u007f", "SPACE" to " ",
        "DEL" to "\u001b[3~", "INS" to "\u001b[2~",
        "UP" to "\u001b[A", "DOWN" to "\u001b[B", "RIGHT" to "\u001b[C", "LEFT" to "\u001b[D",
        "HOME" to "\u001b[H", "END" to "\u001b[F",
        "PGUP" to "\u001b[5~", "PGDN" to "\u001b[6~",
        "F1" to "\u001bOP", "F2" to "\u001bOQ", "F3" to "\u001bOR", "F4" to "\u001bOS",
        "F5" to "\u001b[15~", "F6" to "\u001b[17~", "F7" to "\u001b[18~", "F8" to "\u001b[19~",
        "F9" to "\u001b[20~", "F10" to "\u001b[21~", "F11" to "\u001b[23~", "F12" to "\u001b[24~"
    )
    private val ARROWS = setOf("UP", "DOWN", "LEFT", "RIGHT", "HOME", "END")
    private val CSI_FINAL: Map<String, Char> = mapOf(
        "UP" to 'A', "DOWN" to 'B', "RIGHT" to 'C', "LEFT" to 'D', "HOME" to 'H', "END" to 'F'
    )

    /** Returns the bytes for a key, or null when the key is a modifier/action. */
    fun sequence(name: String, ctrl: Boolean, alt: Boolean): String? {
        if (name in ACTIONS) return null
        val sp = SPECIAL[name]
        if (sp != null) {
            if ((ctrl || alt) && name in ARROWS) {
                val fin = CSI_FINAL[name] ?: return sp
                val mod = if (ctrl && alt) 7 else if (ctrl) 5 else 3
                return "\u001b[1;$mod$fin"
            }
            return if (alt && name != "ESC") "\u001b$sp" else sp
        }
        if (name.length != 1) return null
        val ch = name[0]
        if (ctrl) {
            val code = when {
                ch.isLetter() -> ch.lowercaseChar().code and 0x1f
                ch == ' ' || ch == '@' -> 0
                ch == '[' -> 0x1b
                ch == '\\' -> 0x1c
                ch == ']' -> 0x1d
                ch == '^' -> 0x1e
                ch == '_' -> 0x1f
                ch == '?' -> 0x7f
                ch.code < 0x20 -> ch.code
                else -> 0
            }
            val s = code.toChar().toString()
            return if (alt) "\u001b$s" else s
        }
        return if (alt) "\u001b$name" else name
    }
}

