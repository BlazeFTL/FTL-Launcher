package com.spark.clone

import android.content.Context
import android.graphics.Typeface
import android.os.Build

object Fonts {
    private val medium: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 500, false)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    @Suppress("UNUSED_PARAMETER")
    fun regular(ctx: Context): Typeface = medium
}
