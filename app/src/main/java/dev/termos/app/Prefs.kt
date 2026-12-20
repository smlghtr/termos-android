package dev.termos.app

import android.content.Context
import android.content.SharedPreferences

/** All persisted settings, one place. Keys are stable across versions. */
object Prefs {
    const val FILE = "termos"

    const val THEME = "theme"
    const val FONT = "font"
    const val KB_MODE = "kb_mode"          // builtin | ime
    const val KB_SCALE = "kb_scale"        // 0.8 .. 1.4
    const val KB_VISIBLE = "kb"            // builtin keyboard shown or not
    const val START_PAGE = "start_page"    // home | terminal
    const val WIDGETS = "widgets"          // csv: clock,battery,memory,term
    const val PINNED = "pinned"            // newline separated package names

    val ALL_WIDGETS = listOf("clock", "battery", "memory", "term")
    const val DEFAULT_WIDGETS = "clock,battery,memory,term"

    fun get(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun theme(c: Context): String = get(c).getString(THEME, "termos") ?: "termos"
    fun font(c: Context): Float = get(c).getFloat(FONT, 13f)
    fun kbMode(c: Context): String = get(c).getString(KB_MODE, "builtin") ?: "builtin"
    fun kbScale(c: Context): Float = get(c).getFloat(KB_SCALE, 1f)
    fun kbVisible(c: Context): Boolean = get(c).getBoolean(KB_VISIBLE, true)
    fun startPage(c: Context): String = get(c).getString(START_PAGE, "home") ?: "home"

    fun widgets(c: Context): Set<String> {
        val raw = get(c).getString(WIDGETS, DEFAULT_WIDGETS) ?: DEFAULT_WIDGETS
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun pinned(c: Context): List<String> {
        val raw = get(c).getString(PINNED, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    fun setPinned(c: Context, keys: List<String>) {
        get(c).edit().putString(PINNED, keys.distinct().joinToString("\n")).apply()
    }

    fun togglePin(c: Context, key: String): Boolean {
        val cur = pinned(c).toMutableList()
        val nowPinned: Boolean
        if (cur.contains(key)) { cur.remove(key); nowPinned = false }
        else { cur.add(key); nowPinned = true }
        setPinned(c, cur)
        return nowPinned
    }

    fun reset(c: Context) {
        get(c).edit().clear().apply()
    }
}
