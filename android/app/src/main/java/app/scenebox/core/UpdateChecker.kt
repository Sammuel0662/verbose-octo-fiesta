package app.scenebox.core

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 更新检查：直接读 GitHub Release，不需要自建服务器、不需要 token。
 * 只比较版本号并给出发布页链接，不自动下载安装。
 */
object UpdateChecker {

    private const val REPO = "Sammuel0662/verbose-octo-fiesta"

    data class Info(
        val latest: String,
        val url: String,
        val notes: String,
    )

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")

    fun check(): Info? = runCatching {
        val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection()
            as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "SceneBox")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val obj = JSONObject(text)
        val tag = obj.optString("tag_name").removePrefix("v")
        if (tag.isBlank()) return null
        Info(
            latest = tag,
            url = obj.optString("html_url"),
            notes = obj.optString("body").take(300),
        )
    }.getOrNull()

    /** 判断是否有新版本：按数字段比较，避免 "0.10" < "0.9" 这种字符串坑 */
    fun isNewer(latest: String, current: String): Boolean {
        val a = latest.split('.').mapNotNull { it.toIntOrNull() }
        val b = current.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
