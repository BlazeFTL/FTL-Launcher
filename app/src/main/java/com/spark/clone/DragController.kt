package com.spark.clone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot

class DropBar(private val act: LauncherActivity) : LinearLayout(act) {
    companion object {
        const val REMOVE = 0
        const val INFO = 1
        const val UNINSTALL = 2
    }

    private val pills = ArrayList<LinearLayout>()
    private var hovered = -2

    private fun pillBg(on: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(28f)
        setColor(if (on) C.RED else 0)
        setStroke(dpi(2f), if (on) C.RED else Color.WHITE)
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        alpha = 0f
        for ((tag, name, glyph) in listOf(Triple(REMOVE, "Remove", GlyphView.CLOSE), Triple(UNINSTALL, "Uninstall", GlyphView.TRASH))) {
            val p = LinearLayout(act)
            p.orientation = HORIZONTAL
            p.gravity = Gravity.CENTER_VERTICAL
            p.setPadding(dpi(15f), 0, dpi(16f), 0)
            p.minimumWidth = dpi(117f)
            p.background = pillBg(false)
            p.tag = tag
            p.addView(GlyphView(act, glyph, Color.WHITE), LayoutParams(dpi(22f), dpi(22f)))
            val t = TextView(act)
            t.text = name
            t.textSize = 17f
            t.typeface = Fonts.regular(act)
            t.setTextColor(Color.WHITE)
            t.setPadding(dpi(3f), 0, 0, 0)
            p.addView(t, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            lp.setMargins(dpi(15f), 0, dpi(15f), 0)
            addView(p, lp)
            pills.add(p)
        }
    }

    fun show(remove: Boolean, info: Boolean) {
        pills[0].visibility = if (remove) View.VISIBLE else View.GONE
        pills[1].visibility = if (info) View.VISIBLE else View.GONE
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
        for (t in pills) {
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
        for (t in pills) t.background = pillBg((t.tag as Int) == h)
    }
}

class DragController(private val act: LauncherActivity) {
    class Cell(val layout: CellLayout, val hot: Boolean, val x: Int, val y: Int)
    private class Preview(val layout: CellLayout, val x: Int, val y: Int, val moves: Map<Item, IntArray>)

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
    private var preview: Preview? = null
    private var pending: Cell? = null
    private var ax = 0f
    private var ay = 0f
    private var iconMid = 0f
    private var px = 0f
    private var py = 0f
    private val reorderRun = Runnable { showReorder() }
    private var edgeDir = 0
    private var grid: GridLayout? = null
    private var card: View? = null
    private var order = ArrayList<View>()
    private var slots = emptyList<IntArray>()
    private var scrollDir = 0
    private val folderScroll = object : Runnable {
        override fun run() {
            val sc = grid?.parent as? ScrollView ?: return
            if (!active || scrollDir == 0) return
            sc.scrollBy(0, scrollDir * act.dpi(6f))
            folderHover()
            act.root.postDelayed(this, 16)
        }
    }
    private val slop = ViewConfiguration.get(act).scaledTouchSlop
    private val edgeRun = object : Runnable {
        override fun run() {
            if (!active || edgeDir == 0) return
            clearTarget()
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
        val g = v.parent as? GridLayout
        if (item != null && item.container > 0 && g != null) {
            grid = g
            card = act.dragLayer.overlay
            order = ArrayList((0 until g.childCount).map { g.getChildAt(it) })
            slots = order.map { intArrayOf(it.left, it.top) }
        }
        startX = rx
        startY = ry
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        offX = rx - loc[0]
        offY = ry - loc[1]
        if (item != null && (item.sx > 1 || item.sy > 1)) {
            ax = v.width / (2f * item.sx)
            ay = v.height / (2f * item.sy)
        } else {
            ax = v.width / 2f
            ay = if (v is BubbleView) v.iconCenterY() else v.height / 2f
        }
        iconMid = if (v is BubbleView) v.iconCenterY() else v.height / 2f
        val dl = IntArray(2)
        act.dragLayer.getLocationOnScreen(dl)
        dlx = dl[0].toFloat()
        dly = dl[1].toFloat()
        val bmp = Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val iv = ImageView(act)
        iv.setImageBitmap(bmp)
        iv.elevation = act.dp(20f)
        act.dragLayer.addView(iv, FrameLayout.LayoutParams(bmp.width, bmp.height))
        iv.translationX = rx - offX - dlx
        iv.translationY = ry - offY - dly
        iv.pivotX = bmp.width / 2f
        iv.pivotY = iconMid
        iv.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
        dv = iv
        if (item != null) v.visibility = View.INVISIBLE
        act.cancelTouches()
    }

    fun move(rx: Float, ry: Float) {
        if (!started) {
            if (hypot(rx - startX, ry - startY) < slop) return
            started = true
            if (grid != null) act.dragLayer.dismissPopup() else act.onDragStart()
        }
        dv?.translationX = rx - offX - dlx
        dv?.translationY = ry - offY - dly
        px = rx - offX + ax
        py = ry - offY + ay
        if (grid != null) {
            if (insideFolder()) {
                folderMove()
                return
            }
            leaveFolder()
        }
        act.dropBar.hover(rx, ry)
        val cell = cellAt(px, py)
        if (act.dropBar.hit(rx, ry) >= 0) clearTarget() else target(cell)
        val w = act.root.width
        val dir = if (rx < act.dp(34f)) -1 else if (rx > w - act.dp(34f)) 1 else 0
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
        px = rx - offX + ax
        py = ry - offY + ay
        if (grid != null) {
            if (insideFolder()) {
                dropInFolder()
                return
            }
            leaveFolder()
        }
        val bar = act.dropBar.hit(rx, ry)
        val cell = cellAt(px, py)
        val it = item
        val a = app
        val cn = it?.cn ?: a?.cn
        val x = column(cell)
        val y = row(cell)
        val shown = preview?.takeIf { p -> p.layout === cell.layout && p.x == x && p.y == y }?.moves
        val folder = shown == null && intoFolder(cell, x, y)
        val right = pushRight(cell, x)
        if (bar == DropBar.REMOVE && it != null) dv?.let { d ->
            dv = null
            d.animate().scaleX(0f).scaleY(0f).alpha(0f).rotation(25f).setDuration(260)
                .withEndAction { act.dragLayer.removeView(d) }.start()
        }
        val ghost = dv
        dv = null
        val mid = iconMid
        var landed: Item? = it
        finish()
        when (bar) {
            DropBar.REMOVE -> if (it != null) {
                act.removeItem(it)
                landed = null
            }
            DropBar.INFO -> if (cn != null) act.appInfo(cn)
            DropBar.UNINSTALL -> if (cn != null) act.uninstall(cn)
            else -> landed = drop(cell, it, a, shown, folder, right) ?: it
        }
        act.afterDrag()
        val end = landed
        if (ghost != null) {
            if (end != null) act.settle(ghost, end, mid) else act.dragLayer.removeView(ghost)
        }
    }

    fun cancel() {
        val s = src
        val wasStarted = started
        val inFolder = grid != null
        if (inFolder) order.forEach { it.animate().translationX(0f).translationY(0f).setDuration(150).start() }
        finish()
        if (s != null && s.parent != null) s.visibility = View.VISIBLE
        if (wasStarted && !inFolder) act.afterDrag()
    }

    private fun insideFolder(): Boolean {
        val c = card ?: return false
        val loc = IntArray(2)
        c.getLocationOnScreen(loc)
        val m = act.dp(6f)
        return px >= loc[0] - m && px <= loc[0] + c.width + m && py >= loc[1] - m && py <= loc[1] + c.height + m
    }

    private fun folderHover() {
        val g = grid ?: return
        val s = src ?: return
        val loc = IntArray(2)
        g.getLocationOnScreen(loc)
        val cols = g.columnCount
        val col = ((px - loc[0]) / s.width).toInt().coerceIn(0, cols - 1)
        val row = ((py - loc[1]) / s.height).toInt().coerceAtLeast(0)
        val to = (row * cols + col).coerceIn(0, order.size - 1)
        if (order.indexOf(s) == to) return
        order.remove(s)
        order.add(to, s)
        for ((i, v) in order.withIndex()) {
            if (v === s) continue
            v.animate().translationX((slots[i][0] - v.left).toFloat()).translationY((slots[i][1] - v.top).toFloat())
                .setDuration(200).setInterpolator(Ease.MOVE).start()
        }
    }

    private fun folderMove() {
        folderHover()
        val sc = grid?.parent as? ScrollView ?: return
        val loc = IntArray(2)
        sc.getLocationOnScreen(loc)
        val edge = (src?.height ?: 0) * 0.5f
        val dir = if (py < loc[1] + edge) -1 else if (py > loc[1] + sc.height - edge) 1 else 0
        if (dir == scrollDir) return
        act.root.removeCallbacks(folderScroll)
        scrollDir = dir
        if (dir != 0) act.root.postDelayed(folderScroll, 300)
    }

    private fun leaveFolder() {
        act.root.removeCallbacks(folderScroll)
        scrollDir = 0
        grid = null
        card = null
        act.onDragStart()
    }

    private fun dropInFolder() {
        val g = grid ?: return
        val s = src ?: return
        val folderId = item?.container ?: return
        val ghost = dv ?: return
        folderHover()
        val slot = slots[order.indexOf(s)]
        val loc = IntArray(2)
        g.getLocationOnScreen(loc)
        val x = loc[0] + slot[0] - dlx
        val y = loc[1] + slot[1] - dly
        g.removeAllViews()
        for ((i, v) in order.withIndex()) {
            (v.tag as Item).x = i
            v.animate().cancel()
            v.translationX = 0f
            v.translationY = 0f
            val old = v.layoutParams
            g.addView(v, GridLayout.LayoutParams().apply {
                width = old.width
                height = old.height
            })
        }
        Model.save()
        dv = null
        finish()
        act.refreshFolder(folderId)
        ghost.animate().translationX(x).translationY(y).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Ease.MOVE)
            .withEndAction {
                s.visibility = View.VISIBLE
                act.dragLayer.removeView(ghost)
            }.start()
    }

    private fun finish() {
        act.root.removeCallbacks(edgeRun)
        act.root.removeCallbacks(folderScroll)
        edgeDir = 0
        scrollDir = 0
        grid = null
        card = null
        order = ArrayList()
        slots = emptyList()
        clearTarget()
        dv?.let { act.dragLayer.removeView(it) }
        dv = null
        src = null
        item = null
        app = null
        active = false
        started = false
    }

    private fun scale(hot: Boolean): Float = if (hot) 1f else act.workspace.scaleX

    private fun cellAt(rx: Float, ry: Float): Cell {
        val hl = IntArray(2)
        act.hotseat.getLocationOnScreen(hl)
        val hot = ry >= hl[1] - act.dp(10f)
        val layout = if (hot) act.hotseat else act.workspace.currentLayout()
        val loc = IntArray(2)
        layout.getLocationOnScreen(loc)
        val sc = scale(hot)
        val cx = ((rx - loc[0] - layout.paddingLeft * sc) / (layout.cellW() * sc)).toInt().coerceIn(0, layout.cols - 1)
        val cy = if (hot) 0 else ((ry - loc[1]) / (layout.cellH() * sc)).toInt().coerceIn(0, layout.rows - 1)
        return Cell(layout, hot, cx, cy)
    }

    private fun column(cell: Cell): Int = cell.x.coerceIn(0, maxOf(0, COLS - (item?.sx ?: 1)))

    private fun row(cell: Cell): Int {
        if (cell.hot) return 0
        val min = Model.minRow(WORKSPACE, act.workspace.page)
        return cell.y.coerceIn(min, maxOf(min, ROWS - (item?.sy ?: 1)))
    }

    private fun containerOf(cell: Cell): Long = if (cell.hot) HOTSEAT else WORKSPACE

    private fun screenOf(cell: Cell): Int = if (cell.hot) 0 else act.workspace.page

    private fun iconY(layout: CellLayout, target: Item): Float {
        for (i in 0 until layout.childCount) {
            val v = layout.getChildAt(i)
            if (v.tag === target && v is BubbleView) return v.iconCenterY()
        }
        return layout.cellH() / 2f
    }

    private fun pushRight(cell: Cell, x: Int): Boolean {
        val loc = IntArray(2)
        cell.layout.getLocationOnScreen(loc)
        return px <= loc[0] + (cell.layout.paddingLeft + (x + 0.5f) * cell.layout.cellW()) * scale(cell.hot)
    }

    private fun intoFolder(cell: Cell, x: Int, y: Int): Boolean {
        val dragged = item
        if (dragged != null && dragged.type != Item.APP) return false
        val occ = Model.itemAt(containerOf(cell), screenOf(cell), x, y, dragged) ?: return false
        if (occ.type == Item.WIDGET) return false
        val loc = IntArray(2)
        cell.layout.getLocationOnScreen(loc)
        val sc = scale(cell.hot)
        val cx = loc[0] + (cell.layout.paddingLeft + (x + 0.5f) * cell.layout.cellW()) * sc
        val cy = loc[1] + (y * cell.layout.cellH() + iconY(cell.layout, occ)) * sc
        return hypot(px - cx, py - cy) < IconCache.size(act) * 0.65f * sc
    }

    private fun target(cell: Cell) {
        if (hover != null && hover !== cell.layout) hover?.clearHover()
        hover = cell.layout
        val x = column(cell)
        val y = row(cell)
        val p = preview
        if (p != null) {
            if (p.layout === cell.layout && p.x == x && p.y == y) return
            revert()
        }
        if (intoFolder(cell, x, y)) {
            cancelPending()
            val occ = Model.itemAt(containerOf(cell), screenOf(cell), x, y, item) ?: return
            cell.layout.setHover(x, y, 1, 1, iconY(cell.layout, occ))
            return
        }
        cell.layout.setHover(x, y, item?.sx ?: 1, item?.sy ?: 1)
        val q = pending
        if (q != null && q.layout === cell.layout && q.x == x && q.y == y) return
        cancelPending()
        pending = Cell(cell.layout, cell.hot, x, y)
        act.root.postDelayed(reorderRun, 300)
    }

    private fun showReorder() {
        val t = pending ?: return
        pending = null
        if (!active || (!t.hot && t.layout !== act.workspace.currentLayout())) return
        val moves = Model.makeRoom(containerOf(t), screenOf(t), t.x, t.y, item?.sx ?: 1, item?.sy ?: 1, item, pushRight(t, t.x)) ?: return
        if (moves.isEmpty()) return
        preview = Preview(t.layout, t.x, t.y, moves)
        shift(t.layout, moves)
    }

    private fun shift(layout: CellLayout, moves: Map<Item, IntArray>) {
        for (i in 0 until layout.childCount) {
            val v = layout.getChildAt(i)
            val it = v.tag as? Item ?: continue
            if (it === item) continue
            val to = moves[it]
            val dx = if (to == null) 0f else (to[0] - it.x) * layout.cellW()
            val dy = if (to == null) 0f else (to[1] - it.y) * layout.cellH()
            v.animate().translationX(dx).translationY(dy).setDuration(250).setInterpolator(Ease.MOVE).start()
        }
    }

    private fun revert() {
        val p = preview ?: return
        preview = null
        shift(p.layout, emptyMap())
    }

    private fun cancelPending() {
        act.root.removeCallbacks(reorderRun)
        pending = null
    }

    private fun clearTarget() {
        cancelPending()
        revert()
        hover?.clearHover()
        hover = null
    }

    private fun join(it: Item, occ: Item, container: Long, screen: Int): Boolean {
        if (it.type != Item.APP) return false
        if (occ.type == Item.FOLDER) {
            val n = Model.folderKids(occ.id).count { k -> k !== it }
            it.container = occ.id
            it.x = n
            it.y = 0
            it.screen = 0
            return true
        }
        if (occ.type != Item.APP) return false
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
        return true
    }

    private fun drop(cell: Cell, existing: Item?, a: AppInfo?, shown: Map<Item, IntArray>?, folder: Boolean, right: Boolean): Item? {
        val container = containerOf(cell)
        val screen = screenOf(cell)
        val isNew = existing == null
        val it = existing ?: Item(Model.newId(), Item.APP, container, screen, 0, 0).also { n ->
            n.cn = a!!.cn
            n.title = a.label
        }
        val cx = cell.x.coerceIn(0, COLS - it.sx)
        val min = Model.minRow(container, screen)
        val cy = if (cell.hot) 0 else cell.y.coerceIn(min, maxOf(min, ROWS - it.sy))
        val occ = Model.itemAt(container, screen, cx, cy, it)
        if (!(folder && occ != null && join(it, occ, container, screen))) {
            val moves = shown ?: Model.makeRoom(container, screen, cx, cy, it.sx, it.sy, it, right)
            if (moves != null) {
                for ((m, c) in moves) {
                    m.x = c[0]
                    m.y = c[1]
                }
                place(it, container, screen, cx, cy)
            } else if (!(occ != null && join(it, occ, container, screen))) {
                val n = nearest(it, container, screen, cx, cy)
                if (n == null) {
                    act.toast("No more room")
                    return null
                }
                place(it, container, screen, n[0], n[1])
            }
        }
        if (isNew && !Model.items.contains(it)) Model.items.add(it)
        return it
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
        for (y in Model.minRow(container, screen)..maxY) {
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
