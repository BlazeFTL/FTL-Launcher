package com.spark.clone

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.Formatter
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

const val REPO_URL = "https://github.com/BlazeFTL/FTL-Launcher"
private const val API = "https://api.github.com/repos/BlazeFTL/FTL-Launcher/releases/latest"
private const val WEEK = 7L * 24 * 60 * 60 * 1000
private const val RETRY = 6L * 60 * 60 * 1000

class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String, val date: String)

object Updater {
    private var current: Activity? = null
    private var confirmIntent: Intent? = null
    private var resumeInstall: Release? = null
    private var prompt: AlertDialog? = null
    private var checking = false
    private var downloading = false
    private val ui = Handler(Looper.getMainLooper())
    private val waiting = ArrayList<(String?) -> Unit>()

    fun versionName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    fun lastChecked(): Long = Prefs.sp.getLong("update_checked", 0L)

    fun skipped(v: String): Boolean = v in Prefs.strSet("update_skipped")

    fun skip(v: String) {
        Prefs.sp.edit().putStringSet("update_skipped", HashSet(Prefs.strSet("update_skipped") + v)).apply()
    }

    fun available(c: Context): Release? {
        val s = Prefs.sp.getString("update_release", null) ?: return null
        val r = try {
            parse(JSONObject(s))
        } catch (e: Exception) {
            null
        } ?: return null
        return r.takeIf { newer(it.version, versionName(c)) }
    }

    fun info(c: Context, r: Release): String = listOf(
        "v" + versionName(c) + " \u2192 v" + r.version,
        if (r.size > 0) Formatter.formatShortFileSize(c, r.size) else "",
        r.date
    ).filter { it.isNotEmpty() }.joinToString("  \u2022  ")

    private fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    private fun parse(o: JSONObject): Release? {
        val assets = o.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk", true) } ?: return null
        return Release(
            o.getString("tag_name").removePrefix("v"),
            if (o.isNull("body")) "" else clean(o.getString("body")),
            apk.getString("browser_download_url"),
            apk.optLong("size"),
            if (apk.isNull("digest")) "" else apk.getString("digest").removePrefix("sha256:"),
            o.optString("published_at").take(10)
        )
    }

    private fun clean(s: String): String = s.lineSequence()
        .filterNot { it.startsWith("## ") || it.startsWith("**Full changelog") || it.startsWith("SHA-256") }
        .joinToString("\n") {
            it.removePrefix("### ").replace(Regex(" \\(`[0-9a-f]+`\\)$"), "").replace(Regex("^[-*] "), "\u2022 ")
        }
        .trim()

    private fun open(url: String): HttpURLConnection {
        if (!url.startsWith("https://")) throw IOException("Insecure URL")
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 15000
        con.readTimeout = 30000
        con.setRequestProperty("User-Agent", "FTL-Launcher")
        return con
    }

    fun check(done: (String?) -> Unit) {
        waiting.add(done)
        if (checking) return
        checking = true
        Prefs.sp.edit().putLong("update_attempt", System.currentTimeMillis()).apply()
        thread {
            var error: String? = null
            var body: String? = null
            try {
                val con = open(API)
                try {
                    con.setRequestProperty("Accept", "application/vnd.github+json")
                    when (val code = con.responseCode) {
                        200 -> {
                            val text = con.inputStream.bufferedReader().use { it.readText() }
                            parse(JSONObject(text))
                            body = text
                        }
                        404 -> {}
                        else -> error = "GitHub error $code"
                    }
                } finally {
                    con.disconnect()
                }
            } catch (e: Exception) {
                error = "Check failed. Are you online?"
            }
            ui.post {
                checking = false
                if (error == null) {
                    Prefs.sp.edit().putString("update_release", body).putLong("update_checked", System.currentTimeMillis()).apply()
                }
                val list = waiting.toList()
                waiting.clear()
                list.forEach { it(error) }
            }
        }
    }

    fun onHome(a: Activity) {
        onResume(a)
        val now = System.currentTimeMillis()
        if (Prefs.bool("auto_update") && now - lastChecked() >= WEEK && now - Prefs.sp.getLong("update_attempt", 0L) >= RETRY) {
            check { error ->
                if (error == null) {
                    Prefs.sp.edit().putBoolean("update_prompt", true).apply()
                    remind()
                }
            }
        }
        remind()
    }

    private fun remind() {
        val a = current as? LauncherActivity ?: return
        if (!Prefs.sp.getBoolean("update_prompt", false)) return
        Prefs.sp.edit().putBoolean("update_prompt", false).apply()
        val r = available(a) ?: return
        if (skipped(r.version) || a.isFinishing || prompt?.isShowing == true) return
        prompt = AlertDialog.Builder(a, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Update available")
            .setMessage(info(a, r) + "\n\n" + r.notes.ifEmpty { "No changelog." })
            .setPositiveButton("Update") { _, _ -> install(a, r) }
            .setNegativeButton("Never remind") { _, _ -> skip(r.version) }
            .show()
    }

    fun onResume(a: Activity) {
        current = a
        confirmIntent?.let {
            confirmIntent = null
            startConfirm(a, it)
        }
        resumeInstall?.let {
            resumeInstall = null
            if (a.packageManager.canRequestPackageInstalls()) install(a, it)
        }
    }

    fun onPause(a: Activity) {
        if (current === a) current = null
    }

    fun onDestroy(a: Activity) {
        if (a !is LauncherActivity) return
        prompt?.dismiss()
        prompt = null
    }

    fun confirm(c: Context, next: Intent) {
        val a = current
        if (a == null) confirmIntent = next else startConfirm(c, next)
    }

    private fun startConfirm(c: Context, next: Intent) {
        try {
            c.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(c, "Could not open the installer", Toast.LENGTH_LONG).show()
        }
    }

    fun install(a: Activity, r: Release) {
        if (!a.packageManager.canRequestPackageInstalls()) {
            resumeInstall = r
            Toast.makeText(a, "Allow FTL Launcher to install updates", Toast.LENGTH_LONG).show()
            a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
            return
        }
        if (downloading) return
        downloading = true
        val app = a.applicationContext
        val cancel = AtomicBoolean(false)
        val bar = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        val box = FrameLayout(a)
        box.setPadding(a.dpi(24f), a.dpi(16f), a.dpi(24f), 0)
        box.addView(bar)
        val dialog = AlertDialog.Builder(a, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Downloading v" + r.version)
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancel.set(true) }
            .show()
        thread {
            var error: String? = null
            val file = File(app.cacheDir, "update.apk")
            try {
                download(r, file, cancel) { p -> ui.post { bar.progress = p } }
                if (!cancel.get()) commit(app, file)
            } catch (e: Exception) {
                error = e.message ?: "Unknown error"
            }
            file.delete()
            ui.post {
                downloading = false
                try {
                    dialog.dismiss()
                } catch (e: Exception) {
                }
                if (error != null && !cancel.get()) Toast.makeText(app, "Update failed: $error", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun download(r: Release, file: File, cancel: AtomicBoolean, progress: (Int) -> Unit) {
        val con = open(r.url)
        try {
            if (con.responseCode != 200) throw IOException("HTTP " + con.responseCode)
            val md = MessageDigest.getInstance("SHA-256")
            var total = 0L
            var last = -1
            con.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(65536)
                    while (!cancel.get()) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        total += n
                        val p = if (r.size > 0) (total * 100 / r.size).toInt() else 0
                        if (p != last) {
                            last = p
                            progress(p)
                        }
                    }
                }
            }
            if (cancel.get()) return
            if (r.size > 0 && total != r.size) throw IOException("Incomplete download")
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (r.sha256.isNotEmpty() && !hex.equals(r.sha256, true)) throw IOException("Checksum mismatch")
        } finally {
            con.disconnect()
        }
    }

    private fun commit(c: Context, file: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(c, id, Intent(c, UpdateReceiver::class.java), flags)
                Prefs.sp.edit().putBoolean("update_relaunch", true).commit()
                session.commit(status.intentSender)
            }
        } catch (e: Exception) {
            try {
                installer.abandonSession(id)
            } catch (ignored: Exception) {
            }
            throw e
        }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(c: Context, i: Intent) {
        Prefs.init(c)
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            relaunch(c)
            return
        }
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val next = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                Updater.confirm(c, next)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_FAILURE_ABORTED -> Prefs.sp.edit().putBoolean("update_relaunch", false).apply()
            else -> {
                Prefs.sp.edit().putBoolean("update_relaunch", false).apply()
                val why = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Unknown error"
                Toast.makeText(c, "Update failed: $why", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun relaunch(c: Context) {
        if (!Prefs.sp.getBoolean("update_relaunch", false)) return
        Prefs.sp.edit().putBoolean("update_relaunch", false).apply()
        Toast.makeText(c, "Updated to v" + Updater.versionName(c), Toast.LENGTH_LONG).show()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val isHome = c.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == c.packageName
        val next = if (isHome) home else c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
        try {
            c.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }
}
