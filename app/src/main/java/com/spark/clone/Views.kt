package com.spark.clone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup

class FolderDrawable(private val icons: List<Bitmap>) : Drawable() {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2F6ECEA.toInt() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var a = 255

    override fun draw(c: Canvas) {
        val b = bounds
        val s = b.width().toFloat()
        bg.alpha = a * 242 / 255
        c.drawCircle(b.left + s / 2f, b.top + s / 2f, s / 2f, bg)
        val cell = s * 0.34f
        val start = s * 0.16f
        val gap = s * 0.02f
        p.alpha = a
        for ((i, ic) in icons.take(4).withIndex()) {
            val x = b.left + start + (i % 2) * (cell + gap)
            val y = b.top + start + (i / 2) * (cell + gap)
            c.drawBitmap(ic, null, RectF(x, y, x + cell, y + cell), p)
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
        textPx = context.sp(13f * Prefs.int("font_size") / 100f)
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
                textColor = C.TEXT
                shadow = false
                topPad = context.dpi(8.5f)
                centerV = !showLabel
            }
        }
        buildLayout()
    }

    private fun buildLayout() {
        val w = width - context.dpi(14f)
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
        if (ic != null) {
            ic.setBounds(l, top, l + iconPx, top + iconPx)
            ic.alpha = if (isPressed) 150 else 255
            ic.draw(c)
        }
        val ly = layout
        if (ly != null) {
            c.save()
            c.translate((width - ly.width) / 2f, (top + iconPx + context.dpi(9.5f)).toFloat())
            ly.draw(c)
            c.restore()
        }
        if (dot) {
            val r = context.dp(4.5f)
            c.drawCircle(l + iconPx - r, top + r, r, dotPaint)
        }
    }
}

class CellLayout(ctx: Context, val cols: Int, val rows: Int) : ViewGroup(ctx) {
    private var hx = -1
    private var hy = -1
    private var hsx = 1
    private var hsy = 1
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2.5f)
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setHover(x: Int, y: Int, sx: Int, sy: Int) {
        if (x == hx && y == hy && sx == hsx && sy == hsy) return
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
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val it = v.tag as Item
            val x0 = it.x * w / cols
            val x1 = (it.x + it.sx) * w / cols
            val y0 = it.y * h / rows
            val y1 = (it.y + it.sy) * h / rows
            v.measure(MeasureSpec.makeMeasureSpec(x1 - x0, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(y1 - y0, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val it = v.tag as Item
            val x0 = it.x * w / cols
            val y0 = it.y * h / rows
            v.layout(x0, y0, x0 + v.measuredWidth, y0 + v.measuredHeight)
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (hx < 0) return
        val cw = width.toFloat() / cols
        val ch = height.toFloat() / rows
        val pad = context.dp(6f) + hp.strokeWidth / 2f
        c.drawRoundRect(
            hx * cw + pad, hy * ch + pad, (hx + hsx) * cw - pad, (hy + hsy) * ch - pad,
            context.dp(22f), context.dp(22f), hp
        )
    }
}

class PageDots(ctx: Context) : View(ctx) {
    private var n = 1
    private var pos = 0f
    private var barF = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setBar(f: Float) {
        barF = f
        invalidate()
    }

    fun update(count: Int, position: Float) {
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
                p.alpha = ((110 + 145 * (1f - d)) * (1f - barF)).toInt()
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
