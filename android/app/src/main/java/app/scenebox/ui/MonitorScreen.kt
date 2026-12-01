package app.scenebox.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.scenebox.core.Capability
import app.scenebox.core.DeviceFingerprint
import app.scenebox.core.Diagnostics
import app.scenebox.core.SampleSession

@Composable
fun MonitorScreen(
    cap: Capability?,
    fp: DeviceFingerprint?,
    liveStatus: String,
    onRefreshStatus: () -> Unit,
    sampling: Boolean,
    sampleDuration: Int,
    sampleTicks: List<SampleSession.Tick>,
    sampleStats: List<Pair<String, String>>,
    sampleSummary: String,
    onDurationChange: (Int) -> Unit,
    samplingPaused: Boolean,
    onTogglePause: () -> Unit,
    onCancelSample: () -> Unit,
    onStartSample: () -> Unit,
    abBusy: Boolean,
    abMessage: String,
    onSampleA: () -> Unit,
    onSampleB: () -> Unit,
    onOpenReport: () -> Unit,
    localStats: List<Pair<String, String>>,
    checks: List<Diagnostics.Check>,
    diagBusy: Boolean,
    onRunDiagnostics: () -> Unit,
    logLines: List<String>,
    onRefreshLog: () -> Unit,
    onClearLog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "性能监测",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 16.dp),
        )

        MonitorCard(title = "实时状态") {
            if (liveStatus.isBlank()) {
                Text("读取中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(liveStatus, fontSize = 11.sp, lineHeight = 16.sp)
            }
            TextButton(onClick = onRefreshStatus) { Text("刷新一次", fontSize = 12.sp) }
        }

        MonitorCard(title = "详细采样") {
            Text(
                "每秒记录 fps、电池温度、CPU 温度、GPU 负载、大核频率；结束后给 P1/P5 低帧、jank 和降频次数。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (sec in listOf(30, 60, 120)) {
                    Text(
                        "${sec}s",
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clickable(enabled = !sampling) { onDurationChange(sec) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        color = if (sampleDuration == sec) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!sampling) {
                Button(onClick = onStartSample, modifier = Modifier.fillMaxWidth()) {
                    Text("开始采样（${sampleDuration} 秒）", fontSize = 13.sp)
                }
            } else {
                Text(
                    "采样中 ${sampleTicks.size}/$sampleDuration" + if (samplingPaused) "（已暂停）" else "…",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onTogglePause,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (samplingPaused) "继续" else "暂停", fontSize = 12.sp) }
                    Button(
                        onClick = onCancelSample,
                        modifier = Modifier.weight(1f),
                    ) { Text("取消", fontSize = 12.sp) }
                }
            }

            if (sampleTicks.size >= 2) {
                val maxFps = (sampleTicks.maxOf { it.fps }).coerceAtLeast(30)
                val minTemp = sampleTicks.minOf { it.cpuTemp }.coerceAtLeast(20f)
                val maxTemp = sampleTicks.maxOf { it.cpuTemp }.coerceAtLeast(minTemp + 5f)

                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.height(120.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("$maxFps", fontSize = 8.sp, color = Color(0xFF7CE38B))
                        Text("${maxFps / 2}", fontSize = 8.sp, color = Color(0xFF7CE38B))
                        Text("0", fontSize = 8.sp, color = Color(0xFF7CE38B))
                    }
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(120.dp)
                            .padding(horizontal = 4.dp),
                    ) {
                        // 网格：4 条横线
                        for (g in 0..4) {
                            val y = size.height * g / 4f
                            drawLine(
                                Color(0x22FFFFFF),
                                Offset(0f, y),
                                Offset(size.width, y),
                                strokeWidth = 1f,
                            )
                        }
                        fun line(values: List<Float>, color: Color, width: Float) {
                            var prev: Offset? = null
                            values.forEachIndexed { i, v ->
                                val x = size.width * i / (values.size - 1).coerceAtLeast(1)
                                val y = size.height - size.height * v.coerceIn(0f, 1f)
                                val point = Offset(x, y)
                                prev?.let { drawLine(color, it, point, strokeWidth = width) }
                                prev = point
                            }
                        }
                        line(sampleTicks.map { it.fps.toFloat() / maxFps }, Color(0xFF7CE38B), 3.5f)
                        line(
                            sampleTicks.map { (it.cpuTemp - minTemp) / (maxTemp - minTemp) },
                            Color(0xFFFF9800),
                            3f,
                        )
                        // 极值点
                        val maxIdx = sampleTicks.indices.maxByOrNull { sampleTicks[it].fps } ?: 0
                        val minIdx = sampleTicks.indices.minByOrNull { sampleTicks[it].fps } ?: 0
                        listOf(maxIdx, minIdx).forEach { idx ->
                            val x = size.width * idx / (sampleTicks.size - 1).coerceAtLeast(1)
                            val y = size.height - size.height * (sampleTicks[idx].fps.toFloat() / maxFps)
                            drawCircle(Color.White, radius = 3f, center = Offset(x, y))
                        }
                    }
                    Column(
                        modifier = Modifier.height(120.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${String.format("%.0f", maxTemp)}℃", fontSize = 8.sp, color = Color(0xFFFF9800))
                        Text("${String.format("%.0f", (maxTemp + minTemp) / 2)}℃", fontSize = 8.sp, color = Color(0xFFFF9800))
                        Text("${String.format("%.0f", minTemp)}℃", fontSize = 8.sp, color = Color(0xFFFF9800))
                    }
                }
                Text(
                    "左轴 FPS（绿）· 右轴 CPU 温度（橙）· 白点为最高/最低帧",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                for ((k, v) in sampleStats) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(k, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, fontSize = 11.sp)
                    }
                }
            }
            if (sampleSummary.isNotBlank()) {
                Text(sampleSummary, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        MonitorCard(title = "A/B 对比") {
            Text(
                "先在当前方案下点「对比 A」，调参后再点「对比 B」，然后生成报告（可导出成图）。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSampleA,
                    enabled = !abBusy,
                    modifier = Modifier.weight(1f),
                ) { Text("对比 A", fontSize = 12.sp) }
                Button(
                    onClick = onSampleB,
                    enabled = !abBusy,
                    modifier = Modifier.weight(1f),
                ) { Text("对比 B", fontSize = 12.sp) }
            }
            Button(
                onClick = onOpenReport,
                enabled = !abBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("生成对比报告", fontSize = 12.sp) }
            if (abMessage.isNotBlank()) {
                Text(abMessage, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        MonitorCard(title = "本机统计") {
            if (localStats.isEmpty()) {
                Text("读取中…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                for ((k, v) in localStats) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(k, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, fontSize = 11.sp)
                    }
                }
            }
            Text(
                "只统计这台设备，不联网、不上报。清数据或重装会归零。",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        MonitorCard(title = "环境检测") {
            Button(
                onClick = onRunDiagnostics,
                enabled = !diagBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (diagBusy) "检测中…" else "运行完整检测", fontSize = 13.sp)
            }
            if (checks.isEmpty()) {
                Text(
                    "检查 root、Shizuku、Scene 状态、频点表、可写性、温控与 GPU 节点",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                for (check in checks) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            if (check.ok) "✓" else "✗",
                            fontSize = 12.sp,
                            color = if (check.ok) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(check.name, fontSize = 12.sp)
                            Text(
                                check.detail,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        MonitorCard(title = "操作日志") {
            if (logLines.isEmpty()) {
                Text("还没有操作记录", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                for (line in logLines) {
                    Text(line, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRefreshLog) { Text("刷新", fontSize = 12.sp) }
                TextButton(onClick = onClearLog) { Text("清空日志", fontSize = 12.sp) }
            }
        }

        Text(
            if (cap?.canReadSceneConfig == true) "Scene 配置可读" else "Scene 配置不可读",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp),
        )
    }
}

@Composable
private fun MonitorCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
