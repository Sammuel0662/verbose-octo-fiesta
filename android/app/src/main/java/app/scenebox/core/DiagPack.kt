package app.scenebox.core

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 诊断包：把"为什么没效果"需要的信息全部打成一个 zip。
 * 用户点一下，发给开发者即可定位问题。不含任何账号/位置信息。
 */
object DiagPack {

    fun build(
        context: Context,
        fp: DeviceFingerprint?,
        compat: List<CompatCheck.Item>,
        extra: List<Pair<String, String>>,
    ): File? = runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = File(context.getExternalFilesDir(null), "diag").apply { mkdirs() }
        val file = File(dir, "scenebox-diag-$stamp.zip")

        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }

            put("device.txt", buildString {
                appendLine("model: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("device: ${Build.DEVICE} / ${Build.HARDWARE}")
                appendLine("android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("abi: ${Build.SUPPORTED_ABIS.joinToString(",")}")
                appendLine("kernel: " + SuShell.exec("uname -r", 6L).text().trim())
                appendLine()
                appendLine("policies:")
                fp?.policies?.forEach { p ->
                    appendLine("  ${p.name} max=${p.max} min=${p.min} steps=${p.avail.size}")
                    appendLine("    avail=${p.avail.joinToString(",")}")
                }
                appendLine()
                for ((k, v) in extra) appendLine("$k: $v")
            })

            put("nodes.txt", buildString {
                fp?.policies?.forEach { p ->
                    val base = "/sys/devices/system/cpu/cpufreq/${p.name}"
                    for (node in listOf("scaling_max_freq", "scaling_min_freq", "scaling_governor")) {
                        val path = "$base/$node"
                        append(path)
                        append(" = ")
                        append(SuShell.exec("cat $path 2>/dev/null", 6L).text().trim())
                        appendLine()
                    }
                }
                appendLine()
                appendLine("walt:")
                append(SuShell.exec("ls /proc/sys/walt 2>/dev/null | head -20", 8L).text())
                appendLine()
                appendLine("kgsl:")
                append(SuShell.exec("ls /sys/class/kgsl/kgsl-3d0/devfreq 2>/dev/null | head -10", 8L).text())
            })

            put("compat.txt", buildString {
                for (item in compat) {
                    appendLine("[${if (item.ok) "OK" else "!!"}] ${item.name} — ${item.detail}")
                }
            })

            put("scene.txt", buildString {
                val state = SceneState.detect()
                appendLine("daemon: ${state.daemonAlive}")
                appendLine("auto: ${state.autoEnabled}")
                appendLine("profile.sha256: " + SuShell.exec(
                    "sha256sum /data/data/com.omarea.vtools/files/profile.json 2>/dev/null",
                    8L,
                ).text().trim())
            })

            val log = File(context.getExternalFilesDir(null), "logs/actions.log")
            if (log.exists()) put("actions.log", log.readText().takeLast(20000))

            CrashLog.latest(context)?.let { crash ->
                put("crash.txt", crash.readText().take(20000))
            }
        }
        file
    }.getOrNull()
}
