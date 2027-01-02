# TraeClock 更新日志

本文件为 KernelSU / Magisk 自动更新弹窗的更新日志来源（`update.json` 的 `changelog` 字段指向本文件的 raw 纯 Markdown 地址）。

## v0.5.54

**同步上游代码：对齐 TraeWorkAssistant `main de5082ec`**（上游最新 Release 仍为 `v3.9.15`，本次覆盖 `d2d55832` 之后至 `2026-12-27` 的 4 个上游提交，仅移植属于本模块签到/续期链路的部分；App 界面与 Trae 签到链路无改动）。

- **WB `refresh token revoked` 不再误导「重登即可恢复」（上游 #312）**：`refresh_fail_hint` 新增 `revoked` / `rotated` 分支（排在封禁词之后、`invalid_grant` 之前）。遇到上游返回 `invalid_grant: refresh token revoked`（如 `12153` 整族吊销）时，明确提示「多见于 RT 轮换挤兑或设备校验拦截：先确认该账号没有同时在官方客户端/其他机器/其他工具中登录刷新，断开其他刷新源后再重新登录」，避免重登后很快再次被吊销。
- **新增 RT 指纹诊断 `rt_fp12`（上游 #312 P2，不落明文）**：取 RT 的 SHA-256 前 12 位十六进制，写入 App 可见的 `logs/checkin.log` 与账号 `relogin_reason`：
  - 刷新被上游拒绝（HTTP 4xx 凭证级拒绝）时记录本次提交的 `RT fp`；
  - 刷新成功且服务端轮换了 `refreshToken` 时记录 `RT 已轮换 fp 旧→新`；
  - 预刷新、签到 401 刷新、积分 401 刷新被凭证级拒绝时，`relogin_reason` 附上 `提交 RT fp=`（预刷新原因同时附上处置提示），便于对照日志判断 RT 是否被本模块之外的一方轮换。
- **刷新落库失败先重试再报警（对齐上游 #316 退避重试口径）**：刷新拿到新凭证后写 `accounts.json` 失败时，先短退避（200ms / 400ms）重试最多 3 次，减少手机闪存瞬时 I/O 抖动导致的新 RT 丢失；最终仍失败时日志注明已重试 3 次，若本次 RT 已轮换还会附上新旧 RT 指纹，方便定位「服务端已轮换但本地未存下」。
- **明确不移植的上游改动（非签到链路或平台不支持）**：CN 聊天模型请求的 `x-device-token`（依赖 Windows 客户端闭源 `turing_sdk.node` + Node 子进程，上游未加到签到/积分/刷新请求头）、UA `CLI/<v>` 客户端目录解析（仅聊天 UA）、Trae `create_agent_task` 的 U002 准入头与工具名册（#314，对话接口非签到接口）、WorkBuddy 客户端慢启动 120 秒切换确认窗口（Windows 切换器）、Qoder 10605 排队租约（Qoder 签到已下线）、CodeArts 护栏拒答与 Stronghold vault 写锁调整（不支持 CodeArts / 无该存储层）。
- 测试：Rust 单测 105 → **108**（新增 3 项全部通过，`cargo check --workspace --all-targets` 0 警告）。

## v0.5.53

- **修复左滑后点击「删除」无反应**：账号卡前景的 `anchoredDraggable` 拖拽命中区之前放在 `.offset` 之前，卡片滑开后其透明命中区仍覆盖整行宽度，把右侧露出的「删除」按钮点击截走了。现将 `.offset` 调整到 `.anchoredDraggable` 之前，让拖拽/点击命中区随卡片一起平移，露出区域点击落到删除按钮 → 正常弹出二次确认 `GlassDialog`；并去掉点击时重复的收起动画调用（由现有 `LaunchedEffect` 统一收起）。
- **底栏尾部加号/刷新圆钮改为当前强调色填充**：`GlassIconButton` 的 `fill` 只在无 `backdrop` 时生效，故尾部按钮改为 `fill = MiuixTheme.colorScheme.primary`（当前主题强调色，随深浅色/莫奈动态取色，实心正圆）、图标 `tint = onPrimary`，仍与底栏等高（`size = navHeight`，普通 52dp / 大字 68dp），保留按压缩放与阴影；顶栏玻璃按钮等其它组件不变。

## v0.5.52

- **底栏尾部圆钮与底栏等高对齐**：账号页「＋（添加账号）」/ 日志页「刷新日志」的尾部玻璃圆钮此前用 `GlassIconButton` 默认直径 44dp，而底栏胶囊高度是 52dp（大字模式下 68dp），且 `GlassNavigationBarLayout` 对尾部操作只做垂直居中、不会拉伸，所以按钮看起来比底栏矮一圈。现在按官方文档显式给尾部 `GlassIconButton` 传 `size = navHeight`（普通 52dp / 大字模式 68dp），圆钮直径与胶囊高度完全一致、上下齐平，仍保持正圆玻璃质感；其余功能与行为不变。

## v0.5.51

- **底栏独立尾部操作**：账号页「＋（添加账号）」与日志页「刷新日志」两个按钮不再悬浮在底栏上方，改为 miuix `GlassNavigationBar` 的官方尾部操作 `trailingAction` + `GlassIconButton` 玻璃圆钮——与底栏胶囊同一层级、同一行、位于胶囊外右侧并共享底栏显隐动画；主页与设置页不显示，原悬浮 FAB 与专用 `FabIcon` 移除，Snackbar 底部避让同步收拢。
- **账号卡操作收进长按玻璃菜单**：「刷新 JWT / 刷新凭证」「解除冷却 / 解除重登标记」不再常驻卡片占位，改为**长按账号卡**弹出 `OverlayListPopup` 玻璃质感二级菜单，点哪项执行哪项，执行后自动收起；右上角启用开关保留在卡片上。
- **左滑删除保留**：账号卡向左滑动露出右侧「删除」按钮，点击后再经二次确认弹窗（说明影响范围）确认才会删除，误触无风险；点卡片空白处或滑回右侧可收起删除按钮。筛选栏右侧新增灰色小提示「左滑删除 · 长按操作」。
- **修复 KernelSU 更新弹窗贴出网页源码**：KSU 对 `update.json` 的 `changelog` 是直接下载原始文本按 Markdown 渲染，之前填的是 GitHub Release HTML 网页地址。现在改为指向本 `CHANGELOG.md` 的 raw 纯 Markdown 链接，并把 `update.json` 写成标准 JSON。
- **发版与 CI 加固**：CI `version-guard` 新增对 `update.json` JSON 结构/字段类型/版本码自洽/URL 格式与 `CHANGELOG.md` 非空的硬校验；`release` job 改为**先创建 Release 并上传 zip/APK、再回写 `update.json`**，消除新 zip 尚未传完但清单已指向新版的 404 时间窗。

## v0.5.50

**App 端 Miuix P0 稳定性与状态修复**（仅 App UI/交互层，daemon 与数据格式不变，测试仍 **105**）。① **Root/模块检测移出主线程**：移除进程级永久缓存与组合期同步探测，改在 IO 协程异步探测（`probeAccess`），区分加载中 / 未获 Root（重试强制重取 root shell）/ 未装模块 / 就绪四态并提供「重新检测」，`ON_RESUME` 自动复检未通过门禁；门禁卡片避开玻璃顶栏与底栏。② **全局 Snackbar 反馈替代页内残留提示**：接入 `Scaffold` 的 `SnackbarHost`（绘制在页面内容之上、弹层之下，避让悬浮底栏/FAB，2 秒内相同文案去重，带关闭按钮）。③ **登录流程提升到壳层级**：Trae/WorkBuddy 登录弹窗与添加账号底栏移入根壳，切换标签不再取消流程或遗留轮询/监听（统一 `LoginFlowController` 单任务+代际隔离+回调监听管理，17388 连接读超时 5s，WorkBuddy 轮询连续异常熔断），登录成功自动刷新账号列表。④ **主页防陈旧覆盖与异常兜底**：状态/积分/变动三路独立请求序号防旧结果覆盖新结果，全部走 `runIoCatching`（IO 调度、透传协程取消），「立即签到」防重入并走 Snackbar。⑤ **账号页防并发与删除二次确认**：删除前弹确认框说明影响范围（`Destructive` 确认按钮，防重复提交）；启用开关请求期间禁用防连点，刷新/解冷却/删除各操作独立 busy 键防并发，结果统一 Snackbar。⑥ **日志页三态与稳定 key**：区分加载中/加载失败可重试/空态，失败保留旧数据，日志行用「重复序号+原文」唯一 key 消除 LazyColumn 重复 key 风险；清理加确认、防重入与 Snackbar 结果提示。⑦ **设置页草稿与校验**：区分 `draft`/`baseline`（后台刷新不覆盖未保存草稿），校验结束时间必须晚于开始时间（去掉静默 +30 分钟）、账号间隔为非负整数，内联错误提示 + 「有未保存的更改」状态提示，保存中防重入且保存后保留中途编辑。⑧ **时间滚轮草稿与关于页**：`TimePickerDialog` 每次打开重置滚轮草稿、补取消/确定双按钮；关于页图标/版本信息 IO 解码不卡主线程，外链打开失败自动复制到剪贴板并 Snackbar 提示，滚动状态壳层保留。App 编译走 CI，本机无 Android SDK/模拟器未真机点验。

## v0.5.49

**同步上游 v3.9.15 + main `d2d55832`（3.9.16-dev）签到/凭证/积分加固**，后端对齐基线由 v3.9.12 推进到上游 main `d2d55832`（覆盖 v3.9.13～v3.9.15 及 main 未发版修复中属于本端范围的部分）。① **刷新限流不误判死号**：WB 刷新接口 `429`/`408` 与 5xx 一样归 `Network` 瞬态（上游 `classify_refresh_status`）——此前所有 4xx 都归 `Auth`，刷新端点一限流就会把健康账号永久标成「需重新登录」。② **永久失败结构化归因与只重试可恢复项**：WB 失败事件带显式 `permanent` 字段（`Auth`/`NoRefreshToken` 刷新失败、刷新后仍 401、`needs_relogin` 跳过、无凭证为 `true`；`Network`/`BadResponse`/普通业务失败为 `false`），`done` 与 `RoundRecord` 记 `permanent_failed`，`closed_today`/`next_due` 只看可重试失败（`failed - permanent_failed`）：纯永久失败轮当日闭环到明天（对齐上游 `retryable == 0 → Ok(done)`），不再对死号一天空转 8 轮；`traeclockd` 轮内断网退避也跳过纯永久失败轮（Trae 冷却跳过解冻再试语义不变）。③ **`needs_relogin` 闭环（上游 #298 / M16）**：惰性续期段遇 `Auth` 拒绝即置位；积分查询链新增「401 → 刷新一次 → 重试」自愈，刷新被 `Auth` 拒绝时置位并显示「凭证可能已失效（刷新被上游拒绝），请重新登录」；6h 近期 401 窗口持久化到 `Account.last_401_at`（上游是进程内静态表，本端 daemon 与一次性 CLI credits 分属不同进程故落盘共享），命中窗口绕过惰性门强制探活刷新、成功即清除；reason 主干去重（抖动 detail 不覆盖首次原因、不重复刷日志），刷新落库失败显式记日志。④ **边缘 HTML 401 防误杀（#278 双特征）**：APISIX/openresty HTML 401（HTML 结构 + 网关指纹/`Authorization Required` 同现）按可重试风控拦截处理，不进刷新判死链、不标重登（上游用于对话网关，本端防御性扩展到签到与积分）。⑤ **错误详情与异常响应脱敏日志（#118 + 3.9.15）**：`refresh_fail_detail` 六键合并去重 + 原文回退（先净化再按字符截 160），`refresh_fail_hint` 区分封禁/会话失效（封禁词优先、不把 forbidden 误判封禁）；移植上游无正则净化器 `sanitize_upstream_body_for_log`，WB 签到/刷新/积分摘要与 Trae status/claim 的非 2xx、200 非 JSON 响应脱敏后落 `logs/checkin.log`（App 日志可见）。⑥ **其他对齐与 UI 便利**：WB UA 对齐上游实测 `WorkBuddy/5.8.4`（旧 5.5.6 是弱风控特征）；补 `credit_delayed` 次日到账识别（不再误报奖励未识别、不空查差值，上游 #180）；账号卡显示脱敏后的 `relogin_reason`；WB 新增「刷新凭证」按钮与 `traeclockctl wb-refresh <uid>` 子命令；`clear-cooldown`（WB 标记态按钮显示「解除重登标记」）同时清 WB `needs_relogin` 与 401 标记（`clear-cooldown all` 修正为清全部）。测试 94 → **105**（新增 11 项 Rust 单测全过、0 警告）；App 编译走 CI，本机无 Android SDK/模拟器未真机点验。

## v0.5.48

**修复添加账号底部面板被玻璃底栏 / FAB 遮挡**。根因：v0.5.46 把底栏与根级 FAB 放在根 Box 中 Scaffold 之后，而 GlassBottomSheet 由 Miuix Scaffold 的 root popup host 承载（`ScaffoldLayout` 先画 body、最后画 popup）——Scaffold 之外的兄弟节点永远画在弹层上方。修复：把 `GlassNavigationBar` 和 `GlassFloatingActionButton` 原样移进 Scaffold 的 content（新 `Box(Modifier.fillMaxSize())` 内、仍位于 `layerBackdrop` 采样 Box 之外）；弹层与遮罩现在盖在底栏 / FAB 之上并拦截触摸，Trae / WorkBuddy 两行完整可见；登录授权 / 清理确认 / 时间选择 / 致谢等 GlassDialog 与设置页下拉弹层同样获得正确层级。无 daemon / 数据改动，测试仍 94。

## v0.5.47

主页「近期积分变动」卡片默认折叠。默认只显示表头一行「今日 +N」（今日签到前后积分净变动，正数主题色 / 负数错误色，右侧「展开明细」提示）；点击表头整行展开，显示最近 20 条逐笔明细（应用 · 账号、日期时间、每次增减值、变动前后余额），再点收起（同样的淡入/展开、淡出/收起动画）。无记录时的说明也收进展开区。实时积分与「包明细」折叠互不影响；仅 App UI 改动，daemon / 数据格式不变，测试仍 94。

## v0.5.46

**WB 积分到期读取修正** ＋ **界面能换的全部换成 miuix-material / miuix-glass 玻璃质感**。① 积分到期：`get-user-resource-summary` 的 `Packages[]` 只有额度没有到期字段（之前解析不到就落成 2100-01-01「长期有效」，到期读数不对、额度数字是对的）；现在按 `PackageCode` 回查 `get-user-resource-paid-packages` / `get-user-resource-free-packages` 拿真实到期（`DeductionEndTime` 等 12 个别名；毫秒/秒时间戳、`yyyy-MM-dd HH:mm:ss`、纯日期按 UTC+8 当天 23:59:59，不再按 UTC 0 点）；「体验版」免费额度改为显示次月 1 日 00:00（UTC+8）重置；paid/free 结果优先、summary 同 code 不再重复；包按到期升序（无到期排最后），7 天内到期在明细里标红「即将到期」，无到期显示「到期未知」。余额取值逻辑完全不动（`TotalCredits` 优先，Σ 包兜底）。② 样式：21 张卡片全部换成 `AppCard`（`Card` + `glassShadow` + `drawEdgeStroke`，深浅自适应投影/描边），登录授权 / 清理确认 / 致谢 / 时间选择改为常驻 `GlassDialog`（保留退场动画）+ `GlassDialogButton`，添加账号面板改 `GlassBottomSheet` + `GlassCard` 行，指纹模式改 `GlassDropdownPreference`、账号间隔改 `GlassTextField`，两个 FAB 收拢成根级 `GlassFloatingActionButton`（按页面切换「添加账号 / 刷新日志」），弹窗/面板/下拉/FAB 共用根层 `LocalAppBackdrop`；应用内 WebView/WindowDialog/WindowBottomSheet/TextField/旧 FloatingActionButton 引用清零。测试 88 → 94。

## v0.5.45

**登录只剩一件事：点一下 → 系统浏览器**（应用内 WebView、粘贴 JWT、本机导入、导入自检全部从 App 移除）＋ **定时任务三处修复** ＋ 同步上游 **v3.9.12**。① 添加账号面板只有两行：**Trae · 用浏览器登录**（本机 17388 接回调）与 **WorkBuddy · 用浏览器登录**（`wb-start` → 系统浏览器 → 每 3 秒 `wb-poll`，5 分钟超时）；打开走 `createChooser`，不会被 Trae 客户端的 App Link 抢走授权页；对话框可「重新打开浏览器 / 取消」，取消或离开页面会停监听与轮询。移除约 750 行（`EmbeddedLoginWebview`/`LoginWebviewContent`、JWT 对话框、清 Cookie 开关、废弃的 RootCtl 包装）；`trae-add-jwt` / `trae-import-local` / `trae-import-probe` 的 daemon 子命令保留给命令行。② 调度判定收敛到 `tc-core::schedule::next_due`，daemon 与 `traeclockctl status` 共用：修掉「全部账号冷却 / 没启用账号 / 8 次机会用完」后每 60 秒空转刷日志；随机窗口模式失败重试改为固定 30 分钟（上游 3.9.12），冷却中的账号等到解冻再试；状态页倒计时不再漂移（旧代码把「明天 pick 早于现在钟点」算成整 24h、窗口内未到 pick 报 0、窗口后未跑报「明天」而 daemon 实际立即补签）；DST 用 `.earliest()` 兜底。③ `PlanLimit` 冷却取 `min(12h, 下一个北京 04:00)`（上游 3.9.12），深夜命中不再白锁到次日上午；`done` 事件补上 `skipped`（冷却跳过数）。测试 79 → 88。

## v0.5.44

**导入自检**（把「导不进去」变成可解释的结论）。新增 `trae-import-probe`：①逐个应用目录报 `exists / 读到的文件数 / 字节数 / JWT 命中数 / 首个错误`（读不动时是哪个文件、什么错误）；②遍历 `/proc` 列出进程的 `pid / cmdline / matched / mem(open 结果) / maps 区域数 / 可读字节`，其中 `mem` 是 `ok` 或 `PermissionDenied`/`NotFound` —— **`matched=true` 但 `mem` 不是 ok，就说明是 SELinux/权限挡在 `open` 上**，不是「客户端没登录」；③带 `selinux_enforce` 与 `uid`。`--all` 列出所有进程。账号页新增「Trae · 导入自检」直接把这个结论显示出来（不返回 token）。

## v0.5.43

**登录凭证改「两级取」——磁盘读不到就读运行中进程内存**（参考 [Buddy2api 的 `wb_atrest.py`](https://github.com/wicm84266964/Buddy2api/blob/HEAD/wb_atrest.py)：桌面客户端把 token 换成 `$wbEncrypted` 信封后，明文只剩在运行中的进程里，它是 `OpenProcess`+`VirtualQueryEx` 从内存回收密钥）。Android 上 root 能直读 `/proc/<pid>/mem`，所以连「先找密钥再解密」都省了：新增 `tc-core::proc_import`——遍历 `/proc/*/cmdline` 命中 trae 的进程（排除本模块 manager 包），解析 `maps` 只读可读的匿名/堆段（跳过 `.so`、`[vvar]` 等），1 MiB 分块 + 8 KiB 重叠扫 `eyJ…` JWT，单进程默认上限 96 MiB，结果按 token 去重、按剩余有效期排序。`trae-import-local` 现在**先扫文件、扫不到自动回退内存**，JSON 里多 `via: files|proc` 与 `mem_pids_matched/mem_regions/mem_bytes` 便于真机排查；`TRAECLOCK_PROC_ROOT` 可指向假 proc 树自测。

## v0.5.42

**底栏两处按库的真实排版对齐**（v0.5.41 留下的两个边界问题）。① 大字模式：库在 `fontScale >= 1.6` 时把标签从 11sp 切成 16sp（`GlassNavigationBar.kt:265`），固定 52dp 会把标签裁掉 —— 现在按字体缩放自动取 **52dp / 68dp**。② 页面让位：库自己会在胶囊下方补一段系统条间距（映射 `≤16dp→20dp`、`≥28dp→原值`、否则 `12dp+值`，见 `GlassNavigationBar.kt:337-342`），`barSpace` 现在复算同一套映射（之前固定 `52+12`，手势导航下比实际 footprint 少 8dp，最后一张卡会被悬浮胶囊压住）。

## v0.5.41

**底栏收短 + 全局动效**。底栏从 54dp 贴边胶囊改成 52dp **悬浮胶囊**（左右各 14dp 留边，不再拉满整屏宽），`barSpace` 从 `54+16` 降到 `52+12`，页面底部让位随之收紧。动效：① 页面切换 `AnimatedContent`——淡入 + 26 分之一的轻微上浮（前进从下、返回从上，220/260/140ms），关于页与返回手势同一条曲线；② 首页积分数字 `animateFloatAsState` 650ms 滚动，刷新后不再硬跳；③ 登录/导入结果卡片 `AnimatedVisibility` + `expandVertically/shrinkVertically`，出现和清除都不再让顶部内容瞬移；④ 账号卡片与日志行 `animateItem()`，新增/删除/筛选切换时平滑推移。底栏自身的指示器弹簧、按压透明度仍由 miuix-glass 提供。

## v0.5.40

**免网页登录——直接读本机 Trae 客户端的登录态**。新增 `trae-import-local`：root 扫 `/data/data/*trae*`、`/data/user/0/*trae*`、`/sdcard/Android/data/*trae*`，从 shared_prefs / files / databases 里抓 `eyJ...` 形状的 JWT（跳过 >8 MiB 的文件、按 token 去重、按剩余有效期排序），取期限最长的一条直接建账号（复用 `add_trae_jwt`：含 `refresh_token_invalid=false`、清冷却）。手机上的 Trae 客户端已登录 → 账号页点「从本机 Trae 应用导入」即可，完全不经过那个被风控卡死的授权页。CLI 也支持显式目录 `trae-import-local <dir>` 便于排查。

## v0.5.39

登录页三件事。① **JS 层抓「被拒的具体 URL」**——在页面里包一层 `fetch`/`XMLHttpRequest`，失败时把 URL + 原因记进 `window.__tcNetFail`，页面加载完读回来放进诊断的 `JS拒绝` 行（之前 JS 只报 `Network request failed`，没有 URL）；同时用 `shouldInterceptRequest` 记下 WebView 真去过的 `HOSTS`。② **401/403 自动暖场重试一次**：主框架被 WAF 拒时先访问站点首页拿会话 cookie，再回原登录 URL（WorkBuddy 的 `www.codebuddy.cn 401` 走这条）。③ 豆包页卡住时给替代入口：页面下方直接出现「改用 TRAE 账号登录」→ `console.enterprise.trae.cn/login`（豆包自己在 `extra_login_methods` 里给的那条）。

## v0.5.38

应用内登录页再收拾一轮。① 顶栏只留「关闭 / 标题 / 诊断 / 浏览器」，**UA 三档挪进诊断面板**（切完自动重载），标题不再被按钮挤掉。② 诊断条目改名 `FAIL`，现在同时记录**子资源传输层失败**（host + `netErr=errorCode`，DNS/TLS/连接被拒）和 HTTP 4xx/5xx——之前只记 HTTP 码，JS 里的 `Network request failed` 对不上号；白屏判定会直接带上这些失败项。③ 清掉删除自绘视觉层后遗留的 7 个无用 import（`defaultMinSize`/`pointerInput`/`detectTapGestures`/`async`/`Icon`/`IconButton`/`onGloballyPositioned`）。

## v0.5.37

修「登录页看不到」和「白屏但无解释」。① 应用内登录页的日志不再是常驻大块——诊断默认收起成顶栏一个「诊断」按钮，展开后固定 128dp 可滚动、摆在网页**下方**，WebView 改用 `weight(1f)` 拿满剩余高度（之前 `fillMaxSize` 在 Column 里溢出，网页被上方日志挤到看不见）。② UA 改成三档循环：**Chrome 手机 UA（默认，去掉 WebView 自带的 `; wv)` 标记）** → 设备原样 → 桌面。字节风控 SDK 见到 `wv` 会判非浏览器环境，白屏 + `Network request failed` 多半来自这里。③ 子资源 4xx/5xx 现在逐个记录（host + 状态码，最多 4 条）并进「复制」文本，白屏能直接看出是哪个 API 被拒；同时补上 `setAcceptCookie(true)` + `CookieManager.flush()`。

## v0.5.36

**视觉效果全部改由 miuix 自己提供**——新增依赖 `miuix-glass`，顶栏换 `GlassTopAppBar`（`progressiveBlur` 采样 backdrop，替掉原来的 Haze 渐进模糊）、底栏换 `GlassNavigationBar`（玻璃胶囊 + 拖拽指示器 + 库自带渲染与回退），玻璃材质/描边全部来自 `miuix-material`。删掉了自绘实现：`ui/liquid/`（液态玻璃底栏、Lens、InnerShadow、InteractiveHighlight、CombinedBackdrop、DampedDragAnimation、Vibrancy，共 7 文件 ≈1.28k 行）与 `ui/effect/`（OS2/OS3 背景 shader，7 文件 ≈0.81k 行），Haze 依赖一并移除。「关于」页背景改为纯主题底色（深色纯黑 / 浅色 palette 背景），技术栈标注 `Miuix Glass`。

## v0.5.35

Trae 登录多了**粘贴 JWT** 通道——把 Trae 客户端的 `Cloud-IDE-JWT` 粘进「添加账号 › Trae · 粘贴 JWT 登录」就直接建账号（`traeclockctl trae-add-jwt` 从 payload 的 `data.id`/`auth_id`/`sub` 解 user_id，重复粘贴只更新不重复建，并顺带解除旧凭证留下的永久冷却）。授权页那条 WebView 路仍保留为主路径，白屏时**不必**再跳浏览器。

## v0.5.34

Trae 登录**回到应用内为主**——WebView 默认改用设备真实 UA（不再伪装桌面 UA）、放行第三方 cookie、开启 `useWideViewPort`；工具栏加了「UA:设备/桌面」一键切换与「复制诊断」，并会显示 console/JS 报错和白屏判定（`body` 无文字即判渲染失败并给出原因）。

## v0.5.32

修复「Trae 登录页在应用内 WebView 白屏」——授权页是 React SPA（脚本走 `lf-cdn.trae.com.cn`）且挂了字节风控 SDK，WebView 里常不出内容，而系统浏览器正常。现在 `添加账号` 多了 **Trae · 浏览器授权** 一行：应用自己在 `127.0.0.1:17388` 起一次性监听接住浏览器重定向（`/authorize?code=…`），再交给 `traeclockctl trae-callback`；WebView 路径同时补上 `window.open` 建窗转发与主框架 4xx/5xx 诊断，「浏览器打开」按钮也改为走同一条监听路径。

## v0.5.31

配色改成**莫奈取色**（`ColorSchemeMode.MonetSystem`，Android 12+ 从系统壁纸派生主题色、13+ 读 theme overlay 的种子色，低于 12 回落默认调色板），页面/卡片底色全部取自 palette，不再写死 hex；底部玻璃栏的描边预设改为 `GlassEdgeStrokes.forTheme(isDark)`（深色用暗描边），滑动指示器补回按压缩放时的描边光；「关于」页技术栈显示 `Miuix 0.9.5`（去掉 `-rc04` 后缀，版本仍来自 `BuildConfig`）。

## v0.5.30

「关于」页的技术栈版本改为从构建期同步（`BuildConfig.MIUIX_VERSION`），不再手写死 `Miuix 0.9.4` 这类字面量——以后升 Miuix 不会再出现显示与实际依赖不一致。

## v0.5.29

管理器 App 升级到 Miuix（HyperOS Compose）**0.9.5-rc04**——Kotlin/CMP 基线抬到 2.5.0 / 1.13.0；图标库换成 `miuix-icons-symbol`（`MiuixIcons.Symbol.*`）；`RuntimeShader`/`isRuntimeShaderSupported`/`asBrush` 等渲染原语迁到 `miuix-material`；旧 `blur.highlight`（BloomStroke/LightSource/LightPosition）整体下线，底部液体玻璃栏的描边光改用 `EdgeStrokes.MiddleLight` + `Modifier.edgeStroke`；`Backdrop.drawBackdrop` 的 `downscaleFactor` 由 `Int` 改为 `Float`。守护进程与签到逻辑无改动。

## v0.5.28

Qoder 签到由官方取消（2026-11-19 起体验版不再签发送积分），该产品线已整体移除；同时移植上游 3.9.9 的 Trae「JWT 损坏归永久失败」与 WB `expiresIn` 宽容解析，并给账号加了「解除冷却」（此前永久冷却无任何解除入口）。
