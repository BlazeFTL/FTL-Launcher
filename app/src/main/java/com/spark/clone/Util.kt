package com.spark.clone

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.Window
import android.view.WindowManager

object C {
    val RED = 0xFFEC4D44.toInt()
    val RED_LIGHT = 0xFFF49E98.toInt()
    val TOP = 0xFFEDDFDE.toInt()
    val CARD = 0xFFFBEEEC.toInt()
    val TEXT = 0xFF1E1918.toInt()
    val TEXT2 = 0xFF534341.toInt()
    val OFF_TRACK = 0xFF6D5A58.toInt()
    val OFF_THUMB = 0xFFF2D6D2.toInt()
    val DARK = 0xFF4A3F3E.toInt()
    val DARK_OFF = 0xFF8D7B79.toInt()
}

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpi(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
fun View.dp(v: Float): Float = context.dp(v)
fun View.dpi(v: Float): Int = context.dpi(v)

fun rrect(color: Int, r: Float): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = r
}

fun topRect(color: Int, r: Float): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
}

fun rippleOn(content: Drawable, mask: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x1F000000), content, mask)

fun ripple(): Drawable = RippleDrawable(ColorStateList.valueOf(0x1F000000), null, ColorDrawable(Color.BLACK))

@Suppress("DEPRECATION")
fun Window.edgeToEdge(light: Boolean, hideStatus: Boolean = false) {
    if (Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(false)
    var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    if (light) {
        f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        f = f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
    if (hideStatus) f = f or View.SYSTEM_UI_FLAG_FULLSCREEN
    decorView.systemUiVisibility = f
    statusBarColor = 0
    navigationBarColor = 0
    if (Build.VERSION.SDK_INT >= 28) {
        val a = attributes
        a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        attributes = a
    }
    if (Build.VERSION.SDK_INT >= 29) {
        isNavigationBarContrastEnforced = false
        isStatusBarContrastEnforced = false
    }
}

fun Context.hasNotifAccess(): Boolean {
    val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
    return s.contains(packageName)
}

fun Context.lockServiceOn(): Boolean {
    val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return s.contains("$packageName/")
}

@Suppress("DEPRECATION")
fun Activity.setMaxRefreshRate(on: Boolean) {
    if (Build.VERSION.SDK_INT < 23) return
    try {
        val a = window.attributes
        var rate = 0f
        if (on) {
            val d = windowManager.defaultDisplay
            val cur = d.mode
            var top = 0f
            for (m in d.supportedModes) {
                if (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight && m.refreshRate > top) top = m.refreshRate
            }
            val cap = Settings.System.getFloat(contentResolver, "peak_refresh_rate", 0f)
            val limit = if (cap >= 30f && cap < top) cap else top
            for (m in d.supportedModes) {
                if (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight && m.refreshRate <= limit + 0.5f && m.refreshRate > rate) rate = m.refreshRate
            }
        }
        var changed = false
        if (a.preferredDisplayModeId != 0) {
            a.preferredDisplayModeId = 0
            changed = true
        }
        if (Build.VERSION.SDK_INT >= 30) {
            if (a.preferredMinDisplayRefreshRate != rate) {
                a.preferredMinDisplayRefreshRate = rate
                changed = true
            }
        } else if (a.preferredRefreshRate != rate) {
            a.preferredRefreshRate = rate
            changed = true
        }
        if (changed) window.attributes = a
    } catch (e: Throwable) {
    }
}
