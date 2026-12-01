package app.scenebox.core

/**
 * 兼容性检查：不猜，直接看节点在不在、能不能写。
 * 用来回答"为什么我这台机器没效果"。
 */
object CompatCheck {

    data class Item(val name: String, val ok: Boolean, val detail: String)

    fun run(fp: DeviceFingerprint?): List<CompatCheck.Item> {
        val out = mutableListOf<Item>()

        val policies = fp?.policies ?: emptyList()
        out += Item(
            "CPU 簇数量",
            policies.isNotEmpty(),
            if (policies.isEmpty()) "读不到 policy 目录"
            else "${policies.size} 个：" + policies.joinToString(" ") { "${it.name}(${it.max / 1000}MHz)" },
        )

        if (policies.isNotEmpty()) {
            val missing = policies.filter { p ->
                SuShell.exec("test -e /sys/devices/system/cpu/cpufreq/${p.name}/scaling_max_freq && echo Y", 6L).text() != "Y"
            }
            out += Item(
                "频率节点",
                missing.isEmpty(),
                if (missing.isEmpty()) "全部 policy 都有 scaling_max_freq"
                else "缺失：" + missing.joinToString(" ") { it.name },
            )

            val writable = policies.count { p ->
                SuShell.exec("test -w /sys/devices/system/cpu/cpufreq/${p.name}/scaling_max_freq && echo Y", 6L).text() == "Y"
            }
            out += Item(
                "频率可写",
                writable == policies.size,
                "$writable/${policies.size} 个 policy 可写",
            )
        }

        // walt 调度节点
        val walt = SuShell.exec("test -d /proc/sys/walt && echo Y", 6L).text() == "Y"
        out += Item(
            "WALT 调度",
            walt,
            if (walt) "存在 /proc/sys/walt（sched_boost 等可用）" else "无 WALT，相关选项会被跳过",
        )

        // core_ctl
        var coreCtl = 0
        for (p in policies) {
            val cpu = p.name.removePrefix("policy")
            if (SuShell.exec("test -d /sys/devices/system/cpu/cpu$cpu/core_ctl && echo Y", 6L).text() == "Y") coreCtl++
        }
        out += Item(
            "core_ctl",
            coreCtl > 0,
            if (coreCtl > 0) "$coreCtl 个簇支持" else "不支持（大核常驻设置会跳过）",
        )

        // GPU
        val gpu = SuShell.exec("test -e /sys/class/kgsl/kgsl-3d0/devfreq/max_freq && echo Y", 6L).text() == "Y"
        out += Item(
            "GPU 节点",
            gpu,
            if (gpu) "kgsl devfreq 可读" else "未找到 kgsl，GPU 相关选项不可用",
        )

        // 限制器
        val perfmgr = SuShell.exec("test -e /sys/module/perfmgr/parameters/perfmgr_enable && echo Y", 6L).text() == "Y"
        val glk = SuShell.exec("test -e /sys/module/migt/parameters/glk_disable && echo Y", 6L).text() == "Y"
        out += Item(
            "系统限制器",
            perfmgr || glk,
            "perfmgr=${if (perfmgr) "有" else "无"} / glk=${if (glk) "有" else "无"}",
        )

        // Scene 状态
        val state = SceneState.detect()
        out += Item(
            "Scene 联动",
            true,
            when {
                state.willApply -> "Scene 正在下发，方案会写进 profile"
                state.daemonAlive -> "Scene daemon 在跑但未启用自动调度，走直写内核"
                else -> "Scene 未运行，走直写内核"
            },
        )

        // 刷新率
        out += Item(
            "刷新率控制",
            SuShell.exec("settings get system peak_refresh_rate 2>/dev/null", 6L).text() != "null",
            "读取当前系统刷新率设置",
        )

        return out
    }
}
