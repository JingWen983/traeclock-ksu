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
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.navigationBars
import top.yukonga.miuix.kmp.symbol.toImageVector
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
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
/** 玻璃表面（弹窗/底栏/下拉/FAB/面板）采样用的 backdrop：根层 layerBackdrop 画的内容。
 *  库用它做模糊/折射；API < 33 或取不到时由库自带纯色回退。 */
val LocalAppBackdrop = androidx.compose.runtime.staticCompositionLocalOf<top.yukonga.miuix.kmp.blur.Backdrop?> { null }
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
        // v0.5.46: 根级 Glass FAB 的状态（账号页 → 添加账号底栏；日志页 → 刷新 tick）
        var showAddSheet by remember { mutableStateOf(false) }
        var logRefreshTick by remember { mutableIntStateOf(0) }
        // 系统返回手势在关于页回到设置，而不是直接退出应用
        androidx.activity.compose.BackHandler(enabled = showAbout) { showAbout = false }
        val tabs = listOf("主页", "账号", "日志", "设置")
        val icons = listOf(
            MiuixIcons.Symbol.HomeScreen,
            MiuixIcons.Symbol.Contacts,
            MiuixIcons.Symbol.Notes,
            MiuixIcons.Symbol.Settings,
        )

        // 视觉效果统一交给 miuix-glass / miuix-material：顶栏 progressiveBlur、底栏玻璃胶囊、
        // 玻璃面板全由库渲染（内部就是 miuix-material 的玻璃材质 + RuntimeShader 描边），
        // 应用侧不再自绘 shader / 反光 / 折射。API < 33 时库自带纯色回退。
        val isDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
        // 颜色全部来自当前调色板（莫奈取色后即壁纸色系），不写死 hex。
        val appBackground = if (isDarkTheme) Color.Black else MiuixTheme.colorScheme.background

        // 玻璃要采样的内容层：内容画进 layer，玻璃表面的模糊/折射从它取
        val backdrop = rememberLayerBackdrop {
            drawRect(appBackground)
            drawContent()
        }

        // 底栏 footprint：胶囊高度 + 外边距 + 系统导航条 inset（FAB / 页面底部据此让位）
        // 底栏：悬浮胶囊（横向留边，不再贴边拉满）+ 高度收到 52dp（25dp 图标 + 11sp 标签仍放得下）
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val captionInset = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
        // 高度按库的实际排版算：内容 = 内边距 6dp×2 + 图标 25dp + 标签行高。
        // 库在 fontScale >= 1.6 时把标签从 11sp 切成 16sp（GlassNavigationBar.kt:265），
        // 高度必须跟着放大，否则大字模式标签会被裁掉。
        val navHeight = if (LocalDensity.current.fontScale >= 1.6f) 68.dp else 52.dp
        // 库还会在胶囊下方自己补一段系统条间距，映射见 GlassNavigationBar.kt:337-342。
        // 页面让位必须复算同一套值，否则最后一张卡会被悬浮胶囊压住。
        val systemBottom = maxOf(navInset, captionInset)
        val barBottomPad = when {
            systemBottom <= 16.dp -> 20.dp
            systemBottom >= 28.dp -> systemBottom
            else -> 12.dp + systemBottom
        }
        val barSpace = navHeight + barBottomPad + 8.dp

        Box(Modifier.fillMaxSize().background(appBackground)) {
            top.yukonga.miuix.kmp.basic.Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                topBar = {
                    // 关于页走二级页面顶栏（返回箭头）；其余沿用标签标题
                    GlassTopAppBar(
                        title = if (showAbout) "关于" else tabs[tab],
                        backdrop = backdrop,
                        progressiveBlur = true,
                        navigationIcon = {
                            if (showAbout) {
                                GlassIconButton(
                                    onClick = { showAbout = false },
                                    backdrop = backdrop,
                                ) {
                                    Symbol(
                                        symbol = MiuixIcons.Symbol.Back,
                                        contentDescription = "返回",
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                // v0.5.48: 页面、底栏、根级 FAB 一并放进 Scaffold 的 content（body）。
                // Miuix ScaffoldLayout 先画 body、最后画 root popup host（GlassBottomSheet /
                // GlassDialog / GlassDropdownPreference 弹层），所以弹层与遮罩现在会盖住
                // 底栏和 FAB；底栏/FAB 仍在 layerBackdrop 采样 Box 之外，不参与自采样。
                Box(Modifier.fillMaxSize()) {
                    // 内容铺满整屏，顶栏的渐进模糊才有东西可采
                    CompositionLocalProvider(
                        LocalPageInsets provides innerPadding,
                        LocalBottomBarSpace provides barSpace,
                        LocalAppBackground provides appBackground,
                        LocalAppBackdrop provides backdrop,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layerBackdrop(backdrop)
                        ) {
                            // 页面切换动画：淡入 + 轻微上浮（前进从下、返回从上），关于页也走同一条
                            val pageKey = if (showAbout) -1 else tab
                            AnimatedContent(
                                targetState = pageKey,
                                modifier = Modifier.fillMaxSize(),
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    val enter = fadeIn(tween(durationMillis = 220, delayMillis = 30)) +
                                        slideInVertically(tween(durationMillis = 260)) { h ->
                                            if (forward) h / 26 else -h / 26
                                        }
                                    enter togetherWith fadeOut(tween(durationMillis = 140))
                                },
                                label = "page",
                            ) { key ->
                                when (key) {
                                    -1 -> AboutPage()
                                    0 -> HomePage()
                                    1 -> AccountsPage(showAddSheet = showAddSheet, onShowAddSheetChange = { showAddSheet = it })
                                    2 -> LogPage(refreshTick = logRefreshTick)
                                    else -> SettingsPage(onOpenAbout = { showAbout = true })
                                }
                            }
                        }
                    }
                    if (!showAbout) {
                        GlassNavigationBar(
                            items = tabs.mapIndexed { index, label ->
                                GlassNavigationItem(
                                    icon = icons[index].toImageVector(),
                                    label = label,
                                    contentDescription = label,
                                )
                            },
                            selectedIndex = tab,
                            onSelect = { tab = it },
                            backdrop = backdrop,
                            height = navHeight,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 14.dp),
                        )
                    }
                    // v0.5.46: 根级玻璃 FAB（悬浮在玻璃导航栏上方；按当前页切换「添加账号 / 刷新日志」）
                    // v0.5.48: 随底栏一起移进 Scaffold body，弹层打开时位于遮罩/弹层之下。
                    if (!showAbout && (tab == 1 || tab == 2)) {
                        GlassFloatingActionButton(
                            onClick = { if (tab == 1) showAddSheet = true else logRefreshTick++ },
                            backdrop = backdrop,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 28.dp, bottom = barSpace + 12.dp),
                        ) {
                            FabIcon(
                                if (tab == 1) MiuixIcons.Symbol.Add else MiuixIcons.Symbol.Refresh,
                                if (tab == 1) "添加账号" else "刷新日志",
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── shared page scaffold (status gate) ───────────────────────────────────────

/**
 * v0.5.46 AppCard：Miuix Card 的 miuix-material 玻璃外观替身。
 * - glassShadow：Regular 投影（浅/深自适应，随主题）；
 * - drawEdgeStroke：miuix-material 边缘描边（浅色高光 / 深色细边，forTheme 自动切换）；
 * - cornerRadius 20dp 圆角裁切，内容 padding 由调用方负责（与原 Card 一致）。
 * API < 33 时库自动退回普通阴影/描边，不做 RuntimeShader。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 20.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val shape = RoundedCornerShape(cornerRadius)
    top.yukonga.miuix.kmp.basic.Card(
        modifier = modifier
            .glassShadow(shape = GlassShape(cornerRadius), shadow = GlassShadows.Regular)
            .drawWithContent {
                drawContent()
                drawEdgeStroke(shape = shape, stroke = GlassEdgeStrokes.forTheme(dark), alpha = 1f)
            },
        cornerRadius = cornerRadius,
        colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(),
        content = content,
    )
}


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
        AppCard(
            modifier = Modifier.fillMaxWidth(),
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
        // v0.5.47: 近期积分变动卡片展开态（默认折叠，只显示今日合计）
        var diffExpanded by remember { mutableStateOf(false) }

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
                        AppCard(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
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
                        AppCard(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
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
                                // 积分数字平滑过渡（刷新后从旧值滚到新值，而不是硬跳）
                                val animTotal by animateFloatAsState(
                                    targetValue = snapshot?.total?.toFloat() ?: 0f,
                                    animationSpec = tween(durationMillis = 650),
                                    label = "creditsTotal",
                                )
                                val totalTxt = if (snapshot == null) "…" else "%.0f".format(animTotal)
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
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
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
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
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
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        // v0.5.47: 表头整行可点——默认折叠只显示今日合计，点开展示逐笔明细
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { diffExpanded = !diffExpanded }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("今日", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    (if (todaySum >= 0) "+" else "") + todaySum,
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = if (todaySum >= 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                                )
                                Text(
                                    if (diffExpanded) "收起明细" else "展开明细",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = diffExpanded,
                            enter = fadeIn(tween(200)) + expandVertically(tween(240)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
                        ) {
                            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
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
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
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
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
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
                                                            // v0.5.46: 到期时间来自 paid/free 回查；7 天内到期（含体验版按月）标「即将到期」
                                                            val expiry = p.expireText
                                                                ?: if (p.expireTime == null) "到期未知" else "到期 ${fmtExpire(p.expireTime)}"
                                                            Text(
                                                                expiry + if (p.expireSoon) " · 即将到期" else "",
                                                                style = MiuixTheme.textStyles.footnote2,
                                                                color = if (p.expireSoon) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
fun AccountsPage(showAddSheet: Boolean, onShowAddSheetChange: (Boolean) -> Unit) {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var accounts by remember { mutableStateOf(DataCache.accounts) }
        var filter by remember { mutableStateOf<String?>(null) }
        // login flow state (moved from the removed 登录 tab)
        var activeFlow by remember { mutableStateOf<String?>(null) }
        var result by remember { mutableStateOf("") }
        var traeUrl by remember { mutableStateOf<String?>(null) }
        var wbState by remember { mutableStateOf<String?>(null) }
        var wbUrl by remember { mutableStateOf<String?>(null) }
        var wbPollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        // 浏览器授权（Trae）：应用自己监听 127.0.0.1:17388 接回调
        var catcher by remember { mutableStateOf<TraeLoginCatcher?>(null) }
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose { catcher?.stop(); wbPollJob?.cancel() }
        }
        fun refresh() = scope.launch {
            withContext(Dispatchers.IO) {
                accounts = RootCtl.accounts(filter).map { parseAccount(it) }.also { DataCache.accounts = it }
            }
        }
        LaunchedEffect(filter) { refresh() }

        fun closeFlow() {
            activeFlow = null; traeUrl = null; wbState = null; wbUrl = null
            wbPollJob?.cancel(); wbPollJob = null
            catcher?.stop(); catcher = null
        }

        // 本机 17388 监听收到的回调：换凭证落库并刷新账号列表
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
            val view = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
            view.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            view.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            // 走选择器交到浏览器手里：装了 Trae 客户端时 www.trae.cn 的 App Link 会抢走授权页
            val chooser = android.content.Intent.createChooser(view, "选择浏览器登录")
            chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            RootCtlAppContextHolder.context.startActivity(chooser)
        }.isSuccess

        // 浏览器授权（Trae）：起本机 17388 监听 → 系统浏览器打开授权页 →
        // 浏览器重定向回 127.0.0.1:17388 时由监听接住回调。
        fun startBrowserFlow() {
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
            scope.launch {
                val j = withContext(Dispatchers.IO) { RootCtl.traeLoginUrl() }
                val u = j?.get("url")?.asString
                if (u == null) {
                    c.stop(); catcher = null
                    result = "❌ 生成授权链接失败"
                    return@launch
                }
                traeUrl = u
                if (openUrlInBrowser(u)) {
                    activeFlow = "trae"
                } else {
                    c.stop(); catcher = null
                    result = "❌ 打不开浏览器"
                }
            }
        }

        // 浏览器授权（WorkBuddy）：wb-start 拿 state + auth_url → 系统浏览器打开 →
        // 应用每 3 秒 wb-poll 一次直到 token 落库（最长 5 分钟）。
        fun startWbBrowserFlow() {
            wbPollJob?.cancel(); wbPollJob = null
            scope.launch {
                val j = withContext(Dispatchers.IO) { RootCtl.wbStart() }
                val st = j?.get("state")?.asString
                val u = j?.get("auth_url")?.asString
                if (st == null || u == null) {
                    result = "❌ 获取登录链接失败"
                    return@launch
                }
                wbState = st
                wbUrl = u
                if (!openUrlInBrowser(u)) {
                    result = "❌ 打不开浏览器"
                    return@launch
                }
                activeFlow = "wb"
                wbPollJob = scope.launch {
                    repeat(100) {
                        val r = withContext(Dispatchers.IO) { RootCtl.wbPoll(st) }
                        val o = r.json()
                        if (o?.get("pending")?.asBoolean == true) {
                            kotlinx.coroutines.delay(3000)
                        } else {
                            result = if (o?.get("ok")?.asBoolean == true) {
                                "✅ WorkBuddy 登录成功：" + (o["user_id"]?.asString ?: "")
                            } else {
                                "❌ " + r.stdout.take(160)
                            }
                            closeFlow()
                            refresh()
                            return@launch
                        }
                    }
                    result = "❌ 登录超时（5 分钟内未完成授权），请重试"
                    closeFlow()
                }
            }
        }

        // 浏览器授权进行中：Trae 等本机 17388 回调；WorkBuddy 轮询 wb-poll。
        // v0.5.46: GlassDialog 常驻组合（show 切换），保留退出动画；lastFlow 记住标题/文案，
        // 关闭瞬间不闪文案。不再 if+return 替换整页：底下的账号列表仍可见。
        var lastFlow by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(activeFlow) { if (activeFlow != null) lastFlow = activeFlow }
        val dialogFlow = activeFlow ?: lastFlow
        val isTraeDialog = dialogFlow == "trae"
        GlassDialog(
            show = activeFlow != null,
            title = if (isTraeDialog || dialogFlow == null) "浏览器授权" else "WorkBuddy 浏览器登录",
            onDismissRequest = { if (isTraeDialog) catcher?.stop(); catcher = null; closeFlow() },
            backdrop = LocalAppBackdrop.current,
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isTraeDialog) {
                        "已在浏览器打开 Trae 授权页。登录完成后浏览器会跳回本机，这里随即显示结果。"
                    } else {
                        "已在浏览器打开 WorkBuddy 登录页。完成授权后这里会自动显示结果。"
                    },
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    if (isTraeDialog) {
                        "浏览器没自动打开的话，点下面按钮重试；授权页里若提示跳转失败，属正常，回到这里等结果即可。"
                    } else {
                        "浏览器没自动打开的话，点下面按钮重试；等待超过 5 分钟会自动结束，重新点登录即可。"
                    },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                GlassDialogButton(
                    onClick = { (if (isTraeDialog) traeUrl else wbUrl)?.let { openUrlInBrowser(it) } },
                    modifier = Modifier.fillMaxWidth(),
                    role = GlassDialogButtonRole.Primary,
                ) { Text("重新打开浏览器") }
                GlassDialogButton(
                    onClick = { if (isTraeDialog) catcher?.stop(); catcher = null; closeFlow() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("取消") }
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                        CharChip("全部", filter == null) { filter = null }
                        Apps.ALL.forEach { app -> CharChip(Apps.displayName(app), filter == app) { filter = app } }
                    }
                    // 登录/导入结果卡片：出现时展开淡入，清除时收起，避免顶部内容瞬间跳动
                    AnimatedVisibility(
                        visible = result.isNotEmpty(),
                        enter = fadeIn(tween(200)) + expandVertically(tween(240)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
                    ) {
                        AppCard(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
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
                    AppCard(
                        // animateItem：新增/删除账号、筛选切换时卡片平滑推移而不是瞬移
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).animateItem(),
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
                            if (a.needsRelogin && a.reloginReason.isNotEmpty()) {
                                Text(
                                    "重登原因：" + a.reloginReason,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.error,
                                    maxLines = 3,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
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
                                } else if (a.app == Apps.WB) {
                                    TextButton(
                                        text = "刷新凭证",
                                        onClick = {
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) { RootCtl.wbRefresh(a.userId) }
                                                val j = res.json()
                                                result = if (j?.get("ok")?.asBoolean == true) {
                                                    "✅ WorkBuddy 凭证已刷新"
                                                } else {
                                                    "❌ " + (j?.get("error")?.asString ?: "刷新失败")
                                                }
                                                refresh()
                                            }
                                        },
                                    )
                                }
                                TextButton(
                                    text = if (a.app == Apps.WB && a.needsRelogin) "解除重登标记" else "解除冷却",
                                    onClick = {
                                        scope.launch {
                                            val n = withContext(Dispatchers.IO) { RootCtl.clearCooldown(a.userId) }
                                            result = when {
                                                n == null -> "❌ 解除失败"
                                                n > 0 && a.app == Apps.WB -> "✅ 已解除该账号重登标记（$n 项），可点「刷新凭证」或等下一轮签到探测"
                                                n > 0 -> "✅ 已解除该账号冷却（$n 条）"
                                                else -> "该账号当前没有可解除的冷却/重登标记"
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
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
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

            // v0.5.46: 玻璃底部面板。GlassBottomSheet 需要 backdrop 才做背景采样/折射
            // （原 WindowBottomSheet 是 window 级纯色面板）；行本身也用 GlassCard(onClick)。
            GlassBottomSheet(
                show = showAddSheet,
                title = "添加账号",
                onDismissRequest = { onShowAddSheetChange(false) },
                backdrop = LocalAppBackdrop.current,
            ) { innerPadding ->
                Column(
                    Modifier
                        .padding(innerPadding)
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 12.dp),
                ) {
                    // v0.5.45: 登录入口只剩「点一下 → 打开系统浏览器」；应用内 WebView、
                    // 粘贴 JWT、本机导入/自检都从 App 移除（CLI 子命令仍留给命令行用）。
                    listOf(
                        Triple("Trae", "用浏览器登录（授权完成后自动返回）") { startBrowserFlow() },
                        Triple("WorkBuddy", "用浏览器登录（授权完成后自动返回）") { startWbBrowserFlow() },
                    ).forEach { (label, hint, action) ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            insideMargin = PaddingValues(0.dp),
                            onClick = {
                                onShowAddSheetChange(false)
                                action()
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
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
fun LogPage(refreshTick: Int = 0) {
    StatusGate { _ ->
        val scope = rememberCoroutineScope()
        var lines by remember { mutableStateOf<List<String>>(emptyList()) }
        var showCleanDialog by remember { mutableStateOf(false) }
        var cleaning by remember { mutableStateOf(false) }
        var cleanResult by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { lines = RootCtl.log(300) }
        }
        // v0.5.46: 根级 Glass FAB 点刷新只递增 tick
        LaunchedEffect(refreshTick) { if (refreshTick > 0) { withContext(Dispatchers.IO) { lines = RootCtl.log(300) } } }
        Box(Modifier.fillMaxSize()) {
            // 日志整块包进一张卡片：纯黑底上日志区要有可见背景（与其余页面卡片一致）。
            // 外层留出顶栏/底栏安全区，卡片填满剩余内容区，列表在卡片内滚动。
            AppCard(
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
                            modifier = Modifier.padding(vertical = 1.dp).animateItem(),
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

            // 清理确认对话框（v0.5.46: 常驻 GlassDialog，show 切换保留退场动画）
            GlassDialog(
                show = showCleanDialog,
                title = "清理日志",
                onDismissRequest = { showCleanDialog = false },
                backdrop = LocalAppBackdrop.current,
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "将删除 7 天前的签到日志与事件记录，最近 7 天的日志保留。此操作不可撤销。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    GlassDialogButton(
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
                        role = GlassDialogButtonRole.Primary,
                    ) { Text("确认清理") }
                    GlassDialogButton(
                        onClick = { showCleanDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("取消") }
                }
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
                AppCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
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
                        GlassTextField(value = gap, onValueChange = { gap = it.filter { c -> c.isDigit() } }, label = "秒", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp))
                    }
                }
                SmallTitle(
                    text = "平台指纹",
                    modifier = Modifier.padding(start = 16.dp),
                )
                AppCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Column {
                        val flavorItems = listOf("windows", "android")
                        val flavorIdx = flavorItems.indexOf(flavor).coerceAtLeast(0)
                        GlassDropdownPreference(
                            items = flavorItems,
                            selectedIndex = flavorIdx,
                            title = "指纹模式",
                            summary = "windows = 与桌面版请求头完全一致（默认，新 JWT 校验设备指纹时最稳）；android = 实验逃生通道",
                            onSelectedIndexChange = { flavor = flavorItems[it] },
                            backdrop = LocalAppBackdrop.current,
                        )
                    }
                }
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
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
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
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
    GlassDialog(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        backdrop = LocalAppBackdrop.current,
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
            GlassDialogButton(
                onClick = { onConfirm(h, m) },
                modifier = Modifier.fillMaxWidth(),
                role = GlassDialogButtonRole.Primary,
            ) { Text("确定") }
        }
    }
}
