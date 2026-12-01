package app.scenebox.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.io.File

/**
 * 一次采样会话：每秒记录 fps / 电池温度 / CPU 温度 / GPU 负载 / 大核频率，
 * 结束后算出分布指标（min/avg/max、P1/P5 低帧、jank、降频次数）。
 *
 * 设计取舍：
 *  - 直接读 sysfs 文件，不开 su（每秒起一次 su 太重，会干扰被测游戏）
 *  - fps 用 gfxinfo 累计帧数差分，P1/P5 按秒粒度算，够用且稳定
 */
object SampleSession {

    data class Tick(
        val sec: Int,
        val fps: Int,
        val batteryTemp: Float,
        val cpuTemp: Float,
        val gpuLoad: Int,
        val gpuMhz: Int,
        val bigFreqMhz: Int,
    )

    data class Result(
        val pkg: String,
        val durationSec: Int,
        val ticks: List<Tick>,
        val avgFps: Int,
        val minFps: Int,
        val maxFps: Int,
        val p1Fps: Int,
        val p5Fps: Int,
        val jankPercent: Float,
        val throttleCount: Int,
        val governor: String,
        val maxFreqs: String,
        val refreshHz: Int,
    )

    fun cpuTemp(): Float {
        var max = 0f
        runCatching {
            File("/sys/class/thermal").listFiles()?.forEach { zone ->
                if (!zone.name.startsWith("thermal_zone")) return@forEach
                val t = File(zone, "temp").readTextOrNull()?.trim()?.toIntOrNull() ?: return@forEach
                val c = if (t > 1000) t / 1000f else t.toFloat()
                if (c > 0f && c < 150f && c > max) max = c
            }
        }
        return max
    }

    fun gpuLoad(): Int = runCatching {
        File("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
            .readText().trim().filter { it.isDigit() }.toIntOrNull() ?: 0
    }.getOrDefault(0)

    /** 有些内核没有 gpu_busy_percentage，但有 clock_mhz，用它当 GPU 活跃度参考 */
    fun gpuMhz(): Int = runCatching {
        File("/sys/class/kgsl/kgsl-3d0/clock_mhz").readText().trim().toIntOrNull() ?: 0
    }.getOrDefault(0)

    fun bigCoreMhz(fp: DeviceFingerprint): Int = runCatching {
        val p = fp.policies.lastOrNull() ?: return 0
        File("/sys/devices/system/cpu/cpufreq/${p.name}/scaling_cur_freq").readText()
            .trim().toLongOrNull()?.div(1000)?.toInt() ?: 0
    }.getOrDefault(0)

    private fun File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()

    fun batteryTemp(context: Context): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return if (tenths > 0) tenths / 10f else 0f
    }

    fun governor(): String = runCatching {
        File("/sys/devices/system/cpu/cpufreq/policy0/scaling_governor").readText().trim()
    }.getOrDefault("?")

    fun maxFreqs(fp: DeviceFingerprint): String = fp.policies.joinToString("/") { p ->
        runCatching {
            File("/sys/devices/system/cpu/cpufreq/${p.name}/scaling_max_freq").readText().trim()
        }.getOrDefault("?")
    }

    fun percentile(values: List<Int>, p: Double): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
        return sorted[idx]
    }

    /** 降频判定：温度不低、且连续两秒帧率掉超过 25%，记一次 */
    fun countThrottles(ticks: List<Tick>): Int {
        var count = 0
        for (i in 2 until ticks.size) {
            val a = ticks[i - 2]
            val b = ticks[i]
            if (a.fps > 20 && b.fps < a.fps * 0.75 && b.cpuTemp >= 55f) count++
        }
        return count
    }

    fun summarize(
        pkg: String,
        duration: Int,
        ticks: List<Tick>,
        jank: Float,
        fp: DeviceFingerprint,
        refreshHz: Int,
    ): Result {
        val fps = ticks.map { it.fps }.filter { it > 0 }
        return Result(
            pkg = pkg,
            durationSec = duration,
            ticks = ticks,
            avgFps = if (fps.isEmpty()) 0 else fps.average().toInt(),
            minFps = fps.minOrNull() ?: 0,
            maxFps = fps.maxOrNull() ?: 0,
            p1Fps = percentile(fps, 0.01),
            p5Fps = percentile(fps, 0.05),
            jankPercent = jank,
            throttleCount = countThrottles(ticks),
            governor = governor(),
            maxFreqs = maxFreqs(fp),
            refreshHz = refreshHz,
        )
    }
}
