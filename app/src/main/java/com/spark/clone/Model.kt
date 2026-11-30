package com.spark.clone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject

const val WORKSPACE = -100L
const val HOTSEAT = -101L
const val COLS = 6
const val ROWS = 10
const val HOME_ROWS = 5
const val BASE = ROWS - HOME_ROWS

class AppInfo(val cn: ComponentName, val label: String)

class Item(var id: Long, var type: Int, var container: Long, var screen: Int, var x: Int, var y: Int) {
    var sx = 1
    var sy = 1
    var cn: ComponentName? = null
    var title = ""
    var widgetId = -1

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("t", type)
        put("c", container)
        put("s", screen)
        put("x", x)
        put("y", y)
        put("sx", sx)
        put("sy", sy)
        put("cn", cn?.flattenToString() ?: "")
        put("title", title)
        put("w", widgetId)
    }

    companion object {
        const val APP = 0
        const val FOLDER = 1
        const val WIDGET = 2

        fun fromJson(o: JSONObject): Item {
            val i = Item(o.getLong("id"), o.getInt("t"), o.getLong("c"), o.getInt("s"), o.getInt("x"), o.getInt("y"))
            i.sx = o.optInt("sx", 1)
            i.sy = o.optInt("sy", 1)
            val s = o.optString("cn")
            if (s.isNotEmpty()) i.cn = ComponentName.unflattenFromString(s)
            i.title = o.optString("title")
            i.widgetId = o.optInt("w", -1)
            return i
        }
    }
}

object Model {
    val apps = ArrayList<AppInfo>()
    val items = ArrayList<Item>()
    private var nextId = 1L

    fun init(ctx: Context) {
        loadApps(ctx)
        loadItems(ctx)
    }

    fun newId(): Long = nextId++

    fun loadApps(ctx: Context) {
        val la = ctx.getSystemService(LauncherApps::class.java)
        val list = la.getActivityList(null, Process.myUserHandle())
        apps.clear()
        for (i in list) apps.add(AppInfo(i.componentName, i.label.toString()))
        apps.sortWith { a, b -> a.label.compareTo(b.label, true) }
    }

    fun label(cn: ComponentName): String = apps.firstOrNull { it.cn == cn }?.label ?: cn.shortClassName

    fun visibleApps(): List<AppInfo> {
        val h = Prefs.strSet("hidden")
        return apps.filter { it.cn.flattenToString() !in h }
    }

    fun loadItems(ctx: Context) {
        items.clear()
        val s = Prefs.sp.getString("layout", null)
        if (s != null) {
            try {
                val a = JSONArray(s)
                for (i in 0 until a.length()) items.add(Item.fromJson(a.getJSONObject(i)))
            } catch (e: Exception) {
                items.clear()
            }
        } else {
            defaultLayout(ctx)
        }
        if (!Prefs.sp.getBoolean("grid10", false)) {
            if (s != null) for (i in items) if (i.container == WORKSPACE) i.y += BASE
            Prefs.sp.edit().putBoolean("grid10", true).apply()
        }
        nextId = (items.maxOfOrNull { it.id } ?: 0L) + 1
        val valid = apps.map { it.cn }.toSet()
        items.removeAll { it.type == Item.APP && (it.cn == null || it.cn !in valid) }
        normalize()
        save()
    }

    fun save() {
        val a = JSONArray()
        for (i in items) a.put(i.toJson())
        Prefs.sp.edit().putString("layout", a.toString()).apply()
    }

    private fun defaultLayout(ctx: Context) {
        val pm = ctx.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent("android.media.action.IMAGE_CAPTURE"),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)
        )
        var x = 0
        for (intent in intents) {
            val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ?: continue
            val app = apps.firstOrNull { it.cn.packageName == pkg } ?: continue
            if (items.any { it.cn == app.cn }) continue
            val i = Item(newId(), Item.APP, HOTSEAT, 0, x, 0)
            i.cn = app.cn
            i.title = app.label
            items.add(i)
            x++
            if (x >= COLS) break
        }
    }

    fun normalize() {
        val folders = items.filter { it.type == Item.FOLDER }
        for (f in folders) {
            val kids = items.filter { it.container == f.id }.sortedBy { it.x }
            if (kids.size >= 2) {
                kids.forEachIndexed { idx, k ->
                    k.x = idx
                    k.y = 0
                    k.screen = 0
                }
            } else {
                items.remove(f)
                if (kids.size == 1) {
                    val k = kids[0]
                    k.container = f.container
                    k.screen = f.screen
                    k.x = f.x
                    k.y = f.y
                }
            }
        }
        val ids = items.filter { it.type == Item.FOLDER }.map { it.id }.toSet()
        items.removeAll { it.container > 0 && it.container !in ids }
        val used = items.filter { it.container == WORKSPACE }.map { it.screen }.toSortedSet()
        val map = HashMap<Int, Int>()
        var n = 0
        for (s in used) map[s] = n++
        for (i in items) if (i.container == WORKSPACE) i.screen = map[i.screen] ?: 0
    }

    fun reorganize(): Boolean {
        val ws = items.filter { it.container == WORKSPACE }
        val widgets = ws.filter { it.type == Item.WIDGET }
        val movable = ws.filter { it.type != Item.WIDGET }.sortedWith(compareBy<Item>({ it.screen }, { it.y }, { it.x }))
        var changed = false
        var screen = 0
        var idx = 0
        for (m in movable) {
            while (true) {
                if (idx >= COLS * HOME_ROWS) {
                    screen++
                    idx = 0
                }
                val x = idx % COLS
                val y = BASE + idx / COLS
                if (widgets.none { w -> w.screen == screen && x >= w.x && x < w.x + w.sx && y >= w.y && y < w.y + w.sy }) break
                idx++
            }
            val x = idx % COLS
            val y = BASE + idx / COLS
            if (m.screen != screen || m.x != x || m.y != y) {
                changed = true
                m.screen = screen
                m.x = x
                m.y = y
            }
            idx++
        }
        return changed
    }

    fun pages(): Int {
        var m = 0
        for (i in items) if (i.container == WORKSPACE) m = maxOf(m, i.screen + 1)
        return maxOf(m, 1)
    }

    fun folderKids(id: Long): List<Item> = items.filter { it.container == id }.sortedBy { it.x }

    fun itemAt(container: Long, screen: Int, x: Int, y: Int, ignore: Item?): Item? {
        for (i in items) {
            if (i === ignore || i.container != container) continue
            if (container == WORKSPACE && i.screen != screen) continue
            if (x >= i.x && x < i.x + i.sx && y >= i.y && y < i.y + i.sy) return i
        }
        return null
    }

    fun areaFree(container: Long, screen: Int, x: Int, y: Int, sx: Int, sy: Int, ignore: Item?): Boolean {
        for (i in items) {
            if (i === ignore || i.container != container) continue
            if (container == WORKSPACE && i.screen != screen) continue
            if (x < i.x + i.sx && x + sx > i.x && y < i.y + i.sy && y + sy > i.y) return false
        }
        return true
    }

    fun findSpace(sx: Int, sy: Int): Triple<Int, Int, Int>? {
        if (sx > COLS || sy > ROWS) return null
        for (s in 0..pages()) {
            val ys = (BASE..ROWS - sy).toList() + (0 until minOf(BASE, ROWS - sy + 1)).toList()
            for (y in ys) {
                for (x in 0..COLS - sx) {
                    if (areaFree(WORKSPACE, s, x, y, sx, sy, null)) return Triple(s, x, y)
                }
            }
        }
        return null
    }

    fun addApp(cn: ComponentName): Boolean {
        val t = findSpace(1, 1) ?: return false
        val i = Item(newId(), Item.APP, WORKSPACE, t.first, t.second, t.third)
        i.cn = cn
        i.title = label(cn)
        items.add(i)
        return true
    }
}
