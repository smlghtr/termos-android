package dev.termos.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class KeySpec(val label: String, val alt: String?, val weight: Float = 1f)

/**
 * Docked keyboard, plain Canvas. Lowercase by default, one-shot SHIFT (double-tap
 * locks), single-shot CTRL/ALT, long-press alternates, themable, layout-file
 * driven, weighted keys so SPACE can be wide.
 */
class HackKeyboardView(context: Context) : View(context) {

    var onSend: ((String) -> Unit)? = null
    var onAction: ((String) -> Unit)? = null

    var rows: List<List<KeySpec>> = defaultLayout()
        set(value) { field = value; rects = null; requestLayout(); invalidate() }

    /** Height multiplier (settings: 0.8 .. 1.4). */
    var keyScale: Float = 1f
        set(value) { field = value.coerceIn(0.7f, 1.6f); requestLayout(); invalidate() }

    private var ctrlLatch = false
    private var altLatch = false
    private var shiftOnce = false
    private var capsLock = false
    private var lastShiftTap = 0L

    private var rects: Array<Array<RectF>>? = null
    private var tracedWidth = -1
    private var tracedHeight = -1
    private var rowHeights = FloatArray(0)

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        alpha = 60
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val altPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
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
            val alt = spec.alt
            if (alt != null) {
                longFired = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onSend?.invoke(Keys.sequence(alt, ctrlLatch, altLatch) ?: alt)
                if (ctrlLatch || altLatch) { ctrlLatch = false; altLatch = false }
                invalidate()
            }
        }
    }

    init {
        isClickable = true
        setBackgroundColor(0)
    }

    companion object {
        fun defaultLayout(): List<List<KeySpec>> = listOf(
            "ESC CTRL ALT SHIFT TAB APPS KB",
            "q=1 w=2 e=3 r=4 t=5 y=6 u=7 i=8 o=9 p=0",
            "a=~ s=! d=@ f=# g=\$ h=% j=^ k=& l=* BKSP=DEL",
            "z=( x=) c=- v=_ b=+ n={ m=} ,=< .=/? ENTER",
            "SPACE*4 LEFT=HOME DOWN=PGDN UP=PGUP RIGHT=END"
        ).map { parseRow(it) }

        fun parseRow(line: String): List<KeySpec> {
            val out = ArrayList<KeySpec>()
            for (raw in line.trim().split(Regex("\\s+"))) {
                if (raw.isEmpty() || raw.startsWith("#")) continue
                var tok = raw
                var weight = 1f
                val star = tok.lastIndexOf('*')
                if (star > 0 && star < tok.length - 1) {
                    val w = tok.substring(star + 1).toFloatOrNull()
                    if (w != null && w > 0f) {
                        weight = w.coerceIn(0.5f, 8f)
                        tok = tok.substring(0, star)
                    }
                }
                val eq = tok.indexOf('=')
                if (eq > 0) out.add(KeySpec(tok.substring(0, eq), tok.substring(eq + 1), weight))
                else out.add(KeySpec(tok, null, weight))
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

    // ------------------------------------------------------------------ layout

    private fun isSlimRow(r: Int): Boolean = r == 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val density = resources.displayMetrics.density
        val maxCols = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val kw = w.toFloat() / maxCols
        val mainH = (kw * 1.4f * keyScale).coerceIn(40f * density, 70f * density)
        val slimH = mainH * 0.8f
        rowHeights = FloatArray(rows.size) { r -> if (isSlimRow(r)) slimH else mainH }
        setMeasuredDimension(w, rowHeights.sum().toInt())
    }

    private fun buildRects() {
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val gap = 3f * resources.displayMetrics.density
        val vgap = 4f * resources.displayMetrics.density
        tracedWidth = width
        tracedHeight = height
        var y = 0f
        val arr = Array(rows.size) { r ->
            val row = rows[r]
            val total = row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.001f)
            val top = y + vgap * 0.5f
            val bottom = y + rowHeights[r] - vgap * 0.5f
            var x = 0f
            Array(row.size) { c ->
                val kw = w * (row[c].weight / total)
                val left = x + gap * 0.5f
                val right = x + kw - gap * 0.5f
                x += kw
                RectF(left, top, right, bottom)
            }.also { y += rowHeights[r] }
        }
        rects = arr
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Colors.bar)
        if (rects == null || tracedWidth != width || tracedHeight != height) buildRects()
        val rects = rects ?: return
        val density = resources.displayMetrics.density
        val radius = 7f * density

        for (r in rows.indices) {
            val row = rows[r]
            val rowH = rowHeights[r]
            val labelSize = rowH * 0.40f
            altPaint.textSize = labelSize * 0.52f

            for (c in row.indices) {
                val spec = row[c]
                val rc = rects[r][c]
                val latched = when (spec.label) {
                    "CTRL" -> ctrlLatch
                    "ALT" -> altLatch
                    "SHIFT" -> shiftOnce || capsLock
                    else -> false
                }
                val pressed = r == downRow && c == downCol && !moved

                keyPaint.color = when {
                    pressed -> Colors.keyDown
                    latched -> Colors.keyLatch
                    else -> Colors.keyBg
                }
                canvas.drawRoundRect(rc, radius, radius, keyPaint)
                edgePaint.color = Colors.fg
                canvas.drawRoundRect(rc, radius, radius, edgePaint)

                val shown = displayLabel(spec.label)
                labelPaint.color = if (latched) Colors.bg else Colors.fg
                labelPaint.textSize = labelSize
                if (shown.isNotEmpty()) {
                    val tw = labelPaint.measureText(shown)
                    val maxW = rc.width() - 8f * density
                    if (tw > maxW) labelPaint.textSize = labelSize * (maxW / tw)
                    val ty = rc.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f
                    canvas.drawText(shown, rc.centerX(), ty, labelPaint)
                }
                if (spec.alt != null && spec.label.length == 1) {
                    altPaint.color = Colors.fg
                    altPaint.alpha = if (latched) 200 else 100
                    canvas.drawText(spec.alt, rc.right - 5f * density, rc.top + altPaint.textSize + 3f * density, altPaint)
                }
            }
        }
    }

    private fun displayLabel(label: String): String {
        if (label.length == 1 && label[0].isLetter() && (capsLock || shiftOnce)) return label.uppercase()
        if (label == "SHIFT") return if (capsLock) "\u21e7\u21e7" else "\u21e7"
        return when (label) {
            "BKSP" -> "\u232b"
            "ENTER" -> "\u23ce"
            "SPACE" -> ""
            "LEFT" -> "\u25c0"
            "RIGHT" -> "\u25b6"
            "UP" -> "\u25b2"
            "DOWN" -> "\u25bc"
            else -> label
        }
    }

    // -------------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (rects == null) buildRects()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                longFired = false; moved = false
                hit(event.x, event.y)
                if (downRow >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    handler.postDelayed(longPress, 380)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = 26f * resources.displayMetrics.density
                if (!moved && (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop)) {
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
                if (!moved && !longFired && r >= 0 && c >= 0) emit(rows[r][c])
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
        downRow = -1; downCol = -1
        val rs = rects ?: return
        for (r in rs.indices) {
            for (c in rs[r].indices) {
                if (rs[r][c].contains(x, y)) { downRow = r; downCol = c; return }
            }
        }
    }

    private fun emit(spec: KeySpec) {
        val label = spec.label
        when (label) {
            "CTRL" -> { ctrlLatch = !ctrlLatch; invalidate(); return }
            "ALT" -> { altLatch = !altLatch; invalidate(); return }
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                if (now - lastShiftTap < 400) { capsLock = !capsLock; shiftOnce = false }
                else { shiftOnce = !shiftOnce; if (!shiftOnce) capsLock = false }
                lastShiftTap = now
                invalidate()
                return
            }
            "MENU" -> { onAction?.invoke("MENU"); return }
            "APPS" -> { onAction?.invoke("APPS"); return }
            "KB" -> { onAction?.invoke("KB"); return }
        }
        var name = label
        val isLetter = name.length == 1 && name[0].isLetter()
        if (isLetter && (shiftOnce || capsLock)) name = name.uppercase()
        val seq = Keys.sequence(name, ctrlLatch, altLatch) ?: return
        onSend?.invoke(seq)
        if (isLetter && shiftOnce) shiftOnce = false
        if (ctrlLatch || altLatch) { ctrlLatch = false; altLatch = false }
        invalidate()
    }

    fun clearLatches() { ctrlLatch = false; altLatch = false; shiftOnce = false; invalidate() }
}
