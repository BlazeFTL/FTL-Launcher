package com.spark.clone

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView

class DrawerView(private val act: LauncherActivity) : FrameLayout(act) {
    private val bg = View(act)
    private val content = LinearLayout(act)
    private val pill = LinearLayout(act)
    private val edit = EditText(act)
    private val web = TextView(act)
    private val lens = GlyphView(act, GlyphView.LENS)
    val grid: GridView
    val adapter = Adapter()
    private var all: List<AppInfo> = emptyList()
    private var query = ""

    init {
        isClickable = true
        visibility = View.GONE
        addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        pill.orientation = LinearLayout.HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        val si = GlyphView(act, GlyphView.SEARCH, 0xFF5F6368.toInt())
        pill.addView(si, LinearLayout.LayoutParams(dpi(24f), dpi(24f)).apply {
            leftMargin = dpi(16f)
        })
        edit.hint = "Search this phone and more\u2026"
        edit.textSize = 17f
        edit.setTextColor(C.TEXT)
        edit.setHintTextColor(0xFF5F5753.toInt())
        edit.background = null
        edit.setSingleLine()
        edit.imeOptions = EditorInfo.IME_ACTION_SEARCH
        edit.setPadding(dpi(12f), 0, dpi(8f), 0)
        pill.addView(edit, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        pill.addView(lens, LinearLayout.LayoutParams(dpi(28f), dpi(28f)).apply {
            rightMargin = dpi(16f)
        })
        val pp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(53f))
        pp.setMargins(dpi(43f), 0, dpi(43f), dpi(13f))
        content.addView(pill, pp)

        web.textSize = 16f
        web.setTextColor(C.TEXT)
        web.gravity = Gravity.CENTER_VERTICAL
        web.setPadding(dpi(43f), 0, dpi(43f), 0)
        web.visibility = View.GONE
        web.background = ripple()
        web.setOnClickListener {
            val u = Uri.parse("https://www.google.com/search?q=" + Uri.encode(query.trim()))
            try {
                act.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
            }
        }
        content.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(48f)))

        grid = LayoutInflater.from(act).inflate(R.layout.drawer_grid, content, false) as GridView
        grid.adapter = adapter
        content.addView(grid)

        lens.setOnClickListener {
            try {
                val i = act.packageManager.getLaunchIntentForPackage("com.google.ar.lens")
                if (i != null) act.startActivity(i) else act.startActivity(Intent("android.media.action.IMAGE_CAPTURE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
            }
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                filter()
            }
        })
        edit.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                val f = adapter.data.firstOrNull()
                if (f != null) act.launch(f.cn, null) else if (query.isNotBlank()) web.performClick()
                true
            } else {
                false
            }
        }
        applyPrefs()
    }

    fun applyPrefs() {
        val a = Prefs.int("drawer_opacity") * 255 / 100
        bg.setBackgroundColor(Color.argb(a, 251, 238, 236))
        pill.visibility = if (Prefs.bool("drawer_search")) View.VISIBLE else View.GONE
        val r = dp(26.5f) * Prefs.int("qsb_radius") / 100f
        pill.background = rrect(Color.WHITE, r)
        lens.mono = false
        adapter.notifyDataSetChanged()
    }

    fun setInsets(top: Int, bottom: Int) {
        content.setPadding(0, top + dpi(20f), 0, bottom)
        grid.setPadding(0, 0, 0, dpi(8f))
    }

    fun reload() {
        all = Model.visibleApps()
        filter()
    }

    private fun filter() {
        val q = query.trim().lowercase()
        adapter.data = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) }
            .sortedBy { !it.label.lowercase().startsWith(q) }
        adapter.notifyDataSetChanged()
        web.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
        web.text = "Search web for \u201c" + query.trim() + "\u201d"
    }

    fun atTop(): Boolean = !grid.canScrollVertically(-1)

    fun applyProgress(q: Float) {
        bg.alpha = q
        content.alpha = ((q - 0.1f) / 0.9f).coerceIn(0f, 1f)
        val sc = 0.9f + 0.1f * q
        content.pivotX = width / 2f
        content.pivotY = height * 0.35f
        content.scaleX = sc
        content.scaleY = sc
        content.translationY = (1f - q) * dp(110f)
    }

    fun onClosed() {
        if (edit.text.isNotEmpty()) edit.setText("")
        edit.clearFocus()
        val imm = act.getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(edit.windowToken, 0)
        grid.setSelection(0)
    }

    inner class Adapter : BaseAdapter() {
        var data: List<AppInfo> = emptyList()

        override fun getCount(): Int = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val rowH = act.dpi(120f * Prefs.int("row_height") / 100f)
            val v = (convertView as? BubbleView) ?: BubbleView(act)
            v.layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, rowH)
            val app = data[position]
            v.style(BubbleView.DARK)
            v.icon = android.graphics.drawable.BitmapDrawable(act.resources, IconCache.get(act, app.cn, true))
            v.label = app.label
            v.dot = act.hasDot(app.cn)
            v.setOnClickListener { act.launch(app.cn, v) }
            v.setOnLongClickListener {
                act.onDrawerLong(v, app)
                true
            }
            return v
        }
    }
}
