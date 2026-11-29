package com.spark.clone

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    lateinit var sp: SharedPreferences
    @Volatile
    var rev = 0

    val defaults: Map<String, Any> = mapOf(
        "lock_layout" to false,
        "add_new_icons" to true,
        "double_tap_sleep" to true,
        "wp_scroll" to false,
        "wp_zoom" to true,
        "short_parallax" to false,
        "single_page_center" to false,
        "status_bar" to true,
        "status_shadow" to true,
        "desktop_labels" to true,
        "hotseat_bg" to false,
        "hotseat_bg_opacity" to 40,
        "glance" to true,
        "random_msgs" to true,
        "extended" to true,
        "now_playing" to true,
        "qsb" to false,
        "themed_qsb" to true,
        "mono_qsb" to true,
        "qsb_radius" to 100,
        "icon_pack" to "",
        "themed_icons" to false,
        "themed_drawer" to false,
        "force_mono" to true,
        "icon_size" to 100,
        "font_size" to 100,
        "label_lines" to 1,
        "shake_action" to 0,
        "shake_intensity" to 4,
        "shake_reorganize" to false,
        "drawer_search" to true,
        "drawer_labels" to true,
        "row_height" to 100,
        "drawer_cols" to 6,
        "drawer_rows" to 0,
        "drawer_opacity" to 80,
        "rotation" to false,
        "vibration" to 0,
        "max_refresh" to true
    )

    fun init(c: Context) {
        if (::sp.isInitialized) return
        sp = c.applicationContext.getSharedPreferences("spark", Context.MODE_PRIVATE)
        if (!sp.getBoolean("seeded", false)) {
            sp.edit()
                .putBoolean("seeded", true)
                .putInt("icon_size", 90)
                .putInt("font_size", 95)
                .putInt("row_height", 75)
                .apply()
        }
    }

    fun def(k: String): Any? = defaults[k]
    fun bool(k: String): Boolean = sp.getBoolean(k, defaults[k] as Boolean)
    fun int(k: String): Int = sp.getInt(k, defaults[k] as Int)
    fun str(k: String): String = sp.getString(k, defaults[k] as String) ?: ""

    fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is String -> e.putString(k, v)
        }
        e.apply()
        rev++
    }

    fun strSet(k: String): Set<String> = sp.getStringSet(k, emptySet()) ?: emptySet()

    fun putStrSet(k: String, v: Set<String>) {
        sp.edit().putStringSet(k, HashSet(v)).apply()
        rev++
    }
}
