package dev.termos.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

/**
 * Anti-brick guard: if the launcher crashes hard 3x inside 60 seconds, the next
 * start opens the recovery panel instead of the terminal so you can always get
 * back to Android's home-app settings.
 */
object CrashGuard {
    private const val PREFS = "termos_crash"
    private const val KEY_TIMES = "times"
    private const val KEY_LAST = "last_trace"
    private const val WINDOW_MS = 60_000L
    private const val THRESHOLD = 3

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                record(app.applicationContext, e)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(t, e)
        }
    }

    private fun record(ctx: Context, e: Throwable) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val old = p.getString(KEY_TIMES, "") ?: ""
        val kept = old.split(',').mapNotNull { it.toLongOrNull() }
            .filter { now - it <= WINDOW_MS } + now
        val trace = e.stackTraceToString().take(4000)
        p.edit().putString(KEY_TIMES, kept.joinToString(",")).putString(KEY_LAST, trace).apply()
    }

    fun shouldRecover(ctx: Context): Boolean {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val times = (p.getString(KEY_TIMES, "") ?: "").split(',')
            .mapNotNull { it.toLongOrNull() }.filter { now - it <= WINDOW_MS }
        return times.size >= THRESHOLD
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(KEY_TIMES).remove(KEY_LAST).apply()
    }

    fun lastTrace(ctx: Context): String = prefs(ctx).getString(KEY_LAST, "") ?: ""
}
