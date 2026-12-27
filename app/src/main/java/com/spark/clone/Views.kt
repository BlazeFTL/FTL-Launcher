package com.spark.clone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup

class FolderDrawable(private val icons: List<Bitmap>) : Drawable() {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.CARD }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private var a = 255

    override fun draw(c: Canvas) {
        val b = bounds
        val s = b.width().toFloat()
        val cx = b.left + s / 2f
        val cy = b.top + s / 2f
        bg.alpha = a
        c.drawCircle(cx, cy, s / 2f, bg)
        val n = minOf(icons.size, 4)
        val half = s * when (n) {
            2 -> 0.23f
            3 -> 0.21f
            else -> 0.205f
        }
        val spots = when (n) {
            2 -> floatArrayOf(-0.285f, 0f, 0.285f, 0f)
            3 -> floatArrayOf(-0.24f, -0.2f, 0.24f, -0.2f, 0f, 0.23f)
            else -> floatArrayOf(-0.245f, -0.245f, 0.245f, -0.245f, -0.245f, 0.245f, 0.245f, 0.245f)
        }
        p.alpha = a
        for (i in 0 until n) {
            val x = cx + spots[i * 2] * s
            val y = cy + spots[i * 2 + 1] * s
            rect.set(x - half, y - half, x + half, y + half)
            c.drawBitmap(icons[i], null, rect, p)
        }
    }

    override fun setAlpha(alpha: Int) {
        a = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class BubbleView(ctx: Context) : View(ctx) {
    companion object {
        const val DESK = 0
        const val HOT = 1
        const val DARK = 2
        const val FOLDER = 3
    }

    var icon: Drawable? = null
        set(v) {
            field = v
            iconBmp = null
        }
    var label: CharSequence = ""
        set(v) {
            if (field == v) return
            field = v
            buildLayout()
            invalidate()
        }
    var dot = false
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }
    var iconHidden = false
        set(v) {
            field = v
            invalidate()
        }
    var checked: Boolean? = null
        set(v) {
            field = v
            invalidate()
        }
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG)
    private var iconBmp: Bitmap? = null
    private var styledMode = -1
    private var styledRev = -1
    private var mode = DESK
    private var showLabel = true
    private var lines = 1
    private var textColor = Color.WHITE
    private var shadow = true
    private var iconPx = 0
    private var textPx = 0f
    private var topPad = 0
    private var centerV = false
    private var layout: StaticLayout? = null
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.RED }

    init {
        isClickable = true
        isFocusable = true
    }

    fun setIconBitmap(b: Bitmap) {
        if (iconBmp === b && icon != null) return
        icon = BitmapDrawable(context.resources, b)
        iconBmp = b
        invalidate()
    }

    fun style(m: Int) {
        if (styledMode == m && styledRev == Prefs.rev) return
        styledMode = m
        styledRev = Prefs.rev
        mode = m
        iconPx = IconCache.size(context)
        textPx = context.sp(13f * Prefs.int("font_size") / 100f) * (if (m == FOLDER) 0.93f else 1f)
        lines = Prefs.int("label_lines")
        when (m) {
            DESK -> {
                showLabel = Prefs.bool("desktop_labels")
                textColor = Color.WHITE
                shadow = true
                topPad = context.dpi(8.5f)
                centerV = !showLabel
            }
            HOT -> {
                showLabel = false
                textColor = Color.WHITE
                shadow = true
                topPad = context.dpi(49f) - iconPx / 2
                centerV = false
            }
            else -> {
                showLabel = Prefs.bool("drawer_labels")
                textColor = C.LABEL
                shadow = false
                topPad = context.dpi(8.5f)
                centerV = !showLabel
            }
        }
        buildLayout()
    }

    fun fit(size: Int, textScale: Float) {
        iconPx = size
        textPx *= textScale
        buildLayout()
        invalidate()
    }

    fun iconCenterY(): Float = (if (centerV) (height - iconPx) / 2 else topPad) + iconPx / 2f

    fun iconRect(): Rect {
        val l = (width - iconPx) / 2
        val t = if (centerV) (height - iconPx) / 2 else topPad
        return Rect(l, t, l + iconPx, t + iconPx)
    }

    private fun buildLayout() {
        val w = width - context.dpi(
            when (mode) {
                DARK -> 8f
                FOLDER -> 6f
                else -> 14f
            }
        )
        if (!showLabel || label.isEmpty() || w <= 0) {
            layout = null
            return
        }
        tp.typeface = Fonts.regular(context)
        tp.textSize = textPx
        tp.color = textColor
        if (shadow) tp.setShadowLayer(context.dp(2f), 0f, context.dp(1f), 0x99000000.toInt()) else tp.clearShadowLayer()
        layout = StaticLayout.Builder.obtain(label, 0, label.length, tp, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        buildLayout()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val top = if (centerV) (height - iconPx) / 2 else topPad
        val l = (width - iconPx) / 2
        val ic = icon
        if (ic != null && !iconHidden) {
            ic.setBounds(l, top, l + iconPx, top + iconPx)
            ic.alpha = if (isPressed) 150 else 255
            ic.draw(c)
        }
        val ly = layout
        if (ly != null) {
            c.save()
            c.translate((width - ly.width) / 2f, (top + iconPx + context.dpi(if (mode == DARK) 11.5f else 9.5f)).toFloat())
            ly.draw(c)
            c.restore()
        }
        val on = checked
        if (dot && on == null) {
            val r = context.dp(4.5f)
            c.drawCircle(l + iconPx - r, top + r, r, dotPaint)
        }
        if (on != null) {
            val r = context.dp(10f)
            val x = l + iconPx - r / 2
            val y = top + r / 2
            badge.style = Paint.Style.FILL
            badge.color = if (on) C.RED else 0x99000000.toInt()
            c.drawCircle(x, y, r, badge)
            badge.style = Paint.Style.STROKE
            badge.strokeWidth = context.dp(2f)
            badge.color = Color.WHITE
            c.drawCircle(x, y, r, badge)
            if (on) {
                c.drawLine(x - r * 0.45f, y, x - r * 0.1f, y + r * 0.35f, badge)
                c.drawLine(x - r * 0.1f, y + r * 0.35f, x + r * 0.5f, y - r * 0.3f, badge)
            }
        }
    }
}

class CellLayout(ctx: Context, val cols: Int, val rows: Int) : ViewGroup(ctx) {
    private var hx = -1
    private var hy = -1
    private var hsx = 1
    private var hsy = 1
    private var ring = -1f
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2.5f)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FBEEEC.toInt() }

    fun cellW(): Float = (width - paddingLeft - paddingRight).toFloat() / cols
    fun cellH(): Float = height.toFloat() / rows

    init {
        setPadding(ctx.dpi(8.5f), 0, ctx.dpi(8.5f), 0)
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setHover(x: Int, y: Int, sx: Int, sy: Int, ringY: Float = -1f) {
        if (x == hx && y == hy && sx == hsx && sy == hsy && ringY == ring) return
        ring = ringY
        hx = x
        hy = y
        hsx = sx
        hsy = sy
        invalidate()
    }

    fun clearHover() {
        if (hx == -1) return
        hx = -1
        hy = -1
        invalidate()
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        val iw = w - paddingLeft - paddingRight
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val it = v.tag as Item
            val x0 = it.x * iw / cols
            val x1 = (it.x + it.sx) * iw / cols
            val y0 = it.y * h / rows
            val y1 = (it.y + it.sy) * h / rows
            v.measure(MeasureSpec.makeMeasureSpec(x1 - x0, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(y1 - y0, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l - paddingLeft - paddingRight
        val h = b - t
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val it = v.tag as Item
            val x0 = paddingLeft + it.x * w / cols
            val y0 = it.y * h / rows
            v.layout(x0, y0, x0 + v.measuredWidth, y0 + v.measuredHeight)
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (hx < 0) return
        val cw = cellW()
        val ch = cellH()
        if (ring >= 0f) {
            c.drawCircle(paddingLeft + (hx + 0.5f) * cw, hy * ch + ring, IconCache.size(context) * 0.65f, ringPaint)
            return
        }
        val pad = context.dp(6f) + hp.strokeWidth / 2f
        c.drawRoundRect(
            paddingLeft + hx * cw + pad, hy * ch + pad, paddingLeft + (hx + hsx) * cw - pad, (hy + hsy) * ch - pad,
            context.dp(22f), context.dp(22f), hp
        )
    }
}

class PageDots(ctx: Context) : View(ctx) {
    private var n = 1
    private var pos = 0f
    private var barF = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private var shown = 1f
    private var fader: ValueAnimator? = null
    private val fade = Runnable {
        fader = ValueAnimator.ofFloat(shown, 0f).apply {
            duration = 300
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setBar(f: Float) {
        barF = f
        invalidate()
    }

    fun update(count: Int, position: Float) {
        if (count != n || position != pos) {
            removeCallbacks(fade)
            fader?.cancel()
            shown = 1f
            if (Math.abs(position - Math.round(position)) < 0.01f) postDelayed(fade, 500)
        }
        n = count
        pos = position
        visibility = if (count > 1) VISIBLE else INVISIBLE
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (n <= 1) return
        val r = dp(3.5f)
        val gap = dp(14f)
        val total = (n - 1) * gap
        val x0 = (width - total) / 2f
        val cy = height / 2f
        if (barF < 1f) {
            for (i in 0 until n) {
                val d = Math.abs(i - pos).coerceAtMost(1f)
                p.color = Color.WHITE
                p.alpha = ((110 + 145 * (1f - d)) * (1f - barF) * shown).toInt()
                c.drawCircle(x0 + i * gap, cy, r + dp(1.5f) * (1f - d), p)
            }
        }
        if (barF > 0f) {
            val bw = width.toFloat() / n
            p.color = Color.WHITE
            p.alpha = (210 * barF).toInt()
            c.drawRoundRect(pos * bw, cy - dp(1f), pos * bw + bw, cy + dp(1f), dp(1f), dp(1f), p)
        }
    }
}

class PageCards(ctx: Context) : View(ctx) {
    var f = 0f
    var scroll = 0
    var pages = 1
    private val rect = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.RED }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C.RED
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2f)
    }

    init {
        visibility = GONE
    }

    override fun onDraw(c: Canvas) {
        if (f <= 0f) return
        val w = width.toFloat()
        val inset = context.dp(7f)
        val r = context.dp(32f)
        val sw = stroke.strokeWidth / 2f
        fill.alpha = (71 * f).toInt()
        stroke.alpha = (255 * f).toInt()
        for (i in 0 until pages) {
            val l = i * w - scroll + inset
            val rr = (i + 1) * w - scroll - inset
            if (rr < 0f || l > w) continue
            rect.set(l + sw, sw, rr - sw, height - sw)
            c.drawRoundRect(rect, r, r, fill)
            c.drawRoundRect(rect, r, r, stroke)
        }
    }
}

class ArrowView(ctx: Context, private val up: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFCF5F3.toInt() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val path = Path()
        if (up) {
            path.moveTo(0f, h)
            path.lineTo(w / 2f, 0f)
            path.lineTo(w, h)
        } else {
            path.moveTo(0f, 0f)
            path.lineTo(w / 2f, h)
            path.lineTo(w, 0f)
        }
        path.close()
        c.drawPath(path, p)
    }
}
