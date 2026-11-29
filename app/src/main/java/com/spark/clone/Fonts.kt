package com.spark.clone

import android.content.Context
import android.graphics.Typeface

object Fonts {
    private var tf: Typeface? = null

    fun regular(ctx: Context): Typeface {
        val c = tf
        if (c != null) return c
        val t = try {
            ctx.resources.getFont(R.font.google_sans)
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        tf = t
        return t
    }
}
