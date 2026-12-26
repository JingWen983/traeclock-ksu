package cn.traeclock.manager

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Repository / project links shown on the About page. */
private const val REPO_URL = "https://github.com/JingWen983/traeclock-ksu"
private const val ISSUES_URL = "$REPO_URL/issues"
private const val UPSTREAM_URL = "https://github.com/smart-open/TraeWorkAssistant"
private const val GPL_URL = "https://www.gnu.org/licenses/gpl-3.0.txt"

private data class AboutAppMeta(
    val versionName: String,
    val versionCode: Long,
    val icon: ImageBitmap?,
)

/**
 * About page, modelled on HyperNavBar's `AboutPage` (AGPL/GPL-3.0 upstream):
 * a floating logo block (app icon + name + version) that fades out as the list
 * scrolls under it, followed by link cards and a credits dialog.
 *
 * v0.5.50: package icon/meta decoded off the main thread, external links have a
 * copy-to-clipboard + Snackbar fallback, list state is hoisted to the shell, and
 * logo alpha runs in graphicsLayer draw phase (no per-frame recomposition).
 */
@Composable
fun AboutPage(
    listState: LazyListState,
    notify: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current

    val openExternal: (String) -> Unit = remember(ctx, clipboard, notify) {
        { url ->
            val ok = runCatching {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addCategory(Intent.CATEGORY_BROWSABLE),
                )
            }.isSuccess
            if (!ok) {
                clipboard.setText(AnnotatedString(url))
                notify("打不开链接，链接已复制到剪贴板")
            }
        }
    }

    // Decode launcher icon + read package version on IO (never in composition).
    val iconPx = with(density) { 96.dp.roundToPx() }
    var meta by remember { mutableStateOf<AboutAppMeta?>(null) }
    LaunchedEffect(iconPx) {
        meta = runIoCatching {
            val pInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            @Suppress("DEPRECATION")
            val vc = if (android.os.Build.VERSION.SDK_INT >= 28) pInfo.longVersionCode else pInfo.versionCode.toLong()
            val bmp = runCatching {
                ctx.packageManager.getApplicationIcon(ctx.applicationInfo)
                    .toBitmap(iconPx, iconPx)
                    .asImageBitmap()
            }.getOrNull()
            AboutAppMeta(pInfo.versionName ?: "—", vc, bmp)
        }.getOrNull()
    }
    val appIcon = meta?.icon
    val versionName = meta?.versionName ?: "—"
    val versionCodeText = meta?.let { it.versionCode.toString() } ?: "—"

    // The module ships separately from the APK — show what is installed in /data/adb/modules.
    var moduleVersion by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        moduleVersion = runIoCatching { RootCtl.moduleVersion() }.getOrNull()
    }

    var showCredits by remember { mutableStateOf(false) }

    var logoHeight by remember { mutableStateOf(0.dp) }
    // dp-derived fade range (fixes pixel/dp mix across screen densities).
    val fadeRangePx = with(density) { (if (logoHeight > 0.dp) logoHeight else 180.dp).toPx() }
    // Coarse boolean threshold only (no continuous float recomposition). At the
    // threshold alpha is already 0f, so removing from composition has zero pop
    // and keeps invisible text out of the accessibility tree.
    val logoGone by remember(fadeRangePx) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= fadeRangePx
        }
    }

    val topInset = LocalPageInsets.current.calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(LocalAppBackground.current ?: MiuixTheme.colorScheme.surface),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topInset + 8.dp,
                bottom = navInset + 28.dp,
            ),
        ) {
            item { Spacer(Modifier.height(logoHeight + 44.dp)) }

            item {
                AppCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Column {
                        ArrowPreference(
                            title = "源代码",
                            summary = "github.com/JingWen983/traeclock-ksu",
                            onClick = { openExternal(REPO_URL) },
                        )
                        ArrowPreference(
                            title = "问题反馈",
                            summary = "GitHub Issues（附机型 + 日志更容易定位）",
                            onClick = { openExternal(ISSUES_URL) },
                        )
                    }
                }
            }

            item {
                AppCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Column {
                        ArrowPreference(
                            title = "开源许可",
                            summary = "GPL-3.0（整体）",
                            onClick = { openExternal(GPL_URL) },
                        )
                        ArrowPreference(
                            title = "上游项目与致谢",
                            summary = "TraeWorkAssistant · HyperNavBar · 第三方组件",
                            onClick = { showCredits = true },
                        )
                    }
                }
            }

            item {
                AppCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        InfoLine("管理器版本", "$versionName ($versionCodeText)")
                        InfoLine("模块版本", moduleVersion ?: "未检测到")
                        InfoLine("技术栈", "Miuix ${BuildConfig.MIUIX_VERSION.substringBefore('-')} · Compose · Miuix Glass · libsu")
                        InfoLine("数据位置", "/data/adb/traeclock（仅 root 可读）")
                    }
                }
            }

            item {
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "全部数据保存在本机，不上传任何服务器。\n" +
                            "签到逻辑移植自 TraeWorkAssistant，液态玻璃底栏移植自 HyperNavBar。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
            }
        }

        // Floating logo block: alpha updated in draw phase via graphicsLayer.
        if (!logoGone) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset + 28.dp)
                    .graphicsLayer {
                        val f = if (listState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (listState.firstVisibleItemScrollOffset / fadeRangePx).coerceIn(0f, 1f)
                        }
                        alpha = 1f - f
                    }
                    .onSizeChanged { logoHeight = with(density) { it.height.toDp() } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = null,
                            modifier = Modifier.size(96.dp),
                        )
                    }
                }
                Text(
                    text = "TraeClock",
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    color = MiuixTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                )
                Text(
                    text = "版本 $versionName ($versionCodeText)",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                )
                Text(
                    text = "签到守护 · KernelSU 模块",
                    modifier = Modifier.padding(top = 2.dp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
            }
        }
    }

    GlassDialog(
        show = showCredits,
        title = "上游项目与致谢",
        onDismissRequest = { showCredits = false },
        backdrop = LocalAppBackdrop.current,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CreditLine(
                name = "TraeWorkAssistant",
                summary = "MIT · 三应用签到 / 防风控 / 凭证链路的移植来源",
                onClick = { openExternal(UPSTREAM_URL) },
            )
            Text(
                "第三方组件：Miuix（HyperOS Compose 组件，含 miuix-glass 玻璃材质 / miuix-blur 背景采样）、" +
                    "Jetpack Compose、libsu（root shell）、Gson。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            GlassDialogButton(
                onClick = { showCredits = false },
                modifier = Modifier.fillMaxWidth(),
                role = GlassDialogButtonRole.Primary,
            ) { Text("关闭", style = MiuixTheme.textStyles.button) }
        }
    }
}

/** Static label/value row used by the version card. */
@Composable
private fun InfoLine(label: String, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
    }
}

/** A tappable credit line: project name + what we took from it. */
@Composable
private fun CreditLine(
    name: String,
    summary: String,
    onClick: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text(
                name,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
            )
            Text(summary, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}
