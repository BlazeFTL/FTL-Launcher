package com.spark.clone

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewTreeObserver
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.lang.reflect.Method
import kotlin.math.abs
import kotlin.math.ceil

class PopRow(val label: String, val icon: Drawable?, val glyph: Int = -1, val group: Int = 1, val action: () -> Unit)

class LauncherActivity : Activity() {
    companion object {
        const val REQ_BIND = 11
        const val REQ_CONFIG = 12
        const val REQ_AUTH = 13
        const val REQ_UNINSTALL = 14
    }

    lateinit var root: Root
    private val transition = AppTransition(this)
    lateinit var workspace: Workspace
    lateinit var hotseat: CellLayout
    lateinit var quickspace: Quickspace
    lateinit var drawer: DrawerView
    lateinit var dragLayer: DragLayer
    private var selecting = false
    private val selected = LinkedHashSet<Item>()
    private var selectBar: SelectBar? = null
    private val uninstallQueue = ArrayList<ComponentName>()
    private val uninstalling = HashSet<String>()
    private val bursts = ArrayList<BurstView>()
    lateinit var dropBar: DropBar
    lateinit var cards: PageCards
    private var dragF = 0f
    private var dragAnim: ValueAnimator? = null
    lateinit var drag: DragController
    lateinit var host: AppWidgetHost
    lateinit var awm: AppWidgetManager
    private lateinit var scrim: View
    private lateinit var dots: PageDots
    private lateinit var qsb: LinearLayout
    private lateinit var qsbG: GlyphView
    private lateinit var qsbVoice: GlyphView
    private lateinit var qsbLens: GlyphView
    private lateinit var wm: WallpaperManager

    var insetTop = 0
    var insetBottom = 0
    var imeBottom = 0
    var drawerProgress = 0f
    var lastRawX = 0f
    var lastRawY = 0f
    private var pageFade = 1f
    private var seenRev = -1
    private val drawerSpring = Spring({ applyDrawerProgress(it) }, { setTransitionLayers(false) })
    private var layersOn = false
    private var lastZoom = -1f
    private var lastWpX = -1f
    private var lastWpPages = -1
    val drawerTravel: Float
        get() {
            val h = if (::root.isInitialized && root.height > 0) root.height else resources.displayMetrics.heightPixels
            return maxOf(dp(200f), h * 0.25f)
        }
    private var pendingAuth: (() -> Unit)? = null
    private var pendingWidget = -1
    private val torchState = HashMap<String, Boolean>()
    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchState[cameraId] = enabled
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            torchState.remove(cameraId)
        }
    }
    private var lastShake = 0L
    private var askedLock = false
    private var isFront = false
    private var trimmed = false
    private var torchWatched = false
    private var uninstallPkg = ""
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            quickspace.refresh()
            ui.postDelayed(this, 30000)
        }
    }
    private val zoomMethod: Method? by lazy {
        try {
            WallpaperManager::class.java.getMethod("setWallpaperZoomOut", IBinder::class.java, java.lang.Float.TYPE)
        } catch (e: Throwable) {
            null
        }
    }

    private val pkgCb = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            if (user == Process.myUserHandle()) {
                val h = Prefs.strSet("hidden")
                val keep = h.filterNot { it.startsWith("$packageName/") }.toSet()
                if (keep.size != h.size) Prefs.putStrSet("hidden", keep)
            }
            pkgChanged(user, setOf(packageName))
        }
        override fun onPackageAdded(packageName: String, user: UserHandle) = pkgChanged(user, setOf(packageName), added = true)
        override fun onPackageChanged(packageName: String, user: UserHandle) = pkgChanged(user, setOf(packageName))
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = pkgChanged(user, packageNames.toSet(), prune = false)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = pkgChanged(user, packageNames.toSet(), prune = false)
    }

    private val shake = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val a = Prefs.int("shake_action")
            if (a == 0 && !Prefs.bool("shake_reorganize")) return
            val x = e.values[0]
            val y = e.values[1]
            val z = e.values[2]
            val g = Math.sqrt((x * x + y * y + z * z).toDouble()).toFloat() / SensorManager.GRAVITY_EARTH
            if (g > 1.6f + Prefs.int("shake_intensity") * 0.2f) {
                val n = SystemClock.elapsedRealtime()
                if (n - lastShake > 1200) {
                    lastShake = n
                    doShake(a)
                }
            }
        }

        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Model.init(this)
        IconCache.refresh(this)
        wm = WallpaperManager.getInstance(this)
        host = AppWidgetHost(this, 1024)
        awm = AppWidgetManager.getInstance(this)
        window.edgeToEdge(false, !Prefs.bool("status_bar"))
        setMaxRefreshRate(Prefs.bool("max_refresh"))
        requestedOrientation = if (Prefs.bool("rotation")) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        buildUi()
        getSystemService(LauncherApps::class.java).registerCallback(pkgCb, ui)
        NotifService.onChange = {
            if (isFront) {
                quickspace.refresh()
                refreshDots()
            }
        }
        seenRev = Prefs.rev
    }

    @Suppress("DEPRECATION")
    private fun buildUi() {
        root = Root()
        root.isFocusableInTouchMode = true
        root.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        scrim = View(this)
        scrim.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x66000000, 0))
        quickspace = Quickspace(this)
        drag = DragController(this)
        workspace = Workspace(this)
        hotseat = CellLayout(this, COLS, 1)
        dots = PageDots(this)
        buildQsb()
        dropBar = DropBar(this)
        cards = PageCards(this)
        drawer = DrawerView(this)
        dragLayer = DragLayer()
        root.addView(scrim)
        root.addView(cards)
        root.addView(quickspace)
        root.addView(workspace)
        root.addView(dots)
        root.addView(qsb)
        root.addView(hotseat)
        root.addView(dropBar)
        root.addView(drawer)
        root.addView(dragLayer)
        setContentView(root)
        root.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            if (b - t != ob - ot) applyLayout()
        }
        root.setOnApplyWindowInsetsListener { _, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val sb = ins.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                insetTop = sb.top
                insetBottom = sb.bottom
                imeBottom = ins.getInsets(WindowInsets.Type.ime()).bottom
            } else {
                insetTop = ins.stableInsetTop
                insetBottom = ins.stableInsetBottom
                imeBottom = maxOf(0, ins.systemWindowInsetBottom - insetBottom)
            }
            applyLayout()
            liftFolder()
            ins
        }
        applyLayout()
        styleQsb()
        scrim.visibility = if (Prefs.bool("status_shadow")) View.VISIBLE else View.GONE
        rebindAll()
        root.requestApplyInsets()
        root.requestFocus()
    }

    private fun buildQsb() {
        qsb = LinearLayout(this)
        qsb.orientation = LinearLayout.HORIZONTAL
        qsb.gravity = Gravity.CENTER_VERTICAL
        qsb.visibility = View.GONE
        qsbG = GlyphView(this, GlyphView.GOOGLE)
        qsb.addView(qsbG, LinearLayout.LayoutParams(dpi(24f), dpi(24f)).apply { leftMargin = dpi(24f) })
        qsb.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        qsbVoice = GlyphView(this, GlyphView.VOICE)
        qsb.addView(qsbVoice, LinearLayout.LayoutParams(dpi(28f), dpi(26f)).apply { rightMargin = dpi(21f) })
        qsbLens = GlyphView(this, GlyphView.SCAN)
        qsb.addView(qsbLens, LinearLayout.LayoutParams(dpi(26f), dpi(26f)).apply { rightMargin = dpi(23f) })
        qsb.setOnClickListener { openSearch(Intent(Intent.ACTION_WEB_SEARCH)) }
        qsbVoice.setOnClickListener { openSearch(Intent("android.speech.action.WEB_SEARCH")) }
        qsbLens.setOnClickListener {
            openSearch(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("googleapp://lens")).setPackage("com.google.android.googlequicksearchbox"))
        }
    }

    private fun openSearch(i: Intent) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            animateDrawer(1f)
        }
    }

    private fun styleQsb() {
        qsb.visibility = if (Prefs.bool("qsb")) View.VISIBLE else View.GONE
        val themed = Prefs.bool("themed_qsb")
        qsb.background = rrect(if (themed) C.CARD else Color.WHITE, dp(28f) * Prefs.int("qsb_radius") / 100f)
        for (g in listOf(qsbG, qsbVoice, qsbLens)) {
            g.color = 0xFF333333.toInt()
            g.mono = Prefs.bool("mono_qsb")
            g.invalidate()
        }
    }

    fun applyLayout() {
        val h = if (root.height > 0) root.height else resources.displayMetrics.heightPixels
        val hotH = dpi(72f)
        val qsbH = if (Prefs.bool("qsb")) dpi(74f) else 0
        val avail = h - insetTop - insetBottom - hotH - qsbH - dpi(8f)
        val wsH = maxOf(avail, dpi(300f))
        val drop = if (qsbH == 0) dpi(7f) else 0
        fun put(v: View, w: Int, hh: Int, g: Int, l: Int, t: Int, r: Int, b: Int) {
            val p = FrameLayout.LayoutParams(w, hh, g)
            p.setMargins(l, t, r, b)
            v.layoutParams = p
        }
        val m = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT
        val top = Gravity.TOP or Gravity.START
        val bot = Gravity.BOTTOM or Gravity.START
        put(scrim, m, insetTop + dpi(48f), top, 0, 0, 0, 0)
        put(quickspace, m, wc, top, 0, insetTop + dpi(69.5f), 0, 0)
        put(cards, m, wsH, bot, 0, 0, 0, insetBottom + hotH + qsbH - drop)
        put(workspace, m, wsH, bot, 0, 0, 0, insetBottom + hotH + qsbH - drop)
        put(dots, m, dpi(16f), bot, 0, 0, 0, insetBottom + hotH + qsbH - dpi(6f))
        put(qsb, m, dpi(52f), bot, dpi(47f), 0, dpi(47f), insetBottom + dpi(7f))
        put(hotseat, m, hotH, bot, 0, 0, 0, insetBottom + if (qsbH == 0) 0 else dpi(78f))
        put(dropBar, wc, dpi(56f), Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, insetTop + dpi(34f), 0, 0)
        put(drawer, m, m, top, 0, 0, 0, 0)
        put(dragLayer, m, m, top, 0, 0, 0, 0)
        drawer.setInsets(insetTop, insetBottom, imeBottom)
        val portrait = root.height > root.width && !isInMultiWindowMode
        if (portrait && insetTop + insetBottom > 0 && !drag.active) {
            val workspaceTop = h - (insetBottom + hotH + qsbH - drop) - wsH
            Model.topRows = headerRows(workspaceTop, wsH / ROWS)
            if (Model.clearHeader()) root.post { rebindHome() }
        }
        hotseat.background = if (Prefs.bool("hotseat_bg")) rrect(Color.argb(Prefs.int("hotseat_bg_opacity") * 255 / 100, 255, 255, 255), dp(28f)) else null
    }

    private fun headerRows(workspaceTop: Int, cellH: Int): Int {
        if (!Prefs.bool("glance") || cellH <= 0) return 0
        var bottom = insetTop + dpi(69.5f) + dpi(30.5f)
        if (Prefs.bool("extended")) bottom += dpi(30.5f)
        if (Prefs.bool("random_msgs") || Prefs.bool("now_playing")) bottom += dpi(26.7f)
        val overlap = bottom - workspaceTop - dpi(8.5f)
        return ceil(overlap.toFloat() / cellH).toInt().coerceIn(0, BASE)
    }

    fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    fun haptic() {
        val v = Prefs.int("vibration")
        if (v <= 0) return
        try {
            getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(v * 5L + 5L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
        }
    }

    private fun applyPrefs() {
        IconCache.refresh(this)
        window.edgeToEdge(false, !Prefs.bool("status_bar"))
        requestedOrientation = if (Prefs.bool("rotation")) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        scrim.visibility = if (Prefs.bool("status_shadow")) View.VISIBLE else View.GONE
        styleQsb()
        quickspace.refresh()
        drawer.applyPrefs()
        applyLayout()
        rebindAll()
    }

    fun rebindAll() {
        rebindHome()
        drawer.reload()
    }

    fun rebindHome() {
        workspace.bind()
        hotseat.removeAllViews()
        for (item in Model.items) {
            if (item.container == HOTSEAT && item !== drag.item) hotseat.addView(createView(item, BubbleView.HOT))
        }
    }

    fun afterDrag() {
        workspace.extra = false
        Model.normalize()
        Model.save()
        dropBar.hide()
        animateDragMode(false)
        rebindHome()
    }

    fun settle(d: View, item: Item, iconY: Float) {
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                root.viewTreeObserver.removeOnPreDrawListener(this)
                val inFolder = item.container > 0
                val target = (workspace.pages + hotseat)
                    .flatMap { g -> (0 until g.childCount).map { g.getChildAt(it) } }
                    .firstOrNull { v ->
                        val t = v.tag as? Item
                        t != null && (t === item || (inFolder && t.id == item.container))
                    }
                if (target == null) {
                    dragLayer.removeView(d)
                    return true
                }
                var x = 0f
                var y = 0f
                var n: View = target
                while (n !== root) {
                    val p = n.parent as View
                    x += n.left - p.scrollX
                    y += n.top - p.scrollY
                    n = p
                }
                val cy = if (target is BubbleView) target.iconCenterY() else target.height / 2f
                val s = if (inFolder) 0.3f else 1f
                if (!inFolder) target.visibility = View.INVISIBLE
                d.animate()
                    .translationX(x + target.width / 2f - d.width / 2f)
                    .translationY(y + cy - iconY)
                    .scaleX(s).scaleY(s).alpha(if (inFolder) 0f else 1f)
                    .setDuration(240).setInterpolator(Ease.MOVE).withLayer()
                    .withEndAction {
                        target.visibility = View.VISIBLE
                        dragLayer.removeView(d)
                    }.start()
                return true
            }
        })
    }

    private fun animateDragMode(on: Boolean) {
        dragAnim?.cancel()
        val a = ValueAnimator.ofFloat(dragF, if (on) 1f else 0f)
        a.duration = if (on) 220L else 200L
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { setDragMode(it.animatedValue as Float) }
        dragAnim = a
        a.start()
    }

    private fun setDragMode(f: Float) {
        dragF = f
        val k = 0.85f
        val s = 1f + (k - 1f) * f
        val py = workspace.top + workspace.height / 2f
        val target = insetTop + dpi(34f) + dpi(56f) + dpi(17f)
        val ty = (target - (workspace.top + workspace.height * (1f - k) / 2f)) * f
        val px = root.width / 2f
        for (v in arrayOf<View>(workspace, quickspace, cards)) {
            v.pivotX = px - v.left
            v.pivotY = py - v.top
            v.scaleX = s
            v.scaleY = s
            v.translationY = ty
        }
        quickspace.translationX = -workspace.scrollX * s
        cards.f = f
        cards.visibility = if (f > 0f) View.VISIBLE else View.GONE
        cards.invalidate()
        dots.setBar(f)
    }

    fun createView(item: Item, mode: Int = BubbleView.DESK): View {
        if (item.type == Item.WIDGET) return widgetView(item)
        val v = BubbleView(this)
        v.tag = item
        v.style(mode)
        v.checked = if (selecting && item.type == Item.APP && item.container < 0) item in selected else null
        if (item.type == Item.APP) {
            val cn = item.cn!!
            v.icon = BitmapDrawable(resources, IconCache.get(this, cn, false))
            v.label = Model.label(cn)
            v.dot = hasDot(cn)
        } else {
            v.icon = folderDrawable(item)
            v.label = item.title
        }
        v.setOnClickListener { onItemClick(v, item) }
        v.setOnLongClickListener {
            onItemLong(v, item)
            true
        }
        return v
    }

    private fun folderDrawable(f: Item): Drawable {
        val bmps = Model.folderKids(f.id).take(4).mapNotNull { k -> k.cn?.let { IconCache.get(this, it, false) } }
        return FolderDrawable(bmps)
    }

    fun refreshFolder(id: Long) {
        for (v in bubbles()) {
            val f = v.tag as? Item ?: continue
            if (f.id != id) continue
            v.icon = folderDrawable(f)
            v.invalidate()
        }
    }

    private fun widgetView(item: Item): View {
        val info = awm.getAppWidgetInfo(item.widgetId)
        if (info == null) {
            val v = TextView(this)
            v.tag = item
            v.text = "Widget unavailable"
            v.textSize = 12f
            v.gravity = Gravity.CENTER
            v.setTextColor(Color.WHITE)
            v.background = rrect(0x33000000, dp(16f))
            v.setOnLongClickListener {
                onItemLong(v, item)
                true
            }
            return v
        }
        val hv = host.createView(this, item.widgetId, info)
        hv.tag = item
        hv.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob ->
            if (r - l != orr - ol || b - t != ob - ot) reportWidgetSize(hv)
        }
        hv.setOnLongClickListener {
            onItemLong(hv, item)
            true
        }
        return hv
    }

    private fun reportWidgetSize(hv: AppWidgetHostView) {
        val d = resources.displayMetrics.density
        val w = (hv.width / d).toInt()
        val h = (hv.height / d).toInt()
        if (w <= 0 || h <= 0) return
        try {
            hv.updateAppWidgetSize(Bundle(), w, h, w, h)
        } catch (e: Exception) {
        }
    }

    fun hasDot(cn: ComponentName): Boolean = NotifService.connected() && NotifService.packages.contains(cn.packageName)

    fun refreshDots() {
        fun upd(g: ViewGroup) {
            for (i in 0 until g.childCount) {
                val v = g.getChildAt(i) as? BubbleView ?: continue
                val cn = when (val t = v.tag) {
                    is Item -> t.cn
                    is AppInfo -> t.cn
                    else -> null
                }
                v.dot = cn != null && hasDot(cn)
            }
        }
        for (p in workspace.pages) upd(p)
        upd(hotseat)
        upd(drawer.grid)
    }

    private fun bubbles(): List<BubbleView> = (workspace.pages + hotseat).flatMap { g ->
        (0 until g.childCount).mapNotNull { g.getChildAt(it) as? BubbleView }
    }

    private fun startSelect(item: Item) {
        selecting = true
        selected.clear()
        selected.add(item)
        val bar = SelectBar(this, ::endSelect, ::removeSelected, ::uninstallSelected)
        selectBar = bar
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(48f), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        lp.topMargin = insetTop + dpi(38f)
        dragLayer.addView(bar, lp)
        updateSelectBar()
        rebindHome()
        animateDragMode(true)
    }

    private fun endSelect() {
        if (!selecting) return
        selecting = false
        selected.clear()
        selectBar?.let { dragLayer.removeView(it) }
        selectBar = null
        animateDragMode(false)
        rebindHome()
    }

    private fun updateSelectBar() {
        selectBar?.update(selected.size, !Prefs.bool("lock_layout"))
    }

    private fun toggleSelect(v: View, item: Item) {
        if (v !is BubbleView || item.type != Item.APP || item.container >= 0) return
        if (!selected.remove(item)) selected.add(item)
        v.checked = item in selected
        updateSelectBar()
    }

    private fun removeSelected() {
        val gone = selected.toList()
        if (gone.isEmpty()) return
        selected.clear()
        haptic()
        for (v in bubbles()) {
            if (gone.none { it === v.tag }) continue
            v.pivotX = v.width / 2f
            v.pivotY = v.iconCenterY()
            v.animate().scaleX(0f).scaleY(0f).alpha(0f).rotation(25f).setDuration(260).start()
        }
        ui.postDelayed({
            gone.forEach { removeItem(it) }
            Model.normalize()
            Model.save()
            endSelect()
        }, 280)
    }

    private fun uninstallSelected() {
        val all = selected.mapNotNull { it.cn }.distinctBy { it.packageName }
        if (all.isEmpty()) return
        val ok = all.filter { isUninstallable(it) }
        if (ok.size < all.size) toast("System apps can't be uninstalled")
        if (ok.isEmpty()) return
        endSelect()
        uninstallAll(ok)
    }

    private fun playBursts() {
        if (bursts.isEmpty()) return
        haptic()
        for (b in bursts) {
            dragLayer.addView(b, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            b.start()
        }
        bursts.clear()
    }

    private fun queueBurst(pkg: String) {
        if (drawerProgress > 0f) return
        val base = IntArray(2)
        dragLayer.getLocationOnScreen(base)
        for (v in bubbles()) {
            if ((v.tag as? Item)?.cn?.packageName != pkg) continue
            val bmp = (v.icon as? BitmapDrawable)?.bitmap ?: continue
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            if (loc[0] < 0 || loc[0] >= root.width) continue
            val r = v.iconRect()
            bursts.add(BurstView(this, bmp, (loc[0] - base[0] + r.left).toFloat(), (loc[1] - base[1] + r.top).toFloat()))
        }
        if (hasWindowFocus()) playBursts()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) playBursts()
    }

    private fun onItemClick(v: View, item: Item) {
        if (selecting) {
            toggleSelect(v, item)
            return
        }
        if (item.type == Item.FOLDER) openFolder(item, v) else if (item.type == Item.APP) launch(item.cn!!, v)
    }

    private fun onItemLong(v: View, item: Item) {
        haptic()
        if (selecting) {
            toggleSelect(v, item)
            return
        }
        val locked = Prefs.bool("lock_layout")
        if (item.type == Item.APP) {
            var rows = appRows(item.cn!!, item)
            if (item.container < 0) rows = rows + PopRow("Select", null, GlyphView.CHECK) { startSelect(item) }
            showPopup(v, rows)
        }
        if (!locked) drag.begin(v, item, null, lastRawX, lastRawY)
    }

    fun onDrawerLong(v: View, app: AppInfo) {
        haptic()
        showPopup(v, appRows(app.cn, null))
        if (!Prefs.bool("lock_layout")) drag.begin(v, null, app, lastRawX, lastRawY)
    }

    fun onDragStart() {
        dragLayer.dismissOverlay()
        if (drawerProgress > 0f) animateDrawer(0f)
        val it = drag.item
        val remove = it != null
        val info = (it != null && it.type == Item.APP) || drag.app != null
        dropBar.show(remove, info)
        animateDragMode(true)
    }

    fun removeItem(it: Item) {
        if (it.type == Item.FOLDER) Model.items.removeAll { k -> k.container == it.id }
        if (it.type == Item.WIDGET) {
            try {
                host.deleteAppWidgetId(it.widgetId)
            } catch (e: Exception) {
            }
        }
        Model.items.remove(it)
    }

    fun launch(cn: ComponentName, v: View?) {
        if (Prefs.strSet("locked").contains(cn.flattenToString())) {
            withAuth("Protected app") { startApp(cn, v) }
            return
        }
        startApp(cn, v)
    }

    private fun withAuth(title: String, action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val i = km.createConfirmDeviceCredentialIntent(title, "Confirm to open")
        if (i == null) {
            action()
        } else {
            pendingAuth = action
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_AUTH)
        }
    }

    private fun openHiddenApps() {
        if (Prefs.strSet("hidden").isEmpty()) {
            toast("No hidden apps")
            return
        }
        haptic()
        withAuth("Hidden apps") {
            drawer.showHidden(true)
            root.post { animateDrawer(1f) }
        }
    }

    private fun startApp(cn: ComponentName, v: View?) {
        try {
            val i = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            var opts: Bundle? = null
            if (v != null) {
                val r = if (v is BubbleView) v.iconRect() else Rect(0, 0, v.width, v.height)
                val loc = IntArray(2)
                v.getLocationOnScreen(loc)
                i.sourceBounds = Rect(r).apply { offset(loc[0], loc[1]) }
                opts = ActivityOptions.makeClipRevealAnimation(v, r.left, r.top, r.width(), r.height()).toBundle()
            }
            startActivity(i, opts)
            val k = "use:" + cn.flattenToString()
            Prefs.sp.edit().putInt(k, Prefs.sp.getInt(k, 0) + 1).apply()
            transition.launched(cn)
        } catch (e: Exception) {
            toast("App not available")
        }
    }

    fun appInfo(cn: ComponentName) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", cn.packageName, null)))
        } catch (e: Exception) {
        }
    }

    fun uninstall(cn: ComponentName) = uninstallAll(listOf(cn))

    private fun uninstallAll(list: List<ComponentName>) {
        uninstallQueue.clear()
        uninstallQueue.addAll(list)
        uninstallNext()
    }

    @Suppress("DEPRECATION")
    private fun uninstallNext() {
        if (uninstallQueue.isEmpty()) return
        val cn = uninstallQueue.removeAt(0)
        uninstalling.add(cn.packageName)
        uninstallPkg = cn.packageName
        try {
            val i = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", cn.packageName, null))
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
            startActivityForResult(i, REQ_UNINSTALL)
        } catch (e: Exception) {
        }
    }

    private fun isUninstallable(cn: ComponentName): Boolean = try {
        val f = packageManager.getApplicationInfo(cn.packageName, 0).flags
        (f and ApplicationInfo.FLAG_SYSTEM) == 0 || (f and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    } catch (e: Exception) {
        false
    }

    private fun shortcutsFor(cn: ComponentName): List<ShortcutInfo> = try {
        val la = getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) {
            emptyList()
        } else {
            val q = LauncherApps.ShortcutQuery()
                .setPackage(cn.packageName)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            (la.getShortcuts(q, Process.myUserHandle()) ?: emptyList()).filter { it.isEnabled }.take(4)
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun appRows(cn: ComponentName, item: Item?): List<PopRow> {
        val rows = ArrayList<PopRow>()
        val pkg = cn.packageName
        val locked = Prefs.bool("lock_layout")
        rows.add(PopRow("App info", null, GlyphView.INFO, 0) { appInfo(cn) })
        if (isUninstallable(cn)) rows.add(PopRow("Uninstall", null, GlyphView.TRASH, 0) { uninstall(cn) })
        val usage = Intent("android.settings.action.APP_USAGE_SETTINGS").putExtra(Intent.EXTRA_PACKAGE_NAME, pkg)
        if (usage.resolveActivity(packageManager) != null) {
            rows.add(PopRow("Screen time", null, GlyphView.HOURGLASS, 0) {
                try {
                    startActivity(usage)
                } catch (e: Exception) {
                }
            })
        }
        if (item == null) {
            rows.add(PopRow("Hide app", null, GlyphView.HIDE, 0) {
                AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setTitle("Hide " + Model.label(cn) + "?")
                    .setMessage("Unhide in Settings > Hidden & Protected apps.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Hide") { _, _ ->
                        Prefs.putStrSet("hidden", Prefs.strSet("hidden") + cn.flattenToString())
                        drawer.reload()
                    }
                    .show()
            })
        } else if (!locked) {
            rows.add(PopRow("Remove", null, GlyphView.CLOSE, 0) {
                removeItem(item)
                Model.normalize()
                Model.save()
                rebindHome()
            })
        }
        if (!locked && awm.getInstalledProvidersForPackage(pkg, Process.myUserHandle()).isNotEmpty()) {
            rows.add(PopRow("Widgets", null, GlyphView.WIDGETS) { pickWidget(pkg) })
        }
        if (pkg != packageName) rows.add(PopRow("Kill", null, GlyphView.CLOSE) { killApp(cn) })
        val la = getSystemService(LauncherApps::class.java)
        for (s in shortcutsFor(cn)) {
            val ic = try {
                la.getShortcutIconDrawable(s, 0)
            } catch (e: Exception) {
                null
            }
            rows.add(PopRow(s.shortLabel?.toString() ?: "", ic, -1, 2) {
                try {
                    la.startShortcut(s, null, null)
                } catch (e: Exception) {
                }
            })
        }
        return rows
    }

    private fun killApp(cn: ComponentName) {
        try {
            getSystemService(ActivityManager::class.java).killBackgroundProcesses(cn.packageName)
            toast("Killed " + Model.label(cn))
        } catch (e: Exception) {
        }
    }

    fun showPopup(anchor: View?, rows: List<PopRow>, atX: Float = 0f, atY: Float = 0f) {
        if (rows.isEmpty()) return
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.minimumWidth = dpi(215f)
        val big = dp(26f)
        val small = dp(4f)
        val color = 0xFFFCF5F3.toInt()
        fun add(v: View) {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(52f))
            if (card.childCount > 0) lp.topMargin = dpi(2f)
            v.elevation = dp(3f)
            card.addView(v, lp)
        }
        fun click(r: PopRow) = View.OnClickListener {
            dragLayer.dismissOverlay()
            r.action()
        }
        for ((group, list) in rows.groupBy { it.group }.toSortedMap()) {
            if (group == 0) {
                val pill = LinearLayout(this)
                pill.background = rrect(color, big)
                pill.clipToOutline = true
                for (r in list) {
                    val cell = FrameLayout(this)
                    cell.background = ripple()
                    cell.contentDescription = r.label
                    cell.addView(GlyphView(this, r.glyph, 0xFF3B2D2B.toInt()), FrameLayout.LayoutParams(dpi(20f), dpi(20f), Gravity.CENTER))
                    cell.setOnClickListener(click(r))
                    pill.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                }
                add(pill)
                continue
            }
            for ((i, r) in list.withIndex()) {
                val t0 = if (i == 0) big else small
                val b0 = if (i == list.size - 1) big else small
                val radii = floatArrayOf(t0, t0, t0, t0, b0, b0, b0, b0)
                val fill = GradientDrawable()
                fill.setColor(color)
                fill.cornerRadii = radii
                val mask = GradientDrawable()
                mask.setColor(Color.BLACK)
                mask.cornerRadii = radii
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dpi(14f), 0, dpi(22f), 0)
                row.background = rippleOn(fill, mask)
                if (r.icon != null) {
                    val iv = ImageView(this)
                    iv.setImageDrawable(r.icon)
                    row.addView(iv, LinearLayout.LayoutParams(dpi(24f), dpi(24f)).apply { rightMargin = dpi(16f) })
                } else if (r.glyph >= 0) {
                    row.addView(GlyphView(this, r.glyph, C.TEXT), LinearLayout.LayoutParams(dpi(24f), dpi(24f)).apply { rightMargin = dpi(16f) })
                } else {
                    row.setPadding(dpi(24f), 0, dpi(22f), 0)
                }
                val t = TextView(this)
                t.text = r.label
                t.textSize = 14.5f
                t.setTextColor(C.TEXT)
                row.addView(t)
                row.setOnClickListener(click(r))
                add(row)
            }
        }
        card.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val pw = card.measuredWidth
        val ah = if (anchor != null) dpi(8f) else 0
        val ph = card.measuredHeight + ah
        val w = root.width
        val h = root.height
        val rl = IntArray(2)
        dragLayer.getLocationOnScreen(rl)
        var x: Int
        var y: Int
        var above = true
        var cx = 0
        if (anchor != null) {
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            cx = loc[0] - rl[0] + (anchor.width * anchor.scaleX / 2).toInt()
            x = cx - pw / 2
            y = loc[1] - rl[1] - ph - dpi(2f)
            if (y < insetTop + dpi(8f)) {
                y = loc[1] - rl[1] + anchor.height + dpi(2f)
                above = false
            }
        } else {
            x = (atX - rl[0] - pw / 2).toInt()
            y = (atY - rl[1] - ph - dpi(12f)).toInt()
        }
        x = minOf(maxOf(x, dpi(8f)), w - pw - dpi(8f))
        y = minOf(maxOf(y, insetTop), h - ph - insetBottom)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        var pivot = pw / 2f
        card.clipChildren = false
        box.clipChildren = false
        box.elevation = dp(16f)
        if (anchor != null) {
            val aw = dpi(22f)
            val ax = minOf(maxOf(cx - x, dpi(30f)), pw - dpi(30f))
            pivot = ax.toFloat()
            val arrow = ArrowView(this, !above)
            val alp = LinearLayout.LayoutParams(aw, ah)
            alp.leftMargin = ax - aw / 2
            if (above) {
                box.addView(card)
                box.addView(arrow, alp)
            } else {
                box.addView(arrow, alp)
                box.addView(card)
            }
        } else {
            box.addView(card)
        }
        val lp = FrameLayout.LayoutParams(pw, ph)
        lp.leftMargin = x
        lp.topMargin = y
        box.layoutParams = lp
        box.pivotX = pivot
        box.pivotY = if (above) ph.toFloat() else 0f
        dragLayer.showMenu(box)
    }

    fun showWorkspaceMenu(x: Float, y: Float) {
        haptic()
        val rows = ArrayList<PopRow>()
        rows.add(PopRow("Home settings", null, GlyphView.GEAR) { openSettings() })
        if (!Prefs.bool("lock_layout")) rows.add(PopRow("Widgets", null, GlyphView.WIDGETS) { pickWidget() })
        rows.add(PopRow("Wallpaper & style", null, GlyphView.PALETTE) { openWallpapers() })
        showPopup(null, rows, x, y)
    }

    private fun openWallpapers() {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpapers"))
        } catch (e: Exception) {
        }
    }

    fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", "root"))
    }

    fun openFolder(folder: Item, anchor: View) {
        val kids = Model.folderKids(folder.id)
        val icon = IconCache.size(this)
        val labelH = sp(12f * Prefs.int("font_size") / 100f) * 1.2f * Prefs.int("label_lines")
        var cellW = maxOf(dpi(60.6f), icon + dpi(12f))
        var cellH = maxOf(dpi(70f), icon + dpi(17f) + labelH.toInt())
        val side = dpi(11f)
        val maxW = maxOf(1, root.width - side * 2 - dpi(16f))
        val top = insetTop + dpi(8f)
        val bottom = workspace.bottom - dpi(62f)
        val custom = folder.gridCols > 0 && folder.gridRows > 0
        var cols = 1
        if (custom) {
            cols = fitCols(folder.gridCols, kids.size)
        } else {
            while (cols < 5 && cols * cols < kids.size) cols++
            cols = cols.coerceAtMost(maxOf(1, maxW / cellW))
        }
        val lines = (kids.size + cols - 1) / cols
        var iconPx = icon
        var textScale = 1f
        var scrollH = if (lines > 4) cellH * 9 / 2 else 0
        if (custom) {
            val fullW = cellW
            cellW = minOf(cellW, maxW / cols)
            textScale = (cellW.toFloat() / fullW).coerceAtLeast(0.75f)
            val maxH = maxOf(1, bottom - top - dpi(82f))
            val shown = maxOf(1, minOf(lines, maxH / dpi(60f)))
            cellH = minOf(cellH, maxH / shown)
            val textH = if (Prefs.bool("drawer_labels")) (labelH * textScale).toInt() else 0
            iconPx = minOf(icon, cellW - dpi(8f), cellH - dpi(17f) - textH).coerceAtLeast(dpi(20f))
            scrollH = if (lines > shown) cellH * shown else 0
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.tag = "folder"
        card.isClickable = true
        card.background = rrect(C.CARD, dp(28f))
        card.elevation = dp(10f)
        card.setPadding(dpi(8f), dpi(22f), dpi(8f), 0)

        val g = GridLayout(this)
        g.columnCount = cols
        for (k in kids) {
            val v = createView(k, BubbleView.FOLDER)
            if (custom) (v as BubbleView).fit(iconPx, textScale)
            v.setOnClickListener {
                launch(k.cn!!, v)
                dragLayer.dismissOverlay()
            }
            val lp = GridLayout.LayoutParams()
            lp.width = cellW
            lp.height = cellH
            g.addView(v, lp)
        }
        if (scrollH > 0) {
            val sc = ScrollView(this)
            sc.isVerticalScrollBarEnabled = false
            sc.overScrollMode = View.OVER_SCROLL_NEVER
            sc.addView(g)
            val lp = LinearLayout.LayoutParams(cols * cellW, scrollH)
            lp.gravity = Gravity.CENTER_HORIZONTAL
            card.addView(sc, lp)
        } else {
            val lp = LinearLayout.LayoutParams(cols * cellW, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.gravity = Gravity.CENTER_HORIZONTAL
            card.addView(g, lp)
        }

        val title = EditText(this)
        title.setText(folder.title)
        title.hint = if (folder.title.isEmpty()) "Edit Name" else null
        title.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                title.hint = if (s.isNullOrEmpty()) "Edit Name" else null
            }
        })
        title.setHintTextColor(0x99362F2E.toInt())
        title.gravity = Gravity.CENTER
        title.textSize = 16f
        title.typeface = Fonts.regular(this)
        title.setTextColor(C.TEXT)
        title.background = null
        title.setSingleLine()
        title.setPadding(dpi(8f), dpi(11f), dpi(8f), dpi(8f))
        title.imeOptions = EditorInfo.IME_ACTION_DONE
        title.setOnEditorActionListener { _, _, _ ->
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
            root.requestFocus()
            true
        }
        val header = FrameLayout(this)
        val titleLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        titleLp.leftMargin = dpi(if (kids.size == 2) 12f else 24f)
        titleLp.rightMargin = dpi(24f)
        header.addView(title, titleLp)
        val gear = FrameLayout(this)
        gear.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x1F000000), null, rrect(Color.BLACK, dp(20f))
        )
        gear.contentDescription = "Folder grid"
        gear.addView(GlyphView(this, GlyphView.GEAR, C.TEXT), FrameLayout.LayoutParams(dpi(20f), dpi(20f), Gravity.CENTER))
        gear.translationY = dp(1.5f)
        gear.setOnClickListener {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
            root.requestFocus()
            showGridPicker(folder, anchor, card, cols, lines)
        }
        header.addView(gear, FrameLayout.LayoutParams(dpi(32f), dpi(32f), Gravity.END or Gravity.CENTER_VERTICAL))
        card.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(58f)))

        val titleW = ceil(title.paint.measureText(folder.title.ifEmpty { "Edit Name" })).toInt() + dpi(84f)
        val w = maxOf(cols * cellW + dpi(16f), dpi(137f), minOf(titleW, maxW + dpi(16f)))
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val h = card.measuredHeight
        val at = IntArray(2)
        anchor.getLocationOnScreen(at)
        val origin = IntArray(2)
        dragLayer.getLocationOnScreen(origin)
        val cx = at[0] - origin[0] + anchor.width / 2
        val cy = at[1] - origin[1] + if (anchor is BubbleView) (anchor.iconCenterY() + dp(12f)).toInt() else anchor.height / 2
        val x = (cx - w / 2).coerceIn(side, maxOf(side, root.width - w - side))
        val y = (cy - h / 2).coerceIn(top, maxOf(top, bottom - h))
        val lp = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.START)
        lp.leftMargin = x
        lp.topMargin = y
        card.layoutParams = lp
        card.pivotX = (cx - x).toFloat()
        card.pivotY = (cy - y).toFloat()
        card.scaleX = 0.2f
        card.scaleY = 0.2f
        card.alpha = 0f

        dragLayer.show(card, {
            val n = title.text.toString().trim()
            if (n != folder.title) {
                folder.title = n
                Model.save()
                bubbles().forEach { if (it.tag === folder) it.label = n }
            }
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
            root.requestFocus()
        }) {
            card.animate().scaleX(0.2f).scaleY(0.2f).alpha(0f).setDuration(130).setInterpolator(Ease.MOVE).withLayer()
                .withEndAction { dragLayer.removeView(card) }.start()
        }
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).setInterpolator(Ease.ENTER).withLayer().start()
    }

    private fun showGridPicker(folder: Item, anchor: View, under: View, cols: Int, rows: Int) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.background = rrect(C.CARD, dp(28f))
        box.elevation = dp(16f)
        box.isClickable = true
        box.setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(14f))

        fun text(value: String) = TextView(this).apply {
            text = value
            textSize = 16f
            typeface = Fonts.regular(this@LauncherActivity)
            setTextColor(C.TEXT)
            gravity = Gravity.CENTER
        }

        fun save(c: Int, r: Int) {
            folder.gridCols = c
            folder.gridRows = r
            Model.save()
            haptic()
            dragLayer.dismissOverlay()
            openFolder(folder, anchor)
        }

        val size = text(if (folder.gridCols > 0) "$cols \u00d7 $rows" else "Auto")
        box.addView(size, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpi(32f)))
        val picker = GridPicker(
            this, cols.coerceIn(1, MAX_GRID), rows.coerceIn(1, MAX_GRID), Model.folderKids(folder.id).size,
            { c, r -> size.text = "$c \u00d7 $r" },
            { c, r -> save(c, r) }
        )
        box.addView(picker, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val auto = text("Auto")
        auto.background = rrect(C.TOP, dp(20f))
        auto.setOnClickListener { save(0, 0) }
        val autoLp = LinearLayout.LayoutParams(dpi(120f), dpi(40f))
        autoLp.topMargin = dpi(10f)
        box.addView(auto, autoLp)

        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = box.measuredWidth
        val h = box.measuredHeight
        val at = under.layoutParams as FrameLayout.LayoutParams
        val lp = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.START)
        lp.leftMargin = (at.leftMargin + at.width / 2 - w / 2).coerceIn(0, maxOf(0, root.width - w))
        lp.topMargin = (at.topMargin + at.height / 2 - h / 2).coerceIn(insetTop, maxOf(insetTop, root.height - h))
        box.layoutParams = lp
        dragLayer.showMenu(box)
    }

    private fun liftFolder() {
        val card = dragLayer.overlay ?: return
        if (card.tag != "folder") return
        val lp = card.layoutParams as FrameLayout.LayoutParams
        val over = lp.topMargin + lp.height - (root.height - imeBottom - dpi(8f))
        card.animate().translationY(if (imeBottom > 0 && over > 0) -over.toFloat() else 0f).setDuration(150).start()
    }

    private fun pickWidget(pkg: String? = null) {
        val pm = packageManager
        val found = if (pkg == null) awm.installedProviders else awm.getInstalledProvidersForPackage(pkg, Process.myUserHandle())
        val list = found.sortedBy { it.loadLabel(pm).lowercase() }
        if (list.isEmpty()) {
            toast("No widgets")
            return
        }
        val names = list.map { p ->
            if (pkg != null) return@map p.loadLabel(pm).toString()
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(p.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                p.provider.packageName
            }
            p.loadLabel(pm) + "  \u2022  " + app
        }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Widgets")
            .setItems(names) { _, i -> addWidget(list[i]) }
            .show()
    }

    private fun addWidget(p: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        pendingWidget = id
        if (awm.bindAppWidgetIdIfAllowed(id, p.provider)) {
            configureWidget(id)
        } else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider)
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_BIND)
        }
    }

    private fun configureWidget(id: Int) {
        val info = awm.getAppWidgetInfo(id)
        if (info?.configure != null) {
            host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null)
        } else {
            finishWidget(id)
        }
    }

    private fun finishWidget(id: Int) {
        val info = awm.getAppWidgetInfo(id) ?: return
        val cw = maxOf(1, (root.width - 2 * dpi(8.5f)) / COLS)
        val ch = maxOf(1, workspace.height / ROWS)
        val sx = ceil(info.minWidth.toFloat() / cw).toInt().coerceIn(1, COLS)
        val sy = ceil(info.minHeight.toFloat() / ch).toInt().coerceIn(1, ROWS)
        val t = Model.findSpace(sx, sy)
        if (t == null) {
            toast("No more room")
            host.deleteAppWidgetId(id)
            return
        }
        val i = Item(Model.newId(), Item.WIDGET, WORKSPACE, t.first, t.second, t.third)
        i.sx = sx
        i.sy = sy
        i.widgetId = id
        Model.items.add(i)
        Model.normalize()
        Model.save()
        rebindHome()
        workspace.goTo(i.screen, true)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_UNINSTALL -> {
                val p = uninstallPkg
                if (resultCode == RESULT_OK && p in uninstalling &&
                    getSystemService(LauncherApps::class.java).getActivityList(p, Process.myUserHandle()).isEmpty()
                ) pkgChanged(Process.myUserHandle(), setOf(p))
                ui.postDelayed({ uninstallNext() }, 900)
            }
            REQ_BIND -> if (resultCode == RESULT_OK) configureWidget(pendingWidget) else host.deleteAppWidgetId(pendingWidget)
            REQ_CONFIG -> if (resultCode == RESULT_OK) finishWidget(pendingWidget) else host.deleteAppWidgetId(pendingWidget)
            REQ_AUTH -> {
                val action = pendingAuth
                pendingAuth = null
                if (resultCode == RESULT_OK) action?.invoke()
            }
        }
    }

    private fun pkgChanged(user: UserHandle, pkgs: Set<String>, added: Boolean = false, prune: Boolean = true) {
        if (user != Process.myUserHandle()) return
        for (pkg in pkgs) {
            val old = Model.apps.filter { it.cn.packageName == pkg }.map { it.cn }
            IconCache.remove(this, pkg)
            Model.updatePackage(this, pkg)
            if (added && Prefs.bool("add_new_icons")) {
                for (a in Model.apps) {
                    if (a.cn.packageName == pkg && a.cn !in old && Model.items.none { it.cn == a.cn }) Model.addApp(a.cn)
                }
            }
        }
        if (prune) {
            val valid = Model.apps.mapTo(HashSet()) { it.cn }
            Model.removeApps { it.type == Item.APP && it.cn?.packageName in pkgs && it.cn !in valid }
        }
        Model.normalize()
        val changed = Model.save()
        if (prune && !added) {
            for (pkg in pkgs) {
                if (pkg in uninstalling && Model.apps.none { it.cn.packageName == pkg }) {
                    uninstalling.remove(pkg)
                    queueBurst(pkg)
                }
            }
        }
        selected.retainAll { it in Model.items }
        updateSelectBar()
        if (changed || homeShows(pkgs)) rebindAll() else drawer.reload()
    }

    private fun homeShows(pkgs: Set<String>): Boolean =
        Model.items.any { it.cn?.packageName in pkgs } || workspace.pages.any { p ->
            (0 until p.childCount).any { i ->
                val v = p.getChildAt(i)
                v is TextView || (v as? AppWidgetHostView)?.appWidgetInfo?.provider?.packageName in pkgs
            }
        }

    fun onWorkspaceScroll(sx: Int, w: Int, n: Int) {
        if (w <= 0 || !::dots.isInitialized || !::quickspace.isInitialized || !::root.isInitialized || !::cards.isInitialized) return
        pageFade = (1f - sx.toFloat() / w).coerceIn(0f, 1f)
        quickspace.translationX = -sx.toFloat() * workspace.scaleX
        cards.scroll = sx
        cards.pages = n
        cards.invalidate()
        applyAlphas()
        dots.update(n, sx.toFloat() / w)
        updateWallpaperOffset(sx, w, n)
    }

    private fun updateWallpaperOffset(sx: Int, w: Int, n: Int) {
        val token = root.windowToken ?: return
        try {
            val x: Float
            var pages = 0
            if (!Prefs.bool("wp_scroll") || (n == 1 && Prefs.bool("single_page_center"))) {
                x = 0.5f
            } else {
                pages = if (n < 3 && !Prefs.bool("short_parallax")) 3 else n
                if (pages != lastWpPages) {
                    wm.setWallpaperOffsetSteps(1f / maxOf(pages - 1, 1), 1f)
                    lastWpPages = pages
                }
                x = if (pages <= 1) 0f else (sx.toFloat() / w) / (pages - 1)
            }
            if (pages == 0) lastWpPages = -1
            if (x == lastWpX) return
            lastWpX = x
            wm.setWallpaperOffsets(token, x, 0.5f)
        } catch (e: Exception) {
        }
    }

    private fun zoomWallpaper(q: Float) {
        if (!Prefs.bool("wp_zoom")) return
        val t = root.windowToken ?: return
        val z = q * 0.4f
        if (z != 0f && z != 0.4f && abs(z - lastZoom) < 0.006f) return
        lastZoom = z
        try {
            zoomMethod?.invoke(wm, t, z)
        } catch (e: Throwable) {
        }
    }

    private fun setTransitionLayers(on: Boolean) {
        if (layersOn == on) return
        layersOn = on
        val t = if (on) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        workspace.setLayerType(t, null)
        hotseat.setLayerType(t, null)
        quickspace.setLayerType(t, null)
        qsb.setLayerType(t, null)
        dots.setLayerType(t, null)
        drawer.setLayer(t)
    }

    private fun applyAlphas() {
        val a = (1f - drawerProgress / 0.4f).coerceIn(0f, 1f)
        workspace.alpha = a
        cards.alpha = a
        hotseat.alpha = a
        dots.alpha = a
        qsb.alpha = a
        quickspace.alpha = a * pageFade
    }

    fun applyDrawerProgress(p: Float) {
        val q = p.coerceIn(0f, 1f)
        val was = drawerProgress
        if (q == was) return
        drawerProgress = q
        drawer.visibility = if (q > 0f) View.VISIBLE else View.INVISIBLE
        drawer.applyProgress(q)
        applyAlphas()
        zoomWallpaper(q)
        if (q == 0f && was > 0f) drawer.onClosed()
    }

    fun animateDrawer(to: Float, velocity: Float = 0f) {
        drawerSpring.cancel()
        if (drawerProgress == to) {
            setTransitionLayers(false)
            return
        }
        setTransitionLayers(true)
        drawerSpring.start(drawerProgress, to, velocity, 2000f, 1f, 0.002f, 0.05f)
    }

    fun closeDrawer() {
        animateDrawer(0f)
    }

    fun cancelTouches() {
        val now = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, lastRawX, lastRawY, 0)
        super.dispatchTouchEvent(e)
        e.recycle()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ::root.isInitialized) {
            transition.clear()
            root.requestUnbufferedDispatch(ev)
        }
        lastRawX = ev.rawX
        lastRawY = ev.rawY
        if (drag.active) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> drag.move(ev.rawX, ev.rawY)
                MotionEvent.ACTION_UP -> drag.up(ev.rawX, ev.rawY)
                MotionEvent.ACTION_CANCEL -> drag.cancel()
            }
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (drag.active) {
            drag.cancel()
            return
        }
        if (dragLayer.popup != null) {
            dragLayer.dismissPopup()
            return
        }
        if (dragLayer.overlay != null) {
            dragLayer.dismissOverlay()
            return
        }
        if (selecting) {
            endSelect()
            return
        }
        if (drawerProgress > 0f) {
            closeDrawer()
            return
        }
        if (workspace.page != 0) workspace.goTo(0, true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (drag.active) drag.cancel()
            dragLayer.dismissOverlay()
            endSelect()
            val returning = transition.handle(intent) || transition.returning
            if (drawerProgress > 0f) closeDrawer() else if (!returning) workspace.goTo(0, true)
        }
    }

    fun onDoubleTap() {
        if (!Prefs.bool("double_tap_sleep")) return
        lockScreen()
    }

    private fun lockScreen() {
        if (LockService.lock() || askedLock) return
        askedLock = true
        AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Turn screen off")
            .setMessage("Enable the \"FTL Launcher\" accessibility service so the launcher can turn the screen off.")
            .setPositiveButton("Open settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: Exception) {
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun expandNotifications() {
        try {
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(getSystemService("statusbar"))
        } catch (e: Exception) {
        }
    }

    fun reorganizeHome() {
        if (drag.active || drawerProgress > 0f || Prefs.bool("lock_layout")) return
        val pageIdx = workspace.page
        val old = HashMap<Item, IntArray>()
        val pg = workspace.pages[pageIdx]
        for (i in 0 until pg.childCount) {
            val v = pg.getChildAt(i)
            val item = v.tag as? Item ?: continue
            old[item] = intArrayOf(v.left, v.top)
        }
        if (!Model.reorganize(pageIdx)) return
        Model.normalize()
        Model.save()
        root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        rebindHome()
        val lay = workspace.pages.getOrNull(pageIdx) ?: return
        lay.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                lay.viewTreeObserver.removeOnPreDrawListener(this)
                for (i in 0 until lay.childCount) {
                    val v = lay.getChildAt(i)
                    val item = v.tag as? Item ?: continue
                    val o = old[item] ?: continue
                    val dx = o[0] - v.left
                    val dy = o[1] - v.top
                    if (dx != 0 || dy != 0) {
                        v.translationX = dx.toFloat()
                        v.translationY = dy.toFloat()
                        v.animate().translationX(0f).translationY(0f).setDuration(320).setInterpolator(DecelerateInterpolator()).start()
                    }
                }
                return true
            }
        })
    }

    private fun doShake(a: Int) {
        if (Prefs.bool("shake_reorganize")) reorganizeHome()
        when (a) {
            1 -> toggleTorch()
            2 -> lockScreen()
            3 -> animateDrawer(1f)
            4 -> try {
                startActivity(Intent("android.media.action.STILL_IMAGE_CAMERA").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
            }
        }
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
            cm.setTorchMode(id, torchState[id] != true)
        } catch (e: Exception) {
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) return
        IconCache.clear()
        trimmed = true
    }

    private fun watchTorch() {
        if (torchWatched || Prefs.int("shake_action") != 1) return
        torchWatched = true
        try {
            getSystemService(CameraManager::class.java).registerTorchCallback(torchCb, ui)
        } catch (e: Exception) {
        }
    }

    override fun onStart() {
        super.onStart()
        if (trimmed) {
            trimmed = false
            drawer.warm()
        }
        try {
            host.startListening()
        } catch (e: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        isFront = true
        setMaxRefreshRate(Prefs.bool("max_refresh"))
        lastWpX = -1f
        if (seenRev != Prefs.rev) {
            seenRev = Prefs.rev
            applyPrefs()
        }
        watchTorch()
        if (Prefs.int("shake_action") != 0 || Prefs.bool("shake_reorganize")) {
            val sm = getSystemService(SensorManager::class.java)
            val s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (s != null) sm.registerListener(shake, s, SensorManager.SENSOR_DELAY_UI)
        }
        ui.removeCallbacks(tick)
        ui.post(tick)
        refreshDots()
        transition.resumed()
        Updater.onHome(this)
    }

    override fun onPause() {
        super.onPause()
        Updater.onPause(this)
        isFront = false
        ui.removeCallbacks(tick)
        getSystemService(SensorManager::class.java).unregisterListener(shake)
        if (drag.active) drag.cancel()
    }

    override fun onStop() {
        super.onStop()
        try {
            host.stopListening()
        } catch (e: Exception) {
        }
        transition.stopped()
        drawerSpring.cancel()
        setTransitionLayers(false)
        dragLayer.dismissOverlay()
        applyDrawerProgress(0f)
        drawer.showHidden(false)
    }

    override fun onDestroy() {
        Updater.onDestroy(this)
        super.onDestroy()
        try {
            getSystemService(LauncherApps::class.java).unregisterCallback(pkgCb)
        } catch (e: Exception) {
        }
        try {
            getSystemService(CameraManager::class.java).unregisterTorchCallback(torchCb)
        } catch (e: Exception) {
        }
        NotifService.onChange = null
    }

    inner class Root : FrameLayout(this@LauncherActivity) {
        private var downX = 0f
        private var downY = 0f
        private var startP = 0f
        private var swiping = false
        private var pulled = false
        private var multi = false
        private var threeY = -1f
        private var vt: VelocityTracker? = null
        private val slop = ViewConfiguration.get(this@LauncherActivity).scaledTouchSlop * 0.75f
        private val maxFling = ViewConfiguration.get(this@LauncherActivity).scaledMaximumFlingVelocity.toFloat()

        private fun canSwipe(): Boolean = !selecting && !drag.active && !dragLayer.busy

        private fun beginSwipe(p: Float, y: Float) {
            swiping = true
            startP = p
            downY = y
            drawerSpring.cancel()
            setTransitionLayers(true)
        }

        private fun begin(ev: MotionEvent) {
            downX = ev.x
            downY = ev.y
            swiping = false
            pulled = false
            multi = false
            threeY = -1f
            vt?.recycle()
            vt = VelocityTracker.obtain()
            vt?.addMovement(ev)
            if (drawerSpring.running) beginSwipe(drawerProgress, ev.y)
        }

        private fun averageY(ev: MotionEvent): Float {
            var sum = 0f
            for (i in 0 until ev.pointerCount) sum += ev.getY(i)
            return sum / ev.pointerCount
        }

        private fun threeFinger(ev: MotionEvent) {
            if (ev.pointerCount > 1) multi = true
            if (swiping || drawerProgress != 0f) return
            when (ev.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> if (ev.pointerCount == 3 && !pulled) threeY = averageY(ev)
                MotionEvent.ACTION_POINTER_UP -> threeY = -1f
                MotionEvent.ACTION_MOVE -> if (threeY >= 0f && ev.pointerCount >= 3 && averageY(ev) - threeY > dp(70f)) {
                    threeY = -1f
                    pulled = true
                    openHiddenApps()
                }
            }
        }

        private fun detect(ev: MotionEvent, allowClose: Boolean) {
            if (pulled || (multi && drawerProgress == 0f)) return
            val dy = ev.y - downY
            val dx = ev.x - downX
            val closed = drawerProgress == 0f
            val open = drawerProgress == 1f
            if (closed && -dy > slop * 1.3f && -dy > abs(dx) * 1.35f) {
                beginSwipe(0f, ev.y)
            } else if (closed && dy > slop * 2.5f && dy > abs(dx) * 1.5f) {
                pulled = true
                expandNotifications()
            } else if (allowClose && open && dy > slop && dy > abs(dx) * 1.5f && drawer.atTop()) {
                beginSwipe(1f, ev.y)
            }
        }

        private fun finishSwipe() {
            var vy = 0f
            val v = vt
            if (v != null) {
                v.computeCurrentVelocity(1000, maxFling)
                vy = v.yVelocity
            }
            val fl = dp(240f)
            val q = drawerProgress
            val to = when {
                vy < -fl -> 1f
                vy > fl -> 0f
                startP < 0.5f -> if (q > 0.4f) 1f else 0f
                else -> if (q < 0.6f) 0f else 1f
            }
            animateDrawer(to, -vy / drawerTravel)
        }

        private fun release() {
            vt?.recycle()
            vt = null
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (!canSwipe()) return false
            if (ev.actionMasked != MotionEvent.ACTION_DOWN) threeFinger(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> begin(ev)
                MotionEvent.ACTION_MOVE -> {
                    if (!swiping) {
                        vt?.addMovement(ev)
                        detect(ev, true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!swiping) release()
            }
            return swiping || pulled
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (!canSwipe() && !swiping) return false
            if (ev.actionMasked != MotionEvent.ACTION_DOWN) threeFinger(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!swiping) begin(ev)
                    return swiping || drawerProgress == 0f
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> return true
                MotionEvent.ACTION_MOVE -> {
                    vt?.addMovement(ev)
                    if (!swiping) detect(ev, false)
                    if (swiping) applyDrawerProgress(startP - (ev.y - downY) / drawerTravel)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    vt?.addMovement(ev)
                    if (swiping) finishSwipe()
                    swiping = false
                    release()
                }
            }
            return swiping || multi
        }
    }

    inner class DragLayer : FrameLayout(this@LauncherActivity) {
        var overlay: View? = null
        var popup: View? = null
        val busy: Boolean get() = overlay != null || popup != null
        private var onDismiss: (() -> Unit)? = null
        private var onExit: (() -> Unit)? = null
        private var swallow = false

        fun show(v: View, dismiss: (() -> Unit)? = null, exit: (() -> Unit)? = null) {
            dismissOverlay()
            overlay = v
            onDismiss = dismiss
            onExit = exit
            addView(v)
        }

        fun showMenu(v: View) {
            dismissPopup()
            popup = v
            v.alpha = 0f
            v.scaleX = 0.85f
            v.scaleY = 0.85f
            addView(v)
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Ease.ENTER).withLayer().start()
        }

        fun dismissPopup() {
            val p = popup ?: return
            popup = null
            p.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(100).setInterpolator(Ease.EXIT).withLayer()
                .withEndAction { removeView(p) }.start()
        }

        fun dismissOverlay() {
            dismissPopup()
            val o = overlay ?: return
            overlay = null
            val x = onExit
            onExit = null
            if (x != null) x() else removeView(o)
            val d = onDismiss
            onDismiss = null
            d?.invoke()
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            val o = popup ?: overlay ?: return false
            if (drag.active) return false
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                val r = Rect()
                o.getHitRect(r)
                if (!r.contains(ev.x.toInt(), ev.y.toInt())) {
                    if (popup != null) dismissPopup() else dismissOverlay()
                    swallow = true
                    return true
                }
            }
            return false
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val s = swallow
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) swallow = false
            return s
        }
    }
}
