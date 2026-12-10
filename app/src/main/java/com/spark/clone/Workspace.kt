package com.spark.clone

import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs

class Workspace(private val act: LauncherActivity) : ViewGroup(act) {
    val pages = ArrayList<CellLayout>()
    var page = 0
    var extra = false
    private val slop = ViewConfiguration.get(act).scaledTouchSlop * 0.75f
    private val maxFling = ViewConfiguration.get(act).scaledMaximumFlingVelocity.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var startScroll = 0
    private var dragging = false
    private var longFired = false
    private var lastTap = 0L
    private var vt: VelocityTracker? = null
    private val spring = Spring({ scrollTo(Math.round(it), 0) }, {})
    private val longRun = Runnable {
        longFired = true
        act.showWorkspaceMenu(downRawX, downRawY)
    }

    fun currentLayout(): CellLayout = pages[page.coerceIn(0, pages.size - 1)]

    private fun setPageCount(n: Int) {
        while (pages.size < n) {
            val c = CellLayout(act, COLS, ROWS)
            pages.add(c)
            addView(c)
        }
        while (pages.size > n) {
            val c = pages.removeAt(pages.size - 1)
            removeView(c)
        }
    }

    fun bind() {
        val n = Model.pages() + if (extra) 1 else 0
        setPageCount(n)
        for (p in pages) p.removeAllViews()
        for (it in Model.items) {
            if (it.container != WORKSPACE) continue
            if (it === act.drag.item) continue
            if (it.screen >= pages.size) continue
            pages[it.screen].addView(act.createView(it))
        }
        page = page.coerceIn(0, pages.size - 1)
        scrollTo(page * width, 0)
        act.onWorkspaceScroll(scrollX, width, pages.size)
    }

    fun addTempPage() {
        if (extra || pages.isEmpty()) return
        extra = true
        setPageCount(pages.size + 1)
        goTo(pages.size - 1, true)
    }

    fun dragEdge(dir: Int) {
        if (dir < 0) goTo(page - 1, true)
        else if (page < pages.size - 1) goTo(page + 1, true)
        else addTempPage()
    }

    fun goTo(p: Int, animate: Boolean, velocity: Float = 0f) {
        val n = p.coerceIn(0, pages.size - 1)
        page = n
        spring.cancel()
        val to = n * width
        if (!animate || width == 0) {
            scrollTo(to, 0)
            return
        }
        val lim = width * 6f
        spring.start(scrollX.toFloat(), to.toFloat(), velocity.coerceIn(-lim, lim), 360f, 1f, 0.5f, 12f)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        for (p in pages) p.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for ((i, p) in pages.withIndex()) p.layout(i * w, 0, (i + 1) * w, b - t)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        scrollTo(page * w, 0)
    }

    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
        super.onScrollChanged(l, t, ol, ot)
        act.onWorkspaceScroll(l, width, pages.size)
    }

    private fun newTracker(ev: MotionEvent) {
        vt?.recycle()
        vt = VelocityTracker.obtain()
        vt?.addMovement(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startScroll = scrollX
                dragging = spring.running
                spring.cancel()
                newTracker(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                val dx = ev.x - downX
                if (!dragging && abs(dx) > slop && abs(dx) > abs(ev.y - downY) * 1.2f) {
                    dragging = true
                    downX = ev.x
                    startScroll = scrollX
                    removeCallbacks(longRun)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    vt?.recycle()
                    vt = null
                }
            }
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                downRawX = ev.rawX
                downRawY = ev.rawY
                startScroll = scrollX
                longFired = false
                if (vt == null) newTracker(ev)
                if (!dragging) postDelayed(longRun, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                val dx = ev.x - downX
                if (!dragging && (abs(dx) > slop || abs(ev.y - downY) > slop)) {
                    removeCallbacks(longRun)
                    if (abs(dx) > abs(ev.y - downY)) {
                        dragging = true
                        downX = ev.x
                        startScroll = scrollX
                    }
                }
                if (dragging) {
                    val max = (pages.size - 1) * width
                    scrollTo((startScroll - (ev.x - downX)).toInt().coerceIn(0, max), 0)
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longRun)
                vt?.addMovement(ev)
                if (dragging) {
                    vt?.computeCurrentVelocity(1000, maxFling)
                    val vx = vt?.xVelocity ?: 0f
                    val cur = scrollX.toFloat() / width
                    val fl = act.dp(220f)
                    val t = when {
                        vx < -fl -> Math.floor(cur.toDouble()).toInt() + 1
                        vx > fl -> Math.ceil(cur.toDouble()).toInt() - 1
                        else -> Math.round(cur)
                    }
                    goTo(t, true, -vx)
                } else if (!longFired) {
                    val now = System.currentTimeMillis()
                    if (act.quickspace.tap(downRawX, downRawY)) {
                        lastTap = 0
                    } else if (now - lastTap < 300) {
                        lastTap = 0
                        act.onDoubleTap()
                    } else {
                        lastTap = now
                    }
                }
                dragging = false
                vt?.recycle()
                vt = null
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longRun)
                if (dragging) goTo(Math.round(scrollX.toFloat() / width), true)
                dragging = false
                vt?.recycle()
                vt = null
            }
        }
        return true
    }
}
