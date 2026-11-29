package com.spark.clone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot

class DropBar(private val act: LauncherActivity) : LinearLayout(act) {
    companion object {
        const val REMOVE = 0
        const val INFO = 1
        const val UNINSTALL = 2
    }

    private val tvs = ArrayList<TextView>()
    private var hovered = -2
    private val idle = 0xCC2B2220.toInt()

    init {
        orientation = HORIZONTAL
        visibility = View.GONE
        alpha = 0f
        setPadding(dpi(10f), 0, dpi(10f), 0)
        for ((i, n) in listOf("Remove", "App info", "Uninstall").withIndex()) {
            val t = TextView(act)
            t.text = n
            t.textSize = 14f
            t.setTextColor(0xFFFFFFFF.toInt())
            t.gravity = android.view.Gravity.CENTER
            t.background = rrect(idle, dp(24f))
            t.tag = i
            val lp = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            lp.setMargins(dpi(6f), 0, dpi(6f), 0)
            addView(t, lp)
            tvs.add(t)
        }
    }

    fun show(remove: Boolean, info: Boolean) {
        tvs[0].visibility = if (remove) View.VISIBLE else View.GONE
        tvs[1].visibility = if (info) View.VISIBLE else View.GONE
        tvs[2].visibility = if (info) View.VISIBLE else View.GONE
        hovered = -2
        hover(-1f, -1f)
        visibility = View.VISIBLE
        animate().alpha(1f).setDuration(150).start()
    }

    fun hide() {
        if (visibility != View.VISIBLE) return
        animate().alpha(0f).setDuration(120).withEndAction { visibility = View.GONE }.start()
    }

    fun hit(rx: Float, ry: Float): Int {
        val loc = IntArray(2)
        for (t in tvs) {
            if (t.visibility != View.VISIBLE) continue
            t.getLocationOnScreen(loc)
            if (rx >= loc[0] && rx <= loc[0] + t.width && ry >= loc[1] && ry <= loc[1] + t.height) return t.tag as Int
        }
        return -1
    }

    fun hover(rx: Float, ry: Float) {
        val h = hit(rx, ry)
        if (h == hovered) return
        hovered = h
        for (t in tvs) t.background = rrect(if ((t.tag as Int) == h) C.RED else idle, dp(24f))
    }
}

class DragController(private val act: LauncherActivity) {
    class Cell(val layout: CellLayout, val hot: Boolean, val x: Int, val y: Int)

    var active = false
    var item: Item? = null
    var app: AppInfo? = null
    private var started = false
    private var src: View? = null
    private var dv: ImageView? = null
    private var offX = 0f
    private var offY = 0f
    private var dlx = 0f
    private var dly = 0f
    private var startX = 0f
    private var startY = 0f
    private var hover: CellLayout? = null
    private var edgeDir = 0
    private val slop = ViewConfiguration.get(act).scaledTouchSlop
    private val edgeRun = object : Runnable {
        override fun run() {
            if (!active || edgeDir == 0) return
            act.workspace.dragEdge(edgeDir)
            act.root.postDelayed(this, 800)
        }
    }

    fun begin(v: View, item: Item?, app: AppInfo?, rx: Float, ry: Float) {
        if (active) return
        active = true
        started = false
        this.item = item
        this.app = app
        src = v
        startX = rx
        startY = ry
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        offX = rx - loc[0]
        offY = ry - loc[1]
        val dl = IntArray(2)
        act.dragLayer.getLocationOnScreen(dl)
        dlx = dl[0].toFloat()
        dly = dl[1].toFloat()
        val bmp = Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val iv = ImageView(act)
        iv.setImageBitmap(bmp)
        act.dragLayer.addView(iv, FrameLayout.LayoutParams(bmp.width, bmp.height))
        iv.translationX = rx - offX - dlx
        iv.translationY = ry - offY - dly
        iv.scaleX = 1.08f
        iv.scaleY = 1.08f
        dv = iv
        if (item != null) v.visibility = View.INVISIBLE
        act.cancelTouches()
    }

    fun move(rx: Float, ry: Float) {
        if (!started) {
            if (hypot(rx - startX, ry - startY) < slop) return
            started = true
            act.onDragStart()
        }
        dv?.translationX = rx - offX - dlx
        dv?.translationY = ry - offY - dly
        act.dropBar.hover(rx, ry)
        val cell = cellAt(rx, ry)
        if (hover != null && hover !== cell.layout) hover?.clearHover()
        hover = cell.layout
        val it = item
        cell.layout.setHover(cell.x, cell.y, it?.sx ?: 1, it?.sy ?: 1)
        val w = act.root.width
        val dir = if (rx < act.dp(28f)) -1 else if (rx > w - act.dp(28f)) 1 else 0
        if (dir != edgeDir) {
            act.root.removeCallbacks(edgeRun)
            edgeDir = dir
            if (dir != 0 && !cell.hot) act.root.postDelayed(edgeRun, 650)
        }
    }

    fun up(rx: Float, ry: Float) {
        if (!started) {
            cancel()
            return
        }
        val bar = act.dropBar.hit(rx, ry)
        val cell = cellAt(rx, ry)
        val it = item
        val a = app
        val cn = it?.cn ?: a?.cn
        finish()
        when (bar) {
            DropBar.REMOVE -> if (it != null) act.removeItem(it)
            DropBar.INFO -> if (cn != null) act.appInfo(cn)
            DropBar.UNINSTALL -> if (cn != null) act.uninstall(cn)
            else -> drop(cell, it, a)
        }
        act.afterDrag()
    }

    fun cancel() {
        val s = src
        val wasStarted = started
        finish()
        if (s != null && s.parent != null) s.visibility = View.VISIBLE
        if (wasStarted) act.afterDrag()
    }

    private fun finish() {
        act.root.removeCallbacks(edgeRun)
        edgeDir = 0
        hover?.clearHover()
        hover = null
        dv?.let { act.dragLayer.removeView(it) }
        dv = null
        src = null
        item = null
        app = null
        active = false
        started = false
    }

    private fun cellAt(rx: Float, ry: Float): Cell {
        val hl = IntArray(2)
        act.hotseat.getLocationOnScreen(hl)
        val hot = ry >= hl[1] - act.dp(10f)
        val layout = if (hot) act.hotseat else act.workspace.currentLayout()
        val loc = IntArray(2)
        layout.getLocationOnScreen(loc)
        val cw = layout.width.toFloat() / layout.cols
        val ch = layout.height.toFloat() / layout.rows
        val cx = ((rx - loc[0]) / cw).toInt().coerceIn(0, layout.cols - 1)
        val cy = if (hot) 0 else ((ry - loc[1]) / ch).toInt().coerceIn(0, layout.rows - 1)
        return Cell(layout, hot, cx, cy)
    }

    private fun drop(cell: Cell, existing: Item?, a: AppInfo?) {
        val container = if (cell.hot) HOTSEAT else WORKSPACE
        val screen = if (cell.hot) 0 else act.workspace.page
        val isNew = existing == null
        val it = existing ?: Item(Model.newId(), Item.APP, container, screen, 0, 0).also { n ->
            n.cn = a!!.cn
            n.title = a.label
        }
        val cx = cell.x.coerceIn(0, COLS - it.sx)
        val cy = if (cell.hot) 0 else cell.y.coerceIn(0, ROWS - it.sy)
        var done = false
        val occ = Model.itemAt(container, screen, cx, cy, it)
        if (it.type == Item.APP && occ != null) {
            if (occ.type == Item.FOLDER) {
                val n = Model.folderKids(occ.id).count { k -> k !== it }
                it.container = occ.id
                it.x = n
                it.y = 0
                it.screen = 0
                done = true
            } else if (occ.type == Item.APP) {
                val f = Item(Model.newId(), Item.FOLDER, container, screen, occ.x, occ.y)
                Model.items.add(f)
                occ.container = f.id
                occ.x = 0
                occ.y = 0
                occ.screen = 0
                it.container = f.id
                it.x = 1
                it.y = 0
                it.screen = 0
                done = true
            }
        }
        if (!done) {
            if (Model.areaFree(container, screen, cx, cy, it.sx, it.sy, it)) {
                place(it, container, screen, cx, cy)
                done = true
            } else {
                val n = nearest(it, container, screen, cx, cy)
                if (n != null) {
                    place(it, container, screen, n[0], n[1])
                    done = true
                }
            }
        }
        if (!done) {
            act.toast("No more room")
            return
        }
        if (isNew && !Model.items.contains(it)) Model.items.add(it)
    }

    private fun place(it: Item, container: Long, screen: Int, x: Int, y: Int) {
        it.container = container
        it.screen = screen
        it.x = x
        it.y = y
    }

    private fun nearest(it: Item, container: Long, screen: Int, cx: Int, cy: Int): IntArray? {
        var best: IntArray? = null
        var bd = Int.MAX_VALUE
        val maxY = if (container == HOTSEAT) 0 else ROWS - it.sy
        for (y in 0..maxY) {
            for (x in 0..COLS - it.sx) {
                if (Model.areaFree(container, screen, x, y, it.sx, it.sy, it)) {
                    val d = abs(x - cx) + abs(y - cy)
                    if (d < bd) {
                        bd = d
                        best = intArrayOf(x, y)
                    }
                }
            }
        }
        return best
    }
}
