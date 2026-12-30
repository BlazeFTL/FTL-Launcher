package com.spark.clone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.util.stream.Collectors
import kotlin.math.abs

const val WORKSPACE = -100L
const val HOTSEAT = -101L
const val COLS = 6
const val ROWS = 10
const val HOME_ROWS = 5
const val BASE = ROWS - HOME_ROWS
const val MAX_GRID = 10

fun fitCols(cols: Int, count: Int): Int {
    val max = count.coerceIn(1, MAX_GRID)
    val min = ((count + MAX_GRID - 1) / MAX_GRID).coerceIn(1, max)
    return cols.coerceIn(min, max)
}

fun fitRows(cols: Int, count: Int): Int = ((count + cols - 1) / cols).coerceIn(1, MAX_GRID)

class AppInfo(val cn: ComponentName, val label: String)

class Item(var id: Long, var type: Int, var container: Long, var screen: Int, var x: Int, var y: Int) {
    var sx = 1
    var sy = 1
    var cn: ComponentName? = null
    var title = ""
    var widgetId = -1
    var gridCols = 0
    var gridRows = 0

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
        put("gc", gridCols)
        put("gr", gridRows)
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
            i.gridCols = o.optInt("gc", 0).coerceIn(0, MAX_GRID)
            i.gridRows = o.optInt("gr", 0).coerceIn(0, MAX_GRID)
            return i
        }
    }
}

object Model {
    val apps = ArrayList<AppInfo>()
    val items = ArrayList<Item>()
    private var nextId = 1L
    var topRows = 0
    private val byLabel = Comparator<AppInfo> { a, b -> a.label.compareTo(b.label, true) }

    fun init(ctx: Context) {
        loadApps(ctx)
        loadItems(ctx)
    }

    fun newId(): Long = nextId++

    fun loadApps(ctx: Context) {
        val la = ctx.getSystemService(LauncherApps::class.java)
        val loaded = la.getActivityList(null, Process.myUserHandle()).parallelStream()
            .map { AppInfo(it.componentName, it.label.toString()) }
            .collect(Collectors.toList())
        apps.clear()
        apps.addAll(loaded)
        apps.sortWith(byLabel)
    }

    fun updatePackage(ctx: Context, pkg: String) {
        val la = ctx.getSystemService(LauncherApps::class.java)
        apps.removeAll { it.cn.packageName == pkg }
        for (i in la.getActivityList(pkg, Process.myUserHandle())) apps.add(AppInfo(i.componentName, i.label.toString()))
        apps.sortWith(byLabel)
    }

    fun label(cn: ComponentName): String = apps.firstOrNull { it.cn == cn }?.label
        ?: items.firstOrNull { it.cn == cn && it.title.isNotEmpty() }?.title
        ?: cn.shortClassName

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
                defaultLayout(ctx)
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
        removeApps { it.type == Item.APP && (it.cn == null || it.cn !in valid) }
        normalize()
        save()
    }

    fun save(): Boolean {
        val a = JSONArray()
        for (i in items) a.put(i.toJson())
        val s = a.toString()
        if (s == Prefs.sp.getString("layout", null)) return false
        Prefs.sp.edit().putString("layout", s).apply()
        return true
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
        normalizeFolders()
        compactScreens()
    }

    private fun normalizeFolders() {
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
    }

    private fun compactScreens() {
        val used = (items.filter { it.container == WORKSPACE }.map { it.screen } + 0).toSortedSet()
        val map = HashMap<Int, Int>()
        var n = 0
        for (s in used) map[s] = n++
        for (i in items) if (i.container == WORKSPACE) i.screen = map[i.screen] ?: 0
    }

    fun removeApps(gone: (Item) -> Boolean) {
        fun shiftable() = items.filter { it.container == WORKSPACE && it.screen > 0 && it.type != Item.WIDGET }
        val before = shiftable().groupBy({ it.screen }, { it.y * COLS + it.x })
        if (!items.removeAll(gone)) return
        normalizeFolders()
        if (!Prefs.bool("fill_gaps")) return
        val after = shiftable().groupBy { it.screen }
        for ((screen, cells) in before) {
            val left = (after[screen] ?: continue).sortedBy { it.y * COLS + it.x }
            val slots = cells.sorted()
            left.forEachIndexed { i, item ->
                item.x = slots[i] % COLS
                item.y = slots[i] / COLS
            }
        }
    }

    fun minRow(container: Long, screen: Int): Int = if (container == WORKSPACE && screen == 0) topRows else 0

    fun clearHeader(): Boolean {
        val covered = items.filter { it.container == WORKSPACE && it.screen == 0 && it.y < topRows }
            .sortedWith(compareBy<Item>({ it.y }, { it.x }))
        for (item in covered) {
            var best: IntArray? = null
            var bd = Int.MAX_VALUE
            for (y in topRows..ROWS - item.sy) {
                for (x in 0..COLS - item.sx) {
                    if (!areaFree(WORKSPACE, 0, x, y, item.sx, item.sy, item)) continue
                    val d = (y - item.y) * COLS + abs(x - item.x)
                    if (d < bd) {
                        bd = d
                        best = intArrayOf(x, y)
                    }
                }
            }
            val spot = best
            if (spot != null) {
                item.x = spot[0]
                item.y = spot[1]
            } else {
                val t = findSpace(item.sx, item.sy, 1) ?: continue
                item.screen = t.first
                item.x = t.second
                item.y = t.third
            }
        }
        if (covered.isEmpty()) return false
        return save()
    }

    fun makeRoom(container: Long, screen: Int, x: Int, y: Int, sx: Int, sy: Int, ignore: Item?, pushRight: Boolean): Map<Item, IntArray>? {
        val rows = if (container == HOTSEAT) 1 else ROWS
        if (x + sx > COLS || y + sy > rows || y < minRow(container, screen)) return null
        val others = items.filter { it !== ignore && it.container == container && (container != WORKSPACE || it.screen == screen) }
        val hit = others.filter { x < it.x + it.sx && x + sx > it.x && y < it.y + it.sy && y + sy > it.y }
        if (hit.isEmpty()) return emptyMap()
        if (hit.any { it.type == Item.WIDGET }) return null
        val minY = if (container == WORKSPACE && screen == 0) maxOf(topRows, minOf(BASE, y)) else 0
        fun at(cx: Int, cy: Int) = others.firstOrNull { cx >= it.x && cx < it.x + it.sx && cy >= it.y && cy < it.y + it.sy }
        fun free(cx: Int, cy: Int) = cx in 0 until COLS && cy in minY until rows && at(cx, cy) == null &&
            !(cx >= x && cx < x + sx && cy >= y && cy < y + sy)
        if (sx == 1 && sy == 1) {
            val first = hit[0]
            fun shiftTo(dir: Int, d: Int): Map<Item, IntArray>? {
                if (!free(x + dir * d, y)) return null
                val run = (1 until d).map { at(x + dir * it, y) }
                if (run.any { it == null || it.type == Item.WIDGET }) return null
                val moves = HashMap<Item, IntArray>()
                moves[first] = intArrayOf(x + dir, y)
                run.forEachIndexed { k, m -> moves[m!!] = intArrayOf(x + dir * (k + 2), y) }
                return moves
            }
            val origin = ignore?.takeIf { it.container == container && (container != WORKSPACE || it.screen == screen) && it.y == y }
            if (origin != null) {
                val dir = if (origin.x < x) -1 else 1
                for (d in 1..abs(origin.x - x)) shiftTo(dir, d)?.let { return it }
            }
            val side = if (pushRight) 1 else -1
            for ((dx, dy) in listOf(side to 0, -side to 0, 0 to -1, 0 to 1)) {
                if (free(x + dx, y + dy)) return mapOf(first to intArrayOf(x + dx, y + dy))
            }
            for (d in 2 until COLS) {
                for (dir in intArrayOf(side, -side)) shiftTo(dir, d)?.let { return it }
            }
        }
        val moves = HashMap<Item, IntArray>()
        val taken = HashSet<Int>()
        for (h in hit) {
            var best: IntArray? = null
            var bd = Int.MAX_VALUE
            for (cy in minY until rows) {
                for (cx in 0 until COLS) {
                    if (!free(cx, cy) || cy * COLS + cx in taken) continue
                    val d = abs(cx - h.x) + abs(cy - h.y)
                    if (d < bd) {
                        bd = d
                        best = intArrayOf(cx, cy)
                    }
                }
            }
            val b = best ?: return null
            taken.add(b[1] * COLS + b[0])
            moves[h] = b
        }
        return moves
    }

    private fun dropIntoGaps(movable: List<Item>): Boolean {
        var changed = false
        for (item in movable) {
            for (y in ROWS - 1 downTo maxOf(item.y + 1, BASE)) {
                val x = (0 until COLS).firstOrNull { areaFree(WORKSPACE, 0, it, y, 1, 1, null) } ?: continue
                item.x = x
                item.y = y
                changed = true
                break
            }
        }
        return changed
    }

    fun reorganize(screen: Int): Boolean {
        val ws = items.filter { it.container == WORKSPACE && it.screen == screen }
        val widgets = ws.filter { it.type == Item.WIDGET }
        val movable = ws.filter { it.type != Item.WIDGET }.sortedWith(compareBy<Item>({ it.y }, { it.x }))
        if (screen == 0) return dropIntoGaps(movable)
        val cells = ArrayList<IntArray>()
        for (y in 0 until ROWS) for (x in 0 until COLS) cells.add(intArrayOf(x, y))
        val free = cells.filter { c -> widgets.none { w -> c[0] >= w.x && c[0] < w.x + w.sx && c[1] >= w.y && c[1] < w.y + w.sy } }
        var changed = false
        for ((i, m) in movable.withIndex()) {
            val c = free.getOrNull(i) ?: break
            if (m.x != c[0] || m.y != c[1]) {
                changed = true
                m.x = c[0]
                m.y = c[1]
            }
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

    fun findSpace(sx: Int, sy: Int, from: Int = 0): Triple<Int, Int, Int>? {
        if (sx > COLS || sy > ROWS) return null
        for (s in from..maxOf(from, pages())) {
            val ys = if (s == 0) (maxOf(BASE, topRows)..ROWS - sy).toList() + (topRows until minOf(BASE, ROWS - sy + 1)).toList() else (0..ROWS - sy).toList()
            for (y in ys) {
                for (x in 0..COLS - sx) {
                    if (areaFree(WORKSPACE, s, x, y, sx, sy, null)) return Triple(s, x, y)
                }
            }
        }
        return null
    }

    fun addApp(cn: ComponentName): Boolean {
        val t = findSpace(1, 1, 1) ?: return false
        val i = Item(newId(), Item.APP, WORKSPACE, t.first, t.second, t.third)
        i.cn = cn
        i.title = label(cn)
        items.add(i)
        return true
    }
}
