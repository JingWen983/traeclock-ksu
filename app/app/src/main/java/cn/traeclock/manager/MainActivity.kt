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
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.DropdownColors
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import java.util.concurrent.atomic.AtomicInteger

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

private fun JsonObject?.strField(key: String): String? =
    runCatching { this?.get(key)?.takeIf { !it.isJsonNull }?.asString }.getOrNull()

private fun JsonObject?.boolField(key: String): Boolean? =
    runCatching { this?.get(key)?.takeIf { !it.isJsonNull }?.asBoolean }.getOrNull()

/** Monotonic-key log row so LazyColumn never sees duplicate keys on repeated log lines. */
data class LogLineItem(val key: String, val text: String)

class SnackbarNotifier(
    private val state: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    private var lastMsg: String? = null
    private var lastAtMs: Long = 0L

    fun show(msg: String, long: Boolean = msg.startsWith("❌")) {
        if (msg.isEmpty()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (msg == lastMsg && now - lastAtMs < 2000L) return
        lastMsg = msg
        lastAtMs = now
        scope.launch {
            state.showSnackbar(
                message = msg,
                withDismissAction = true,
                duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        }
    }
}

class HomeUiState(initialStatus: StatusView?, initialCredits: CreditsSnapshot?) {
    var status by mutableStateOf(initialStatus)
    var snapshot by mutableStateOf(initialCredits)
    var diffs by mutableStateOf<List<CreditDiffRow>>(emptyList())
    var busy by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var expandedPacks by mutableStateOf(setOf<String>())
    var diffExpanded by mutableStateOf(false)
}

data class SettingsDraft(
    val startH: Int,
    val startM: Int,
    val endH: Int,
    val endM: Int,
    val gap: String,
    val jitter: Boolean,
    val flavor: String,
) {
    companion object {
        fun fromStatus(s: StatusView): SettingsDraft = SettingsDraft(
            startH = (s.windowStart / 60).coerceIn(0, 23),
            startM = (s.windowStart % 60).coerceIn(0, 59),
            endH = ((s.windowEnd % 1440) / 60).coerceIn(0, 23),
            endM = (s.windowEnd % 60).coerceIn(0, 59),
            gap = s.accountGap.toString(),
            jitter = s.jitter,
            flavor = s.platformFlavor,
        )
    }
}

class SettingsUiHolder {
    var loaded by mutableStateOf(false)
    var loadFailed by mutableStateOf(false)
    var status by mutableStateOf<StatusView?>(null)
    var draft by mutableStateOf<SettingsDraft?>(null)
    var baseline by mutableStateOf<SettingsDraft?>(null)
    var saving by mutableStateOf(false)
    var saveError by mutableStateOf<String?>(null)
}

class LogUiHolder {
    var items by mutableStateOf<List<LogLineItem>>(emptyList())
    var loaded by mutableStateOf(false)
    var loadFailed by mutableStateOf(false)
    var cleaning by mutableStateOf(false)
}

private fun openUrlInBrowser(url: String): Boolean = runCatching {
    val view = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
    view.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
    view.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    // 走选择器交到浏览器手里：装了 Trae 客户端时 www.trae.cn 的 App Link 会抢走授权页
    val chooser = android.content.Intent.createChooser(view, "选择浏览器登录")
    chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    RootCtlAppContextHolder.context.startActivity(chooser)
}.isSuccess

/**
 * Process-scoped login orchestrator: lives in TraeClockApp (outside AnimatedContent)
 * so switching tabs never cancels an in-flight OAuth flow or leaks a poller/listener.
 * All UI mutation happens on Main (appScope defaults to Android main dispatcher).
 */
class LoginFlowController(
    private val scope: CoroutineScope,
    private val notify: (String) -> Unit,
    private val onAccountsChanged: () -> Unit,
) {
    var activeFlow by mutableStateOf<String?>(null)
        private set
    var lastFlow by mutableStateOf<String?>(null)
        private set
    var traeUrl by mutableStateOf<String?>(null)
        private set
    var wbUrl by mutableStateOf<String?>(null)
        private set

    private var wbState: String? = null
    private var flowJob: Job? = null
    private var generation: Int = 0
    private var catcher: TraeLoginCatcher? = null

    private fun updateActive(app: String?) {
        activeFlow = app
        if (app != null) lastFlow = app
    }

    private fun clearFlowFields() {
        updateActive(null)
        traeUrl = null
        wbState = null
        wbUrl = null
    }

    /** User-initiated cancel / supersede (called from Main UI callbacks only). */
    fun cancelFlow() {
        generation++
        val job = flowJob
        flowJob = null
        job?.cancel()
        catcher?.stop()
        catcher = null
        clearFlowFields()
    }

    /**
     * Completion cleanup from inside/outside flowJob. Never cancels the currently
     * executing job itself so Snackbar reporting after cleanup still completes.
     */
    private fun finishInternal(selfJob: Job?) {
        generation++
        catcher?.stop()
        catcher = null
        val job = flowJob
        flowJob = null
        if (job != null && job != selfJob) job.cancel()
        clearFlowFields()
    }

    fun reopenBrowser() {
        val target = if (activeFlow == "trae") traeUrl else if (activeFlow == "wb") wbUrl else null
        if (target == null || !openUrlInBrowser(target)) {
            notify("❌ 打不开浏览器，请确认已安装浏览器应用")
        }
    }

    private fun runTraeExchange(cbUrl: String, gen: Int) {
        if (gen != generation) return
        catcher?.stop()
        catcher = null
        flowJob = scope.launch {
            val self = kotlinx.coroutines.currentCoroutineContext()[Job]
            val r = runIoCatching { RootCtl.traeCallback(cbUrl) }.getOrNull()
            if (gen != generation) return@launch
            val j = r?.json()
            val ok = j.boolField("ok") == true
            val msg = if (ok) {
                "✅ Trae 登录成功：" + (j.strField("name") ?: j.strField("user_id") ?: "")
            } else {
                "❌ " + (j.strField("error") ?: r?.stdout?.take(160) ?: "登录回调处理失败")
            }
            finishInternal(self)
            notify(msg)
            if (ok) onAccountsChanged()
        }
    }

    fun startTraeFlow() {
        cancelFlow()
        val gen = generation
        val c = TraeLoginCatcher(
            onCallback = { cb ->
                scope.launch {
                    if (gen == generation) runTraeExchange(cb, gen)
                }
            },
            onError = { msg ->
                scope.launch {
                    if (gen == generation) {
                        finishInternal(kotlinx.coroutines.currentCoroutineContext()[Job])
                        notify("❌ 本机回调监听失败（端口 17388 被占用？$msg）")
                    }
                }
            },
        )
        catcher = c
        c.start()
        flowJob = scope.launch {
            val self = kotlinx.coroutines.currentCoroutineContext()[Job]
            val j = runIoCatching { RootCtl.traeLoginUrl() }.getOrNull()
            if (gen != generation) {
                c.stop()
                return@launch
            }
            val u = j.strField("url")
            if (u == null) {
                finishInternal(self)
                notify("❌ 生成授权链接失败")
                return@launch
            }
            traeUrl = u
            if (!openUrlInBrowser(u)) {
                finishInternal(self)
                notify("❌ 打不开浏览器")
                return@launch
            }
            updateActive("trae")
        }
    }

    fun startWbFlow() {
        cancelFlow()
        val gen = generation
        flowJob = scope.launch {
            val self = kotlinx.coroutines.currentCoroutineContext()[Job]
            val j = runIoCatching { RootCtl.wbStart() }.getOrNull()
            if (gen != generation) return@launch
            val st = j.strField("state")
            val u = j.strField("auth_url")
            if (st == null || u == null) {
                finishInternal(self)
                notify("❌ 获取登录链接失败")
                return@launch
            }
            wbState = st
            wbUrl = u
            if (!openUrlInBrowser(u)) {
                finishInternal(self)
                notify("❌ 打不开浏览器")
                return@launch
            }
            updateActive("wb")
            var consecutiveFails = 0
            var iter = 0
            while (iter < 100 && gen == generation) {
                iter++
                val r = runIoCatching { RootCtl.wbPoll(st) }.getOrNull()
                if (gen != generation) return@launch
                if (r == null) {
                    consecutiveFails++
                    if (consecutiveFails >= 5) {
                        finishInternal(self)
                        notify("❌ WorkBuddy 登录轮询连续失败，请重试")
                        return@launch
                    }
                    delay(3000)
                    continue
                }
                consecutiveFails = 0
                val o = r.json()
                if (o.boolField("pending") == true) {
                    delay(3000)
                } else if (o.boolField("ok") == true) {
                    val who = o.strField("user_id") ?: ""
                    finishInternal(self)
                    notify("✅ WorkBuddy 登录成功" + (if (who.isNotEmpty()) "：$who" else ""))
                    onAccountsChanged()
                    return@launch
                } else {
                    finishInternal(self)
                    notify("❌ " + (o.strField("error") ?: r.stdout.take(160)))
                    return@launch
                }
            }
            if (gen == generation) {
                finishInternal(self)
                notify("❌ 登录超时（5 分钟内未完成授权），请重试")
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
fun TraeClockApp() {
    // 莫奈取色：Android 12+ 直接从系统壁纸派生主题色，深浅仍跟随系统；低于 12 退回默认调色板。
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
        var showAbout by remember { mutableStateOf(false) }
        var showAddSheet by remember { mutableStateOf(false) }
        var logRefreshTick by remember { mutableIntStateOf(0) }
        var accountRefreshTick by remember { mutableIntStateOf(0) }
        var accountFilter by remember { mutableStateOf<String?>(null) }
        androidx.activity.compose.BackHandler(enabled = showAbout) { showAbout = false }
        val tabs = listOf("主页", "账号", "日志", "设置")
        val icons = listOf(
            MiuixIcons.Symbol.HomeScreen,
            MiuixIcons.Symbol.Contacts,
            MiuixIcons.Symbol.Notes,
            MiuixIcons.Symbol.Settings,
        )

        val isDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
        val appBackground = if (isDarkTheme) Color.Black else MiuixTheme.colorScheme.background
        val backdrop = rememberLayerBackdrop {
            drawRect(appBackground)
            drawContent()
        }

        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val captionInset = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
        val navHeight = if (LocalDensity.current.fontScale >= 1.6f) 68.dp else 52.dp
        val systemBottom = maxOf(navInset, captionInset)
        val barBottomPad = when {
            systemBottom <= 16.dp -> 20.dp
            systemBottom >= 28.dp -> systemBottom
            else -> 12.dp + systemBottom
        }
        val barSpace = navHeight + barBottomPad + 8.dp

        // Hoisted state & coroutine scope: survive tab switches inside AnimatedContent
        val appScope = rememberCoroutineScope()
        val snackbarState = remember { SnackbarHostState() }
        val notifier = remember(snackbarState, appScope) { SnackbarNotifier(snackbarState, appScope) }
        val notify: (String) -> Unit = remember(notifier) { { msg -> notifier.show(msg) } }
        val homeUi = remember { HomeUiState(DataCache.status, DataCache.credits) }
        val settingsHolder = remember { SettingsUiHolder() }
        val logHolder = remember { LogUiHolder() }
        val loginController = remember {
            LoginFlowController(
                scope = appScope,
                notify = { msg -> notifier.show(msg) },
                onAccountsChanged = { accountRefreshTick++ },
            )
        }
        val homeListState = rememberLazyListState()
        val accountsListState = rememberLazyListState()
        val logListState = rememberLazyListState()
        val settingsListState = rememberLazyListState()
        val aboutListState = rememberLazyListState()

        Box(Modifier.fillMaxSize().background(appBackground)) {
            top.yukonga.miuix.kmp.basic.Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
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
                snackbarHost = {
                    SnackbarHost(
                        state = snackbarState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (showAbout) navInset + 12.dp else if (tab == 1 || tab == 2) barSpace + 76.dp else barSpace + 8.dp),
                    )
                },
            ) { innerPadding ->
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalPageInsets provides innerPadding,
                        LocalBottomBarSpace provides barSpace,
                        LocalAppBackground provides appBackground,
                        LocalAppBackdrop provides backdrop,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layerBackdrop(backdrop),
                        ) {
                            val pageKey = if (showAbout) -1 else tab
                            val orderOf = { k: Int -> if (k == -1) tabs.size else k }
                            AnimatedContent(
                                targetState = pageKey,
                                modifier = Modifier.fillMaxSize(),
                                transitionSpec = {
                                    val forward = orderOf(targetState) > orderOf(initialState)
                                    val enter = fadeIn(tween(durationMillis = 220, delayMillis = 30)) +
                                        slideInVertically(tween(durationMillis = 260)) { h ->
                                            if (forward) h / 26 else -h / 26
                                        }
                                    enter togetherWith fadeOut(tween(durationMillis = 140))
                                },
                                label = "page",
                            ) { key ->
                                when (key) {
                                    -1 -> AboutPage(listState = aboutListState, notify = notify)
                                    0 -> HomePage(listState = homeListState, ui = homeUi, appScope = appScope, notify = notify)
                                    1 -> AccountsPage(
                                        listState = accountsListState,
                                        filter = accountFilter,
                                        onFilterChange = { accountFilter = it },
                                        accountRefreshTick = accountRefreshTick,
                                        appScope = appScope,
                                        notify = notify,
                                    )
                                    2 -> LogPage(
                                        listState = logListState,
                                        holder = logHolder,
                                        appScope = appScope,
                                        notify = notify,
                                        refreshTick = logRefreshTick,
                                    )
                                    else -> SettingsPage(
                                        listState = settingsListState,
                                        holder = settingsHolder,
                                        appScope = appScope,
                                        notify = notify,
                                        onOpenAbout = { showAbout = true },
                                    )
                                }
                            }
                        }

                        // Shell-owned dialogs & sheets (compose-popup draws above snackbar)
                        val dialogFlow = loginController.activeFlow ?: loginController.lastFlow
                        val isTraeDialog = dialogFlow == "trae"
                        GlassDialog(
                            show = loginController.activeFlow != null,
                            title = if (isTraeDialog || dialogFlow == null) "浏览器授权" else "WorkBuddy 浏览器登录",
                            onDismissRequest = { loginController.cancelFlow() },
                            backdrop = LocalAppBackdrop.current,
                        ) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    GlassDialogButton(
                                        onClick = { loginController.cancelFlow() },
                                        modifier = Modifier.weight(1f),
                                        role = GlassDialogButtonRole.Normal,
                                    ) { Text("取消", style = MiuixTheme.textStyles.button) }
                                    GlassDialogButton(
                                        onClick = { loginController.reopenBrowser() },
                                        modifier = Modifier.weight(1f),
                                        role = GlassDialogButtonRole.Primary,
                                    ) { Text("重新打开浏览器", style = MiuixTheme.textStyles.button) }
                                }
                            }
                        }

                        GlassBottomSheet(
                            show = showAddSheet,
                            title = "添加账号",
                            onDismissRequest = { showAddSheet = false },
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
                                    Triple("Trae", "用浏览器登录（授权完成后自动返回）") { loginController.startTraeFlow() },
                                    Triple("WorkBuddy", "用浏览器登录（授权完成后自动返回）") { loginController.startWbFlow() },
                                ).forEach { (label, hint, action) ->
                                    GlassCard(
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                        insideMargin = PaddingValues(0.dp),
                                        onClick = {
                                            showAddSheet = false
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

class GateState {
    var rootOk by mutableStateOf<Boolean?>(null)
    var moduleOk by mutableStateOf<Boolean?>(null)
    var probing by mutableStateOf(false)
    var gen: Int = 0
    var job: Job? = null
}

@Composable
fun StatusGate(content: @Composable (refresh: () -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    val gs = remember { GateState() }
    val recheckState = rememberUpdatedState { forceRoot: Boolean ->
        val myGen = ++gs.gen
        gs.job?.cancel()
        gs.probing = true
        gs.job = scope.launch {
            try {
                val pair = RootCtl.probeAccess(forceRoot)
                if (myGen != gs.gen) return@launch
                gs.rootOk = pair.first
                gs.moduleOk = pair.second
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (myGen == gs.gen && gs.rootOk == null) gs.rootOk = false
            } finally {
                if (myGen == gs.gen) gs.probing = false
            }
        }
    }

    // Re-probe whenever the app returns from the root-manager / system settings.
    val lifecycleOwner = LocalContext.current as? LifecycleOwner
    val curRootOk = rememberUpdatedState(gs.rootOk)
    val curModuleOk = rememberUpdatedState(gs.moduleOk)
    DisposableEffect(lifecycleOwner) {
        val owner = lifecycleOwner ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && (curRootOk.value != true || curModuleOk.value != true)) {
                recheckState.value(curRootOk.value != true)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            gs.gen++
            gs.job?.cancel()
        }
    }
    LaunchedEffect(Unit) { recheckState.value(true) }

    when {
        gs.rootOk == null -> GateLoadingCard()
        gs.rootOk == false -> GateCard(
            title = "未获得 Root",
            summary = "本应用需要 KernelSU/Magisk root 才能与模块通信。请确认已在 Root 管理器中授予本应用 Root 权限（若刚被拒绝过，重试时会重新请求授权）。",
            probing = gs.probing,
            onRetry = { recheckState.value(true) },
        )
        gs.moduleOk != true -> GateCard(
            title = "未检测到 TraeClock 模块",
            summary = "请先在 KernelSU 管理器中刷入 TraeClock 模块 zip 并重启。若刚刷入完成，点下方重新检测。",
            probing = gs.probing,
            onRetry = { recheckState.value(false) },
        )
        else -> content { recheckState.value(false) }
    }
}

@Composable
private fun gateOuterModifier(): Modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(
            start = 12.dp,
            end = 12.dp,
            top = LocalPageInsets.current.calculateTopPadding() + 16.dp,
            bottom = LocalBottomBarSpace.current + 16.dp,
        )

@Composable
private fun GateLoadingCard() {
    Column(modifier = gateOuterModifier()) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator()
                Text("正在检测 Root 与模块…", style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

@Composable
private fun GateCard(title: String, summary: String, probing: Boolean = false, onRetry: (() -> Unit)? = null) {
    Column(modifier = gateOuterModifier()) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MiuixTheme.textStyles.title2)
                Spacer(Modifier.height(6.dp))
                Text(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                if (onRetry != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onRetry() },
                        enabled = !probing,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (probing) "检测中…" else "重新检测")
                    }
                }
            }
        }
    }
}

// ── 主页（守护进程状态 + 实时积分）──────────────────────────────────────────

@Composable
fun HomePage(listState: LazyListState, ui: HomeUiState, appScope: CoroutineScope, notify: (String) -> Unit) {
    StatusGate { _ ->
        val statusSeq = remember { AtomicInteger(0) }
        val creditsSeq = remember { AtomicInteger(0) }
        val diffSeq = remember { AtomicInteger(0) }

        fun refreshStatus() {
            val my = statusSeq.incrementAndGet()
            appScope.launch {
                val s = runIoCatching { RootCtl.status()?.let { parseStatus(it) } }.getOrNull()
                if (my == statusSeq.get() && s != null) {
                    DataCache.status = s
                    ui.status = s
                }
            }
        }
        fun refreshCredits() {
            val my = creditsSeq.incrementAndGet()
            ui.refreshing = true
            appScope.launch {
                try {
                    val s = runIoCatching { RootCtl.credits()?.let { parseCredits(it) } }.getOrNull()
                    if (my == creditsSeq.get() && s != null) {
                        DataCache.credits = s
                        ui.snapshot = s
                    }
                } finally {
                    if (my == creditsSeq.get()) ui.refreshing = false
                }
            }
        }
        fun refreshDiffs() {
            val my = diffSeq.incrementAndGet()
            appScope.launch {
                val d = runIoCatching { RootCtl.creditDiffs().map { parseCreditDiff(it) } }.getOrNull()
                if (my == diffSeq.get() && d != null) ui.diffs = d
            }
        }
        fun triggerRunNow() {
            if (ui.busy) return
            ui.busy = true
            appScope.launch {
                try {
                    val r = runIoCatching { RootCtl.runNow(null) }.getOrNull()
                    if (r != null && r.code == 0) {
                        notify("已触发全部签到，结果见日志页")
                        refreshStatus()
                        refreshCredits()
                        refreshDiffs()
                    } else {
                        notify("触发失败: " + (r?.stdout?.take(120) ?: "网络或 root 异常"))
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    notify("签到触发异常：" + (t.message ?: "未知错误"))
                } finally {
                    ui.busy = false
                }
            }
        }

        LaunchedEffect(Unit) {
            refreshStatus()
            refreshCredits()
            refreshDiffs()
        }
        // real-time dashboard: auto refresh every 60s while Home page stays active
        LaunchedEffect(Unit) {
            while (isActive) {
                delay(60_000)
                if (!ui.refreshing) refreshCredits()
            }
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
            item {
                val s = ui.status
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
                                    targetValue = ui.snapshot?.total?.toFloat() ?: 0f,
                                    animationSpec = tween(durationMillis = 650),
                                    label = "creditsTotal",
                                )
                                val totalTxt = if (ui.snapshot == null) "…" else "%.0f".format(animTotal)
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
                            Button(
                                onClick = { triggerRunNow() },
                                enabled = !ui.busy,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (ui.busy) "签到中…" else "立即签到（全部）")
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
                val todayDiffs = ui.diffs.filter { it.date == todayStr() }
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
                                .clickable { ui.diffExpanded = !ui.diffExpanded }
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
                                    if (ui.diffExpanded) "收起明细" else "展开明细",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = ui.diffExpanded,
                            enter = fadeIn(tween(200)) + expandVertically(tween(240)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
                        ) {
                            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ui.diffs.isEmpty()) {
                                    Text(
                                        "暂无记录。每轮签到前后各读取一次积分并对比，变动会显示在这里。",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                } else {
                                    ui.diffs.take(20).forEach { d ->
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
                val snap = ui.snapshot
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
                                            text = if (key in ui.expandedPacks) "收起明细" else "包明细（${r.packs.size}）",
                                            onClick = {
                                                ui.expandedPacks = if (key in ui.expandedPacks) ui.expandedPacks - key else ui.expandedPacks + key
                                            },
                                        )
                                        AnimatedVisibility(visible = key in ui.expandedPacks) {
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
                        text = if (ui.refreshing) "刷新中…" else "手动刷新积分",
                        enabled = !ui.refreshing,
                        onClick = { refreshCredits() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ── 账号 ─────────────────────────────────────────────────────────────────────

private enum class AccountSwipeAnchor { Closed, Opened }

@Composable
fun AccountsPage(
    listState: LazyListState,
    filter: String?,
    onFilterChange: (String?) -> Unit,
    accountRefreshTick: Int,
    appScope: CoroutineScope,
    notify: (String) -> Unit,
) {
    StatusGate { _ ->
        var accounts by remember { mutableStateOf(DataCache.accounts) }
        var loaded by remember { mutableStateOf(false) }
        var busyKeys by remember { mutableStateOf(setOf<String>()) }
        var pendingEnabled by remember { mutableStateOf(mapOf<String, Boolean>()) }
        var pendingDelete by remember { mutableStateOf<AccountRow?>(null) }
        var lastDelete by remember { mutableStateOf<AccountRow?>(null) }
        var openDeleteKey by remember { mutableStateOf<String?>(null) }
        var menuKey by remember { mutableStateOf<String?>(null) }
        val haptic = LocalHapticFeedback.current
        val menuBackdrop = LocalAppBackdrop.current
        val menuVisuals = GlassPopupDefaults.visuals()
        val menuShape = remember { RoundedCornerShape(16.dp) }
        val menuSurfaceFactory = remember(menuBackdrop, menuVisuals) {
            glassSurface(backdrop = menuBackdrop, visuals = menuVisuals, cornerRadius = 16.dp)
        }
        val menuDropdownColors: DropdownColors = DropdownDefaults.dropdownColors(
            contentColor = MiuixTheme.colorScheme.onSurface,
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
            selectedContentColor = MiuixTheme.colorScheme.onSurface,
        )
        val loadSeq = remember { AtomicInteger(0) }
        LaunchedEffect(pendingDelete) { if (pendingDelete != null) lastDelete = pendingDelete }
        LaunchedEffect(filter) {
            openDeleteKey = null
            menuKey = null
        }
        LaunchedEffect(openDeleteKey) { if (openDeleteKey != null) menuKey = null }

        suspend fun fetchAccounts(f: String?) {
            val my = loadSeq.incrementAndGet()
            val list = runIoCatching { RootCtl.accounts(f).map { parseAccount(it) } }.getOrNull()
            if (my == loadSeq.get() && list != null) {
                DataCache.accounts = list
                accounts = list
                loaded = true
            } else if (my == loadSeq.get() && list == null) {
                loaded = true
            }
        }
        LaunchedEffect(filter, accountRefreshTick) { fetchAccounts(filter) }

        fun launchAccountAction(key: String, block: suspend () -> Unit) {
            if (key in busyKeys) return
            busyKeys = busyKeys + key
            appScope.launch {
                try {
                    block()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    notify("❌ 操作异常：" + (t.message ?: "执行失败"))
                } finally {
                    busyKeys = busyKeys - key
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
                item(key = "account_filter_row") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    ) {
                        CharChip("全部", filter == null) { onFilterChange(null) }
                        Apps.ALL.forEach { app -> CharChip(Apps.displayName(app), filter == app) { onFilterChange(app) } }
                        Spacer(Modifier.weight(1f))
                        Text(
                            "左滑删除 · 长按操作",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                items(items = accounts, key = { "${it.app}:${it.userId}" }, contentType = { "account" }) { a ->
                    val aKey = "${a.app}:${a.userId}"
                    val density = LocalDensity.current
                    val actionWidth = 88.dp
                    val actionPx = with(density) { actionWidth.toPx() }
                    val swipeState = remember { AnchoredDraggableState(initialValue = AccountSwipeAnchor.Closed) }
                    LaunchedEffect(actionPx, swipeState) {
                        swipeState.updateAnchors(
                            DraggableAnchors {
                                AccountSwipeAnchor.Closed at 0f
                                AccountSwipeAnchor.Opened at -actionPx
                            },
                        )
                    }
                    val curOpenDeleteKey by rememberUpdatedState(openDeleteKey)
                    LaunchedEffect(aKey, swipeState) {
                        snapshotFlow { swipeState.targetValue }.collect { target ->
                            when (target) {
                                AccountSwipeAnchor.Opened -> {
                                    if (curOpenDeleteKey != aKey) openDeleteKey = aKey
                                    menuKey = null
                                }
                                AccountSwipeAnchor.Closed -> {
                                    if (curOpenDeleteKey == aKey) openDeleteKey = null
                                }
                            }
                        }
                    }
                    LaunchedEffect(openDeleteKey, swipeState) {
                        if (openDeleteKey != aKey && (swipeState.currentValue != AccountSwipeAnchor.Closed || swipeState.targetValue != AccountSwipeAnchor.Closed)) {
                            swipeState.animateTo(AccountSwipeAnchor.Closed)
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).animateItem(),
                    ) {
                        // 底层左滑露出的删除区（右对齐 88dp 红色圆角块）
                        Box(
                            modifier = Modifier.matchParentSize().clip(RoundedCornerShape(20.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(actionWidth)
                                    .fillMaxHeight()
                                    .background(MiuixTheme.colorScheme.errorContainer)
                                    .clickable(enabled = ("delete:$aKey" !in busyKeys)) {
                                        menuKey = null
                                        openDeleteKey = null
                                        if (swipeState.currentValue != AccountSwipeAnchor.Closed) {
                                            appScope.launch { swipeState.animateTo(AccountSwipeAnchor.Closed) }
                                        }
                                        pendingDelete = a
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if ("delete:$aKey" in busyKeys) "删除中" else "删除",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                )
                            }
                        }

                        // 前景卡片：卡面只保留信息与启用开关；长按弹玻璃菜单，横向左滑露出删除
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .anchoredDraggable(
                                    state = swipeState,
                                    orientation = Orientation.Horizontal,
                                    enabled = ("delete:$aKey" !in busyKeys),
                                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                                        state = swipeState,
                                        positionalThreshold = { distance: Float -> distance * 0.4f },
                                    ),
                                )
                                .offset {
                                    val off = try { swipeState.requireOffset() } catch (_: IllegalStateException) { 0f }
                                    IntOffset(off.roundToInt(), 0)
                                }
                                .pointerInput(aKey, haptic) {
                                    detectTapGestures(
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            openDeleteKey = null
                                            menuKey = aKey
                                        },
                                        onTap = {
                                            openDeleteKey = null
                                        },
                                    )
                                },
                        ) {
                            Column(Modifier.padding(start = 16.dp, bottom = 14.dp, top = 16.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        a.name.ifEmpty { a.userId },
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = pendingEnabled[aKey] ?: a.enabled,
                                        enabled = !pendingEnabled.containsKey(aKey),
                                        onCheckedChange = { checked ->
                                            if (pendingEnabled.containsKey(aKey)) return@Switch
                                            pendingEnabled = pendingEnabled + (aKey to checked)
                                            launchAccountAction("enable:$aKey") {
                                                try {
                                                    val r = runIoCatching { RootCtl.setEnabled(a.app, a.userId, checked) }.getOrNull()
                                                    if (r != null && r.code == 0) {
                                                        notify(if (checked) "✅ 已启用该账号" else "已停用该账号")
                                                    } else {
                                                        notify("❌ 切换失败：" + (r?.stdout?.take(100) ?: "网络或 root 异常"))
                                                    }
                                                } finally {
                                                    pendingEnabled = pendingEnabled - aKey
                                                }
                                                fetchAccounts(filter)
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
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // 长按玻璃二级菜单：常驻组合切 show，放在本卡片外层 Box 内以保证锚点是本卡
                        OverlayListPopup(
                            show = menuKey == aKey,
                            alignment = PopupPositionProvider.Align.TopStart,
                            enableWindowDim = false,
                            onDismissRequest = { if (menuKey == aKey) menuKey = null },
                        ) {
                            Box(
                                modifier = Modifier.then(menuSurfaceFactory(menuShape)),
                            ) {
                                ListPopupColumn {
                                    DropdownImpl(
                                        text = if (a.app == Apps.TRAE) "刷新 JWT" else "刷新凭证",
                                        optionSize = 2,
                                        isSelected = false,
                                        index = 0,
                                        dropdownColors = menuDropdownColors,
                                        enabled = ("refresh:$aKey" !in busyKeys),
                                        onSelectedIndexChange = {
                                            menuKey = null
                                            launchAccountAction("refresh:$aKey") {
                                                if (a.app == Apps.TRAE) {
                                                    val r = runIoCatching { RootCtl.traeRefresh(a.userId) }.getOrNull()
                                                    notify(if (r != null && r.code == 0) "✅ JWT 已刷新" else "❌ 刷新 JWT 失败：" + (r?.stdout?.take(120) ?: "异常"))
                                                } else {
                                                    val r = runIoCatching { RootCtl.wbRefresh(a.userId) }.getOrNull()
                                                    val j = r?.json()
                                                    if (j.boolField("ok") == true) {
                                                        notify("✅ WorkBuddy 凭证已刷新")
                                                    } else {
                                                        notify("❌ " + (j.strField("error") ?: r?.stdout?.take(120) ?: "刷新失败"))
                                                    }
                                                }
                                                fetchAccounts(filter)
                                            }
                                        },
                                    )
                                    DropdownImpl(
                                        text = if (a.app == Apps.WB && a.needsRelogin) "解除重登标记" else "解除冷却",
                                        optionSize = 2,
                                        isSelected = false,
                                        index = 1,
                                        dropdownColors = menuDropdownColors,
                                        enabled = ("cd:$aKey" !in busyKeys),
                                        onSelectedIndexChange = {
                                            menuKey = null
                                            launchAccountAction("cd:$aKey") {
                                                val n = runIoCatching { RootCtl.clearCooldown(a.userId) }.getOrNull()
                                                notify(
                                                    when {
                                                        n == null -> "❌ 解除失败"
                                                        n > 0 && a.app == Apps.WB -> "✅ 已解除该账号重登标记（$n 项），可点「刷新凭证」或等下一轮签到探测"
                                                        n > 0 -> "✅ 已解除该账号冷却（$n 条）"
                                                        else -> "该账号当前没有可解除的冷却/重登标记"
                                                    }
                                                )
                                                fetchAccounts(filter)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (accounts.isEmpty()) item(key = "account_empty_card") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (loaded) "暂无账号，点右下角 + 添加" else "正在加载账号…",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }

        val delTarget = pendingDelete ?: lastDelete
        GlassDialog(
            show = pendingDelete != null,
            title = "删除账号",
            onDismissRequest = { pendingDelete = null },
            backdrop = LocalAppBackdrop.current,
        ) {
            val dName = delTarget?.name?.ifEmpty { delTarget.userId } ?: ""
            val dApp = delTarget?.let { Apps.displayName(it.app) } ?: ""
            val dKey = delTarget?.let { "delete:${it.app}:${it.userId}" } ?: ""
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "确定删除账号「$dName」（$dApp）吗？\n\n只会从本模块移除该账号配置，不会注销平台账号；删除后如需恢复必须重新登录添加。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(
                        onClick = { pendingDelete = null },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    ) { Text("取消", style = MiuixTheme.textStyles.button) }
                    GlassDialogButton(
                        onClick = {
                            val target = pendingDelete ?: return@GlassDialogButton
                            val delKey = "delete:${target.app}:${target.userId}"
                            if (delKey in busyKeys) return@GlassDialogButton
                            pendingDelete = null
                            launchAccountAction(delKey) {
                                val r = runIoCatching { RootCtl.remove(target.app, target.userId) }.getOrNull()
                                if (r != null && r.code == 0) {
                                    notify("✅ 已删除账号：" + target.name.ifEmpty { target.userId })
                                } else {
                                    notify("❌ 删除失败：" + (r?.stdout?.take(120) ?: "网络或 root 异常"))
                                }
                                fetchAccounts(filter)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                        enabled = delTarget != null && (dKey !in busyKeys),
                    ) { Text("删除", style = MiuixTheme.textStyles.button) }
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

// ── 日志 ─────────────────────────────────────────────────────────────────────

@Composable
fun LogPage(
    listState: LazyListState,
    holder: LogUiHolder,
    appScope: CoroutineScope,
    notify: (String) -> Unit,
    refreshTick: Int,
) {
    StatusGate { _ ->
        val logReq = remember { AtomicInteger(0) }
        var showCleanDialog by remember { mutableStateOf(false) }

        suspend fun loadLogs() {
            val my = logReq.incrementAndGet()
            val raw = runIoCatching { RootCtl.logOrNull(300) }.getOrNull()
            if (my != logReq.get()) return
            if (raw != null) {
                val counts = HashMap<String, Int>()
                val list = ArrayList<LogLineItem>(raw.size)
                for (line in raw.asReversed()) {
                    val occ = (counts[line] ?: 0) + 1
                    counts[line] = occ
                    list.add(LogLineItem(key = "$occ|$line", text = formatLogLine(line)))
                }
                holder.items = list
                holder.loaded = true
                holder.loadFailed = false
            } else {
                val hadLoaded = holder.loaded
                holder.loadFailed = true
                if (hadLoaded) notify("❌ 日志读取失败（保留上次内容）")
            }
        }

        LaunchedEffect(Unit) { loadLogs() }
        LaunchedEffect(refreshTick) { if (refreshTick > 0) loadLogs() }

        Box(Modifier.fillMaxSize()) {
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
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                ) {
                    item(key = "log_clean_row", contentType = "header") {
                        TextButton(
                            text = if (holder.cleaning) "清理中…" else "清理一周前的日志",
                            enabled = !holder.cleaning,
                            onClick = { showCleanDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!holder.loaded && holder.loadFailed) {
                        item(key = "log_error_row", contentType = "state") {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("日志加载失败，请检查 Root / 模块状态", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                                Spacer(Modifier.height(8.dp))
                                TextButton(text = "重试", onClick = { appScope.launch { loadLogs() } })
                            }
                        }
                    } else if (!holder.loaded) {
                        item(key = "log_loading_row", contentType = "state") {
                            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator()
                                Text("正在加载日志…", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                    } else if (holder.items.isEmpty()) {
                        item(key = "log_empty_row", contentType = "state") {
                            Text(
                                if (holder.loadFailed) "刷新失败，暂无日志内容" else "暂无日志（等待守护进程执行签到）",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                    items(items = holder.items, key = { it.key }, contentType = { "logLine" }) { row ->
                        Text(
                            row.text,
                            style = MiuixTheme.textStyles.footnote2,
                            fontFamily = FontFamily.Monospace,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 1.dp).animateItem(),
                        )
                    }
                }
            }

            GlassDialog(
                show = showCleanDialog,
                title = "清理日志",
                onDismissRequest = { showCleanDialog = false },
                backdrop = LocalAppBackdrop.current,
            ) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "将删除 7 天前的签到日志与事件记录，最近 7 天的日志保留。此操作不可撤销。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassDialogButton(
                            onClick = { showCleanDialog = false },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Normal,
                        ) { Text("取消", style = MiuixTheme.textStyles.button) }
                        GlassDialogButton(
                            onClick = {
                                if (holder.cleaning) return@GlassDialogButton
                                holder.cleaning = true
                                showCleanDialog = false
                                appScope.launch {
                                    try {
                                        val r = runIoCatching { RootCtl.cleanLogs(7) }.getOrNull()
                                        if (r != null) {
                                            notify("✅ 已清理：删除 " + r.first + " 个过期日志文件，保留 " + r.second + " 行近期日志")
                                            loadLogs()
                                        } else {
                                            notify("❌ 清理失败，请重试")
                                        }
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        notify("❌ 清理异常：" + (t.message ?: "未知错误"))
                                    } finally {
                                        holder.cleaning = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                            enabled = !holder.cleaning,
                        ) { Text(if (holder.cleaning) "清理中…" else "确认清理", style = MiuixTheme.textStyles.button) }
                    }
                }
            }
        }
    }
}

// ── 设置 ─────────────────────────────────────────────────────────────────────

@Composable
fun SettingsPage(
    listState: LazyListState,
    holder: SettingsUiHolder,
    appScope: CoroutineScope,
    notify: (String) -> Unit,
    onOpenAbout: () -> Unit,
) {
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    StatusGate { _ ->
        suspend fun fetchStatus(): Boolean {
            val s = runIoCatching { RootCtl.status()?.let { parseStatus(it) } }.getOrNull()
            if (s != null) {
                DataCache.status = s
                holder.status = s
                val base = SettingsDraft.fromStatus(s)
                holder.baseline = base
                if (holder.draft == null) holder.draft = base
                holder.loaded = true
                holder.loadFailed = false
            } else {
                holder.loadFailed = true
            }
            return s != null
        }
        LaunchedEffect(Unit) { if (!holder.loaded) fetchStatus() }

        val curDraft = holder.draft
        if (!holder.loaded || curDraft == null) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
                item(key = "settings_load_state") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        if (holder.loadFailed || holder.loaded) {
                            Column(Modifier.padding(16.dp)) {
                                Text("读取配置失败，请检查 Root 与模块状态", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                                Spacer(Modifier.height(8.dp))
                                TextButton(text = "重试", onClick = { appScope.launch { fetchStatus() } })
                            }
                        } else {
                            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text("正在加载设置…", style = MiuixTheme.textStyles.body2)
                            }
                        }
                    }
                }
            }
        } else {
            val draft = curDraft
            val gapValid = draft.gap.toLongOrNull()?.let { it >= 0L } == true
            val timeValid = (draft.endH * 60 + draft.endM) > (draft.startH * 60 + draft.startM)

            fun updateDraft(next: SettingsDraft) {
                holder.draft = next
                holder.saveError = null
            }
            fun saveConfig() {
                val cur = holder.draft ?: return
                val gapSecs = cur.gap.toLongOrNull()
                if (holder.saving || gapSecs == null || gapSecs < 0L || (cur.endH * 60 + cur.endM) <= (cur.startH * 60 + cur.startM)) return
                holder.saving = true
                holder.saveError = null
                val startMin = cur.startH * 60 + cur.startM
                val endMin = cur.endH * 60 + cur.endM
                val patch = """{"window_start_min":$startMin,"window_end_min":$endMin,""" +
                    """"account_gap_secs":$gapSecs,"jitter":${cur.jitter},"platform_flavor":"${cur.flavor}"}"""
                appScope.launch {
                    try {
                        val r = runIoCatching { RootCtl.setConfig(patch) }.getOrNull()
                        if (r != null && r.code == 0) {
                            val s = runIoCatching { RootCtl.status()?.let { parseStatus(it) } }.getOrNull()
                            if (s != null) {
                                DataCache.status = s
                                holder.status = s
                                holder.baseline = SettingsDraft.fromStatus(s)
                                if (holder.draft == cur) holder.draft = holder.baseline
                            } else if (holder.draft == cur) {
                                holder.baseline = cur
                            }
                            holder.saveError = null
                            notify("✅ 设置已保存")
                        } else {
                            val err = "保存失败: " + (r?.stdout?.take(120) ?: "网络或 root 异常")
                            holder.saveError = err
                            notify("❌ " + err)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        val err = "保存异常: " + (t.message ?: "未知错误")
                        holder.saveError = err
                        notify("❌ " + err)
                    } finally {
                        holder.saving = false
                    }
                }
            }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = pagePadding(PaddingValues(0.dp))) {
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
                            hour = draft.startH, minute = draft.startM,
                            onClick = { showStartPicker = true },
                        )
                        TimeDisplayRow(
                            label = "结束",
                            hour = draft.endH, minute = draft.endM,
                            onClick = { showEndPicker = true },
                        )
                        if (!timeValid) {
                                Text("结束时间必须晚于开始时间", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp))
                        }
                        SwitchPreference(
                            title = "随机抖动",
                            summary = "在窗口内按天确定性选点，三应用选点互不相同（防风控）",
                            checked = draft.jitter,
                            onCheckedChange = { updateDraft(draft.copy(jitter = it)) },
                        )
                        BasicRow("账号间隔（秒）", "同应用多账号串行等待")
                        GlassTextField(value = draft.gap, onValueChange = { updateDraft(draft.copy(gap = it.filter { c -> c.isDigit() })) }, label = "秒", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp))
                        if (!gapValid) {
                            Text("请输入不小于 0 的整数秒数", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
                        }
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
                        val flavorIdx = flavorItems.indexOf(draft.flavor).coerceAtLeast(0)
                        GlassDropdownPreference(
                            items = flavorItems,
                            selectedIndex = flavorIdx,
                            title = "指纹模式",
                            summary = "windows = 与桌面版请求头完全一致（默认，新 JWT 校验设备指纹时最稳）；android = 实验逃生通道",
                            onSelectedIndexChange = { updateDraft(draft.copy(flavor = flavorItems[it])) },
                            backdrop = LocalAppBackdrop.current,
                        )
                    }
                }
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp)) {
                        Button(
                            onClick = { saveConfig() },
                            enabled = !holder.saving && gapValid && timeValid,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        ) {
                            Text(if (holder.saving) "保存中…" else "保存设置")
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                holder.saveError != null -> holder.saveError!!
                                draft != holder.baseline -> "有未保存的更改"
                                else -> "已保存"
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = when {
                                holder.saveError != null -> MiuixTheme.colorScheme.error
                                draft != holder.baseline -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                else -> MiuixTheme.colorScheme.primary
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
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

            TimePickerDialog(
                show = showStartPicker,
                title = "签到开始时间",
                hour = draft.startH, minute = draft.startM,
                onConfirm = { h, m -> holder.draft?.let { cur -> updateDraft(cur.copy(startH = h, startM = m)) }; showStartPicker = false },
                onDismiss = { showStartPicker = false },
            )
            TimePickerDialog(
                show = showEndPicker,
                title = "签到结束时间",
                hour = draft.endH, minute = draft.endM,
                onConfirm = { h, m -> holder.draft?.let { cur -> updateDraft(cur.copy(endH = h, endM = m)) }; showEndPicker = false },
                onDismiss = { showEndPicker = false },
            )
        }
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
    var h by remember { mutableIntStateOf(hour) }
    var m by remember { mutableIntStateOf(minute) }
    LaunchedEffect(show) {
        if (show) {
            h = hour
            m = minute
        }
    }
    GlassDialog(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        backdrop = LocalAppBackdrop.current,
    ) {
        Column(Modifier.fillMaxWidth()) {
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
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Normal,
                ) { Text("取消", style = MiuixTheme.textStyles.button) }
                GlassDialogButton(
                    onClick = { onConfirm(h, m) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) { Text("确定", style = MiuixTheme.textStyles.button) }
            }
        }
    }
}
