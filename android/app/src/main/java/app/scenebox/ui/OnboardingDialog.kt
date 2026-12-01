package app.scenebox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 首次使用引导：只讲三件事，避免新手一进来就被一堆卡片劝退。
 */
@Composable
fun OnboardingDialog(onFinish: () -> Unit) {
    var page by remember { mutableStateOf(0) }

    val titles = listOf("第一步：确认权限", "第二步：选一个档位", "第三步：看看有没有用")
    val bodies = listOf(
        "本工具写调度参数需要 root（KernelSU / Magisk 都行），Shizuku 可选。\n\n" +
            "打开 App 会自动检测，顶部显示 T2 · root 就说明权限通了。\n" +
            "如果显示 T1 或 T0，先点一次「一键检测权限」。",
        "去「调度」页打开「逐项自定义」，或者直接去「配置广场」点一个方案的应用。\n\n" +
            "新手建议先用「均衡」：上限 78% 左右，兼顾温度和帧率。\n" +
            "改完不需要重启，直接生效；出问题点「还原系统配置」。",
        "进游戏后回到「监测」页点「开始采样」，30 秒后能看到帧率曲线、1% low 和温度。\n\n" +
            "想对比？先采样 A，换个方案再采样 B，然后生成对比报告，可以导出成图。",
    )

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(titles[page], fontSize = 16.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(bodies[page], fontSize = 12.sp, lineHeight = 20.sp)
                Text(
                    "${page + 1} / ${titles.size}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (page < titles.size - 1) page++ else onFinish()
            }) {
                Text(if (page < titles.size - 1) "下一步" else "开始使用", fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onFinish) { Text("跳过", fontSize = 12.sp) }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
}
