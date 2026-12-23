package com.spark.clone

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

class SelectBar(
    private val act: LauncherActivity,
    cancel: () -> Unit,
    remove: () -> Unit,
    uninstall: () -> Unit
) : LinearLayout(act) {
    private val removePill: TextView
    private val uninstallPill: TextView

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        pill("Cancel", 0, cancel)
        removePill = pill("Remove", 0, remove)
        uninstallPill = pill("Uninstall", C.RED, uninstall)
    }

    private fun pill(name: String, fill: Int, click: () -> Unit): TextView {
        val t = TextView(act)
        t.text = name
        t.textSize = 15f
        t.typeface = Fonts.regular(act)
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.setPadding(act.dpi(14f), 0, act.dpi(14f), 0)
        t.background = GradientDrawable().apply {
            cornerRadius = act.dp(28f)
            setColor(fill)
            setStroke(act.dpi(2f), if (fill == 0) Color.WHITE else fill)
        }
        t.setOnClickListener { click() }
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
        lp.setMargins(act.dpi(5f), 0, act.dpi(5f), 0)
        addView(t, lp)
        return t
    }

    fun update(n: Int, canRemove: Boolean) {
        removePill.text = "Remove ($n)"
        removePill.visibility = if (canRemove) View.VISIBLE else View.GONE
        uninstallPill.text = "Uninstall ($n)"
    }
}

class BurstView(ctx: Context, bmp: Bitmap, left: Float, top: Float) : View(ctx) {
    private class Bit(val x: Float, val y: Float, val vx: Float, val vy: Float, val r: Float, val color: Int)

    private val bits = ArrayList<Bit>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fall = bmp.width * 1.6f
    private var f = 0f

    init {
        val n = 9
        val cw = bmp.width / n.toFloat()
        val ch = bmp.height / n.toFloat()
        for (i in 0 until n) {
            for (j in 0 until n) {
                val color = bmp.getPixel(((i + 0.5f) * cw).toInt(), ((j + 0.5f) * ch).toInt())
                if (color ushr 24 < 60) continue
                val k = bmp.width * (1.5f + Random.nextFloat() * 2f)
                bits.add(
                    Bit(
                        left + (i + 0.5f) * cw,
                        top + (j + 0.5f) * ch,
                        ((i + 0.5f) / n - 0.5f) * k,
                        ((j + 0.5f) / n - 0.5f) * k - bmp.width * 0.4f,
                        cw * (0.45f + Random.nextFloat() * 0.3f),
                        color
                    )
                )
            }
        }
    }

    fun start() {
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 700
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            f = it.animatedValue as Float
            invalidate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                (parent as? ViewGroup)?.removeView(this@BurstView)
            }
        })
        a.start()
    }

    override fun onDraw(c: Canvas) {
        val e = 1f - (1f - f) * (1f - f)
        for (b in bits) {
            paint.color = b.color
            paint.alpha = (Color.alpha(b.color) * (1f - f * f)).toInt()
            c.drawCircle(b.x + b.vx * e, b.y + b.vy * e + fall * f * f, b.r * (1f - 0.6f * f), paint)
        }
    }
}
