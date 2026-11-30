package com.spark.clone

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class Quickspace(ctx: Context) : LinearLayout(ctx) {
    private val greet = line()
    private val date = line()
    private val msgRow = LinearLayout(ctx)
    private val icon = ImageView(ctx)
    private val msg = line()

    private val pool = listOf(
        "Sleep deficiency is bad for your health.",
        "Drink some water, your body will thank you.",
        "A short walk can clear your head.",
        "Stretch your shoulders for a minute.",
        "Look away from the screen for 20 seconds.",
        "Deep breaths lower stress.",
        "Small steps still move you forward.",
        "Rest is part of the work.",
        "Good posture helps your back.",
        "Eat something green today.",
        "Take a break, you have earned it.",
        "Keep your phone away before bed.",
        "Sunlight in the morning helps you sleep at night.",
        "Blink more, your eyes are dry.",
        "Call someone you have not talked to lately.",
        "Tidy one small thing right now.",
        "Fresh air makes a difference.",
        "Do one thing at a time.",
        "Be kind to yourself today.",
        "Reading beats scrolling."
    )

    init {
        orientation = VERTICAL
        setPadding(context.dpi(25f), 0, context.dpi(25f), 0)
        msgRow.orientation = HORIZONTAL
        msgRow.gravity = Gravity.CENTER_VERTICAL
        val ip = LayoutParams(context.dpi(18f), context.dpi(18f))
        ip.rightMargin = context.dpi(7f)
        msgRow.addView(icon, ip)
        msgRow.addView(msg, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(greet, LayoutParams(LayoutParams.WRAP_CONTENT, context.dpi(30.5f)))
        addView(date, LayoutParams(LayoutParams.WRAP_CONTENT, context.dpi(30.5f)))
        addView(msgRow, LayoutParams(LayoutParams.WRAP_CONTENT, context.dpi(26.7f)))
        date.setOnClickListener {
            try {
                val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
            } catch (e: Exception) {
            }
        }
        refresh()
    }

    fun tap(rx: Float, ry: Float): Boolean {
        if (visibility != VISIBLE || alpha < 0.5f) return false
        val l = IntArray(2)
        date.getLocationOnScreen(l)
        if (rx < l[0] || rx > l[0] + date.width || ry < l[1] || ry > l[1] + date.height) return false
        date.performClick()
        return true
    }

    private fun line(): TextView = TextView(context).apply {
        textSize = 17f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine()
        setShadowLayer(context.dp(3f), 0f, context.dp(1f), 0x66000000)
    }

    fun refresh() {
        visibility = if (Prefs.bool("glance")) View.VISIBLE else View.GONE
        val cal = Calendar.getInstance()
        val h = cal.get(Calendar.HOUR_OF_DAY)
        greet.text = when {
            h < 5 -> "Perfect midnight."
            h < 12 -> "Good morning."
            h < 17 -> "Good afternoon."
            h < 21 -> "Good evening."
            else -> "Good night."
        }
        date.text = "It's " + SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(cal.time)
        greet.visibility = if (Prefs.bool("extended")) View.VISIBLE else View.GONE
        val playing = if (Prefs.bool("now_playing")) NotifService.nowPlaying(context) else null
        val text: String? = when {
            playing != null -> playing
            Prefs.bool("random_msgs") -> pool[((System.currentTimeMillis() / 3600000L) % pool.size).toInt()]
            else -> null
        }
        msgRow.visibility = if (text != null) View.VISIBLE else View.GONE
        msg.text = text ?: ""
        icon.setImageResource(if (playing != null) R.drawable.ic_note else R.drawable.ic_bolt)
    }
}
