package com.spark.clone

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.InputType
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
import java.text.Normalizer

class DrawerView(private val act: LauncherActivity) : FrameLayout(act) {
    private val bg = View(act)
    private val shade = View(act)
    private val content = LinearLayout(act)
    private val pill = LinearLayout(act)
    private val edit = EditText(act)
    private val web = TextView(act)
    private val lens = GlyphView(act, GlyphView.LENS)
    private val gridWrap = FrameLayout(act)
    val grid: GridView
    private val thumb: ScrollThumb
    val adapter = Adapter()
    private var all: List<AppInfo> = emptyList()
    private var query = ""
    private var rowCache = -1
    private val clickL = View.OnClickListener { v ->
        val app = v.tag as? AppInfo
        if (app != null) act.launch(app.cn, v)
    }
    private val longL = View.OnLongClickListener { v ->
        val app = v.tag as? AppInfo
        if (app != null) act.onDrawerLong(v, app)
        true
    }

    init {
        isClickable = true
        visibility = View.GONE
        addView(bg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        content.orientation = LinearLayout.VERTICAL
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        pill.orientation = LinearLayout.HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        val si = GlyphView(act, GlyphView.SEARCH, 0xFF847270.toInt())
        pill.addView(si, LinearLayout.LayoutParams(dpi(24f), dpi(24f)).apply {
            leftMargin = dpi(20f)
        })
        edit.hint = "Search this phone and more\u2026"
        edit.textSize = 14f
        edit.setTextColor(C.LABEL)
        edit.setHintTextColor(0xFF362F2E.toInt())
        edit.background = null
        edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        edit.setSingleLine()
        edit.imeOptions = EditorInfo.IME_ACTION_SEARCH
        edit.setPadding(dpi(15f), 0, dpi(8f), 0)
        pill.addView(edit, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        pill.addView(lens, LinearLayout.LayoutParams(dpi(28f), dpi(28f)).apply {
            rightMargin = dpi(21f)
        })
        val pp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(52f))
        pp.setMargins(dpi(41.7f), 0, dpi(41.7f), dpi(14f))
        content.addView(pill, pp)

        web.textSize = 15f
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

        content.addView(gridWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        grid = LayoutInflater.from(act).inflate(R.layout.drawer_grid, gridWrap, false) as GridView
        grid.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        grid.adapter = adapter
        grid.isScrollingCacheEnabled = false
        gridWrap.addView(grid)
        thumb = ScrollThumb(act, grid)
        gridWrap.addView(thumb, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {}
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                thumb.update()
            }
        })
        grid.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> thumb.update() }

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
        shade.setBackgroundColor(0x66FFFFFF)
        addView(shade, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        applyPrefs()
    }

    fun applyPrefs() {
        val a = Prefs.int("drawer_opacity") * 255 / 100
        bg.setBackgroundColor(Color.argb(a, 251, 238, 236))
        pill.visibility = if (Prefs.bool("drawer_search")) View.VISIBLE else View.GONE
        val r = dp(26f) * Prefs.int("qsb_radius") / 100f
        pill.background = rrect(Color.WHITE, r)
        lens.mono = false
        grid.numColumns = Prefs.int("drawer_cols").coerceIn(3, 8)
        rowCache = -1
        adapter.notifyDataSetChanged()
        thumb.post { thumb.update() }
    }

    fun setInsets(top: Int, nav: Int, ime: Int) {
        val keyboard = ime > nav
        val bar = if (keyboard) 0 else nav
        content.setPadding(0, top + dpi(19.5f), 0, if (keyboard) ime else 0)
        grid.setPadding(dpi(8f), 0, dpi(8f), bar + dpi(8f))
        val sl = shade.layoutParams as LayoutParams
        if (sl.height != bar) {
            sl.height = bar
            shade.layoutParams = sl
        }
        val tl = thumb.layoutParams as LayoutParams
        if (tl.bottomMargin != bar) {
            tl.bottomMargin = bar
            thumb.layoutParams = tl
        }
        rowCache = -1
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (h != oh && Prefs.int("drawer_rows") > 0) {
            rowCache = -1
            adapter.notifyDataSetChanged()
        }
    }

    private var hiddenMode = false

    fun showHidden(on: Boolean) {
        if (hiddenMode == on) return
        hiddenMode = on
        edit.hint = if (on) "Hidden apps" else "Search this phone and more\u2026"
        reload()
    }

    fun reload() {
        all = if (hiddenMode) {
            val hidden = Prefs.strSet("hidden")
            Model.apps.filter { it.cn.flattenToString() in hidden }
        } else {
            Model.visibleApps()
        }
        warm()
        filter()
    }

    fun warm() {
        IconCache.warm(act, all.map { it.cn }) {
            if (visibility == View.GONE) visibility = View.INVISIBLE
        }
    }

    private fun key(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKD)
        .filterNot { it.isWhitespace() || it.category == CharCategory.FORMAT || it in '\u0300'..'\u036F' }
        .toString()
        .lowercase()

    private fun filter() {
        val q = key(query)
        adapter.data = if (q.isEmpty()) all else {
            val src = if (hiddenMode) all else Model.visibleApps()
            src.filter { q in key(it.label) }
                .ifEmpty { src.filter { q.length > 2 && q in it.cn.packageName.lowercase() } }
                .sortedWith(compareBy<AppInfo> { !key(it.label).startsWith(q) }
                    .thenByDescending { Prefs.sp.getInt("use:" + it.cn.flattenToString(), 0) })
        }
        adapter.notifyDataSetChanged()
        web.visibility = if (q.isEmpty() || adapter.data.isNotEmpty()) View.GONE else View.VISIBLE
        web.text = "Search web for \u201c" + query.trim() + "\u201d"
        thumb.post { thumb.update() }
    }

    fun atTop(): Boolean = !grid.canScrollVertically(-1)

    fun setLayer(type: Int) {
        content.setLayerType(type, null)
    }

    fun applyProgress(q: Float) {
        bg.alpha = (q / 0.5f).coerceIn(0f, 1f)
        content.alpha = ((q - 0.35f) / 0.45f).coerceIn(0f, 1f)
        content.translationY = (1f - q) * act.drawerTravel
        shade.alpha = content.alpha
    }

    fun onClosed() {
        if (edit.text.isNotEmpty()) edit.setText("")
        edit.clearFocus()
        val imm = act.getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(edit.windowToken, 0)
        grid.setSelection(0)
        showHidden(false)
    }

    private fun rowPx(): Int {
        if (rowCache < 0) rowCache = rowHeightPx()
        return rowCache
    }

    private fun rowHeightPx(): Int {
        val rows = Prefs.int("drawer_rows")
        if (rows <= 0) return act.dpi(117f * Prefs.int("row_height") / 100f)
        val h = if (act.root.height > 0) act.root.height else resources.displayMetrics.heightPixels
        val top = act.insetTop + act.dpi(19.5f) + (if (Prefs.bool("drawer_search")) act.dpi(66f) else 0)
        val avail = h - top - act.insetBottom - act.dpi(8f)
        return maxOf(act.dpi(64f), avail / rows)
    }

    inner class Adapter : BaseAdapter() {
        var data: List<AppInfo> = emptyList()

        override fun getCount(): Int = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val fresh = convertView as? BubbleView
            val v = fresh ?: BubbleView(act)
            if (fresh == null) {
                v.setOnClickListener(clickL)
                v.setOnLongClickListener(longL)
            }
            val rh = rowPx()
            val lp = v.layoutParams
            if (lp == null || lp.height != rh) v.layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, rh)
            val app = data[position]
            v.tag = app
            v.style(BubbleView.DARK)
            v.setIconBitmap(IconCache.get(act, app.cn, true))
            v.label = app.label
            v.dot = act.hasDot(app.cn)
            return v
        }
    }
}
