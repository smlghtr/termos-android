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

/**
 * Grid of apps rendered as blocky ASCII tiles (3x5 block glyph of the first
 * letter + label). One View, no per-app View objects, no bitmaps.
 */
class AppTileView(context: Context) : View(context) {

    var apps: List<AppIndex.AppEntry> = emptyList()
        set(value) { field = value; invalidate() }
    var cols = 4
    var rows = 4
    var emptyText: String = ""
    var onPick: ((AppIndex.AppEntry) -> Unit)? = null
    var onLongPick: ((AppIndex.AppEntry) -> Unit)? = null

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        alpha = 45
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
        textSize = 13f * context.resources.displayMetrics.density
    }
    private val rect = RectF()

    private val handler = Handler(Looper.getMainLooper())
    private var downIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var longFired = false
    private val longPress = Runnable {
        if (downIndex >= 0 && !moved) {
            val e = apps.getOrNull(downIndex)
            if (e != null) {
                longFired = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongPick?.invoke(e)
                invalidate()
            }
        }
    }

    init {
        isClickable = true
        setBackgroundColor(0)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        val tw = w / cols
        val th = h / rows

        if (apps.isEmpty()) {
            if (emptyText.isNotEmpty()) {
                emptyPaint.color = Colors.fg
                emptyPaint.alpha = 130
                canvas.drawText(emptyText, w / 2f, h * 0.42f, emptyPaint)
            }
            return
        }

        val pad = 4f * density
        val radius = 10f * density
        val block = minOf(tw / (AsciiFont.GW + 5f), (th * 0.5f) / AsciiFont.GH)
        val glyphW = block * AsciiFont.GW
        val glyphH = block * AsciiFont.GH
        val labelSize = (tw * 0.155f).coerceIn(9f * density, 13f * density)
        labelPaint.textSize = labelSize

        val count = minOf(apps.size, cols * rows)
        for (i in 0 until count) {
            val e = apps[i]
            val cx = i % cols
            val cy = i / cols
            val left = cx * tw
            val top = cy * th

            rect.set(left + pad, top + pad, left + tw - pad, top + th - pad)
            cardPaint.color = if (i == downIndex && !moved) Colors.keyDown else Colors.card
            canvas.drawRoundRect(rect, radius, radius, cardPaint)
            edgePaint.color = Colors.fg
            canvas.drawRoundRect(rect, radius, radius, edgePaint)

            // glyph
            val glyph = AsciiFont.glyph(AsciiFont.initial(e.label))
            val gx = left + (tw - glyphW) / 2f
            val gy = top + th * 0.20f
            blockPaint.color = Colors.accent
            for (r in 0 until AsciiFont.GH) {
                for (c in 0 until AsciiFont.GW) {
                    if (AsciiFont.isOn(glyph, c, r)) {
                        canvas.drawRect(
                            gx + c * block, gy + r * block,
                            gx + c * block + block - 0.6f, gy + r * block + block - 0.6f,
                            blockPaint
                        )
                    }
                }
            }

            // label
            labelPaint.color = Colors.fg
            val maxW = tw - 8f * density
            var text = e.label
            if (labelPaint.measureText(text) > maxW) {
                while (text.length > 1 && labelPaint.measureText(text + "\u2026") > maxW) {
                    text = text.substring(0, text.length - 1)
                }
                text += "\u2026"
            }
            canvas.drawText(text, left + tw / 2f, top + th - 10f * density, labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                moved = false; longFired = false
                downIndex = indexAt(event.x, event.y)
                if (downIndex >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    handler.postDelayed(longPress, 420)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = 24f * resources.displayMetrics.density
                if (!moved && (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop)) {
                    moved = true
                    handler.removeCallbacks(longPress)
                    downIndex = -1
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                val idx = downIndex
                downIndex = -1
                val e = apps.getOrNull(idx)
                if (!moved && !longFired && e != null) onPick?.invoke(e)
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress)
                downIndex = -1
                moved = false
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun indexAt(x: Float, y: Float): Int {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return -1
        val c = (x / (w / cols)).toInt()
        val r = (y / (h / rows)).toInt()
        if (c < 0 || c >= cols || r < 0 || r >= rows) return -1
        val i = r * cols + c
        return if (i < apps.size) i else -1
    }
}
