package dev.termos.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.util.LruCache
import java.text.Normalizer

/** Installed-app index: scan once, keep in sync via package broadcasts, fuzzy search. */
object AppIndex {

    data class AppEntry(val label: String, val pkg: String, val activity: String)

    @Volatile private var entries: List<AppEntry> = emptyList()
    @Volatile private var scanned = false
    /** Bumped on every rescan so the UI knows when to rebuild its app pages. */
    @Volatile var version: Int = 0
        private set

    private val icons = LruCache<String, Drawable>(120)

    fun ensureLoaded(ctx: Context) {
        if (!scanned) scan(ctx)
    }

    fun scan(ctx: Context): List<AppEntry> {
        val app = ctx.applicationContext
        val pm = app.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Throwable) {
            emptyList<ResolveInfo>()
        }
        val out = ArrayList<AppEntry>(list.size)
        for (ri in list) {
            val ai = ri.activityInfo ?: continue
            val label = (ri.loadLabel(pm) ?: ai.packageName).toString().trim()
            out.add(AppEntry(label, ai.packageName, ai.name))
        }
        entries = out.sortedBy { it.label.lowercase() }
        scanned = true
        version++
        return entries
    }

    fun all(): List<AppEntry> = entries

    /** Fuzzy search: exact > prefix > word-start > substring > subsequence. */
    fun search(query: String, limit: Int = 8): List<AppEntry> {
        val q = normalize(query)
        if (q.isEmpty()) return entries.take(limit)
        val scored = ArrayList<Pair<Int, AppEntry>>()
        for (e in entries) {
            val l = normalize(e.label)
            val p = e.pkg.lowercase()
            val score = when {
                l == q -> 0
                l.startsWith(q) -> 1
                l.split(' ', '-', '_', '.').any { it.startsWith(q) } -> 2
                l.contains(q) -> 3
                p.contains(q) -> 4
                isSubsequence(q, l) -> 5 + (l.length - q.length).coerceAtMost(50)
                else -> -1
            }
            if (score >= 0) scored.add(score to e)
        }
        scored.sortWith(compareBy({ it.first }, { it.second.label.lowercase() }))
        return scored.take(limit).map { it.second }
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) {
            if (i < needle.length && needle[i] == c) i++
        }
        return i == needle.length
    }

    fun iconFor(ctx: Context, pkg: String): Drawable? {
        icons.get(pkg)?.let { return it }
        return try {
            val d = ctx.packageManager.getApplicationIcon(pkg)
            icons.put(pkg, d)
            d
        } catch (_: Throwable) {
            null
        }
    }

    /** Launches an app; returns true if something was started. */
    fun launch(ctx: Context, entry: AppEntry): Boolean {
        val pm = ctx.packageManager
        val launch = pm.getLaunchIntentForPackage(entry.pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return try {
                ctx.startActivity(launch); true
            } catch (_: Throwable) { false }
        }
        val explicit = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(entry.pkg, entry.activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(explicit); true
        } catch (_: Throwable) { false }
    }
}
