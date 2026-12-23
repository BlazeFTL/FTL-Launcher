package com.spark.clone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class IconPack(val pkg: String, val res: Resources) {
    val map = HashMap<String, String>()
    val backs = ArrayList<String>()
    var scale = 0.7f

    fun drawable(name: String): Drawable? {
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try {
            res.getDrawable(id, null)
        } catch (e: Exception) {
            null
        }
    }

    fun drawableFor(cn: ComponentName): Drawable? {
        val n = map[cn.flattenToString()] ?: return null
        return drawable(n)
    }

    companion object {
        fun load(ctx: Context, pkg: String): IconPack? {
            return try {
                val r = ctx.packageManager.getResourcesForApplication(pkg)
                val ip = IconPack(pkg, r)
                val xid = r.getIdentifier("appfilter", "xml", pkg)
                val parser: XmlPullParser = if (xid != 0) {
                    r.getXml(xid)
                } else {
                    val p = XmlPullParserFactory.newInstance().newPullParser()
                    p.setInput(r.assets.open("appfilter.xml"), null)
                    p
                }
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "item" -> {
                                val comp = parser.getAttributeValue(null, "component")
                                val dr = parser.getAttributeValue(null, "drawable")
                                if (comp != null && dr != null && comp.startsWith("ComponentInfo{")) {
                                    val cn = ComponentName.unflattenFromString(comp.substring(14).trimEnd('}'))
                                    if (cn != null) ip.map[cn.flattenToString()] = dr
                                }
                            }
                            "iconback" -> {
                                for (i in 0 until parser.attributeCount) {
                                    if (parser.getAttributeName(i).startsWith("img")) ip.backs.add(parser.getAttributeValue(i))
                                }
                            }
                            "scale" -> {
                                val f = parser.getAttributeValue(null, "factor")?.toFloatOrNull()
                                if (f != null) ip.scale = f
                            }
                        }
                    }
                    ev = parser.next()
                }
                ip
            } catch (e: Exception) {
                null
            }
        }

        fun list(ctx: Context): List<Pair<String, String>> {
            val pm = ctx.packageManager
            val actions = listOf(
                "org.adw.launcher.THEMES",
                "com.novalauncher.THEME",
                "com.anddoes.launcher.THEME",
                "com.fede.launcher.THEME_ICONPACK",
                "com.gau.go.launcherex.theme"
            )
            val m = LinkedHashMap<String, String>()
            for (a in actions) {
                for (ri in pm.queryIntentActivities(Intent(a), 0)) {
                    m[ri.activityInfo.packageName] = ri.loadLabel(pm).toString()
                }
            }
            return m.map { it.key to it.value }.sortedBy { it.second.lowercase() }
        }
    }
}

object IconCache {
    private const val FIRST_SCREEN = 64
    private val main = Handler(Looper.getMainLooper())
    private val scratch = ThreadLocal<Bitmap>()
    private var state = ""
    private val caches = ConcurrentHashMap<Int, ConcurrentHashMap<ComponentName, Bitmap>>()
    private val exec: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile
    private var gen = 0
    @Volatile
    private var pack: IconPack? = null
    private var packName = "\u0000"
    private val THEME_BG = 0xFFF6DDD9.toInt()
    private val THEME_FG = 0xFF7A2E27.toInt()

    fun size(ctx: Context): Int = ctx.dpi(45f * Prefs.int("icon_size") / 100f)

    fun refresh(ctx: Context) {
        val n = Prefs.str("icon_pack")
        val now = "$n ${size(ctx)} ${Prefs.bool("themed_icons")} ${Prefs.bool("themed_drawer")} ${Prefs.bool("force_mono")}"
        if (now == state) return
        state = now
        if (n != packName) {
            packName = n
            pack = if (n.isEmpty()) null else IconPack.load(ctx, n)
        }
        clear()
    }

    fun remove(ctx: Context, pkg: String) {
        if (pkg == packName) {
            pack = IconPack.load(ctx, pkg)
            clear()
            return
        }
        gen++
        for (m in caches.values) m.keys.removeAll { it.packageName == pkg }
    }

    fun clear() {
        gen++
        caches.clear()
    }

    fun warm(ctx: Context, list: List<ComponentName>, ready: Runnable) {
        val app = ctx.applicationContext
        exec.execute {
            for ((i, cn) in list.withIndex()) {
                if (i == FIRST_SCREEN) main.post(ready)
                try {
                    get(app, cn, true)
                } catch (e: Throwable) {
                }
            }
            if (list.size <= FIRST_SCREEN) main.post(ready)
        }
    }

    fun get(ctx: Context, cn: ComponentName, drawer: Boolean): Bitmap {
        val themed = Prefs.bool("themed_icons") && (!drawer || Prefs.bool("themed_drawer"))
        val s = size(ctx)
        val variant = (s shl 2) or (if (themed) 1 else 0) or (if (Prefs.bool("force_mono")) 2 else 0)
        val g = gen
        val m = caches.getOrPut(variant) { ConcurrentHashMap() }
        val c = m[cn]
        if (c != null) return c
        val b = render(ctx, cn, themed, s)
        if (g == gen) m[cn] = b
        return b
    }

    private fun render(ctx: Context, cn: ComponentName, themed: Boolean, s: Int): Bitmap {
        val p = pack
        if (!themed && p != null) {
            val d = p.drawableFor(cn)
            if (d != null) {
                val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, s, s)
                d.draw(Canvas(out))
                return shaped(out, s)
            }
        }
        val raw: Drawable = try {
            ctx.packageManager.getActivityIcon(cn)
        } catch (e: Exception) {
            ctx.packageManager.defaultActivityIcon
        }
        if (!themed && p != null && p.backs.isNotEmpty()) {
            val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            drawBacked(p, raw, Canvas(out), s, cn)
            return shaped(out, s)
        }
        val layer = scratchLayer(s)
        val lc = Canvas(layer)
        if (themed) drawThemed(raw, lc, s) else drawNormal(raw, lc, s)
        return circle(layer, s)
    }

    private fun scratchLayer(s: Int): Bitmap {
        val b = scratch.get()
        if (b != null && b.width == s) {
            b.eraseColor(0)
            return b
        }
        return Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888).also { scratch.set(it) }
    }

    private fun shaped(b: Bitmap, s: Int): Bitmap {
        val a = s / 16
        val z = s - 1 - a
        val square = intArrayOf(b.getPixel(a, a), b.getPixel(z, a), b.getPixel(a, z), b.getPixel(z, z)).all { it ushr 24 > 200 }
        return if (square) circle(b, s) else b
    }

    private fun circle(layer: Bitmap, s: Int): Bitmap {
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val pt = Paint(Paint.ANTI_ALIAS_FLAG)
        pt.shader = BitmapShader(layer, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(out).drawCircle(s / 2f, s / 2f, s / 2f, pt)
        return out
    }

    private fun drawNormal(raw: Drawable, c: Canvas, s: Int) {
        if (Build.VERSION.SDK_INT >= 26 && raw is AdaptiveIconDrawable) {
            val o = s / 4
            val bg = raw.background
            val fg = raw.foreground
            if (bg != null) {
                bg.setBounds(-o, -o, s + o, s + o)
                bg.draw(c)
            }
            if (fg != null) {
                fg.setBounds(-o, -o, s + o, s + o)
                fg.draw(c)
            }
        } else {
            c.drawColor(Color.WHITE)
            val inset = (s * 0.14f).toInt()
            raw.setBounds(inset, inset, s - inset, s - inset)
            raw.draw(c)
        }
    }

    private fun drawThemed(raw: Drawable, c: Canvas, s: Int) {
        c.drawColor(THEME_BG)
        val o = s / 4
        if (Build.VERSION.SDK_INT >= 33 && raw is AdaptiveIconDrawable) {
            val mono = raw.monochrome
            if (mono != null) {
                val m = mono.mutate()
                m.setTint(THEME_FG)
                m.setBounds(-o, -o, s + o, s + o)
                m.draw(c)
                return
            }
        }
        if (!Prefs.bool("force_mono")) {
            drawNormal(raw, c, s)
            return
        }
        val fg = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val fc = Canvas(fg)
        if (Build.VERSION.SDK_INT >= 26 && raw is AdaptiveIconDrawable) {
            val f = raw.foreground
            if (f != null) {
                f.setBounds(-o, -o, s + o, s + o)
                f.draw(fc)
            }
        } else {
            val i = (s * 0.2f).toInt()
            raw.setBounds(i, i, s - i, s - i)
            raw.draw(fc)
        }
        c.drawBitmap(monoOf(fg), 0f, 0f, null)
    }

    private fun monoOf(b: Bitmap): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var sum = 0f
        var cnt = 0f
        for (c in px) {
            val a = c ushr 24
            if (a == 0) continue
            sum += lum(c) * a
            cnt += a
        }
        val invert = cnt > 0f && sum / cnt > 0.6f
        val rgb = THEME_FG and 0xFFFFFF
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            if (a == 0) continue
            val l = lum(c)
            val k = if (invert) l else 1f - 0.8f * l
            val na = (a * k).toInt().coerceIn(0, 255)
            px[i] = (na shl 24) or rgb
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }

    private fun lum(c: Int): Float =
        (0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)) / 255f

    private fun drawBacked(p: IconPack, raw: Drawable, c: Canvas, s: Int, cn: ComponentName) {
        val back = p.backs[(cn.packageName.hashCode() and 0x7fffffff) % p.backs.size]
        val bd = p.drawable(back)
        if (bd != null) {
            bd.setBounds(0, 0, s, s)
            bd.draw(c)
        }
        val inner = (s * p.scale).toInt()
        val o = (s - inner) / 2
        raw.setBounds(o, o, o + inner, o + inner)
        raw.draw(c)
    }
}
