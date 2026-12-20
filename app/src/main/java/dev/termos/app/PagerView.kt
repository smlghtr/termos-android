package dev.termos.app

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller

/**
 * Minimal horizontal pager (framework only, no AndroidX ViewPager).
 * Each child is a full-size page laid out side by side; drag / fling snaps.
 */
class PagerView(context: Context) : ViewGroup(context) {

    val pagesRef = ArrayList<View>()
    var current = 0
        private set
    var onPageChanged: ((Int) -> Unit)? = null

    private val scroller = OverScroller(context)
    private var tracker: VelocityTracker? = null
    private var lastX = 0f
    private var downX = 0f
    private var downY = 0f
    private var intercepting = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var settling = false

    init {
        setWillNotDraw(true)
    }

    fun addPage(v: View) {
        pagesRef.add(v)
        addView(v)
    }

    val pageCount: Int get() = pagesRef.size

    fun removePage(v: View) {
        val i = pagesRef.indexOf(v)
        if (i >= 0) pagesRef.removeAt(i)
        removeView(v)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h)
        }
        if (w > 0) {
            val wantX = current * w
            if (scrollX != wantX && !settling) scrollTo(wantX, 0)
        }
    }

    private fun maxScroll(): Int = (pageCount - 1).coerceAtLeast(0) * width

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                intercepting = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
                tracker?.addMovement(ev)
                if (!scroller.isFinished) scroller.abortAnimation()
                settling = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!intercepting && kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) {
                    // don't steal swipes that start where a page is horizontally inactive
                    intercepting = true
                    lastX = ev.x
                    parent?.requestDisallowInterceptTouchEvent(true)
                    tracker?.addMovement(ev)
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracker?.recycle()
                tracker = null
                intercepting = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        tracker?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = ev.x
                intercepting = true
                if (!scroller.isFinished) scroller.abortAnimation()
                settling = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = lastX - ev.x
                lastX = ev.x
                val target = (scrollX + dx).toInt()
                scrollTo(target.coerceIn(0, maxScroll()), 0)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (width > 0) {
                    tracker?.computeCurrentVelocity(1000)
                    val vx = tracker?.xVelocity ?: 0f
                    var target = (scrollX + width / 2) / width
                    if (vx < -900f) target += 1
                    else if (vx > 900f) target -= 1
                    settleTo(target.coerceIn(0, pageCount - 1))
                }
                tracker?.recycle()
                tracker = null
                intercepting = false
                return true
            }
        }
        return true
    }

    fun settleTo(page: Int) {
        if (width <= 0) return
        val p = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        val targetX = p * width
        val dx = targetX - scrollX
        if (dx == 0) {
            reportPage(p)
            return
        }
        settling = true
        scroller.startScroll(scrollX, 0, dx, 0, 220)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX.coerceIn(0, maxScroll()), 0)
            postInvalidateOnAnimation()
        } else if (settling) {
            settling = false
            reportPage((scrollX + width / 2) / width.coerceAtLeast(1))
        }
    }

    private fun reportPage(p: Int) {
        val clamped = p.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        if (clamped != current) {
            current = clamped
            onPageChanged?.invoke(clamped)
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) reportPage((l + width / 2) / width)
    }
}
