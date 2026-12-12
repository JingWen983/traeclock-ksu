package cn.traeclock.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import top.yukonga.miuix.kmp.basic.TopAppBar
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import cn.traeclock.manager.ui.liquid.LiquidGlassNavigationBar
import cn.traeclock.manager.ui.liquid.LiquidGlassNavigationBarItem
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.viewinterop.AndroidView

/** Scaffold inner paddings passed down so pages can scroll UNDER the blurred top bar. */
val LocalPageInsets = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.foundation.layout.PaddingValues(0.dp) }
/** Measured vertical footprint of the liquid-glass bottom bar (pill height +
 *  its bottom padding incl. the navigation-bar inset). Pages and FABs offset
 *  from this instead of a hard-coded dp so gesture-nav / 3-button-nav devices
 *  (≈48dp apart) both clear the bar by the same gap. Fallback = the gesture-nav
 *  geometry this used to be hard-coded to. */
val LocalBottomBarSpace = androidx.compose.runtime.staticCompositionLocalOf { 92.dp }
/** 页面底色（深色 = OLED 纯黑，浅色 = Miuix background）。需要与根背景严格一致的
 *  场景（如关于页渐变背景的 surface 基底）从这里读，不要直接用 colorScheme.background。
 *  默认值为 null（未提供时由使用方回退到 Miuix 背景/表面色，避免浅色模式误用纯黑）。 */
val LocalAppBackground = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }
/** 卡片（元素）底色。深色 = Miuix surfaceContainer(#242424)，浅色 = #F2F2F2。
 *  Miuix 浅色默认 surfaceContainer 只有 #FCFCFC，配纯白页底肉眼无边界，
 *  统一由这里下发，保证「所有元素都有可见背景」。 */
val LocalCardColor = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }
/** Merge a page's base content padding with the scaffold insets (top bar +
 *  bottom bar) so content scrolls UNDER the blurred chrome (HyperNavBar). */
@Composable
fun pagePadding(base: PaddingValues): PaddingValues {
    val insets = LocalPageInsets.current
    val barTop = insets.calculateTopPadding()
    val bottom = LocalBottomBarSpace.current + 8.dp
    return PaddingValues(
        start = 12.dp,
        end = 12.dp,
        top = barTop + 8.dp,
        bottom = bottom,
    )
}


/** FAB icon with a fake-bold pass: variable symbol glyphs are hairline
 *  strokes that look thin on a primary-colored FAB; two sub-pixel offset
 *  copies visually thicken the strokes. */
@Composable
private fun FabIcon(symbol: VariableSymbol, contentDescription: String) {
    Box {
        Symbol(
            symbol = symbol,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onPrimary,
            modifier = Modifier.offset(x = 0.5.dp, y = 0.5.dp),
        )
        Symbol(
            symbol = symbol,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onPrimary,
        )
    }
}
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RootCtlAppContextHolder.context = applicationContext
        // Edge-to-edge: draw behind the system bars so the top app bar's Miuix
        // theme color extends under the (transparent) status bar — the status
        // bar then "auto-tints" with the page background in light/dark modes.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        setContent { TraeClockApp() }
    }
}

@Composable
fun TraeClockApp() {
    // 莫奈取色：Android 12+ 直接从系统壁纸派生主题色（13+ 读 theme_customization_overlay_packages 的种子色，
    // 12 读 system_accent* MD3 角色），深浅仍跟随系统。低于 12 没有系统 palette，退回 Miuix 默认调色板。
    val controller = remember {
        top.yukonga.miuix.kmp.theme.ThemeController(
            colorSchemeMode = if (android.os.Build.VERSION.SDK_INT >= 31) {
                top.yukonga.miuix.kmp.theme.ColorSchemeMode.MonetSystem
            } else {
                top.yukonga.miuix.kmp.theme.ColorSchemeMode.System
            },
        )
    }
    top.yukonga.miuix.kmp.theme.MiuixTheme(controller = controller) {
        var tab by remember { mutableIntStateOf(0) }
        // 关于页：二级页面（顶栏返回、隐藏玻璃底栏），从设置页入口进入
        var showAbout by remember { mutableStateOf(false) }
        // 系统返回手势在关于页回到设置，而不是直接退出应用
        androidx.activity.compose.BackHandler(enabled = showAbout) { showAbout = false }
        val tabs = listOf("主页", "账号", "日志", "设置")
        val icons = listOf(
            MiuixIcons.Symbol.HomeScreen,
            MiuixIcons.Symbol.Contacts,
            MiuixIcons.Symbol.Notes,
            MiuixIcons.Symbol.Settings,
        )

        // Haze progressive top-bar blur (HyperNavBar TopBarBlurConfig values).
        // miuix-blur requires API 33 RuntimeShader; below that fall back to a
        // plain surface bar (null = blur disabled, same as HyperNavBar).
        val hazeState = if (android.os.Build.VERSION.SDK_INT >= 33) rememberHazeState() else null
        val surfaceColor = MiuixTheme.colorScheme.surface
        // 深色判定改用系统的深浅标志（与 MiuixTheme 的 ColorSchemeMode.System 同源），
        // 不再用 surface 亮度反推 —— 后者在浅色 palette 上可能误判，导致「浅色模式
        // 背景不生效」（被判成深色 → 底色走了纯黑/顶栏被刷同色）。
        val isDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
        // 颜色全部来自当前调色板（莫奈取色后即壁纸色系），不再写死任何 hex。
        // 深色页底仍用纯黑（OLED 省电且与 Miuix 深色 background 同色）。
        val appBackground = if (isDarkTheme) Color.Black else MiuixTheme.colorScheme.background
        // 卡片底色：浅色 palette 的 surfaceContainer 与 background 只差 2~3 个色阶，肉眼分不出边界
        // （用户反馈「浅色模式背景不生效」），所以用高一档的 surfaceContainerHigh；深色沿用 surfaceContainer。
        val cardColor =
            if (isDarkTheme) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surfaceContainerHigh
        val barColor = if (hazeState != null) androidx.compose.ui.graphics.Color.Transparent else appBackground

        // liquid-glass bottom bar backdrop: content is captured into a layer
        // and refracted through the pill (miuix-blur)
        val backdrop = rememberLayerBackdrop {
            drawRect(appBackground)
            drawContent()
        }

        // bottom bar footprint, measured from the real pill (see LiquidGlassBottomBar):
        // FABs and page bottom padding offset from it, so the gap is identical on
        // gesture-nav and 3-button-nav devices instead of a fixed dp guess.
        var barSpace by remember { mutableStateOf(92.dp) }

        Box(Modifier.fillMaxSize().background(appBackground)) {
            // page host: Haze blur source + top bar with progressive blur
            top.yukonga.miuix.kmp.basic.Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                topBar = {
                    Box {
                        if (hazeState != null) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .hazeEffect(state = hazeState) {
                                        blurRadius = 15.dp
                                        backgroundColor = appBackground
                                        noiseFactor = 0f
                                        // 更透：着色叠加从 0.3 降到 0.15（模糊强度不变，
                                        // 底色透出更多）；progressive 保持全强度——
                                        // 渐隐会在栏底露出暗色带（此前用户报过的黑块）
                                        tints = listOf(HazeTint(appBackground.copy(alpha = 0.15f)))
                                        progressive = HazeProgressive.Brush(
                                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                                0f to Color.Black,
                                                1f to Color.Black,
                                            )
                                        )
                                    }
                            )
                        }
                        // 关于页走二级页面顶栏（返回箭头）；其余沿用标签标题
                        if (showAbout) {
                            TopAppBar(
                                title = "关于",
                                color = barColor,
                                navigationIcon = {
                                    IconButton(onClick = { showAbout = false }) {
                                        Symbol(
                                            symbol = MiuixIcons.Symbol.Back,
                                            contentDescription = "返回",
                                            tint = MiuixTheme.colorScheme.onBackground,
                                        )
                                    }
                                },
                            )
                        } else {
                            TopAppBar(
                                title = tabs[tab],
                                color = barColor,
                            )
                        }
                    }
                },
            ) { innerPadding ->
                // content fills the FULL screen so the blurred top bar has something
                // behind it (HyperNavBar pattern); pages consume the paddings themselves
                CompositionLocalProvider(
                    LocalPageInsets provides innerPadding,
                    LocalBottomBarSpace provides barSpace,
                    LocalAppBackground provides appBackground,
                    LocalCardColor provides cardColor,
                ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier)
                        .layerBackdrop(backdrop)
                ) {
                    when {
                        showAbout -> AboutPage()
                        tab == 0 -> HomePage()
                        tab == 1 -> AccountsPage()
                        tab == 2 -> LogPage()
                        else -> SettingsPage(onOpenAbout = { showAbout = true })
                    }
                }
            }
                }
            if (!showAbout) {
                LiquidGlassBottomBar(
                    tabs = tabs,
                    icons = icons,
                    selected = tab,
                    onSelect = { tab = it },
                    backdrop = backdrop,
                    onSpaceChange = { barSpace = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/** Full HyperNavBar/SukiSU liquid glass bar (ported components in ui/liquid/,
 *  GPL-3.0 — TraeClock is GPL-3.0 as a whole since this port). Wraps the
 *  upstream LiquidGlassNavigationBar with our tab model. */
@Composable
private fun LiquidGlassBottomBar(
    tabs: List<String>,
    icons: List<top.yukonga.miuix.kmp.symbol.VariableSymbol>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop,
    onSpaceChange: (androidx.compose.ui.unit.Dp) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val navigationBarBottom = androidx.compose.foundation.layout.WindowInsets
        .navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = if (navigationBarBottom != 0.dp) 8.dp + navigationBarBottom else 28.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(modifier = modifier.fillMaxWidth()) {
        // outer box carries the bottom padding so the measured inner node is the
        // pill alone (horizontal-only padding cannot change height) → footprint =
        // pill height + bottom padding, reported to FABs / page content
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding),
        ) {
            LiquidGlassNavigationBar(
                modifier = Modifier
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 28.dp, end = 28.dp)
                    .onGloballyPositioned { coords ->
                        val pill = with(density) { coords.size.height.toDp() }
                        if (pill > 0.dp) onSpaceChange(pill + bottomPadding)
                    },
                selectedIndex = selected,
                onSelected = onSelect,
                backdrop = backdrop,
                tabsCount = tabs.size,
            ) { activateTab ->
                tabs.forEachIndexed { index, label ->
                    LiquidGlassNavigationBarItem(
                        selected = selected == index,
                        onClick = { activateTab(index) },
                        modifier = Modifier.defaultMinSize(minWidth = 76.dp),
                    ) {
                        Symbol(symbol = icons[index], contentDescription = label)
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote2,
                        )
                    }
                }
            }
        }
    }
}

// ── shared page scaffold (status gate) ───────────────────────────────────────

@Composable
fun StatusGate(content: @Composable (refresh: () -> Unit) -> Unit) {
    // RootCtl caches root/module probes process-wide; reuse them synchronously so
    // every tab switch renders instantly instead of re-forking su shells.
    val rootOk = RootCtl.isRootAvailable()
    val moduleOk = rootOk && RootCtl.isModuleInstalled()

    when {
        !rootOk -> GateCard("未获得 Root", "本应用需要 KernelSU/Magisk root 才能与模块通信。")
        !moduleOk -> GateCard("未检测到 TraeClock 模块", "请先在 KernelSU 管理器中刷入 TraeClock 模块 zip 并重启。")
        else -> content { }
    }
}

@Composable
private fun GateCard(title: String, summary: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MiuixTheme.textStyles.title2)
                Spacer(Modifier.height(6.dp))
                Text(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}

// ── 主页（守护进程状态 + 实时积分，合并自旧概览/看板页）──────────────────────

@Composable
fun HomePage() {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf(DataCache.status) }
        var snapshot by remember { mutableStateOf(DataCache.credits) }
        var diffs by remember { mutableStateOf<List<CreditDiffRow>>(emptyList()) }
        var busy by remember { mutableStateOf(false) }
        var msg by remember { mutableStateOf("") }
        var refreshing by remember { mutableStateOf(false) }
        var expanded by remember { mutableStateOf(setOf<String>()) }

        fun refreshStatus() {
            scope.launch {
                val s = withContext(Dispatchers.IO) { RootCtl.status()?.let { parseStatus(it) } }
                if (s != null) { DataCache.status = s; status = s }
            }
        }
        fun refreshCredits() {
            scope.launch {
                refreshing = true
                val s = withContext(Dispatchers.IO) { RootCtl.credits()?.let { parseCredits(it) } }
                if (s != null) { DataCache.credits = s; snapshot = s }
                refreshing = false
            }
        }
        fun refreshDiffs() {
            scope.launch {
                val d = withContext(Dispatchers.IO) { RootCtl.creditDiffs().map { parseCreditDiff(it) } }
                diffs = d
            }
        }
        LaunchedEffect(Unit) { refreshStatus(); refreshCredits(); refreshDiffs() }
        // real-time dashboard: auto refresh every 60s while page stays open
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                if (!refreshing) {
                    val s = withContext(Dispatchers.IO) { RootCtl.credits()?.let { parseCredits(it) } }
                    if (s != null) { DataCache.credits = s; snapshot = s }
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
            item {
                val s = status
                if (s != null) {
                    // ── two-card dashboard row: daemon state | accounts ──
                    // IntrinsicSize.Min + fillMaxHeight：两卡等高（内容行数不同也不会
                    // 一高一矮，视觉上顶部/底部严格对齐）
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // left card: daemon running + today's progress + next check-in
                        Card(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        if (s.daemonPid != null) "工作中" else "未运行",
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Bold,
                                        color = if (s.daemonPid != null) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                s.daemonPid?.let { pid ->
                                    Text(
                                        "(pid: $pid)",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                // 今日已签/未签: per-app last rounds (ok+already = signed today)
                                val signedApps = Apps.ALL.count { app ->
                                    val r = s.lastRounds[app]
                                    r != null && r.time.startsWith(todayStr()) && (r.ok > 0 || r.already > 0)
                                }
                                val enabledApps = Apps.ALL.count { (s.counts[it]?.enabled ?: 0) > 0 }
                                Text(
                                    "今日已签 $signedApps / 未签 ${maxOf(0, enabledApps - signedApps)}",
                                    style = MiuixTheme.textStyles.body2,
                                )
                                val nextTxt = when {
                                    s.nextInSecs == null || s.nextInSecs <= 0L -> "—"
                                    s.nextInSecs >= 86400L -> "${"%.0f".format(s.nextInSecs / 86400.0)} 天"
                                    s.nextInSecs >= 3600L -> "${"%.1f".format(s.nextInSecs / 3600.0)} 小时"
                                    else -> "${s.nextInSecs / 60} 分钟"
                                }
                                Column {
                                    Text("距离下次签到", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Text(nextTxt, style = MiuixTheme.textStyles.title2, fontWeight = FontWeight.Bold)
                                    s.nextApp?.let { app ->
                                        Text(Apps.displayName(app), style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    }
                                }
                            }
                        }
                        // right card: accounts summary + credits total
                        Card(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("账号", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                                val totalEnabled = Apps.ALL.sumOf { s.counts[it]?.enabled ?: 0 }
                                val totalCount = Apps.ALL.sumOf { s.counts[it]?.total ?: 0 }
                                Text(
                                    "$totalEnabled/$totalCount",
                                    style = MiuixTheme.textStyles.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = if (totalCount > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Apps.ALL.forEach { app ->
                                    val c = s.counts[app] ?: CountRow(0, 0, 0)
                                    Text(
                                        "${Apps.displayName(app)} ${c.enabled}/${c.total}" + if (c.needsRelogin > 0) " · ${c.needsRelogin}需重登" else "",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = if (c.needsRelogin > 0) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text("积分", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                                val totalTxt = snapshot?.let { "%.0f".format(it.total) } ?: "…"
                                Text(
                                    totalTxt,
                                    style = MiuixTheme.textStyles.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // 立即签到块：包进卡片（纯黑底上所有元素都要有可见背景）
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (msg.isNotEmpty()) {
                                Text(msg, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.primary)
                                Spacer(Modifier.height(8.dp))
                            }
                            Button(
                                onClick = {
                                    busy = true; msg = "签到中…"
                                    scope.launch {
                                        val r = withContext(Dispatchers.IO) { RootCtl.runNow(null) }
                                        busy = false
                                        msg = if (r.code == 0) "已触发全部签到，结果见日志页" else "触发失败: ${r.stdout.take(120)}"
                                        refreshStatus()
                                        // reload the credit-change records after the round settles
                                        refreshDiffs()
                                    }
                                },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (busy) "签到中…" else "立即签到（全部）")
                            }
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Text("加载中…", style = MiuixTheme.textStyles.body2, modifier = Modifier.padding(16.dp))
                    }
                }
            }

            // ── 近期积分变动（签到前后对比） ──
            item {
                val todayDiffs = diffs.filter { it.date == todayStr() }
                val todaySum = todayDiffs.mapNotNull { it.delta }.sum()
                SmallTitle(
                    text = "近期积分变动",
                    modifier = Modifier.padding(start = 16.dp),
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // header row: 今日合计 +N on the right
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("今日", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                            Text(
                                (if (todaySum >= 0) "+" else "") + todaySum,
                                style = MiuixTheme.textStyles.title3,
                                fontWeight = FontWeight.Bold,
                                color = if (todaySum >= 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                            )
                        }
                        if (diffs.isEmpty()) {
                            Text(
                                "暂无记录。每轮签到前后各读取一次积分并对比，变动会显示在这里。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            diffs.take(20).forEach { d ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${Apps.displayName(d.app)} · ${d.name.ifEmpty { d.userId }}",
                                            style = MiuixTheme.textStyles.body2,
                                        )
                                        Text(
                                            d.date + if (d.time.isNotEmpty()) " ${d.time}" else "",
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            d.delta?.let { (if (it >= 0) "+" else "") + it } ?: "—",
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                d.delta == null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                                d.delta >= 0 -> MiuixTheme.colorScheme.primary
                                                else -> MiuixTheme.colorScheme.error
                                            },
                                        )
                                        if (d.before != null || d.after != null) {
                                            Text(
                                                "${d.before ?: "—"} → ${d.after ?: "—"}",
                                                style = MiuixTheme.textStyles.footnote2,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            // ── 实时积分 ──
            item {
                val snap = snapshot
                if (snap == null) {
                    SmallTitle(
                        text = "积分",
                        modifier = Modifier.padding(start = 16.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(modifier = Modifier.weight(1f))
                        Text("查询中…", style = MiuixTheme.textStyles.body2)
                    }
                } else {
                    SmallTitle(
                        text = "实时积分",
                        modifier = Modifier.padding(start = 16.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("%.2f".format(snap.total), style = MiuixTheme.textStyles.title1, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "更新于 ${snap.fetchedAt.take(19).replace('T', ' ')} · 每 60 秒自动刷新",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (snap.rows.isEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            Text(
                                "暂无账号，请到「登录」页添加",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    snap.rows.forEach { r ->
                        SmallTitle(
                            text = "${Apps.displayName(r.app)} · ${r.name.ifEmpty { r.userId }}",
                            modifier = Modifier.padding(start = 16.dp),
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                if (!r.ok) {
                                    Text("查询失败：${r.message}", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                                        Column {
                                            Text(
                                                "%.2f".format(r.balance ?: 0.0),
                                                style = MiuixTheme.textStyles.title2,
                                                fontSize = 30.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                listOfNotNull(
                                                    r.general?.let { "通用 ${"%.2f".format(it)}" },
                                                    r.work?.let { "${if (r.app == Apps.TRAE) "Work" else "资源包"} ${"%.2f".format(it)}" },
                                                    r.used?.let { "已用 ${"%.2f".format(it)}" },
                                                ).joinToString(" · "),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("最早到期", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                            Text(fmtExpire(r.earliestExpire), style = MiuixTheme.textStyles.body2)
                                        }
                                    }
                                    if (r.packs.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        val key = "${r.app}:${r.userId}"
                                        TextButton(
                                            text = if (key in expanded) "收起明细" else "包明细（${r.packs.size}）",
                                            onClick = {
                                                expanded = if (key in expanded) expanded - key else expanded + key
                                            },
                                        )
                                        AnimatedVisibility(visible = key in expanded) {
                                            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                r.packs.forEach { p ->
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                        Column {
                                                            Text("${p.kind} · ${p.source}", style = MiuixTheme.textStyles.body2)
                                                            Text(
                                                                "到期 " + (p.expireText ?: fmtExpire(p.expireTime)),
                                                                style = MiuixTheme.textStyles.footnote2,
                                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                            )
                                                        }
                                                        Text(
                                                            p.remaining?.let { "%.2f".format(it) } ?: "—",
                                                            style = MiuixTheme.textStyles.body1,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        text = if (refreshing) "刷新中…" else "手动刷新积分",
                        enabled = !refreshing,
                        onClick = { refreshCredits() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ── 账号 ─────────────────────────────────────────────────────────────────────

@Composable
fun AccountsPage() {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var accounts by remember { mutableStateOf(DataCache.accounts) }
        var filter by remember { mutableStateOf<String?>(null) }
        // login flow state (moved from the removed 登录 tab)
        var activeFlow by remember { mutableStateOf<String?>(null) }
        var result by remember { mutableStateOf("") }
        var clearCookies by remember { mutableStateOf(false) }
        var traeUrl by remember { mutableStateOf<String?>(null) }
        var wbState by remember { mutableStateOf<String?>(null) }
        var wbUrl by remember { mutableStateOf<String?>(null) }
        var showAddSheet by remember { mutableStateOf(false) }
        // 浏览器授权路径：应用自己监听 127.0.0.1:17388 接 Trae 的回调（WebView 白屏时的主路径）
        var catcher by remember { mutableStateOf<TraeLoginCatcher?>(null) }
        // 粘贴 JWT 登录（不经过网页）：白屏时的确定性路径
        var showJwtDialog by remember { mutableStateOf(false) }
        var jwtText by remember { mutableStateOf("") }
        var jwtName by remember { mutableStateOf("") }
        var jwtBusy by remember { mutableStateOf(false) }
        var jwtError by remember { mutableStateOf("") }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { catcher?.stop() } }

        fun refresh() = scope.launch {
            withContext(Dispatchers.IO) {
                accounts = RootCtl.accounts(filter).map { parseAccount(it) }.also { DataCache.accounts = it }
            }
        }
        LaunchedEffect(filter) { refresh() }

        fun closeFlow() {
            activeFlow = null; traeUrl = null; wbState = null; wbUrl = null
        }

        // WebView 拦截到的回调 与 本机监听收到的回调 走同一条收尾路径
        fun finishTraeLogin(cbUrl: String) {
            scope.launch {
                val r = withContext(Dispatchers.IO) { RootCtl.traeCallback(cbUrl) }
                val j = r.json()
                result = when {
                    j?.get("ok")?.asBoolean == true ->
                        "✅ Trae 登录成功：${j?.get("name")?.asString ?: j?.get("user_id")?.asString}"
                    else -> "❌ ${j?.get("error")?.asString ?: r.stdout.take(160)}"
                }
                catcher?.stop(); catcher = null
                closeFlow()
                refresh()
            }
        }

        fun openUrlInBrowser(url: String): Boolean = runCatching {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            RootCtlAppContextHolder.context.startActivity(i)
        }.isSuccess

        // start the chosen flow after the account-type picker
        fun startFlow(app: String) {
            scope.launch {
                if (clearCookies) {
                    // CookieManager must be touched on the main thread
                    withContext(Dispatchers.Main) {
                        runCatching {
                            android.webkit.CookieManager.getInstance().apply {
                                removeAllCookies(null); removeSessionCookies(null); flush()
                            }
                        }
                    }
                }
                when (app) {
                    Apps.TRAE -> {
                        val j = withContext(Dispatchers.IO) { RootCtl.traeLoginUrl() }
                        traeUrl = j?.get("url")?.asString
                        if (traeUrl == null) result = "❌ 生成授权链接失败" else activeFlow = "trae"
                    }
                    Apps.WB -> {
                        val j = withContext(Dispatchers.IO) { RootCtl.wbStart() }
                        wbState = j?.get("state")?.asString
                        wbUrl = j?.get("auth_url")?.asString
                        if (wbUrl == null) result = "❌ 获取登录链接失败" else activeFlow = "wb"
                    }
                }
            }
        }

        // 浏览器授权：WebView 渲染 www.trae.cn/authorization 会白屏（React SPA + 风控 SDK，
        // 桌面 UA/WebView 环境下不出内容），而系统浏览器一切正常。所以这条路改为：
        // 起本机 17388 监听 → 系统浏览器打开授权页 → 浏览器重定向回 127.0.0.1:17388 时由监听接住。
        // url != null 时复用 WebView 已经生成的授权链接（避免两套 state 打架）。
        fun startBrowserFlow(url: String? = null) {
            catcher?.stop()
            val c = TraeLoginCatcher(
                onCallback = { cb -> finishTraeLogin(cb) },
                onError = { msg ->
                    result = "❌ 本机回调监听失败（端口 17388 被占用？$msg）"
                    activeFlow = null
                },
            )
            c.start()
            catcher = c
            fun open(u: String) {
                traeUrl = u
                if (openUrlInBrowser(u)) {
                    activeFlow = "trae-browser"
                } else {
                    c.stop(); catcher = null
                    result = "❌ 打不开浏览器"
                }
            }
            if (url != null) { open(url); return }
            scope.launch {
                val j = withContext(Dispatchers.IO) { RootCtl.traeLoginUrl() }
                val u = j?.get("url")?.asString
                if (u == null) {
                    c.stop(); catcher = null
                    result = "❌ 生成授权链接失败"
                    return@launch
                }
                open(u)
            }
        }

        // 浏览器授权进行中：应用自己等回调，这里只给状态 + 重开浏览器的入口
        if (activeFlow == "trae-browser") {
            WindowDialog(
                show = true,
                title = "浏览器授权",
                onDismissRequest = { catcher?.stop(); catcher = null; closeFlow() },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "已在浏览器打开 Trae 授权页。登录完成后浏览器会跳回本机，这里随即显示结果。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Text(
                        "浏览器没自动打开的话，点下面按钮重试；授权页里若提示跳转失败，属正常，回到这里等结果即可。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    TextButton(
                        text = "重新打开浏览器",
                        onClick = { traeUrl?.let { openUrlInBrowser(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = "取消",
                        onClick = { catcher?.stop(); catcher = null; closeFlow() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            return@StatusGate
        }

        // Full-screen login webview (same behavior as the removed tab)
        if (activeFlow != null) {
            EmbeddedLoginWebview(
                url = traeUrl ?: wbUrl.orEmpty(),
                title = when (activeFlow) {
                    "trae" -> "Trae 登录"
                    else -> "WorkBuddy 登录"
                },
                onClose = { closeFlow() },
                onTraeCallback = { cbUrl -> finishTraeLogin(cbUrl) },
                // WebView 白屏时的退路：起本机监听 + 交给系统浏览器，回调由监听接住
                onOpenInBrowser = { u -> startBrowserFlow(u) },
                onWbFinish = {
                    scope.launch {
                        val st = wbState
                        if (st == null) { result = "❌ 会话丢失，请重试"; closeFlow(); return@launch }
                        var last = ""
                        repeat(12) {
                            val r = withContext(Dispatchers.IO) { RootCtl.wbPoll(st) }
                            val j = r.json()
                            if (j?.get("pending")?.asBoolean == true) {
                                last = "等待登录完成…"
                                kotlinx.coroutines.delay(3000)
                            } else {
                                result = when {
                                    j?.get("ok")?.asBoolean == true -> "✅ WorkBuddy 登录成功：${j?.get("user_id")?.asString}"
                                    else -> "❌ ${r.stdout.take(160)}"
                                }
                                closeFlow()
                                refresh()
                                return@launch
                            }
                        }
                        result = "❌ 轮询超时（$last）"
                        closeFlow()
                    }
                },
            )
            return@StatusGate
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                        CharChip("全部", filter == null) { filter = null }
                        Apps.ALL.forEach { app -> CharChip(Apps.displayName(app), filter == app) { filter = app } }
                    }
                    if (result.isNotEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(result, style = MiuixTheme.textStyles.body2)
                                Spacer(Modifier.height(6.dp))
                                TextButton(text = "清除提示", onClick = { result = "" })
                            }
                        }
                    }
                }
                items(accounts, key = { it.app + it.userId }) { a ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(start = 16.dp, bottom = 12.dp, top = 16.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    a.name.ifEmpty { a.userId },
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                // enable/disable switch at the card's top-right corner
                                Switch(
                                    checked = a.enabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            withContext(Dispatchers.IO) { RootCtl.setEnabled(a.app, a.userId, checked) }
                                            refresh()
                                        }
                                    },
                                )
                            }
                            Text(
                                Apps.displayName(a.app) + " · " + listOfNotNull(
                                    if (a.enabled) "已启用" else "已停用",
                                    when (a.jwtStatus) {
                                        "ok" -> "JWT 正常"
                                        "warn" -> "JWT ${"%.0f".format(a.jwtExpHours ?: 0.0)}h"
                                        "expired" -> "JWT 已过期"
                                        else -> null
                                    },
                                    if (a.needsRelogin) "需重登" else null,
                                ).joinToString(" · "),
                                style = MiuixTheme.textStyles.footnote1,
                                color = when {
                                    a.needsRelogin || a.jwtStatus == "expired" -> MiuixTheme.colorScheme.error
                                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                            a.deviceId?.let {
                                Text("指纹 $it", style = MiuixTheme.textStyles.footnote2, fontFamily = FontFamily.Monospace, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (a.app == Apps.TRAE) {
                                    TextButton(
                                        text = "刷新 JWT",
                                        onClick = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) { RootCtl.traeRefresh(a.userId) }
                                                refresh()
                                            }
                                        },
                                    )
                                }
                                TextButton(
                                    text = "解除冷却",
                                    onClick = {
                                        scope.launch {
                                            val n = withContext(Dispatchers.IO) { RootCtl.clearCooldown(a.userId) }
                                            result = when {
                                                n == null -> "❌ 解除冷却失败"
                                                n > 0 -> "✅ 已解除该账号冷却（$n 条）"
                                                else -> "该账号当前没有冷却记录"
                                            }
                                            refresh()
                                        }
                                    },
                                )
                                TextButton(
                                    text = "删除",
                                    onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { RootCtl.remove(a.app, a.userId) }
                                            refresh()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                if (accounts.isEmpty()) item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Text(
                            "暂无账号，点右下角 + 添加",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            // add-account FAB, bottom-right. Anchored to the MEASURED bar footprint
            // (pill height + nav inset) + 12dp gap, right edge aligned with the pill's
            // 28dp side padding — a fixed dp overlapped the bar on 3-button-nav devices.
            FloatingActionButton(
                onClick = { showAddSheet = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = LocalBottomBarSpace.current + 12.dp),
            ) {
                FabIcon(MiuixIcons.Symbol.Add, "添加账号")
            }

            // account-type picker sheet (window-level: OverlayBottomSheet crashed
            // with "No NavigationEventDispatcher" outside a miuix Scaffold host)
            WindowBottomSheet(
                show = showAddSheet,
                title = "添加账号",
                onDismissRequest = { showAddSheet = false },
            ) {
                Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 12.dp)) {
                    SwitchPreference(
                        title = "清除原有 Cookie",
                        summary = "登录前清空 WebView 已保存的 Cookie（多账号推荐开启）",
                        checked = clearCookies,
                        onCheckedChange = { clearCookies = it },
                    )
                    Spacer(Modifier.height(4.dp))
                    // compact platform rows: name only, whole row tappable,
                    // light background hints the row is selectable
                    val rowBg = MiuixTheme.colorScheme.surfaceContainer
                    // Trae 给两条路：应用内 WebView（旧路径，可能白屏）与浏览器授权（白屏时的可靠路径，
                    // 由应用自己在 127.0.0.1:17388 接回调）。WorkBuddy 走扫码/轮询，不受影响。
                    listOf(
                        Triple("Trae", "应用内登录") { startFlow(Apps.TRAE) },
                        Triple("Trae", "浏览器授权（应用内白屏时用这个）") { startBrowserFlow() },
                        Triple("Trae", "粘贴 JWT 登录（不经过网页）") { showJwtDialog = true },
                        Triple("WorkBuddy", "扫码 / 网页登录") { startFlow(Apps.WB) },
                    ).forEach { (label, hint, action) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                                .clip(CircleShape)
                                .background(rowBg)
                                .clickable {
                                    showAddSheet = false
                                    action()
                                }
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(label, style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                                Text(
                                    hint,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Text("添加 ›", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
            }
        }

        // 粘贴 JWT 登录：不经过授权页，直接把凭证交给 daemon 建账号
        if (showJwtDialog) {
            WindowDialog(
                show = true,
                title = "粘贴 JWT 登录",
                onDismissRequest = { if (!jwtBusy) showJwtDialog = false },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "把 Trae 客户端里的 Cloud-IDE-JWT 粘进来即可，不需要打开网页授权页。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    TextField(
                        value = jwtText,
                        onValueChange = { jwtText = it },
                        label = "JWT（可带 Cloud-IDE-JWT / Bearer 前缀）",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = jwtName,
                        onValueChange = { jwtName = it },
                        label = "昵称（可留空）",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (jwtError.isNotEmpty()) {
                        Text(
                            jwtError,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    TextButton(
                        text = if (jwtBusy) "导入中…" else "确定",
                        enabled = !jwtBusy && jwtText.isNotBlank(),
                        onClick = {
                            scope.launch {
                                jwtBusy = true
                                jwtError = ""
                                val rr = withContext(Dispatchers.IO) { RootCtl.traeAddJwt(jwtText, jwtName) }
                                val jj = rr.json()
                                jwtBusy = false
                                if (jj != null && jj.get("ok")?.asBoolean == true) {
                                    result = "✅ 已导入 Trae 账号：" + (jj.get("user_id")?.asString ?: "")
                                    showJwtDialog = false
                                    jwtText = ""
                                    jwtName = ""
                                    refresh()
                                } else {
                                    jwtError = jj?.get("error")?.asString ?: rr.stdout.take(200)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = "取消",
                        onClick = { showJwtDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CharChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(
        text = label,
        onClick = onClick,
        colors = if (selected) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
    )
}

/** Full-screen embedded webview with a Miuix-style top bar and a finish button
 *  for poll-based flows. Trae needs no button — the redirect intercept finishes it. */
@Composable
private fun EmbeddedLoginWebview(
    url: String,
    title: String,
    onClose: () -> Unit,
    onTraeCallback: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onWbFinish: () -> Unit,
) {
    // 全屏 Dialog 承载登录页：Composable 里普通的 if 层只能盖住页面内容区，
    // 盖不住 Scaffold 的 topBar（用户反馈「进入网页登录后『日志』顶栏还在」）。
    // Dialog 独立窗口，天然覆盖整屏，且自身有窗口背景，不会与下层合成导致闪屏。
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        LoginWebviewContent(
            url = url,
            title = title,
            onClose = onClose,
            onTraeCallback = onTraeCallback,
            onOpenInBrowser = onOpenInBrowser,
            onWbFinish = onWbFinish,
        )
    }
}

@Composable
private fun LoginWebviewContent(
    url: String,
    title: String,
    onClose: () -> Unit,
    onTraeCallback: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onWbFinish: () -> Unit,
) {
    val isTrae = title.startsWith("Trae")
    val isWb = title.startsWith("WorkBuddy")
    val context = RootCtlAppContextHolder.context
    var progress by remember(url) { mutableStateOf(0) }
    var doneLoading by remember(url) { mutableStateOf(false) }
    // diagnostics for blank pages: surface the last failed URL + error
    var lastError by remember(url) { mutableStateOf("") }
    var currentUrl by remember(url) { mutableStateOf(url) }
    // 诊断：把页面自己的 console / 未捕获错误抓上来，白屏时不用猜
    var consoleLog by remember(url) { mutableStateOf("") }
    // UA 开关：授权页对 UA 敏感，默认设备真实 UA，可一键切桌面 UA 重试
    var useDesktopUa by remember(url) { mutableStateOf(false) }
    // 用来强制重建 WebView（切 UA / 重载）
    var reloadTick by remember(url) { mutableIntStateOf(0) }
    val deviceUa = remember(url) { android.webkit.WebSettings.getDefaultUserAgent(context) }
    val desktopUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    // 不透明底色 + 系统栏避让：Dialog 窗口默认透明，WebView 白底在合成首帧会
    // 闪一下（用户反馈「登录时网页闪屏」）。给出实心背景并把内容让开状态栏。
    Column(
        Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(text = "关闭", onClick = onClose)
            Text(title, style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            // 授权页对 UA 敏感：设备 UA 渲染不出来时，一键换桌面 UA 重试（无需外部浏览器）
            TextButton(
                text = if (useDesktopUa) "UA:桌面" else "UA:设备",
                onClick = { useDesktopUa = !useDesktopUa; reloadTick++ },
            )
            TextButton(
                text = "复制诊断",
                onClick = {
                    val diag = "URL: " + currentUrl +
                        "\nUA: " + (if (useDesktopUa) desktopUa else deviceUa) +
                        "\nERR: " + lastError +
                        "\nLOG:\n" + consoleLog
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("trae-login-diag", diag))
                },
            )
            // escape hatch: some auth pages render fine in a real browser
            TextButton(
                text = "浏览器打开",
                // 交给系统浏览器，并在应用侧起 17388 监听把回调接住（WebView 白屏时的出路）
                onClick = { onOpenInBrowser(currentUrl) },
            )
            if (isWb) {
                TextButton(text = "我已登录", onClick = { onWbFinish() })
            }
        }
        if (!doneLoading) {
            LinearProgressIndicator(
                progress = if (progress in 1..99) progress / 100f else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (lastError.isNotEmpty()) {
            Text(
                lastError,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (consoleLog.isNotEmpty()) {
            Text(
                consoleLog,
                style = MiuixTheme.textStyles.footnote2,
                fontFamily = FontFamily.Monospace,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 12.dp).heightIn(max = 96.dp),
            )
        }
        val webView = remember(url) {
            android.webkit.WebView(context).apply {
                // 先给 WebView 一个实心底色，避免首帧上屏前透出下层（闪屏）
                setBackgroundColor(android.graphics.Color.WHITE)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                // 默认用设备真实 WebView UA：伪装桌面 UA 会让站点走进它没测过的分支
                settings.userAgentString = if (useDesktopUa) desktopUa else deviceUa
                // 授权要跨子域读 cookie，第三方 cookie 必须放行（否则登录态写不进去）
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                // 移动端页面按视口宽度布局，这两项交给站点自己的 viewport
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                // 授权页可能用 window.open / target=_blank 开登录窗口；WebView 默认不建窗，
                // 主框架就停在空白页（这是「白屏但浏览器正常」的另一个常见成因）。
                settings.setSupportMultipleWindows(true)
                settings.javaScriptCanOpenWindowsAutomatically = true
                webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: android.webkit.WebView,
                        request: android.webkit.WebResourceRequest,
                    ): Boolean {
                        val u = request.url
                        // Trae: intercept the loopback redirect — trae-callback
                        // accepts the full URL verbatim (same finish path as trae-wait).
                        if (u.host == "127.0.0.1" || u.host == "localhost") {
                            onTraeCallback(u.toString())
                            view.stopLoading()
                            return true
                        }
                        // non-http(s) schemes (weixin:// etc.) cannot render in a
                        // webview — hand them to the system
                        if (u.scheme != "https" && u.scheme != "http") {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, u)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            return true
                        }
                        currentUrl = u.toString()
                        return false
                    }
                    override fun onReceivedHttpError(
                        view: android.webkit.WebView,
                        request: android.webkit.WebResourceRequest,
                        errorResponse: android.webkit.WebResourceResponse,
                    ) {
                        // 主框架 4xx/5xx 也是白屏来源（风控拒绝时常见）
                        if (request.isForMainFrame) {
                            lastError = "HTTP ${errorResponse.statusCode} — ${request.url}"
                        }
                    }

                    override fun onReceivedError(
                        view: android.webkit.WebView,
                        request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError,
                    ) {
                        // only surface main-frame failures (favicon 404s are noise)
                        if (request.isForMainFrame) {
                            lastError = "${error.description} (code=${error.errorCode}) — $currentUrl"
                        }
                    }
                    override fun onPageStarted(
                        view: android.webkit.WebView,
                        u: String?,
                        favicon: android.graphics.Bitmap?,
                    ) {
                        super.onPageStarted(view, u, favicon)
                        // 尽早挂错误钩子：页面 boot 阶段抛错也能抓到
                        runCatching {
                            view.evaluateJavascript(
                                "window.__tcErr=[];" +
                                    "window.addEventListener('error',function(e){window.__tcErr.push(String(e.message))});" +
                                    "window.addEventListener('unhandledrejection',function(e){window.__tcErr.push('rej:'+String(e.reason))});",
                                null,
                            )
                        }
                    }

                    override fun onPageFinished(view: android.webkit.WebView, u: String?) {
                        doneLoading = true
                        // 白屏判定：主框架加载完但 body 里没有文字 = 渲染失败（把原因一并显示）
                        runCatching {
                            view.evaluateJavascript(
                                "(function(){var n=document.body?document.body.innerText.length:-1;" +
                                    "var e=(window.__tcErr||[]).slice(0,3).join(' / ');return n+'|'+e})()",
                            ) { raw ->
                                val s = (raw ?: "").trim().trim('"')
                                val parts = s.split("|", limit = 2)
                                val textLen = parts.getOrNull(0)?.toIntOrNull() ?: -1
                                if (textLen <= 0) {
                                    val jsErr = parts.getOrNull(1).orEmpty().trim().ifBlank { "无" }
                                    lastError = "页面已加载但没有内容（渲染失败）。JS 报错：$jsErr"
                                }
                            }
                        }
                    }
                }
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onProgressChanged(view: android.webkit.WebView?, newProgress: Int) {
                        progress = newProgress
                    }

                    override fun onConsoleMessage(msg: android.webkit.ConsoleMessage?): Boolean {
                        if (msg != null) {
                            val line = "[" + msg.messageLevel() + "] " + msg.message() + " (" + msg.sourceId() + ":" + msg.lineNumber() + ")"
                            consoleLog = (consoleLog + "\n" + line).trim().lines().takeLast(6).joinToString("\n")
                        }
                        return true
                    }

                    override fun onCreateWindow(
                        view: android.webkit.WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?,
                    ): Boolean {
                        // 直接把 transport 指回当前 WebView 会递归；用一个一次性隐藏 WebView
                        // 接住新窗口的首个 URL，再交给主 WebView 导航。
                        val opener = view ?: return false
                        val bridge = android.webkit.WebView(opener.context)
                        bridge.webViewClient = object : android.webkit.WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                v: android.webkit.WebView,
                                r: android.webkit.WebResourceRequest,
                            ): Boolean {
                                opener.loadUrl(r.url.toString())
                                v.destroy()
                                return true
                            }
                        }
                        (resultMsg?.obj as? android.webkit.WebView.WebViewTransport)?.webView = bridge
                        resultMsg?.sendToTarget()
                        return true
                    }
                }
                loadUrl(url)
            }
        }
        // 切 UA 后立即重载（不动 WebView 实例，避免丢 cookie/状态）
        LaunchedEffect(useDesktopUa, reloadTick) {
            val target = if (useDesktopUa) desktopUa else deviceUa
            if (webView.settings.userAgentString != target) {
                webView.settings.userAgentString = target
                webView.reload()
            }
        }
        AndroidView(
            factory = { webView },
            // 底色兜住 WebView 首帧（Dialog 窗口透明 + WebView 白底切换时会闪）
            modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface),
        )
        DisposableEffect(url) {
            onDispose { webView.destroy() }
        }
    }
}

object RootCtlAppContextHolder {
    lateinit var context: android.content.Context
}

/** Process-level data cache — tab switches render from the last fetch instead
 *  of re-running the (slow, network-bound) module CLI each time. */
object DataCache {
    @Volatile var credits: CreditsSnapshot? = null
    @Volatile var status: StatusView? = null
    @Volatile var accounts: List<AccountRow> = emptyList()
}

// ── 日志 ─────────────────────────────────────────────────────────────────────

/** NDJSON event → "[2026-10-17 12:34:56] [done] ok=1 already=0 failed=0" style.
 *  Falls back to the raw line for non-JSON payloads. */
private fun formatLogLine(raw: String): String {
    val o = runCatching { com.google.gson.JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return raw
    // legacy lines (pre-0.2.3 daemon) carry no ts — show them undated instead
    // of a "????-??-??" placeholder (user complaint: 问号)
    val ts = o.get("ts")?.takeIf { it.isJsonPrimitive }?.asString?.take(19)?.replace('T', ' ')
    val type = o.get("type")?.takeIf { it.isJsonPrimitive }?.asString ?: "event"
    val details = o.entrySet()
        .filter { it.key !in setOf("type", "ts") }
        .joinToString(" ") { (k, v) ->
            val value = when {
                v.isJsonNull -> "-"
                v.isJsonObject || v.isJsonArray -> "…"
                !v.isJsonPrimitive -> "…"
                else -> v.asString.ifEmpty { "-" }
            }
            "$k=$value"
        }
    return (if (ts != null) "[$ts] " else "") + "[$type] $details"
}

@Composable
fun LogPage() {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var lines by remember { mutableStateOf<List<String>>(emptyList()) }
        var showCleanDialog by remember { mutableStateOf(false) }
        var cleaning by remember { mutableStateOf(false) }
        var cleanResult by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { lines = RootCtl.log(300) }
        }
        Box(Modifier.fillMaxSize()) {
            // 日志整块包进一张卡片：纯黑底上日志区要有可见背景（与其余页面卡片一致）。
            // 外层留出顶栏/底栏安全区，卡片填满剩余内容区，列表在卡片内滚动。
            Card(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = LocalPageInsets.current.calculateTopPadding() + 8.dp,
                        bottom = LocalBottomBarSpace.current + 8.dp,
                    ),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                ) {
                    items(lines.reversed()) { raw ->
                        // render "[ts] line": extract the ts field from the NDJSON event
                        // color pinned to theme onSurface (default Text uses onPrimary,
                        // invisible on the theme background in dark mode — user complaint)
                        val line = formatLogLine(raw)
                        Text(
                            line,
                            style = MiuixTheme.textStyles.footnote2,
                            fontFamily = FontFamily.Monospace,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                    if (lines.isEmpty()) item {
                        Text(
                            "暂无日志（等待守护进程执行签到）",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    // 清理日志入口：卡片底部一行按钮 + 上次清理结果回显
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            if (cleanResult.isNotEmpty()) {
                                Text(
                                    cleanResult,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            TextButton(
                                text = if (cleaning) "清理中…" else "清理一周前的日志",
                                enabled = !cleaning,
                                onClick = { showCleanDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 清理确认对话框
            if (showCleanDialog) {
                WindowDialog(
                    show = true,
                    title = "清理日志",
                    onDismissRequest = { showCleanDialog = false },
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "将删除 7 天前的签到日志与事件记录，最近 7 天的日志保留。此操作不可撤销。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                        TextButton(
                            text = "确认清理",
                            onClick = {
                                showCleanDialog = false
                                cleaning = true
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { RootCtl.cleanLogs(7) }
                                    cleaning = false
                                    cleanResult = if (r != null) {
                                        "✅ 已清理：删除 ${r.first} 个过期日志文件，保留 ${r.second} 行近期日志"
                                    } else {
                                        "❌ 清理失败，请重试"
                                    }
                                    withContext(Dispatchers.IO) { lines = RootCtl.log(300) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = "取消",
                            onClick = { showCleanDialog = false },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // refresh FAB — same measured anchor as the accounts add button
            FloatingActionButton(
                onClick = { scope.launch { withContext(Dispatchers.IO) { lines = RootCtl.log(300) } } },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = LocalBottomBarSpace.current + 12.dp),
            ) {
                FabIcon(MiuixIcons.Symbol.Refresh, "刷新日志")
            }
        }
    }
}

// ── 设置 ─────────────────────────────────────────────────────────────────────

@Composable
fun SettingsPage(onOpenAbout: () -> Unit = {}) {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf<StatusView?>(null) }
        var saved by remember { mutableStateOf("") }
        var jitter by remember(status) { mutableStateOf(status?.jitter ?: true) }
        var flavor by remember(status) { mutableStateOf(status?.platformFlavor ?: "windows") }
        var startH by remember(status) { mutableIntStateOf((status?.windowStart ?: 480) / 60) }
        var startM by remember(status) { mutableIntStateOf((status?.windowStart ?: 480) % 60) }
        var endH by remember(status) { mutableIntStateOf((status?.windowEnd ?: 600) / 60) }
        var endM by remember(status) { mutableIntStateOf((status?.windowEnd ?: 600) % 60) }
        var gap by remember(status) { mutableStateOf((status?.accountGap ?: 3).toString()) }
        var showStartPicker by remember { mutableStateOf(false) }
        var showEndPicker by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { status = RootCtl.status()?.let { parseStatus(it) } }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
            item {
                SmallTitle(
                    text = "签到调度",
                    modifier = Modifier.padding(start = 16.dp),
                )
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    Column {
                        // compact display rows; tapping opens a WindowDialog with pickers
                        TimeDisplayRow(
                            label = "开始",
                            hour = startH, minute = startM,
                            onClick = { showStartPicker = true },
                        )
                        TimeDisplayRow(
                            label = "结束",
                            hour = endH, minute = endM,
                            onClick = { showEndPicker = true },
                        )
                        SwitchPreference(
                            title = "随机抖动",
                            summary = "在窗口内按天确定性选点，三应用选点互不相同（防风控）",
                            checked = jitter,
                            onCheckedChange = { jitter = it },
                        )
                        BasicRow("账号间隔（秒）", "同应用多账号串行等待")
                        TextField(value = gap, onValueChange = { gap = it.filter { c -> c.isDigit() } }, label = "秒", modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
                    }
                }
                SmallTitle(
                    text = "平台指纹",
                    modifier = Modifier.padding(start = 16.dp),
                )
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    Column {
                        val flavorItems = listOf("windows", "android")
                        val flavorIdx = flavorItems.indexOf(flavor).coerceAtLeast(0)
                        WindowDropdownPreference(
                            items = flavorItems,
                            selectedIndex = flavorIdx,
                            title = "指纹模式",
                            summary = "windows = 与桌面版请求头完全一致（默认，新 JWT 校验设备指纹时最稳）；android = 实验逃生通道",
                            onSelectedIndexChange = { flavor = flavorItems[it] },
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                        Button(
                            onClick = {
                                val startMin = (startH * 60 + startM).coerceIn(0, 24 * 60)
                                val endMinRaw = endH * 60 + endM
                                // end must be > start; nudge to start+30min when violated
                                val endMin = if (endMinRaw > startMin) endMinRaw.coerceAtMost(24 * 60) else (startMin + 30).coerceAtMost(24 * 60)
                                val patch = """{"window_start_min":$startMin,"window_end_min":$endMin,""" +
                                    """"account_gap_secs":${gap.toIntOrNull() ?: 3},"jitter":$jitter,"platform_flavor":"$flavor"}"""
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { RootCtl.setConfig(patch) }
                                    saved = if (r.code == 0) "已保存" else "保存失败: ${r.stdout.take(120)}"
                                }
                            },
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        ) {
                            Text("保存设置")
                        }
                        if (saved.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                saved,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "说明：windows 指纹 = 默认（与桌面版请求头完全一致；新登录 JWT 校验设备指纹时最稳）。" +
                                "android 指纹仅作为实验逃生通道，若服务端拒绝请切回 windows。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                SmallTitle(
                    text = "其他",
                    modifier = Modifier.padding(start = 16.dp),
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(LocalCardColor.current ?: MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    ArrowPreference(
                        title = "关于 TraeClock",
                        summary = "版本、开源许可与上游贡献",
                        onClick = onOpenAbout,
                    )
                }
            }
        }

        // time picker dialogs (rollers live here, not inline on the page)
        TimePickerDialog(
            show = showStartPicker,
            title = "签到开始时间",
            hour = startH, minute = startM,
            onConfirm = { h, m -> startH = h; startM = m; showStartPicker = false },
            onDismiss = { showStartPicker = false },
        )
        TimePickerDialog(
            show = showEndPicker,
            title = "签到结束时间",
            hour = endH, minute = endM,
            onConfirm = { h, m -> endH = h; endM = m; showEndPicker = false },
            onDismiss = { showEndPicker = false },
        )
    }
}

@Composable
private fun BasicRow(title: String, summary: String) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MiuixTheme.textStyles.body1)
        Text(summary, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

/** Compact time display row: label + HH:mm value, whole row opens the picker dialog. */
@Composable
private fun TimeDisplayRow(
    label: String,
    hour: Int,
    minute: Int,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MiuixTheme.textStyles.body1)
        Text(
            "%02d:%02d".format(hour, minute),
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

/** WindowDialog with hour/minute NumberPickers and a confirm button. */
@Composable
private fun TimePickerDialog(
    show: Boolean,
    title: String,
    hour: Int,
    minute: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var h by remember(show) { mutableIntStateOf(hour) }
    var m by remember(show) { mutableIntStateOf(minute) }
    top.yukonga.miuix.kmp.window.WindowDialog(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                top.yukonga.miuix.kmp.basic.NumberPicker(
                    value = h,
                    onValueChange = { h = it },
                    range = 0..23,
                    label = { it.toString().padStart(2, '0') },
                    wrapAround = true,
                    modifier = Modifier.weight(1f),
                )
                Text(":", style = MiuixTheme.textStyles.title2)
                top.yukonga.miuix.kmp.basic.NumberPicker(
                    value = m,
                    onValueChange = { m = it },
                    range = 0..59,
                    label = { it.toString().padStart(2, '0') },
                    wrapAround = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = "确定",
                onClick = { onConfirm(h, m) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
