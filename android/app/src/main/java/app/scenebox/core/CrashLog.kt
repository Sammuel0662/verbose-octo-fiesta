package app.scenebox.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃记录：把未捕获异常写到本地，方便用户导出后反馈。
 * 不联网、不上报。
 */
object CrashLog {

    private fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "logs").apply { mkdirs() }

    fun record(context: Context, thread: Thread, throwable: Throwable) {
        runCatching {
            val name = "crash-" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".txt"
            val text = buildString {
                appendLine("time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                appendLine("thread: ${thread.name}")
                appendLine("device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} / SDK ${android.os.Build.VERSION.SDK_INT}")
                appendLine()
                throwable.stackTraceToString()
            }
            File(dir(context), name).writeText(text)
        }
    }

    fun latest(context: Context): File? = try {
        dir(context).listFiles { f -> f.name.startsWith("crash-") }
            ?.maxByOrNull { it.lastModified() }
    } catch (_: Throwable) {
        null
    }

    fun all(context: Context): List<File> = try {
        dir(context).listFiles { f -> f.name.startsWith("crash-") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    } catch (_: Throwable) {
        emptyList()
    }
}
