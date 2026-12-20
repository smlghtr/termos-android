package dev.termos.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Page 0: dashboard. Built-in widgets (clock, battery, memory, terminal) +
 * pinned app shortcuts drawn as blocky ASCII tiles.
 */
class HomeView(context: Context) : LinearLayout(context) {

    var onTerminal: (() -> Unit)? = null
    var onApps: (() -> Unit)? = null
    var onSettings: (() -> Unit)? = null
    var onPickApp: ((AppIndex.AppEntry) -> Unit)? = null
    var onLongPickApp: ((AppIndex.AppEntry) -> Unit)? = null

    private val widgetGrid: LinearLayout
    private val tiles: AppTileView
    private val hint: TextView
    private val cards = LinkedHashMap<String, TextView>()

    private val dm get() = resources.displayMetrics
    private fun dp(v: Int): Int = (v * dm.density).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Colors.bg)
        setPadding(0, dp(10), 0, 0)

        widgetGrid = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        addView(widgetGrid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(TextView(context).apply {
            text = "shortcuts"
            typeface = Typeface.MONOSPACE
            setTextColor(Colors.accent)
            textSize = 11f
            setPadding(dp(14), dp(12), dp(14), dp(2))
        })

        tiles = AppTileView(context).apply {
            cols = 4
            rows = 2
            emptyText = "no shortcuts yet"
            onPick = { e -> onPickApp?.invoke(e) }
            onLongPick = { e -> onLongPickApp?.invoke(e) }
        }
        addView(tiles, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        hint = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            setTextColor(Colors.fg)
            alpha = 0.45f
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }
        addView(hint)

        val bottom = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), dp(8))
        }
        fun wlp(): LayoutParams {
            val lp = LayoutParams(0, dp(40), 1f)
            lp.setMargins(dp(4), 0, dp(4), 0)
            return lp
        }
        bottom.addView(actionButton("apps \u25b8") { onApps?.invoke() }, wlp())
        bottom.addView(actionButton("terminal \u203a") { onTerminal?.invoke() }, wlp())
        bottom.addView(actionButton("settings") { onSettings?.invoke() }, wlp())
        addView(bottom)
    }

    private fun actionButton(label: String, click: () -> Unit): TextView = TextView(context).apply {
        text = label
        typeface = Typeface.MONOSPACE
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Colors.fg)
        background = GradientDrawable().apply {
            setColor(Colors.card)
            cornerRadius = 9f * dm.density
            setStroke((1f * dm.density).toInt(), Colors.keyDown)
        }
        setOnClickListener { click() }
    }

    // -------------------------------------------------------------- widgets

    fun bind(widgets: Set<String>, pinned: List<AppIndex.AppEntry>) {
        widgetGrid.removeAllViews()
        cards.clear()
        var row: LinearLayout? = null
        var inRow = 0
        for (id in listOf("clock", "battery", "memory", "term")) {
            if (id !in widgets) continue
            if (row == null || inRow == 2) {
                row = LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).also {
                        it.setMargins(0, 0, 0, dp(8))
                    }
                }
                widgetGrid.addView(row)
                inRow = 0
            }
            val (box, value) = makeCard(when (id) {
                "clock" -> "date"
                "battery" -> "battery"
                "memory" -> "memory"
                else -> "shell"
            })
            cards[id] = value
            if (id == "term") {
                value.text = ">_"
                box.setOnClickListener { onTerminal?.invoke() }
            }
            row?.addView(box)
            inRow++
        }
        widgetGrid.visibility = if (widgetGrid.childCount == 0) View.GONE else View.VISIBLE

        tiles.apps = pinned
        tiles.visibility = View.VISIBLE

        hint.text = if (pinned.isEmpty())
            "long-press an app to pin it here \u00b7 swipe for apps"
        else "long-press a shortcut to unpin \u00b7 swipe \u2194 for apps"

        refresh()
    }

    private fun makeCard(title: String): Pair<LinearLayout, TextView> {
        val density = dm.density
        val box = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Colors.card)
                cornerRadius = 12f * density
                setStroke((1f * density).toInt(), Colors.keyDown)
            }
        }
        val lp = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(0, 0, dp(6), 0)
        box.layoutParams = lp
        box.addView(TextView(context).apply {
            text = title
            typeface = Typeface.MONOSPACE
            textSize = 9.5f
            setTextColor(Colors.fg)
            alpha = 0.55f
        })
        val value = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 16f
            setTextColor(Colors.fg)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        box.addView(value)
        return box to value
    }

    /** Live values for the visible widgets. Cheap enough to call every 30 s. */
    fun refresh() {
        cards["clock"]?.let {
            val now = Date()
            it.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            val title = (it.parent as? LinearLayout)?.getChildAt(0) as? TextView
            title?.text = SimpleDateFormat("EEE dd MMM", Locale.getDefault()).format(now)
        }
        cards["battery"]?.let {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = if (android.os.Build.VERSION.SDK_INT >= 33)
                context.registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
            else context.registerReceiver(null, filter)
            val charging = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            it.text = if (pct >= 0) "$pct%${if (charging) " \u26a1" else ""}" else "\u2014"
        }
        cards["memory"]?.let {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            val freeMb = (mi.availMem / (1024 * 1024)).toInt()
            it.text = if (freeMb >= 1024) String.format(Locale.US, "%.1f GB", freeMb / 1024f) else "$freeMb MB"
        }
    }
}
