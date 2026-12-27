package com.mikilauncher.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Обновления через публичные GitHub Releases.
 *
 * Проверяет https://api.github.com/repos/<GITHUB_REPO>/releases/latest и сравнивает
 * тег (например, "v1.0.1") с версией установленного приложения. Если новее —
 * скачивает APK и отдаёт его для установки.
 */
object Updater {
    /** Замените на свой репозиторий: owner/repo */
    const val GITHUB_REPO = "Reiner123/MikILauncher"

    class Release(val tag: String, val name: String, val apkUrl: String, val notes: String)

    private fun get(url: String, timeoutMs: Int = 15000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "MikILauncher/" + BuildConfig.VERSION_NAME)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Последний релиз; блокирующая функция — вызывать не в главном потоке. null при ошибке. */
    fun latest(): Release? = runCatching {
        val o = JSONObject(get("https://api.github.com/repos/$GITHUB_REPO/releases/latest"))
        val tag = o.optString("tag_name")
        val name = o.optString("name", tag)
        val notes = o.optString("body", "")
        val assets = o.optJSONArray("assets")
        var apk: String? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk", true)) {
                    apk = a.optString("browser_download_url")
                    break
                }
            }
        }
        if (tag.isNullOrBlank() || apk == null) null else Release(tag, name, apk, notes)
    }.getOrNull()

    /**
     * Сравнение версий: true, если [tag] новее установленной версии.
     * Понимает теги вида "v1.0.1", "1.0.2", "v1.1".
     */
    fun isNewer(tag: String): Boolean {
        val remote = tag.trim().removePrefix("v").removePrefix("V")
        val current = BuildConfig.VERSION_NAME
        if (remote == current) return false
        val a = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val b = current.split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Скачивает APK во внутренний кэш; возвращает файл или null. Блокирующая. */
    fun download(context: Context, url: String): File? = runCatching {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Удаляем старые APK
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "MikILauncher-update.apk")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 30000
        conn.readTimeout = 60000
        conn.setRequestProperty("User-Agent", "MikILauncher/" + BuildConfig.VERSION_NAME)
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
        if (out.length() > 100_000) out else null
    }.getOrNull()

    /** Запускает системный установщик для скачанного APK. */
    fun install(context: Context, apk: File) {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (Build.VERSION.SDK_INT >= 26) {
            // Разрешение установки неизвестных приложений — Android сам попросит.
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
