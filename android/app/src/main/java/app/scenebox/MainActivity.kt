package app.scenebox

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.scenebox.community.PlazaRepo
import app.scenebox.core.Capability
import app.scenebox.core.ActionLog
import app.scenebox.core.CapabilityProbe
import app.scenebox.core.DeviceInfoFull
import app.scenebox.core.Diagnostics
import app.scenebox.core.DisplayControl
import app.scenebox.core.AppGovernance
import app.scenebox.core.AutoSwitch
import app.scenebox.core.RecipeStore
import app.scenebox.core.ReportExporter
import app.scenebox.core.SampleStore
import app.scenebox.core.CompatCheck
import app.scenebox.core.CrashLog
import app.scenebox.core.DiagPack
import app.scenebox.core.LocalStats
import app.scenebox.core.SampleSession
import app.scenebox.core.SamplingOverlay
import app.scenebox.core.UpdateChecker
import app.scenebox.hud.HudService
import app.scenebox.core.DeviceFingerprint
import app.scenebox.core.ShizukuBridge
import app.scenebox.sbox.ExportService
import app.scenebox.sbox.CleanupService
import app.scenebox.sbox.ImportService
import app.scenebox.core.PatchTextParser
import app.scenebox.core.SceneFiles
import app.scenebox.core.SnapshotService
import app.scenebox.core.FpsSampler
import app.scenebox.core.LiveStatus
import app.scenebox.core.NodeBrowser
import app.scenebox.core.PerfMonitor
import app.scenebox.core.SceneState
import app.scenebox.core.SysfsApply
import app.scenebox.core.ProfileService
import app.scenebox.core.SystemReset
import app.scenebox.core.SuShell
import app.scenebox.sbox.SboxBundle
import app.scenebox.sbox.SboxStore
import app.scenebox.ui.GuideScreen
import app.scenebox.ui.HomeScreen
import app.scenebox.ui.MainTabs
import app.scenebox.ui.MonitorScreen
import app.scenebox.ui.ReportScreen
import app.scenebox.ui.AppsScreen
import app.scenebox.ui.NodeScreen
import app.scenebox.ui.OnboardingDialog
import app.scenebox.ui.ScheduleEditorScreen
import app.scenebox.ui.SettingsScreen
import app.scenebox.ui.PlazaScreen
import app.scenebox.ui.SceneBoxTheme
import app.scenebox.ui.StartupNoticeDialog
import app.scenebox.ui.PreviewScreen
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 边到边：让内容延伸到状态栏/手势条后面，底部不再留一条黑框
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.parseColor("#0B0F12")
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            // 系统默认会在导航栏后面画一层无对比度遮罩，看起来就是"黑框"
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        setContent {
            SceneBoxTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Root()
                }
            }
        }
    }
}

@Composable
private fun Root() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("scenebox", Context.MODE_PRIVATE) }

    var capability by remember { mutableStateOf<Capability?>(null) }
    var fingerprint by remember { mutableStateOf<DeviceFingerprint?>(null) }
    var busy by remember { mutableStateOf(true) }
    // 记住上次是否做过 root 探测：已授权的用户重启 App 后不必再点一次
    var lastTryRoot by remember { mutableStateOf(prefs.getBoolean("try_root", false)) }
    var exportBusy by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf("") }
    var exports by remember { mutableStateOf(listOf<File>()) }
    var downloads by remember { mutableStateOf(listOf<File>()) }
    var opened by remember { mutableStateOf<Pair<String, SboxBundle>?>(null) }
    var snapshotMessage by remember { mutableStateOf("") }
    var importBusy by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf("") }
    var cleanupMessage by remember { mutableStateOf("") }
    var importOk by remember { mutableStateOf<ImportService.Result?>(null) }
    var importOkName by remember { mutableStateOf("") }
    var showGuide by remember { mutableStateOf(false) }
    var showPlaza by remember { mutableStateOf(false) }
    var plazaIndex by remember { mutableStateOf<PlazaRepo.Index?>(null) }
    var plazaLoading by remember { mutableStateOf(false) }
    var plazaMessage by remember { mutableStateOf("") }
    var plazaApplying by remember { mutableStateOf(false) }
    var liveStatus by remember { mutableStateOf("") }
    var sampling by remember { mutableStateOf(false) }
    var samplingPaused by remember { mutableStateOf(false) }
    var samplingCancelled by remember { mutableStateOf(false) }
    var sampleDuration by remember { mutableStateOf(30) }
    var sampleTicks by remember { mutableStateOf(listOf<SampleSession.Tick>()) }
    var sampleStats by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var sampleSummary by remember { mutableStateOf("") }
    var customText by remember { mutableStateOf("") }
    var customBusy by remember { mutableStateOf(false) }
    var customMessage by remember { mutableStateOf("") }
    var deviceInfo by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var checks by remember { mutableStateOf(listOf<Diagnostics.Check>()) }
    var diagBusy by remember { mutableStateOf(false) }
    var logLines by remember { mutableStateOf(listOf<String>()) }
    var logVersion by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }
    var hzModes by remember { mutableStateOf(listOf<Int>()) }
    var hzMessage by remember { mutableStateOf("") }
    var nodes by remember { mutableStateOf(listOf<NodeBrowser.Node>()) }
    var nodeLoading by remember { mutableStateOf(false) }
    var nodeMessage by remember { mutableStateOf("") }
    var showSchedule by remember { mutableStateOf(false) }
    var scheduleMessage by remember { mutableStateOf("") }
    var scheduleBusy by remember { mutableStateOf(false) }
    var governors by remember { mutableStateOf(listOf<String>()) }
    var currentGovernor by remember { mutableStateOf("") }
    var hudOn by remember { mutableStateOf(false) }
    var hudMessage by remember { mutableStateOf("") }
    var autoOn by remember { mutableStateOf(false) }
    var autoRules by remember { mutableStateOf("") }
    var recipes by remember { mutableStateOf(listOf<RecipeStore.Recipe>()) }
    var showApps by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf(listOf<AppGovernance.AppInfo>()) }
    var appsLoading by remember { mutableStateOf(false) }
    var appsMessage by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf(listOf<String>()) }
    var autoCharge by remember { mutableStateOf(false) }
    var autoGame by remember { mutableStateOf(false) }
    var abA by remember { mutableStateOf<ReportExporter.Sample?>(null) }
    var abB by remember { mutableStateOf<ReportExporter.Sample?>(null) }
    var showReport by remember { mutableStateOf(false) }
    var reportMessage by remember { mutableStateOf("") }
    var abBusy by remember { mutableStateOf(false) }
    var localStats by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var compatItems by remember { mutableStateOf(listOf<CompatCheck.Item>()) }
    var compatBusy by remember { mutableStateOf(false) }
    var packMessage by remember { mutableStateOf("") }
    var crashSummary by remember { mutableStateOf("") }
    var updateMessage by remember { mutableStateOf("") }
    var showOnboarding by remember {
        mutableStateOf(!prefs.getBoolean("onboarded", false))
    }
    var noticeAccepted by remember { mutableStateOf(false) }

    fun probe(tryRoot: Boolean) {
        lastTryRoot = tryRoot
        prefs.edit().putBoolean("try_root", tryRoot).apply()
        busy = true
        scope.launch {
            val fp = withContext(Dispatchers.IO) { DeviceFingerprint.collect() }
            val cap = withContext(Dispatchers.IO) { CapabilityProbe.probe(context, tryRoot) }
            fingerprint = fp
            capability = cap
            busy = false
        }
    }

    fun refreshFiles() {
        exports = SboxStore.list(context)
        downloads = SboxStore.listDownloads(context)
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val copied = SboxStore.copyIn(context, uri)
            refreshFiles()
            if (copied != null) {
                runCatching { SboxStore.load(copied) }.onSuccess { opened = copied.name to it }
            }
        }
    }

    suspend fun runSnapshot(save: Boolean, label: String) {
        val capNow = capability ?: return
        if (!capNow.canSnapshotRestore) return
        val profile = withContext(Dispatchers.IO) { SceneFiles.profile(SuShell) }
        val result = withContext(Dispatchers.IO) {
            if (save) SnapshotService.save(context, SuShell, label, profile)
            else SnapshotService.restore(context, SuShell, label)
        }
        snapshotMessage = result.message
        ActionLog.append(context, if (save) "快照保存" else "快照恢复", "$label → ${result.message.take(50)}")
        logVersion++
    }

    suspend fun runImport(bundle: SboxBundle) {
        val capNow = capability ?: return
        importBusy = true
        importMessage = ""
        val result = withContext(Dispatchers.IO) {
            ImportService.apply(bundle, fingerprint, capNow)
        }
        importBusy = false
        importMessage = result.message
        if (result.ok) {
            importOkName = bundle.meta.name
            importOk = result
        }
    }

    suspend fun runExport() {
        val capNow = capability ?: return
        val fpNow = fingerprint ?: return
        if (!capNow.canExportScene) return
        exportBusy = true
        exportMessage = ""
        val result = withContext(Dispatchers.IO) {
            ExportService.export(
                context = context,
                fingerprint = fpNow,
                name = "本机 Scene 调度备份",
                game = "",
                style = "balance",
                description = "由 SceneBox 导出",
            )
        }
        exportBusy = false
        exportMessage = result.message
        refreshFiles()
    }

    val activityIntent = remember { (context as? android.app.Activity)?.intent }
    val autoExport = remember { activityIntent?.getBooleanExtra("export_now", false) ?: false }
    val autoSnapSave = remember { activityIntent?.getStringExtra("snap_save") }
    val autoSnapRestore = remember { activityIntent?.getStringExtra("snap_restore") }
    val autoOpen = remember { activityIntent?.getStringExtra("open_file") }
    val autoImport = remember { activityIntent?.getBooleanExtra("import_now", false) ?: false }
    val autoSystemReset = remember { activityIntent?.getBooleanExtra("system_reset", false) ?: false }
    val autoCustom = remember { activityIntent?.getStringExtra("custom_patch") }
    val autoDiag = remember { activityIntent?.getBooleanExtra("export_diag", false) ?: false }
    val autoApplyFirst = remember { activityIntent?.getBooleanExtra("apply_first", false) ?: false }
    var autoApplied by remember { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { SamplingOverlay.hide() }
    }

    // 回到前台时重新探测：用户在 Scene 里生成配置后不用手动点检测
    val hostActivity = context as? androidx.activity.ComponentActivity
    androidx.compose.runtime.DisposableEffect(hostActivity) {
        if (hostActivity == null) {
            onDispose { }
        } else {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    scope.launch { probe(true) }
                }
            }
            hostActivity.lifecycle.addObserver(observer)
            onDispose { hostActivity.lifecycle.removeObserver(observer) }
        }
    }

    LaunchedEffect(Unit) {
        LocalStats.touch(context)
        crashSummary = withContext(Dispatchers.IO) {
            CrashLog.latest(context)?.let { f ->
                f.name + " · " + f.readLines().firstOrNull { it.contains("Exception") || it.contains("Error") }
                    ?.take(60).orEmpty()
            } ?: ""
        }
        val summary = LocalStats.summary(context)
        localStats = listOf(
            "使用天数" to "${summary.activeDays} 天",
            "首次使用" to summary.firstUse,
            "最近使用" to summary.lastUse,
            "应用方案" to "${summary.applies} 次",
            "采样" to "${summary.samples} 次",
            "快照保存/恢复" to "${summary.snapshots} 次",
            "导入/导出" to "${summary.transfer} 次",
        )
        probe(true)
        refreshFiles()
    }

    // 测试/自动化入口：am start ... --ez export_now true
    LaunchedEffect(autoCustom, capability, fingerprint) {
        if (!autoCustom.isNullOrBlank() && !autoApplied && capability?.canWriteSysfs == true) {
            autoApplied = true
            customText = autoCustom
            customBusy = true
            customMessage = withContext(Dispatchers.IO) { deployCustomPatch(autoCustom, fingerprint) }
            customBusy = false
        }
    }

    LaunchedEffect(autoDiag, capability, fingerprint) {
        // 诊断不该依赖 root：capability 一就绪就允许导出
        if (autoDiag && !autoApplied && capability != null) {
            autoApplied = true
            val file = withContext(Dispatchers.IO) {
                val uid = SuShell.exec("id -u", 20L)
                ActionLog.append(context, "探测", "su id -u → code=${uid.code} text=[${uid.text().take(40)}]")
                val w = SuShell.exec("test -w /sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq && echo Y", 20L)
                ActionLog.append(context, "探测", "su test -w → code=${w.code} text=[${w.text().take(40)}]")
                DiagPack.build(context, fingerprint, CompatCheck.run(fingerprint), listOf("app" to "0.4.5"))
            }
            ActionLog.append(context, "诊断", if (file != null) "已生成 ${file.name}" else "打包失败")
            logVersion++
        }
    }

    // 自动化：--ez apply_first true 应用广场第一个方案（便于验证）
    // 依赖 capability + fingerprint + plazaIndex 三者都就绪，缺一个就直接返回，
    // 不提前置位 autoApplied，避免"第一条到达时抢跑、后面不再重试"。
    LaunchedEffect(autoApplyFirst, capability, fingerprint, plazaIndex) {
        if (!autoApplyFirst || autoApplied) return@LaunchedEffect
        if (capability?.canWriteSysfs != true) return@LaunchedEffect
        val fpNow = fingerprint ?: return@LaunchedEffect
        val index = plazaIndex
        if (index == null) {
            if (!plazaLoading) {
                plazaLoading = true
                val fetched = withContext(Dispatchers.IO) { runCatching { PlazaRepo.fetch() } }
                plazaLoading = false
                fetched.onSuccess { plazaIndex = it }
                    .onFailure { plazaMessage = "❌ ${it.message ?: "索引加载失败"}" }
            }
            return@LaunchedEffect
        }
        val item = index.categories.firstOrNull()?.items?.firstOrNull() ?: return@LaunchedEffect
        autoApplied = true
        plazaMessage = "正在应用 ${item.name}…"
        plazaMessage = withContext(Dispatchers.IO) {
            if (SceneState.detect().willApply) {
                val raw = SceneFiles.profile(SuShell)
                if (raw == null) "❌ 读不到 Scene 的 profile（需要 root）"
                else {
                    val patched = ProfileService.patch(raw, item.patch, fpNow)
                    val written = ImportService.writeProfile(patched.profile)
                    if (!written.ok) "❌ ${written.message}"
                    else "✅ 已写入 Scene 方案：${patched.changes.take(3).joinToString("、")}"
                }
            } else {
                val r = SysfsApply.apply(item.patch, fpNow)
                if (r.ok) "✅ ${r.message}" else "❌ ${r.message}"
            }
        }
    }

    fun runAbSample(tag: String) {
        val fpNow = fingerprint ?: return
        abBusy = true
        scope.launch {
            val pkg = withContext(Dispatchers.IO) { FpsSampler.foregroundPackage() }
            if (pkg == null) {
                abBusy = false
                reportMessage = "读不到前台应用"
                return@launch
            }
            val fpsList = mutableListOf<Int>()
            val temps = mutableListOf<Float>()
            var lastFrames = withContext(Dispatchers.IO) { FpsSampler.totalFrames(pkg) }
            repeat(30) {
                kotlinx.coroutines.delay(1000)
                val frames = withContext(Dispatchers.IO) { FpsSampler.totalFrames(pkg) }
                fpsList += if (lastFrames >= 0 && frames >= lastFrames) (frames - lastFrames).toInt() else 0
                lastFrames = frames
                temps += FpsSampler.temperature(context)
            }
            val valid = fpsList.filter { it in 1..240 }
            val low = withContext(Dispatchers.IO) { FpsSampler.onePercentLow(pkg) }
            val stats = withContext(Dispatchers.IO) { FpsSampler.frameStats(pkg) }
            val governor = withContext(Dispatchers.IO) {
                SuShell.exec("cat /sys/devices/system/cpu/cpufreq/policy0/scaling_governor 2>/dev/null", 8L).text().trim()
            }
            val freqs = withContext(Dispatchers.IO) {
                fpNow.policies.joinToString("/") { policy ->
                    SuShell.exec("cat /sys/devices/system/cpu/cpufreq/${policy.name}/scaling_max_freq 2>/dev/null", 6L)
                        .text().trim()
                }
            }
            val sample = ReportExporter.Sample(
                label = tag,
                fps = fpsList,
                avg = if (valid.isEmpty()) 0 else valid.average().toInt(),
                low = low,
                jank = stats?.jankPercent ?: 0f,
                maxTemp = temps.maxOrNull() ?: 0f,
                governor = governor.ifBlank { "?" },
                maxFreqs = freqs,
            )
            if (tag == "A") abA = sample else abB = sample
            reportMessage = "$tag 采样完成：均值 ${sample.avg} / 1% low ${sample.low} / 最高温 ${sample.maxTemp}℃"
            abBusy = false
            ActionLog.append(context, "对比采样", reportMessage)
            logVersion++
        }
    }

    fun startSampling() {
        val fpNow = fingerprint ?: return
        sampling = true
        samplingPaused = false
        samplingCancelled = false
        sampleTicks = emptyList()
        sampleStats = emptyList()
        sampleSummary = ""
        scope.launch {
            var curPkg = withContext(Dispatchers.IO) { FpsSampler.foregroundPackage() }
            if (curPkg == null) {
                sampling = false
                sampleSummary = "读不到前台应用，无法采样"
                return@launch
            }
            val overlayOn = withContext(Dispatchers.Main) { SamplingOverlay.show(context) }
            val ticks = mutableListOf<SampleSession.Tick>()
            var lastFrames = withContext(Dispatchers.IO) { FpsSampler.totalFrames(curPkg) }
            var collected = 0
            var skipped = 0
            var loops = 0
            // 兜底：等待用户切到游戏的时限（正常 3 秒内就切了）
            val deadline = System.currentTimeMillis() + (sampleDuration * 3L + 30L) * 1000L
            var timedOut = false
            val sampledPkgs = mutableMapOf<String, Int>()
            val selfPkg = context.packageName

            while (collected < sampleDuration) {
                kotlinx.coroutines.delay(1000)
                if (samplingCancelled) break
                if (samplingPaused) continue

                // 每 2 秒重新确认前台：用户点完开始就切到游戏了，不能一直采自己
                // 注意用独立循环计数：collected 在"自己界面"时不增长，用它判断会死锁
                loops++
                if (loops % 2 == 1) {
                    val fg = withContext(Dispatchers.IO) { FpsSampler.foregroundPackage() }
                    if (!fg.isNullOrBlank() && fg != curPkg) {
                        curPkg = fg
                        lastFrames = withContext(Dispatchers.IO) { FpsSampler.totalFrames(curPkg) }
                    }
                }

                // 采到自己 = 用户还没切走，这一秒不算数
                if (curPkg == selfPkg || curPkg.isNullOrBlank()) {
                    skipped++
                    if (System.currentTimeMillis() > deadline) {
                        timedOut = true
                        break
                    }
                    if (overlayOn) {
                        SamplingOverlay.update("等待切到游戏…已等 ${skipped}s / 点 App 内「取消」可退出")
                    }
                    continue
                }

                collected++
                val i = collected - 1
                val targetPkg = curPkg ?: selfPkg
                val frames = withContext(Dispatchers.IO) { FpsSampler.totalFrames(targetPkg) }
                val fps = if (lastFrames >= 0 && frames >= lastFrames) (frames - lastFrames).toInt() else 0
                lastFrames = frames
                val tick = SampleSession.Tick(
                    sec = i + 1,
                    fps = fps,
                    batteryTemp = SampleSession.batteryTemp(context),
                    cpuTemp = SampleSession.cpuTemp(),
                    gpuLoad = SampleSession.gpuLoad(),
                    gpuMhz = SampleSession.gpuMhz(),
                    bigFreqMhz = SampleSession.bigCoreMhz(fpNow),
                )
                ticks += tick
                sampledPkgs[targetPkg] = (sampledPkgs[targetPkg] ?: 0) + 1
                sampleTicks = ticks.toList()
                if (overlayOn) {
                    SamplingOverlay.update(
                        "FPS $fps · ${String.format("%.1f", tick.cpuTemp)}℃ · ${i + 1}/$sampleDuration",
                    )
                }
            }
            val pkg: String = sampledPkgs.maxByOrNull { it.value }?.key ?: curPkg ?: "unknown"

            if (timedOut) {
                sampling = false
                samplingPaused = false
                SamplingOverlay.hide()
                sampleTicks = emptyList()
                sampleStats = emptyList()
                sampleSummary = "⏱ 超时：等了 ${skipped}s 没有检测到游戏在前台。" +
                    "请先切到游戏，再回 App 点开始采样，或直接从悬浮窗开始。"
                return@launch
            }
            if (samplingCancelled || ticks.size < 2) {
                sampling = false
                samplingPaused = false
                SamplingOverlay.hide()
                sampleTicks = ticks.toList()
                sampleSummary = if (samplingCancelled) "已取消采样（未生成统计）" else "采样过短，没有统计"
                samplingCancelled = false
                return@launch
            }
            val stats = withContext(Dispatchers.IO) { FpsSampler.frameStats(pkg) }
            val result = SampleSession.summarize(
                pkg = pkg,
                duration = sampleDuration,
                ticks = ticks,
                jank = stats?.jankPercent ?: 0f,
                fp = fpNow,
                refreshHz = DisplayControl.current(context),
            )
            sampleStats = listOf(
                "均值 FPS" to "${result.avgFps}",
                "最低 / 最高" to "${result.minFps} / ${result.maxFps}",
                "P1 / P5 低帧" to "${result.p1Fps} / ${result.p5Fps}",
                "jank" to String.format("%.2f%%", result.jankPercent),
                "降频次数" to "${result.throttleCount}",
                "CPU 温度" to String.format(
                    "%.1f → %.1f ℃（峰值 %.1f）",
                    ticks.firstOrNull()?.cpuTemp ?: 0f,
                    ticks.lastOrNull()?.cpuTemp ?: 0f,
                    ticks.maxOfOrNull { it.cpuTemp } ?: 0f,
                ),
                "电池温度" to String.format(
                    "%.1f → %.1f ℃",
                    ticks.firstOrNull()?.batteryTemp ?: 0f,
                    ticks.lastOrNull()?.batteryTemp ?: 0f,
                ),
                "GPU 频率峰值" to "${ticks.maxOfOrNull { it.gpuMhz } ?: 0}MHz",
                "GPU 负载峰值" to "${ticks.maxOfOrNull { it.gpuLoad } ?: 0}%",
                "面板刷新率" to "${result.refreshHz}Hz",
                "采样对象" to pkg,
                "跳过的秒数" to "${skipped}s（当时在我们自己界面）",
                "方案" to "${result.governor} · ${result.maxFreqs}",
            )
            sampling = false
            samplingPaused = false
            SamplingOverlay.hide()
            sampleSummary = if (result.avgFps == 0) {
                "⚠ 该应用没有上报帧数据（很多游戏用 SurfaceView 渲染，gfxinfo 采不到），帧率指标不可信，温度/频率仍然有效。"
            } else {
                "前台 ${pkg.substringAfterLast('.')} · ${sampleDuration}s · 跳过 ${skipped}s · 数据来自 gfxinfo 帧统计"
            }
            ActionLog.append(context, "采样", "$pkg 均值${result.avgFps} P1低帧${result.p1Fps} 降频${result.throttleCount}")
            logVersion++
        }
    }

    // 实时状态：每 3 秒刷新一次频率/温度，便于观察应用方案前后的变化
    LaunchedEffect(logVersion) {
        logLines = withContext(Dispatchers.IO) { ActionLog.recent(context, 12) }
    }

    LaunchedEffect(Unit) {
        val pref = context.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
        autoCharge = pref.getBoolean("auto_charge", false)
        autoGame = pref.getBoolean("auto_game", false)
        installedApps = withContext(Dispatchers.IO) {
            runCatching { AppGovernance.listUserApps().map { it.pkg } }.getOrDefault(emptyList())
        }
        // 悬浮窗只在用户主动开启后运行；进 App 时确保不会自行启动
        val hudPrefs = context.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
        hudOn = hudPrefs.getBoolean("hud_enabled", false)
        if (!hudOn) HudService.stop(context)
        autoOn = AutoSwitch.enabled(context)
        autoRules = AutoSwitch.rulesText(context)
        recipes = withContext(Dispatchers.IO) { RecipeStore.list(context) }
        currentGovernor = withContext(Dispatchers.IO) {
            SuShell.exec("/sys/devices/system/cpu/cpufreq/policy0/scaling_governor 2>/dev/null", 8L).text().trim()
        }
        governors = withContext(Dispatchers.IO) {
            SuShell.exec(
                "cat /sys/devices/system/cpu/cpufreq/policy0/scaling_available_governors 2>/dev/null",
                8L,
            ).text().trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        }
        hzModes = DisplayControl.modes(context)
        val info = withContext(Dispatchers.IO) { DeviceInfoFull.collect(context) }
        deviceInfo = info.lines()
    }

    LaunchedEffect(fingerprint, tab) {
        if (tab != 2) return@LaunchedEffect
        val fpNow = fingerprint ?: return@LaunchedEffect
        while (true) {
            liveStatus = withContext(Dispatchers.IO) {
                LiveStatus.read(context, fpNow).text() + "\n" + PerfMonitor.read(fpNow)
            }
            kotlinx.coroutines.delay(3000)
        }
    }

    LaunchedEffect(exports, downloads) {
        val name = autoOpen
        val all = exports + downloads
        if (!name.isNullOrBlank() && opened == null && all.isNotEmpty()) {
            val file = all.firstOrNull { it.name == name } ?: all.first()
            runCatching { SboxStore.load(file) }.onSuccess { opened = file.name to it }
        }
    }

    // 自动化入口：先 open_file 打开包，再 import_now 直接导入
    // 注意 key 必须带上 capability：能力探测晚于文件加载时，只监听 opened 会漏掉
    LaunchedEffect(opened, capability) {
        val current = opened ?: return@LaunchedEffect
        if (autoImport && importMessage.isBlank() && capability?.canApplyConfig == true) {
            runImport(current.second)
        }
    }

    LaunchedEffect(capability) {
        val cap = capability ?: return@LaunchedEffect
        if (autoExport && cap.canExportScene && exportMessage.isBlank()) runExport()
        if (autoSystemReset && cap.canSnapshotRestore && cleanupMessage.isBlank()) {
            val fpNow = fingerprint
            if (fpNow != null) {
                cleanupMessage = withContext(Dispatchers.IO) { SystemReset.apply(fpNow).message }
            }
        }
        if (!autoSnapSave.isNullOrBlank() && cap.canSnapshotRestore && snapshotMessage.isBlank()) {
            runSnapshot(true, autoSnapSave)
        }
        if (!autoSnapRestore.isNullOrBlank() && cap.canSnapshotRestore && snapshotMessage.isBlank()) {
            runSnapshot(false, autoSnapRestore)
        }
    }

    BackHandler(
        enabled = showGuide || showSchedule || showPlaza || opened != null || tab != 0,
    ) {
        when {
            showGuide -> showGuide = false
            showSchedule -> showSchedule = false
            showPlaza -> showPlaza = false
            opened != null -> {
                opened = null
                importMessage = ""
            }
            tab != 0 -> tab = 0
        }
    }

    if (!noticeAccepted) {
        StartupNoticeDialog(onAccept = { noticeAccepted = true })
    }

    if (noticeAccepted && showOnboarding) {
        OnboardingDialog(onFinish = {
            showOnboarding = false
            prefs.edit().putBoolean("onboarded", true).apply()
        })
    }

    if (showGuide) {
        GuideScreen(onBack = { showGuide = false })
        return
    }

    if (showApps) {
        AppsScreen(
            apps = apps,
            loading = appsLoading,
            message = appsMessage,
            onRefresh = {
                appsLoading = true
                scope.launch {
                    apps = withContext(Dispatchers.IO) { AppGovernance.loadApps(context) }
                    appsLoading = false
                    appsMessage = "已加载 ${apps.size} 个应用"
                }
            },
            onSuspend = { pkg ->
                scope.launch {
                    appsMessage = withContext(Dispatchers.IO) { AppGovernance.suspend(pkg) }
                    ActionLog.append(context, "治理", appsMessage)
                    logVersion++
                }
            },
            onUnsuspend = { pkg ->
                scope.launch {
                    appsMessage = withContext(Dispatchers.IO) { AppGovernance.unsuspend(pkg) }
                }
            },
            onStandby = { pkg, bucket ->
                scope.launch {
                    appsMessage = withContext(Dispatchers.IO) { AppGovernance.setStandby(pkg, bucket) }
                }
            },
            onBack = { showApps = false },
        )
        return
    }

    if (showReport) {
        ReportScreen(
            device = fingerprint?.model ?: "未知机型",
            a = abA,
            b = abB,
            message = reportMessage,
            onExport = {
                val a = abA
                val b = abB
                if (a != null && b != null) {
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            ReportExporter.export(context, a, b, fingerprint?.model ?: "")
                        }
                        reportMessage = if (file != null) "已保存到相册：${file.name}" else "导出失败"
                        ActionLog.append(context, "报告", reportMessage)
                        logVersion++
                    }
                }
            },
            onBack = { showReport = false },
        )
        return
    }

    if (showSchedule) {
        ScheduleEditorScreen(
            policies = fingerprint?.policies ?: emptyList(),
            governors = governors,
            currentGovernor = currentGovernor,
            recipes = recipes,
            onSaveRecipe = { name, body ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RecipeStore.save(context, name, body) }
                    recipes = withContext(Dispatchers.IO) { RecipeStore.list(context) }
                    scheduleMessage = if (ok) "已保存配方：$name" else "保存失败"
                    ActionLog.append(context, "配方", "保存 $name")
                    logVersion++
                }
            },
            onApplyRecipe = { name ->
                scope.launch {
                    val body = withContext(Dispatchers.IO) {
                        RecipeStore.list(context).firstOrNull { it.name == name }?.body
                    }
                    if (body != null) {
                        scheduleMessage = withContext(Dispatchers.IO) {
                            val fpNow = fingerprint
                            if (fpNow == null) "❌ 缺少频点表"
                            else deployPatchList(RecipeStore.decode(body), fpNow)
                        }
                    }
                }
            },
            onDeleteRecipe = { name ->
                scope.launch {
                    withContext(Dispatchers.IO) { RecipeStore.delete(context, name) }
                    recipes = withContext(Dispatchers.IO) { RecipeStore.list(context) }
                }
            },
            message = scheduleMessage,
            busy = scheduleBusy,
            onBack = { showSchedule = false },
            onApply = { patch, summary ->
                scheduleBusy = true
                scheduleMessage = "应用中…"
                scope.launch {
                    val fpNow = fingerprint
                    val result = withContext(Dispatchers.IO) {
                        if (fpNow == null) "❌ 缺少频点表"
                        else deployPatchList(patch, fpNow)
                    }
                    scheduleBusy = false
                    scheduleMessage = result
                    ActionLog.append(context, "逐项", "$summary → ${result.take(50)}")
                    logVersion++
                }
            },
        )
        return
    }

    if (showPlaza) {
        PlazaScreen(
            index = plazaIndex,
            loading = plazaLoading,
            message = plazaMessage,
            onRefresh = {
                plazaLoading = true
                plazaMessage = ""
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { PlazaRepo.fetch() }
                    }
                    plazaLoading = false
                    result.onSuccess { plazaIndex = it }
                        .onFailure { plazaMessage = "❌ 加载失败：${it.message ?: "未知错误"}" }
                }
            },
            applying = plazaApplying,
            canApply = capability?.canWriteSysfs == true,
            onApply = { item ->
                val fpNow = fingerprint
                plazaApplying = true
                plazaMessage = "正在应用 ${item.name}…"
                scope.launch {
                    val message = withContext(Dispatchers.IO) {
                        if (fpNow == null) return@withContext "❌ 缺少本机频点表"
                        if (SceneState.detect().willApply) {
                            // Scene 会下发：写 profile 补丁，避免被它覆盖
                            val raw = SceneFiles.profile(SuShell)
                                ?: return@withContext "❌ 读不到 Scene 的 profile（需要 root）"
                            val patched = ProfileService.patch(raw, item.patch, fpNow)
                            if (patched.changes.isEmpty()) return@withContext "❌ 没有可应用的项"
                            val written = ImportService.writeProfile(patched.profile)
                            if (!written.ok) return@withContext "❌ ${written.message}"
                            "✅ 已写入 Scene 方案（Scene 会自动下发）：" +
                                "${patched.changes.take(3).joinToString("、")}" +
                                "\n原配置已备份：${written.backupName}"
                        } else {
                            // Scene 自动调度关着：直接写内核，写了就生效
                            val r = SysfsApply.apply(item.patch, fpNow)
                            if (!r.ok) "❌ ${r.message}"
                            else "✅ ${r.message}\n（Scene 自动调度未启用，已直接写内核）"
                        }
                    }
                    plazaApplying = false
                    plazaMessage = message
                    ActionLog.append(context, "广场", "${item.name} → ${message.take(50)}")
                    logVersion++
                }
            },
            onCopyPatch = { item ->
                val text = item.patch.joinToString("\n") { (k, v) ->
                    when {
                        k == "governor" -> "governor $v"
                        k == "limits" -> if (v == "off") "关限制器" else "开限制器"
                        k == "sched_boost" -> "boost $v"
                        k.startsWith("cpu_max_pct_p") ->
                            "上限 p" + k.removePrefix("cpu_max_pct_p") + " ${v}%"
                        k.startsWith("cpu_min_pct_p") ->
                            "下限 p" + k.removePrefix("cpu_min_pct_p") + " ${v}%"
                        else -> "$k=$v"
                    }
                }
                val full = "${item.name}\n" + text
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("SceneBox", full))
                plazaMessage = "✅ 参数已复制，可直接贴到群里"
            },
            onDownload = { item ->
                plazaMessage = "正在下载 ${item.name}…"
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { PlazaRepo.download(context, item) }
                    }
                    result.onSuccess { file ->
                        refreshFiles()
                        plazaMessage = "✅ 已下载，正在打开预览"
                        runCatching { SboxStore.load(file) }.onSuccess {
                            opened = file.name to it
                            showPlaza = false
                        }
                    }.onFailure { plazaMessage = "❌ 下载失败：${it.message}" }
                }
            },
            onOpenGuide = { url ->
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onBack = { showPlaza = false },
        )
        return
    }

    LaunchedEffect(showPlaza) {
        if (showPlaza && plazaIndex == null && !plazaLoading) {
            plazaLoading = true
            val result = withContext(Dispatchers.IO) { runCatching { PlazaRepo.fetch() } }
            plazaLoading = false
            result.onSuccess { plazaIndex = it }.onFailure { plazaMessage = "❌ 加载失败：${it.message ?: "未知错误"}" }
        }
    }

    val current = opened
    if (current == null) {
    MainTabs(
        tab = tab,
        onTabChange = { tab = it },
        home = {
    HomeScreen(
        cap = capability,
        fp = fingerprint,
        busy = busy,
        exportBusy = exportBusy,
        exportMessage = exportMessage,
        onExport = { scope.launch { runExport() } },
        onRequestShizuku = {
            ShizukuBridge.request { granted ->
                if (granted) {
                    scope.launch { probe(lastTryRoot) }
                }
            }
        },
        onProbeRoot = { probe(true) },
        onRefresh = { probe(true) },
        onOpenGuide = { showGuide = true },
        onOpenPlaza = {
            showPlaza = true
            if (plazaIndex == null && !plazaLoading) {
                plazaLoading = true
                plazaMessage = ""
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { PlazaRepo.fetch() } }
                    plazaLoading = false
                    result.onSuccess { plazaIndex = it }
                        .onFailure { plazaMessage = "❌ 加载失败：${it.message ?: "未知错误"}" }
                }
            }
        },
        cleanupMessage = cleanupMessage,
        liveStatus = liveStatus,
        sampling = sampling,
        sampleCount = sampleTicks.size,
        sampleFps = sampleTicks.map { it.fps },
        sampleSummary = sampleSummary,
        deviceInfo = deviceInfo,
        checks = checks,
        diagBusy = diagBusy,
        onRunDiagnostics = {
            diagBusy = true
            scope.launch {
                val fpNow = fingerprint
                checks = withContext(Dispatchers.IO) {
                    Diagnostics.run(context, fpNow, capability)
                }
                diagBusy = false
                ActionLog.append(context, "检测", "运行环境自检 ${checks.count { it.ok }}/${checks.size} 通过")
                logVersion++
            }
        },
        logLines = logLines,
        onRefreshLog = { logVersion++ },
        onClearLog = {
            scope.launch {
                withContext(Dispatchers.IO) { ActionLog.clear(context) }
                logVersion++
            }
        },
        onOpenScene = {
            runCatching {
                val intent = context.packageManager.getLaunchIntentForPackage("com.omarea.vtools")
                if (intent != null) context.startActivity(intent)
            }
        },
        onOpenSchedule = { showSchedule = true },
        onStartSample = { startSampling() },
        onRefreshStatus = {
            val fpNow = fingerprint
            if (fpNow != null) {
                scope.launch {
                    liveStatus = withContext(Dispatchers.IO) {
                LiveStatus.read(context, fpNow).text() + "\n" + PerfMonitor.read(fpNow)
            }
                }
            }
        },
        onCleanup = { action ->
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    when (action) {
                        "downloads" -> CleanupService.clearDownloads(context)
                        "snapshots" -> CleanupService.clearSnapshots(context)
                        "system" -> {
                            val fpNow = fingerprint
                            if (fpNow == null) {
                                CleanupService.Result(false, "缺少本机指纹，无法还原")
                            } else {
                                val r = SystemReset.apply(fpNow)
                                CleanupService.Result(r.ok, r.message)
                            }
                        }
                        else -> CleanupService.restoreLatestBackup()
                    }
                }
                cleanupMessage = result.message
                refreshFiles()
            }
        },
        snapshotMessage = snapshotMessage,
        onSnapshotSave = { label -> scope.launch { runSnapshot(true, label) } },
        onSnapshotRestore = { label -> scope.launch { runSnapshot(false, label) } },
        exports = exports,
        downloads = downloads,
        onImportFile = { filePicker.launch(arrayOf("*/*")) },
        onOpenFile = { file ->
            runCatching { SboxStore.load(file) }.onSuccess { bundle ->
                opened = file.name to bundle
            }
        },
    )
        },
        nodes = {
            NodeScreen(
                groups = NodeBrowser.groups,
                nodes = nodes,
                loading = nodeLoading,
                message = nodeMessage,
                onLoadGroup = { prefix ->
                    nodeLoading = true
                    nodeMessage = ""
                    scope.launch {
                        nodes = withContext(Dispatchers.IO) { NodeBrowser.list(prefix) }
                        nodeLoading = false
                        nodeMessage = if (nodes.isEmpty()) "这一类没读到可写节点"
                        else "已加载 ${nodes.size} 个节点：" + prefix
                    }
                },
                onApply = { path, value ->
                    scope.launch {
                        val fpNow = fingerprint
                        if (fpNow == null) {
                            nodeMessage = "缺少频点表"
                        } else {
                            val r = withContext(Dispatchers.IO) {
                                SysfsApply.apply(listOf("raw:$path" to value), fpNow)
                            }
                            nodeMessage = (if (r.ok) "✅ " else "❌ ") + r.message
                            ActionLog.append(context, "节点", "$path = $value → ${r.message.take(40)}")
                            logVersion++
                        }
                    }
                },
            )
        },
        monitor = {
            MonitorScreen(
                cap = capability,
                fp = fingerprint,
                liveStatus = liveStatus,
                onRefreshStatus = {
                    val fpNow = fingerprint
                    if (fpNow != null) {
                        scope.launch {
                            liveStatus = withContext(Dispatchers.IO) {
                                LiveStatus.read(context, fpNow).text() + "\n" + PerfMonitor.read(fpNow)
                            }
                        }
                    }
                },
                sampling = sampling,
                sampleDuration = sampleDuration,
                sampleTicks = sampleTicks,
                sampleStats = sampleStats,
                sampleSummary = sampleSummary,
                onDurationChange = { sampleDuration = it },
                samplingPaused = samplingPaused,
                onTogglePause = {
                    samplingPaused = !samplingPaused
                    SamplingOverlay.update(if (samplingPaused) "已暂停" else "继续采样…")
                },
                onCancelSample = {
                    samplingCancelled = true
                    samplingPaused = false
                },
                onStartSample = { startSampling() },
                abBusy = abBusy,
                abMessage = reportMessage,
                onSampleA = { runAbSample("A") },
                onSampleB = { runAbSample("B") },
                onOpenReport = { showReport = true },
                localStats = localStats,
                checks = checks,
                diagBusy = diagBusy,
                onRunDiagnostics = {
                    diagBusy = true
                    scope.launch {
                        val fpNow = fingerprint
                        checks = withContext(Dispatchers.IO) { Diagnostics.run(context, fpNow, capability) }
                        diagBusy = false
                        ActionLog.append(context, "检测", "环境自检 ${checks.count { it.ok }}/${checks.size} 通过")
                        logVersion++
                    }
                },
                logLines = logLines,
                onRefreshLog = { logVersion++ },
                onClearLog = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ActionLog.clear(context) }
                        logVersion++
                    }
                },
            )
        },
        settings = {
            SettingsScreen(
                fp = fingerprint,
                deviceInfo = deviceInfo,
                autoOn = autoOn,
                autoRules = autoRules,
                onToggleAuto = { on ->
                    autoOn = on
                    AutoSwitch.setEnabled(context, on)
                    ActionLog.append(context, "自动切换", if (on) "开启" else "关闭")
                    logVersion++
                },
                installedApps = installedApps,
                recipeNames = recipes.map { it.name },
                autoCharge = autoCharge,
                autoGame = autoGame,
                onToggleCharge = { on ->
                    autoCharge = on
                    context.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
                        .edit().putBoolean("auto_charge", on).apply()
                },
                onToggleGame = { on ->
                    autoGame = on
                    context.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
                        .edit().putBoolean("auto_game", on).apply()
                },
                onAddRule = { pkg, recipe ->
                    val line = "$pkg=$recipe\n"
                    val merged = (autoRules + line).trim()
                    AutoSwitch.saveRules(context, merged)
                    autoRules = merged
                    autoOn = true
                    AutoSwitch.setEnabled(context, true)
                    ActionLog.append(context, "自动切换", "新增规则 $pkg → $recipe")
                    logVersion++
                },
                onSaveAutoRules = { text ->
                    AutoSwitch.saveRules(context, text)
                    autoRules = text
                    autoOn = true
                    AutoSwitch.setEnabled(context, true)
                },
                onOpenApps = {
                    showApps = true
                    appsLoading = true
                    scope.launch {
                        apps = withContext(Dispatchers.IO) { AppGovernance.loadApps(context) }
                        appsLoading = false
                    }
                },
                compatItems = compatItems,
                compatBusy = compatBusy,
                onRunCompat = {
                    compatBusy = true
                    scope.launch {
                        val fpNow = fingerprint
                        compatItems = withContext(Dispatchers.IO) { CompatCheck.run(fpNow) }
                        compatBusy = false
                        ActionLog.append(context, "兼容", "检查 ${compatItems.count { it.ok }}/${compatItems.size} 通过")
                        logVersion++
                    }
                },
                packMessage = packMessage,
                onExportPack = {
                    scope.launch {
                        packMessage = "正在打包…"
                        val file = withContext(Dispatchers.IO) {
                            DiagPack.build(
                                context,
                                fingerprint,
                                compatItems,
                                listOf("app" to "0.4.5"),
                            )
                        }
                        if (file == null) {
                            packMessage = "打包失败"
                        } else {
                            packMessage = "已生成：${file.name}"
                            runCatching {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context, context.packageName + ".fileprovider", file,
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "分享诊断包"))
                            }
                            ActionLog.append(context, "诊断", file.name)
                            logVersion++
                        }
                    }
                },
                crashSummary = crashSummary,
                currentVersion = UpdateChecker.currentVersion(context),
                updateMessage = updateMessage,
                onCheckUpdate = {
                    updateMessage = "检查中…"
                    scope.launch {
                        val info = withContext(Dispatchers.IO) { UpdateChecker.check() }
                        updateMessage = when {
                            info == null -> "检查失败：网络不通或仓库没有 Release"
                            UpdateChecker.isNewer(info.latest, UpdateChecker.currentVersion(context)) ->
                                "发现新版本 ${info.latest}（当前 ${UpdateChecker.currentVersion(context)}）\n${info.notes}"
                            else -> "已是最新版本 ${UpdateChecker.currentVersion(context)}"
                        }
                    }
                },
                onOpenRelease = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Sammuel0662/verbose-octo-fiesta/releases"),
                            ),
                        )
                    }
                },
                hudOn = hudOn,
                hudMessage = hudMessage,
                onToggleHud = {
                    val ctx = context
                    if (!android.provider.Settings.canDrawOverlays(ctx)) {
                        hudMessage = "需要「悬浮窗」权限，已跳转设置"
                        runCatching {
                            ctx.startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + ctx.packageName),
                                ),
                            )
                        }
                    } else if (hudOn) {
                        HudService.stop(ctx)
                        hudOn = false
                        ctx.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("hud_enabled", false).apply()
                        hudMessage = "已关闭悬浮控制"
                        ActionLog.append(ctx, "悬浮窗", "关闭")
                        logVersion++
                    } else {
                        HudService.start(ctx)
                        hudOn = true
                        ctx.getSharedPreferences("scenebox", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("hud_enabled", true).apply()
                        hudMessage = "已开启，桌面上可拖动的小面板"
                        ActionLog.append(ctx, "悬浮窗", "开启")
                        logVersion++
                    }
                },
                hzModes = hzModes,
                currentHz = DisplayControl.current(context),
                hzMessage = hzMessage,
                onSetHz = { hz ->
                    scope.launch {
                        hzMessage = withContext(Dispatchers.IO) { DisplayControl.setHz(hz) }
                        ActionLog.append(context, "刷新率", "锁定 ${hz}Hz → $hzMessage")
                        logVersion++
                    }
                },
                onResetHz = {
                    scope.launch {
                        hzMessage = withContext(Dispatchers.IO) { DisplayControl.reset() }
                        logVersion++
                    }
                },
                onOpenGuide = { showGuide = true },
                onClearLog = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ActionLog.clear(context) }
                        logVersion++
                    }
                },
            )
        },
    )
    } else {
        PreviewScreen(
            bundle = current.second,
            fingerprint = fingerprint,
            fileName = current.first,
            canImport = capability?.canApplyConfig == true,
            importBusy = importBusy,
            importMessage = importMessage,
            importedOk = importOk != null,
            importBackup = importOk?.backupName ?: "",
            importSize = importOk?.sizeText ?: "",
            onRollback = {
                importOk = null
                opened = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { CleanupService.restoreLatestBackup() }
                    cleanupMessage = r.message
                }
            },
            onBack = {
                opened = null
                importMessage = ""
            },
            onImport = { scope.launch { runImport(current.second) } },
        )
    }
}

private suspend fun deployCustomPatch(text: String, fingerprint: DeviceFingerprint?): String {
        val fpNow = fingerprint ?: return "❌ 缺少本机频点表"
        val parsed = PatchTextParser.parse(text, fpNow)
        if (parsed.patch.isEmpty()) {
            return "❌ ${parsed.errors.firstOrNull() ?: "没有可部署的项"}"
        }
        val base = if (SceneState.detect().willApply) {
            val raw = SceneFiles.profile(SuShell)
            if (raw == null) {
                "❌ 读不到 Scene 的 profile（需要 root）"
            } else {
                val patched = ProfileService.patch(raw, parsed.patch, fpNow)
                val written = ImportService.writeProfile(patched.profile)
                if (written.ok) "✅ 已写入 Scene 方案：${parsed.notes.joinToString("、")}"
                else "❌ ${written.message}"
            }
        } else {
            val r = SysfsApply.apply(parsed.patch, fpNow)
            if (r.ok) "✅ ${r.message}" else "❌ ${r.message}"
        }
        val warn = if (parsed.errors.isEmpty()) "" else "\n⚠ ${parsed.errors.joinToString("；")}"
        return base + warn
    }

private suspend fun deployPatchList(patch: List<Pair<String, String>>, fp: DeviceFingerprint): String {
    if (patch.isEmpty()) return "❌ 没有要应用的项"
    return if (SceneState.detect().willApply) {
        val raw = SceneFiles.profile(SuShell)
        if (raw == null) "❌ 读不到 Scene 的 profile（需要 root）"
        else {
            val patched = ProfileService.patch(raw, patch, fp)
            val written = ImportService.writeProfile(patched.profile)
            if (written.ok) "✅ 已写入 Scene 方案：${patched.changes.take(4).joinToString("、")}"
            else "❌ ${written.message}"
        }
    } else {
        val r = SysfsApply.apply(patch, fp)
        if (r.ok) "✅ ${r.message}" else "❌ ${r.message}"
    }
}
