package dev.termos.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

/**
 * Renders the emulator grid straight onto a Canvas.
 * No Compose, no TextView spamming: one View, one Paint, run-batched drawText.
 */
class TerminalView(context: Context) : View(context) {

    var emulator: TerminalEmulator? = null
    var textSizeSp: Float = 13f
    var onResize: ((rows: Int, cols: Int) -> Unit)? = null
    var onTap: (() -> Unit)? = null
    /** Raw text coming from the system IME (when "device keyboard" mode is on). */
    var onText: ((String) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val bgPaint = Paint()
    private val rect = RectF()

    private var cellW = 1f
    private var cellH = 1f
    private var baseline = 1f
    private var colsNow = 0
    private var rowsNow = 0

    private var scrollOffset = 0
    private var chars = CharArray(512)

    init {
        setBackgroundColor(0)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    // ------------------------------------------------------------ system IME

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (!text.isNullOrEmpty()) onText?.invoke(text.toString())
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                var n = beforeLength
                while (n-- > 0) onText?.invoke("\u007f")
                return true
            }

            override fun sendKeyEvent(event: KeyEvent?): Boolean {
                if (event == null || event.action != KeyEvent.ACTION_DOWN) return true
                when (event.keyCode) {
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> onText?.invoke("\r")
                    KeyEvent.KEYCODE_DEL -> onText?.invoke("\u007f")
                    KeyEvent.KEYCODE_TAB -> onText?.invoke("\t")
                    KeyEvent.KEYCODE_ESCAPE -> onText?.invoke("\u001b")
                    else -> {
                        val c = event.unicodeChar
                        if (c >= 0x20) onText?.invoke(c.toChar().toString())
                    }
                }
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                onText?.invoke("\r")
                return true
            }
        }
    }

    fun setTextSize(sp: Float) {
        textSizeSp = sp.coerceIn(8f, 22f)
        refit()
    }

    /** Recompute cell metrics and re-derive rows/cols without a size change. */
    fun refit() {
        recomputeMetrics()
        applySize()
        invalidate()
    }

    private fun recomputeMetrics() {
        val dm = resources.displayMetrics
        paint.textSize = textSizeSp * dm.scaledDensity
        val fm = paint.fontMetrics
        cellW = paint.measureText("M").coerceAtLeast(1f)
        cellH = (fm.descent - fm.ascent + (1.5f * dm.density)).coerceAtLeast(1f)
        baseline = -fm.ascent
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeMetrics()
        applySize()
    }

    private fun applySize() {
        if (width <= 0 || height <= 0) return
        val c = (width / cellW).toInt().coerceAtLeast(8)
        val r = (height / cellH).toInt().coerceAtLeast(2)
        if (c == colsNow && r == rowsNow) return
        colsNow = c
        rowsNow = r
        if (chars.size < c * 2 + 8) chars = CharArray(c * 2 + 8)
        onResize?.invoke(r, c)
        invalidate()
    }

    @Volatile private var redrawQueued = false

    /** Called from the reader thread; coalesces bursts into one frame. */
    fun onOutput() {
        if (scrollOffset != 0) scrollOffset = 0
        if (redrawQueued) return
        redrawQueued = true
        postInvalidateOnAnimation()
    }

    fun scrollByLines(delta: Int) {
        val emu = emulator ?: return
        scrollOffset = (scrollOffset + delta).coerceIn(0, emu.scrollback.size)
        invalidate()
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        redrawQueued = false
        canvas.drawColor(Colors.bg)
        val emu = emulator ?: return
        val c = emu.cells
        val cols = minOf(emu.cols, colsNow.coerceAtLeast(1))
        val rows = minOf(emu.rows, rowsNow.coerceAtLeast(1))
        val sbSize = emu.scrollback.size

        for (y in 0 until rows) {
            val histIdx = sbSize - scrollOffset + y
            val yTop = y * cellH
            if (histIdx < sbSize) {
                if (histIdx < 0) continue
                val line = emu.scrollback[histIdx]
                drawRow(canvas, line.cp, line.fg, line.bg, line.fl, 0, cols, yTop)
            } else {
                val gy = histIdx - sbSize
                if (gy < 0 || gy >= emu.rows) continue
                drawRow(canvas, c.cp, c.fg, c.bg, c.fl, gy * emu.cols, cols, yTop)
            }
        }

        if (scrollOffset == 0 && emu.cursorVisible && emu.cx < cols && emu.cy < rows) {
            val x = emu.cx * cellW
            val y = emu.cy * cellH
            rect.set(x, y, x + cellW, y + cellH)
            bgPaint.color = (Colors.cursor and 0x00FFFFFF) or 0x80000000.toInt()
            canvas.drawRect(rect, bgPaint)
        }
    }

    private fun drawRow(
        canvas: Canvas, cpA: IntArray, fgA: IntArray, bgA: IntArray, flA: ByteArray,
        base: Int, n: Int, yTop: Float
    ) {
        // pass 1: backgrounds, underline, strike
        var i = 0
        while (i < n) {
            val idx = base + i
            val flv = flA[idx].toInt()
            val bgEnc = bgA[idx]
            val inv = (flv and TerminalEmulator.FL_INVERSE) != 0
            val fgEnc = fgA[idx]
            val x0 = i * cellW
            if (bgEnc != 0 || inv) {
                val bgC = if (inv) Colors.resolve(fgEnc, Colors.fg)
                else Colors.resolve(bgEnc, Colors.bg)
                bgPaint.color = bgC
                canvas.drawRect(x0, yTop, x0 + cellW, yTop + cellH, bgPaint)
            }
            if ((flv and TerminalEmulator.FL_UNDERLINE) != 0) {
                bgPaint.color = Colors.resolve(fgEnc, Colors.fg)
                canvas.drawRect(x0, yTop + cellH - 2f, x0 + cellW, yTop + cellH, bgPaint)
            }
            if ((flv and TerminalEmulator.FL_STRIKE) != 0) {
                bgPaint.color = Colors.resolve(fgEnc, Colors.fg)
                canvas.drawRect(x0, yTop + cellH * 0.55f, x0 + cellW, yTop + cellH * 0.55f + 2f, bgPaint)
            }
            i++
        }

        // pass 2: glyphs, batched by style
        i = 0
        while (i < n) {
            val idx = base + i
            val cpv = cpA[idx]
            val flv = flA[idx].toInt()
            if (cpv <= 0x20 || (flv and TerminalEmulator.FL_INVISIBLE) != 0) { i++; continue }

            val inv = (flv and TerminalEmulator.FL_INVERSE) != 0
            var fgC = Colors.resolve(fgA[idx], Colors.fg)
            if (inv) fgC = Colors.resolve(bgA[idx], Colors.bg)
            if ((flv and TerminalEmulator.FL_DIM) != 0) {
                fgC = (fgC and 0x00FFFFFF) or 0x99000000.toInt()
            }
            val style = flv and (TerminalEmulator.FL_BOLD or TerminalEmulator.FL_ITALIC)
            var len = 0
            var j = i
            while (j < n) {
                val k = base + j
                val c2 = cpA[k]
                val f2 = flA[k].toInt()
                if (c2 <= 0x20 || (f2 and TerminalEmulator.FL_INVISIBLE) != 0) break
                if (j > i) {
                    val inv2 = (f2 and TerminalEmulator.FL_INVERSE) != 0
                    var fgc2 = Colors.resolve(fgA[k], Colors.fg)
                    if (inv2) fgc2 = Colors.resolve(bgA[k], Colors.bg)
                    if ((f2 and TerminalEmulator.FL_DIM) != 0) fgc2 = (fgc2 and 0x00FFFFFF) or 0x99000000.toInt()
                    if (fgc2 != fgC || (f2 and (TerminalEmulator.FL_BOLD or TerminalEmulator.FL_ITALIC)) != style) break
                }
                if (len + 2 > chars.size) break
                if (c2 < 0x10000) {
                    chars[len++] = c2.toChar()
                } else {
                    chars[len++] = Character.highSurrogate(c2)
                    chars[len++] = Character.lowSurrogate(c2)
                }
                j++
            }
            if (len > 0) {
                paint.color = fgC
                paint.isFakeBoldText = (style and TerminalEmulator.FL_BOLD) != 0
                paint.textSkewX = if ((style and TerminalEmulator.FL_ITALIC) != 0) -0.25f else 0f
                canvas.drawText(chars, 0, len, i * cellW, yTop + baseline, paint)
            }
            i = j
        }
    }

    // -------------------------------------------------------------------- touch

    private var lastY = 0f
    private var dragAccum = 0f
    private var dragging = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = event.y
                dragAccum = 0f
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = lastY - event.y
                lastY = event.y
                dragAccum += dy
                val step = cellH.coerceAtLeast(1f)
                if (!dragging && kotlin.math.abs(dragAccum) > step * 0.6f) dragging = true
                if (dragging) {
                    val lines = (dragAccum / step).toInt()
                    if (lines != 0) {
                        scrollByLines(lines)
                        dragAccum -= lines * step
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) onTap?.invoke()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
