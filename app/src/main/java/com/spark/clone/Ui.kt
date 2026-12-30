package com.spark.clone

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.AbsListView
import android.widget.GridView

class GlyphView(ctx: Context, var kind: Int, var color: Int = Color.BLACK, var mono: Boolean = false) : View(ctx) {
    companion object {
        const val BACK = 0
        const val SEARCH = 1
        const val LENS = 2
        const val RESET = 3
        const val WARN = 4
        const val GEAR = 5
        const val WIDGETS = 6
        const val PALETTE = 7
        const val INFO = 8
        const val TRASH = 9
        const val HIDE = 10
        const val CLOSE = 11
        const val GOOGLE = 12
        const val VOICE = 13
        const val SCAN = 14
        const val CHECK = 15
        const val HOURGLASS = 16
        private const val G_BLUE = 0xFF4285F4.toInt()
        private const val G_RED = 0xFFEA4335.toInt()
        private const val G_YELLOW = 0xFFFBBC05.toInt()
        private const val G_GREEN = 0xFF34A853.toInt()
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = minOf(w, h)
        c.save()
        c.translate((w - s) / 2f, (h - s) / 2f)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = color
        p.strokeWidth = s * 0.09f
        when (kind) {
            CHECK -> {
                c.drawCircle(s * 0.5f, s * 0.5f, s * 0.4f, p)
                c.drawLine(s * 0.32f, s * 0.52f, s * 0.45f, s * 0.64f, p)
                c.drawLine(s * 0.45f, s * 0.64f, s * 0.69f, s * 0.39f, p)
            }
            HOURGLASS -> drawHourglass(c, s)
            BACK -> {
                val ax = s * 0.28f
                val ay = s * 0.5f
                val tx = s * 0.7f
                val ty = s * 0.255f
                val bx = s * 0.7f
                val by = s * 0.745f
                val k = 0.24f
                val path = Path()
                path.moveTo(ax + (bx - ax) * k, ay + (by - ay) * k)
                path.quadTo(ax, ay, ax + (tx - ax) * k, ay + (ty - ay) * k)
                path.lineTo(tx + (ax - tx) * k, ty + (ay - ty) * k)
                path.quadTo(tx, ty, tx + (bx - tx) * k, ty + (by - ty) * k)
                path.lineTo(bx + (tx - bx) * k, by + (ty - by) * k)
                path.quadTo(bx, by, bx + (ax - bx) * k, by + (ay - by) * k)
                path.close()
                p.strokeWidth = s * 0.068f
                c.drawPath(path, p)
            }
            SEARCH -> {
                c.drawCircle(s * 0.43f, s * 0.43f, s * 0.26f, p)
                c.drawLine(s * 0.62f, s * 0.62f, s * 0.84f, s * 0.84f, p)
            }
            LENS -> drawLens(c, s)
            GOOGLE -> {
                val r = RectF(s * 0.12f, s * 0.12f, s * 0.88f, s * 0.88f)
                p.strokeWidth = s * 0.085f
                fun arc(from: Float, sweep: Float, col: Int) {
                    p.color = if (mono) color else col
                    c.drawArc(r, from, sweep, false, p)
                }
                arc(0f, 45f, G_BLUE)
                arc(45f, 100f, G_GREEN)
                arc(145f, 65f, G_YELLOW)
                arc(210f, 108f, G_RED)
                p.color = if (mono) color else G_BLUE
                c.drawLine(s * 0.52f, s * 0.5f, s * 0.88f, s * 0.5f, p)
            }
            VOICE -> {
                p.strokeWidth = s * 0.085f
                val hs = floatArrayOf(0.14f, 0.5f, 0.9f, 0.56f, 0.56f, 0.14f)
                val cols = intArrayOf(G_BLUE, G_RED, G_RED, G_YELLOW, G_GREEN, G_GREEN)
                for (i in hs.indices) {
                    p.color = if (mono) color else cols[i]
                    val x = s * (0.07f + i * 0.172f)
                    c.drawLine(x, s * (0.5f - hs[i] / 2f), x, s * (0.5f + hs[i] / 2f), p)
                }
            }
            SCAN -> {
                p.strokeWidth = s * 0.085f
                fun corner(sx: Float, sy: Float, col: Int) {
                    p.color = if (mono) color else col
                    val path = Path()
                    fun fx(v: Float) = s * (0.5f + sx * v)
                    fun fy(v: Float) = s * (0.5f + sy * v)
                    path.moveTo(fx(0.42f), fy(0.17f))
                    path.lineTo(fx(0.42f), fy(0.28f))
                    path.quadTo(fx(0.42f), fy(0.42f), fx(0.28f), fy(0.42f))
                    path.lineTo(fx(0.17f), fy(0.42f))
                    c.drawPath(path, p)
                }
                corner(-1f, -1f, G_RED)
                corner(1f, -1f, G_BLUE)
                corner(-1f, 1f, G_YELLOW)
                p.color = if (mono) color else G_BLUE
                c.drawCircle(s * 0.5f, s * 0.5f, s * 0.17f, p)
                p.style = Paint.Style.FILL
                p.color = if (mono) color else G_GREEN
                c.drawCircle(s * 0.79f, s * 0.79f, s * 0.1f, p)
            }
            RESET -> drawReset(c, s)
            GEAR -> drawGear(c, s)
            WIDGETS -> drawWidgets(c, s)
            PALETTE -> drawPalette(c, s)
            INFO -> drawInfo(c, s)
            TRASH -> drawTrash(c, s)
            CLOSE -> drawClose(c, s)
            HIDE -> {
                p.strokeWidth = s * 0.08f
                c.drawOval(RectF(s * 0.1f, s * 0.3f, s * 0.9f, s * 0.7f), p)
                c.drawCircle(s * 0.5f, s * 0.5f, s * 0.09f, p)
                c.drawLine(s * 0.2f, s * 0.84f, s * 0.8f, s * 0.16f, p)
            }
            WARN -> {
                val path = Path()
                path.moveTo(s * 0.5f, s * 0.12f)
                path.lineTo(s * 0.92f, s * 0.86f)
                path.lineTo(s * 0.08f, s * 0.86f)
                path.close()
                p.strokeWidth = s * 0.07f
                c.drawPath(path, p)
                c.drawLine(s * 0.5f, s * 0.4f, s * 0.5f, s * 0.6f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(s * 0.5f, s * 0.72f, s * 0.04f, p)
            }
        }
        c.restore()
    }

    private fun drawInfo(c: Canvas, s: Float) {
        c.scale(s / 24f, s / 24f)
        p.strokeWidth = 2f
        c.drawCircle(12f, 12f, 9f, p)
        p.style = Paint.Style.FILL
        c.drawRect(11f, 7f, 13f, 9f, p)
        c.drawRect(11f, 11f, 13f, 17f, p)
    }

    private fun drawTrash(c: Canvas, s: Float) {
        c.scale(s / 24f, s / 24f)
        p.style = Paint.Style.FILL
        val body = Path()
        body.fillType = Path.FillType.EVEN_ODD
        body.moveTo(5f, 6f)
        body.lineTo(19f, 6f)
        body.lineTo(19f, 19f)
        body.quadTo(19f, 21f, 17f, 21f)
        body.lineTo(7f, 21f)
        body.quadTo(5f, 21f, 5f, 19f)
        body.close()
        body.addRect(7f, 6f, 17f, 19f, Path.Direction.CW)
        c.drawPath(body, p)
        c.drawRect(9f, 3f, 15f, 4f, p)
        c.drawRect(4.5f, 4f, 19.5f, 6f, p)
        c.drawRect(9f, 8f, 11f, 17f, p)
        c.drawRect(13f, 8f, 15f, 17f, p)
    }

    private fun drawHourglass(c: Canvas, s: Float) {
        c.scale(s / 24f, s / 24f)
        p.style = Paint.Style.FILL
        val path = Path()
        path.fillType = Path.FillType.EVEN_ODD
        fun shape(vararg v: Float) {
            path.moveTo(v[0], v[1])
            for (i in 2 until v.size step 2) path.lineTo(v[i], v[i + 1])
            path.close()
        }
        shape(6f, 2f, 18f, 2f, 18f, 8f, 14f, 12f, 18f, 16f, 18f, 22f, 6f, 22f, 6f, 16f, 10f, 12f, 6f, 8f)
        shape(8f, 4f, 16f, 4f, 16f, 7.5f, 12f, 11.5f, 8f, 7.5f)
        shape(12f, 12.5f, 16f, 16.5f, 16f, 20f, 8f, 20f, 8f, 16.5f)
        c.drawPath(path, p)
    }

    private fun drawClose(c: Canvas, s: Float) {
        c.scale(s / 24f, s / 24f)
        p.strokeWidth = 2f
        p.strokeCap = Paint.Cap.BUTT
        c.drawLine(4.6f, 4.6f, 19.4f, 19.4f, p)
        c.drawLine(19.4f, 4.6f, 4.6f, 19.4f, p)
    }

    private fun drawGear(c: Canvas, s: Float) {
        p.strokeWidth = s * 0.08f
        c.drawCircle(s * 0.5f, s * 0.5f, s * 0.26f, p)
        c.drawCircle(s * 0.5f, s * 0.5f, s * 0.09f, p)
        p.strokeWidth = s * 0.13f
        p.strokeCap = Paint.Cap.BUTT
        for (i in 0..7) {
            val a = Math.toRadians(i * 45.0)
            val cs = Math.cos(a).toFloat()
            val sn = Math.sin(a).toFloat()
            c.drawLine(s * 0.5f + cs * s * 0.31f, s * 0.5f + sn * s * 0.31f, s * 0.5f + cs * s * 0.4f, s * 0.5f + sn * s * 0.4f, p)
        }
    }

    private fun drawWidgets(c: Canvas, s: Float) {
        p.strokeWidth = s * 0.075f
        val r = s * 0.04f
        c.drawRoundRect(RectF(s * 0.13f, s * 0.13f, s * 0.43f, s * 0.43f), r, r, p)
        c.drawRoundRect(RectF(s * 0.13f, s * 0.57f, s * 0.43f, s * 0.87f), r, r, p)
        c.drawRoundRect(RectF(s * 0.57f, s * 0.57f, s * 0.87f, s * 0.87f), r, r, p)
        val d = Path()
        d.moveTo(s * 0.72f, s * 0.1f)
        d.lineTo(s * 0.92f, s * 0.3f)
        d.lineTo(s * 0.72f, s * 0.5f)
        d.lineTo(s * 0.52f, s * 0.3f)
        d.close()
        c.drawPath(d, p)
    }

    private fun drawPalette(c: Canvas, s: Float) {
        p.strokeWidth = s * 0.08f
        c.drawCircle(s * 0.5f, s * 0.5f, s * 0.38f, p)
        p.style = Paint.Style.FILL
        c.drawCircle(s * 0.3f, s * 0.5f, s * 0.05f, p)
        c.drawCircle(s * 0.38f, s * 0.33f, s * 0.05f, p)
        c.drawCircle(s * 0.58f, s * 0.3f, s * 0.05f, p)
        c.drawCircle(s * 0.72f, s * 0.46f, s * 0.05f, p)
    }

    private fun drawLens(c: Canvas, s: Float) {
        val gray = 0xFF5F6368.toInt()
        val blue = if (mono) gray else 0xFF4285F4.toInt()
        val red = if (mono) gray else 0xFFEA4335.toInt()
        val yellow = if (mono) gray else 0xFFFBBC05.toInt()
        val green = if (mono) gray else 0xFF34A853.toInt()
        val r = RectF(s * 0.072f, s * 0.222f, s * 0.928f, s * 0.878f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.104f
        fun frame(col: Int, vararg pts: Float) {
            val clip = Path()
            clip.moveTo(pts[0] * s, pts[1] * s)
            for (i in 2 until pts.size step 2) clip.lineTo(pts[i] * s, pts[i + 1] * s)
            clip.close()
            c.save()
            c.clipPath(clip)
            p.color = col
            c.drawRoundRect(r, s * 0.14f, s * 0.14f, p)
            c.restore()
        }
        frame(red, 1.05f, 0f, 1.05f, 1.05f, 0f, 1.05f)
        frame(blue, 0f, 0f, 1.05f, 0f, 0f, 1.05f)
        frame(yellow, 0f, 0.49f, 0.51f, 1f, 0f, 1f)
        frame(green, 0.55f, 0f, 1f, 0f, 1f, 0.45f)
        p.style = Paint.Style.FILL
        p.color = blue
        val bump = Path()
        bump.moveTo(s * 0.27f, s * 0.19f)
        bump.lineTo(s * 0.38f, s * 0.07f)
        bump.lineTo(s * 0.62f, s * 0.07f)
        bump.lineTo(s * 0.73f, s * 0.19f)
        bump.close()
        c.drawPath(bump, p)
        c.drawCircle(s * 0.5f, s * 0.55f, s * 0.162f, p)
    }

    private fun drawReset(c: Canvas, s: Float) {
        val r = RectF(s * 0.16f, s * 0.16f, s * 0.84f, s * 0.84f)
        c.drawArc(r, 200f, 290f, false, p)
        val rad = s * 0.34f
        val cx = s / 2f
        val cy = s / 2f
        val a = Math.toRadians(200.0)
        val px = cx + rad * Math.cos(a).toFloat()
        val py = cy + rad * Math.sin(a).toFloat()
        val tx = Math.sin(a).toFloat()
        val ty = -Math.cos(a).toFloat()
        val nx = -ty
        val ny = tx
        val path = Path()
        path.moveTo(px + tx * s * 0.16f, py + ty * s * 0.16f)
        path.lineTo(px + nx * s * 0.12f, py + ny * s * 0.12f)
        path.lineTo(px - nx * s * 0.12f, py - ny * s * 0.12f)
        path.close()
        p.style = Paint.Style.FILL
        c.drawPath(path, p)
        c.drawCircle(cx, cy, s * 0.06f, p)
    }
}

class SwitchView(ctx: Context) : View(ctx) {
    var checked = false
        private set
    private var t = 0f
    private var animator: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ev = ArgbEvaluator()

    fun set(v: Boolean, animate: Boolean) {
        checked = v
        animator?.cancel()
        val to = if (v) 1f else 0f
        if (!animate) {
            t = to
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(t, to).apply {
            duration = 160
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(dpi(57f), dpi(28f))
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = ev.evaluate(t, C.OFF_TRACK, C.RED) as Int
        c.drawRoundRect(0f, 0f, w, h, h / 2f, h / 2f, p)
        val r = dp(9f) + (dp(11f) - dp(9f)) * t
        val cx = h / 2f + (w - h) * t
        p.color = ev.evaluate(t, C.OFF_THUMB, Color.WHITE) as Int
        c.drawCircle(cx, h / 2f, r, p)
    }
}

class StepSlider(ctx: Context) : View(ctx) {
    var lo = 0
    var hi = 100
    var step = 1
    var value = 0
        set(v) {
            field = v
            invalidate()
        }
    var onChange: ((Int) -> Unit)? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dragging = false

    override fun onMeasure(w: Int, h: Int) {
        val hh = if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else dpi(40f)
        setMeasuredDimension(MeasureSpec.getSize(w), hh)
    }

    private fun trackL(): Float = dp(65.5f)
    private fun trackR(): Float = width - dp(57.5f)

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val th = dp(20f)
        val l = trackL()
        val r = trackR()
        p.style = Paint.Style.FILL
        p.color = C.RED_LIGHT
        c.drawRoundRect(l, cy - th / 2f, r, cy + th / 2f, th / 2f, th / 2f, p)
        val frac = if (hi > lo) (value - lo).toFloat() / (hi - lo) else 0f
        val fr = l + th + frac * (r - l - th)
        p.color = C.RED
        c.drawRoundRect(l, cy - th / 2f, fr, cy + th / 2f, th / 2f, th / 2f, p)
        button(c, dp(36f), cy, value > lo, false)
        button(c, width - dp(29f), cy, value < hi, true)
    }

    private fun button(c: Canvas, cx: Float, cy: Float, on: Boolean, plus: Boolean) {
        p.style = Paint.Style.FILL
        p.color = if (on) C.DARK else C.DARK_OFF
        c.drawCircle(cx, cy, dp(10.5f), p)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = dp(1.8f)
        p.color = C.CARD
        val a = dp(4.5f)
        c.drawLine(cx - a, cy, cx + a, cy, p)
        if (plus) c.drawLine(cx, cy - a, cx, cy + a, p)
    }

    private fun commit(v: Int) {
        val n = v.coerceIn(lo, hi)
        if (n != value) {
            value = n
            onChange?.invoke(n)
        }
    }

    private fun fromX(x: Float) {
        val f = ((x - trackL() - dp(10f)) / (trackR() - trackL() - dp(20f))).coerceIn(0f, 1f)
        val steps = Math.round(f * (hi - lo) / step)
        commit(lo + steps * step)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (e.x < trackL() - dp(8f)) {
                    commit(value - step)
                    return true
                }
                if (e.x > trackR() + dp(8f)) {
                    commit(value + step)
                    return true
                }
                dragging = true
                parent.requestDisallowInterceptTouchEvent(true)
                fromX(e.x)
            }
            MotionEvent.ACTION_MOVE -> if (dragging) fromX(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

class GridPicker(
    ctx: Context,
    private var cols: Int,
    private var rows: Int,
    private val count: Int,
    private val preview: (Int, Int) -> Unit,
    private val pick: (Int, Int) -> Unit
) : View(ctx) {
    private val cell = ctx.dpi(24f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(cell * MAX_GRID, cell * MAX_GRID)
    }

    override fun onDraw(c: Canvas) {
        val pad = dp(2.5f)
        val r = dp(6f)
        for (y in 0 until MAX_GRID) {
            for (x in 0 until MAX_GRID) {
                val on = x < cols && y < rows
                p.color = if (on) C.RED else C.RED_LIGHT
                p.alpha = if (on) 255 else 90
                c.drawRoundRect(x * cell + pad, y * cell + pad, (x + 1) * cell - pad, (y + 1) * cell - pad, r, r, p)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = fitCols((e.x / cell).toInt() + 1, count)
        val y = fitRows(x, count)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent.requestDisallowInterceptTouchEvent(true)
                if (x != cols || y != rows) {
                    cols = x
                    rows = y
                    preview(x, y)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> pick(x, y)
        }
        return true
    }
}

class CornerMask(ctx: Context, private val col: Int, private val rad: Float) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val path = Path()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, w, rad, Path.Direction.CW)
        path.addRoundRect(RectF(0f, 0f, w, rad * 2f), rad, rad, Path.Direction.CW)
        c.drawPath(path, p)
    }
}

class GestureArt(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        c.save()
        c.translate((width - s) / 2f, (height - s) / 2f)
        p.style = Paint.Style.FILL
        p.color = 0xFFDDF1EF.toInt()
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        c.save()
        c.clipPath(Path().apply { addCircle(s / 2f, s / 2f, s / 2f, Path.Direction.CW) })
        c.rotate(-24f, s * 0.5f, s * 0.5f)
        p.color = 0xFF3B4968.toInt()
        c.drawRoundRect(RectF(s * 0.08f, s * 0.33f, s * 0.62f, s * 0.62f), s * 0.04f, s * 0.04f, p)
        p.color = 0xFF6B7A9E.toInt()
        c.drawCircle(s * 0.19f, s * 0.43f, s * 0.045f, p)
        p.color = 0xFFE9BFE5.toInt()
        c.drawRoundRect(RectF(s * 0.26f, s * 0.40f, s * 0.78f, s * 0.58f), s * 0.07f, s * 0.07f, p)
        for (i in 0..3) {
            val y = s * (0.43f + i * 0.045f)
            c.drawRoundRect(RectF(s * 0.18f + i * s * 0.025f, y, s * 0.5f, y + s * 0.05f), s * 0.025f, s * 0.025f, p)
        }
        p.color = 0xFFDDA9D8.toInt()
        c.drawRoundRect(RectF(s * 0.7f, s * 0.36f, s * 1.1f, s * 0.6f), s * 0.05f, s * 0.05f, p)
        c.restore()
        c.restore()
    }
}

class RowDivider(ctx: Context) : View(ctx)

class ScrollThumb(ctx: Context, private val grid: GridView) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.RED }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1A000000 }
    private var frac = 0f
    private var maxRow = 1
    private var show = false
    private var dragging = false

    fun update() {
        val total = grid.adapter?.count ?: 0
        val cols = maxOf(1, grid.numColumns)
        val rows = (total + cols - 1) / cols
        val ch = grid.getChildAt(0)
        val rh = maxOf(1, ch?.height ?: 1)
        val first = grid.firstVisiblePosition / cols
        val off = if (ch != null) -ch.top.toFloat() / rh else 0f
        val vis = maxOf(1, (grid.height - grid.paddingBottom) / rh)
        maxRow = maxOf(1, rows - vis)
        frac = ((first + off) / maxRow).coerceIn(0f, 1f)
        show = rows > vis
        invalidate()
    }

    private fun thumbH(): Float = dp(52f)

    override fun onDraw(c: Canvas) {
        if (!show) return
        val w = dp(7.5f)
        val mid = width - w / 2f
        val t = dp(3f)
        c.drawRoundRect(mid - t, 0f, mid + t, height.toFloat(), t, t, track)
        val top = frac * (height - thumbH())
        c.drawRoundRect(width - w, top, width.toFloat(), top + thumbH(), w / 2f, w / 2f, p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!show) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val top = frac * (height - thumbH())
                if (e.x < width - dp(28f) || e.y < top - dp(12f) || e.y > top + thumbH() + dp(12f)) return false
                dragging = true
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val f = ((e.y - thumbH() / 2f) / (height - thumbH())).coerceIn(0f, 1f)
                val cols = maxOf(1, grid.numColumns)
                grid.setSelection(Math.round(f * maxRow) * cols)
                frac = f
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                update()
                return true
            }
        }
        return false
    }
}
