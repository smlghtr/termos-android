package dev.termos.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class KeySpec(val label: String, val alt: String?)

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

/**
 * Docked hacker keyboard: pure Canvas, zero IME, per-key long-press alternates,
 * single-shot CTRL/ALT latches, text layout loaded from keyboard.conf.
 */
class HackKeyboardView(context: Context) : View(context) {

    var onSend: ((String) -> Unit)? = null
    var onAction: ((String) -> Unit)? = null

    var rows: List<List<KeySpec>> = defaultLayout()
        set(value) { field = value; rects = null; requestLayout(); invalidate() }

    private var ctrlLatch = false
    private var altLatch = false
    private var shiftLock = false

    private var rects: Array<Array<RectF>>? = null
    private var rowHeight = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyDownPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyLatchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#E6EDF3")
    }
    private val altPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
        color = Color.parseColor("#8B949E")
    }

    private val handler = Handler(Looper.getMainLooper())
    private var downRow = -1
    private var downCol = -1
    private var downX = 0f
    private var downY = 0f
    private var longFired = false
    private var moved = false

    private val longPress = Runnable {
        if (downRow >= 0 && !moved) {
            val spec = rows[downRow][downCol]
            if (spec.alt != null) {
                longFired = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                emit(KeySpec(spec.alt, null))
                invalidate()
            }
        }
    }

    companion object {
        private const val BG = 0xFF0B0E14.toInt()
        private const val KEY = 0xFF1C2128.toInt()
        private const val KEY_DOWN = 0xFF30363D.toInt()
        private const val KEY_LATCH = 0xFF2EA043.toInt()

        fun defaultLayout(): List<List<KeySpec>> = listOf(
            "ESC CTRL ALT TAB APPS MENU",
            "Q=1 W=2 E=3 R=4 T=5 Y=6 U=7 I=8 O=9 P=0",
            "A=~ S=! D=@ F=# G=$ H=% J=^ K=& L=* BKSP",
            "SHIFT Z=( X=) C=- V=_ B=+ N={ M=} /=\\ ENTER",
            "LEFT DOWN UP RIGHT HOME END PGUP PGDN DEL"
        ).map { parseRow(it) }

        fun parseRow(line: String): List<KeySpec> {
            val out = ArrayList<KeySpec>()
            for (tok in line.trim().split(Regex("\\s+"))) {
                if (tok.isEmpty() || tok.startsWith("#")) continue
                val eq = tok.indexOf('=')
                if (eq > 0) out.add(KeySpec(tok.substring(0, eq), tok.substring(eq + 1)))
                else out.add(KeySpec(tok, null))
            }
            return out
        }

        fun parseConfig(text: String): List<List<KeySpec>> {
            val rows = ArrayList<List<KeySpec>>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val r = parseRow(line)
                if (r.isNotEmpty()) rows.add(r)
            }
            return if (rows.isEmpty()) defaultLayout() else rows
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val maxCols = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val density = resources.displayMetrics.density
        val kw = w.toFloat() / maxCols
        rowHeight = (kw * 1.12f).coerceIn(38f * density, 54f * density)
        val h = (rows.size * rowHeight).toInt()
        setMeasuredDimension(w, h)
    }

    private fun buildRects() {
        val w = width.toFloat()
        val arr = Array(rows.size) { r ->
            val row = rows[r]
            val kw = w / row.size.coerceAtLeast(1)
            Array(row.size) { c ->
                RectF(c * kw + 1.5f, r * rowHeight + 1.5f, (c + 1) * kw - 1.5f, (r + 1) * rowHeight - 1.5f)
            }
        }
        rects = arr
    }

    override fun onDraw(canvas: Canvas) {
        if (rects == null) buildRects()
        val rects = rects ?: return
        val labelSize = rowHeight * 0.38f
        labelPaint.textSize = labelSize
        altPaint.textSize = labelSize * 0.62f

        for (r in rows.indices) {
            val row = rows[r]
            for (c in row.indices) {
                val spec = row[c]
                val rect = rects[r][c]
                val latched = when (spec.label) {
                    "CTRL" -> ctrlLatch
                    "ALT" -> altLatch
                    "SHIFT" -> shiftLock
                    else -> false
                }
                val pressed = r == downRow && c == downCol && !moved
                keyPaint.color = if (latched) KEY_LATCH else KEY
                keyDownPaint.color = KEY_DOWN
                canvas.drawRoundRect(rect, 6f, 6f, if (pressed) keyDownPaint else keyPaint)

                val cx = rect.centerX()
                val label = spec.label
                val shown = if (label.length == 1 && shiftLock && label[0].isLetter()) label.uppercase() else label
                val ty = rect.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f
                canvas.drawText(shown, cx, ty, labelPaint)
                if (spec.alt != null) {
                    canvas.drawText(spec.alt, rect.right - 5f, rect.top + altPaint.textSize + 1f, altPaint)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (rects == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                longFired = false; moved = false
                hit(event.x, event.y)
                handler.postDelayed(longPress, 420)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (kotlin.math.abs(event.x - downX) > 24f || kotlin.math.abs(event.y - downY) > 24f)) {
                    moved = true
                    handler.removeCallbacks(longPress)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                val r = downRow; val c = downCol
                downRow = -1; downCol = -1
                if (!moved && !longFired && r >= 0 && c >= 0) {
                    val spec = rows[r][c]
                    emit(spec)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress)
                downRow = -1; downCol = -1; moved = false
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun hit(x: Float, y: Float) {
        val r = (y / rowHeight).toInt()
        downRow = -1; downCol = -1
        if (r < 0 || r >= rows.size) return
        val row = rows[r]
        val kw = width.toFloat() / row.size
        val c = (x / kw).toInt()
        if (c < 0 || c >= row.size) return
        downRow = r; downCol = c
    }

    private fun emit(spec: KeySpec) {
        val label = spec.label
        when (label) {
            "CTRL" -> { ctrlLatch = !ctrlLatch; invalidate(); return }
            "ALT" -> { altLatch = !altLatch; invalidate(); return }
            "SHIFT" -> { shiftLock = !shiftLock; invalidate(); return }
            "MENU", "APPS", "KB" -> { onAction?.invoke(label); return }
        }
        var name = label
        if (name.length == 1 && shiftLock && name[0].isLetter()) name = name.uppercase()
        val seq = Keys.sequence(name, ctrlLatch, altLatch) ?: return
        onSend?.invoke(seq)
        if (ctrlLatch || altLatch) {
            ctrlLatch = false
            altLatch = false
            invalidate()
        }
    }

    /** Used by hardware keyboard / activity to know about latched modifiers. */
    fun hasCtrl() = ctrlLatch
    fun hasAlt() = altLatch
    fun clearLatches() { ctrlLatch = false; altLatch = false; invalidate() }
}
