# TraeClock · KernelSU 签到模块 + 管理器

[![build](https://github.com/OWNER/traeclock-ksu/actions/workflows/build.yml/badge.svg)](../../actions)

把 [TraeWorkAssistant](https://github.com/smart-open/TraeWorkAssistant)（Windows 桌面端）的
**多账号签到 + 防风控**能力移植到 Android：一个 KernelSU 模块承载常驻签到守护进程
（低占用、低功耗），一个独立的管理器 App 负责账号管理（登录走系统浏览器）。

> ⚠️ **免责声明（使用前必读）**
>
> 1. 本项目与 Trae / Trae Work / WorkBuddy / CodeBuddy 官方**无任何关联**，系个人学习研究项目。
> 2. 使用本工具**可能违反相关服务条款**；由此产生的一切后果（包括但不限于账号封禁、积分清零、功能限制）**由使用者自行承担**。
> 3. 请**仅管理本人合法持有的账号**，遵守所在地法律法规。
> 4. 「防风控」指：账号绑定的确定性设备指纹（不漂移）、低频签到（每日一次 + 随机窗口）、错误冷却退避——**不是**伪造他人身份或绕过实名体系。
> 5. 源项目采用 MIT License（© 朱天伟），本移植项目沿用 MIT 并保留原版权声明。

## 组成

| 部分 | 目录 | 说明 |
|---|---|---|
| 协议库 | `daemon/crates/tc-core` | 双应用签到/防风控/OAuth 纯 Rust 移植，105 个单元测试 |
| 守护进程 | `daemon/crates/tc-ctl` | `traeclockd`（调度守护）+ `traeclockctl`（管理 CLI） |
| 模块 | `module/` | KernelSU 模块模板（module.prop / service.sh / customize.sh） |
| 管理器 App | `app/` | Kotlin + Compose，root 通道调用 `traeclockctl` |
| CI | `.github/workflows/build.yml` | 三 ABI 交叉编译 + 模块 zip + APK + Release |

## 支持

- **Trae**（api.trae.cn）：status 预检 → claim → 错误冷却（PlanLimit/SoftRate/SessionDead/Server/Client/AuthRejected/DeviceSigned 分级）、积分三层兜底、确定性设备指纹（device_id/session_id/market_user_id 按账号派生不漂移）、OAuth 网页登录（PKCE + loopback 回调）+ refresh_token 懒续期（≤48h 才轮换）+ ExchangeToken DeviceProof（ECDSA P-256）
- **WorkBuddy / CodeBuddy**（codebuddy.cn）：双域名探测、已签容错、401 刷新一次重试、上游失败详情（error/error_description）透传、奖励宽容解析 + 余额差值兜底、机器/会话双指纹、扫码 OAuth（copilot.tencent.com state 流）
- **豆包**：桌面端 cookie 解密功能**不可移植**，未包含。

> **v0.5.54**：**同步上游 main `de5082ec`（WB `revoked` 吊销提示与 RT 指纹诊断）**，后端对齐基线由 `v3.9.15 + main d2d55832` 推进到上游 main `de5082ec`（上游最新 Release 仍为 v3.9.15，Cargo 版本 3.9.16-dev，2027-01-02 核对；`d2d55832` 后共 4 个提交逐项甄别）。① **`refresh_fail_hint` 增 `revoked`/`rotated` 分支（#312）**：优先级位于封禁词之后、`invalid_grant`/`session` 之前——上游实测 `12153 ... invalid_grant: refresh token revoked` 整族吊销此前落入普通会话失效分支、误导「重新登录即可恢复」，现在明确提示「多见于 RT 轮换挤兑或设备校验拦截：先断开官方客户端/其他机器/其他工具同号登录等其它刷新源，再重新登录」。② **RT 指纹诊断 `rt_fp12`（#312 P2）**：取 RT 的 SHA-256 前 6 字节（12 位小写 hex，绝不落明文），`refresh_token_once_ex` 在刷新被 `Auth` 拒绝时记「提交 RT fp」、刷新成功且 RT 轮换时记「RT 已轮换 fp 旧→新」到 `logs/checkin.log`（App 日志页可见）；预刷新与 401 刷新失败、积分链刷新失败的 `needs_relogin` reason 同步附 `；提交 RT fp=`（预刷新 reason 同时补上 `（提示）`，有 `；上游:` 时主干去重不受影响）。③ **刷新落库兜底加固（#316 精神的本端落地）**：`persist_creds` 保存 `accounts.json` 失败时先短退避重试共 3 次（200ms/400ms，兜 Android 闪存瞬时 I/O 抖动），仍失败则日志明确标注重试次数，并在 RT 已轮换时附新旧 `fp`（区分「RT 已被服务端轮换但未持久化」与普通写盘失败）。看过但**不移植**：#312 的 CN 聊天 `x-device-token`（仅挂 `build_chat_headers` 聊天模型请求，需 Windows 闭源 `turing_sdk.node` + Node 子进程，签到/积分/刷新 `build_auth_headers` 上游未加此头）、UA `CLI/<v>` bundle 解析（仅网关聊天 UA，`WB_DESKTOP_UA` 仍为 `WorkBuddy/5.8.4`）、#314 Trae U002 准入头与工具名册（`create_agent_task` 对话接口非签到）、#317 CodeArts 护栏拒答与 #316 vault 写锁 10s→30s（不支持 CodeArts、无 Stronghold vault）、WorkBuddy 慢启动 120s 确认窗口（Windows 切换器）、Qoder 10605 排队租约（已下线）。测试 105 → **108**（新增 3 项 Rust 单测全过、`cargo check --all-targets` 0 警告）；daemon 逻辑改动不涉及 App UI，App 编译走 CI。
>
> **v0.5.53**：**修复左滑删除点击 + 尾部加号/刷新圆钮强调色填充**。① 修复账号卡左滑露出「删除」后点击无反应：前景 `anchoredDraggable` 命中区原先排在 `.offset` 之前、滑开后仍覆盖整行宽度截走点击；现将 `.offset` 提前到 `.anchoredDraggable` 之前（命中区随卡片平移，露出区点击落到删除按钮 → 正常弹二次确认 `GlassDialog`），并去掉 onClick 里重复的收起动画调用。② 底栏尾部「＋（添加账号）」与「刷新日志」圆钮改为当前强调色实心填充：去掉该按钮的 `backdrop`、改传 `fill = MiuixTheme.colorScheme.primary`，图标 `tint = onPrimary`（`GlassIconButton` 的 `fill` 仅在无 backdrop 的 fallback 路径生效），`size = navHeight` 保持与底栏等高正圆、保留按压反馈与阴影；顶栏返回键玻璃质感不变。仅 App 改动，daemon/数据格式不变，测试仍 105。App 编译走 CI，本机无 Android SDK/模拟器未真机点验。
>
> **v0.5.52**：**底栏尾部圆钮与底栏等高对齐**。`GlassIconButton` 默认直径 44dp 比本项目底栏胶囊（`height = navHeight`：普通 52dp / 大字模式 68dp）小一圈，且 `GlassNavigationBarLayout` 对尾部操作只垂直居中、不拉伸——现按 rc04 官方文档给尾部 `GlassIconButton` 显式指定 `size = navHeight`，圆钮直径与底栏胶囊高度一致、上下齐平，仍保持正圆玻璃质感；仅 App 一行参数改动，daemon 与数据格式不变，测试仍 105。App 编译走 CI，本机无 Android SDK/模拟器未真机点验。
>
> **v0.5.51**：**账号卡手势化与玻璃菜单 + 底栏尾部操作 + KernelSU 更新日志修复**（仅 App UI/交互层与更新清单，daemon 与数据格式不变，测试仍 **105**）。① **长按账号卡弹玻璃二级菜单**：原卡面上的「刷新 JWT / 刷新凭证」「解除冷却 / 解除重登标记」按钮全部收进 `OverlayListPopup` 长按二级菜单（`glassSurface` + `LocalAppBackdrop` 玻璃面板、透明行底 `DropdownImpl`、`enableWindowDim = false` 保留通透模糊、外点/返回关闭、菜单与左滑互斥、全列表单开），点选即执行并收起菜单，右上角启用开关保留在卡面。② **左滑删除保留**：去掉常驻「删除」按钮行，改为 `AnchoredDraggableState` 横向左滑露出右侧 `88.dp` 红色圆角「删除」区（单开协调、切筛选自动收起），点击后先收起再弹现有二次确认 `GlassDialog`（影响范围说明、`Destructive` 确认、busy 防重、Snackbar 结果），确认后才删除；点卡片空白处可收起露出的删除键；筛选行右侧加「左滑删除 · 长按操作」小提示。③ **KSU 更新清单修复**：根因是 KernelSU 对普通 `changelog` URL 用 OkHttp GET 取原始响应体字符串按 Markdown 渲染，旧清单填了 GitHub Release HTML 网页 URL 导致网页源码被贴进更新弹窗；现把 `changelog` 改为 raw 纯 Markdown `CHANGELOG.md`（README 历史版本段同步整理成 `## vX.Y.Z` 分节），`update.json` 由 `jq` 生成标准 JSON；`main` 推送后旧用户立即恢复，发版 `release` job 调整为**先上传 zip/APK 到 Release 再回写 `update.json`**，`version-guard` 对 `update.json` 格式与 `CHANGELOG.md` 做强校验。④ **底栏独立尾部操作**：账号页「＋」与日志页「刷新」按钮从悬浮 `GlassFloatingActionButton` 移入 `GlassNavigationBar` 官方 `trailingAction` + `GlassIconButton`（44dp 玻璃圆钮，与底栏胶囊同一层级同一行、胶囊外右侧、共享底栏显隐动画，仅账号/日志两页显示）；旧 FAB 与 `FabIcon` 移除，Snackbar 底部避让从 `barSpace + 76.dp` 收拢为 `barSpace + 8.dp`。App 编译走 CI，本机无 Android SDK/模拟器未真机点验。
>
> **v0.5.50**：**App 端 Miuix P0 稳定性与状态修复**（仅 App UI/交互层，daemon 与数据格式不变，测试仍 **105**）。① **Root/模块检测移出主线程**：移除进程级永久缓存与组合期同步探测，改在 IO 协程异步探测（`probeAccess`），区分加载中 / 未获 Root（重试强制重取 root shell）/ 未装模块 / 就绪四态并提供「重新检测」，`ON_RESUME` 自动复检未通过门禁；门禁卡片避开玻璃顶栏与底栏。② **全局 Snackbar 反馈替代页内残留提示**：接入 `Scaffold` 的 `SnackbarHost`（绘制在页面内容之上、弹层之下，避让悬浮底栏/FAB，2 秒内相同文案去重，带关闭按钮）。③ **登录流程提升到壳层级**：Trae/WorkBuddy 登录弹窗与添加账号底栏移入根壳，切换标签不再取消流程或遗留轮询/监听（统一 `LoginFlowController` 单任务+代际隔离+回调监听管理，17388 连接读超时 5s，WorkBuddy 轮询连续异常熔断），登录成功自动刷新账号列表。④ **主页防陈旧覆盖与异常兜底**：状态/积分/变动三路独立请求序号防旧结果覆盖新结果，全部走 `runIoCatching`（IO 调度、透传协程取消），「立即签到」防重入并走 Snackbar。⑤ **账号页防并发与删除二次确认**：删除前弹确认框说明影响范围（`Destructive` 确认按钮，防重复提交）；启用开关请求期间禁用防连点，刷新/解冷却/删除各操作独立 busy 键防并发，结果统一 Snackbar。⑥ **日志页三态与稳定 key**：区分加载中/加载失败可重试/空态，失败保留旧数据，日志行用「重复序号+原文」唯一 key 消除 LazyColumn 重复 key 风险；清理加确认、防重入与 Snackbar 结果提示。⑦ **设置页草稿与校验**：区分 `draft`/`baseline`（后台刷新不覆盖未保存草稿），校验结束时间必须晚于开始时间（去掉静默 +30 分钟）、账号间隔为非负整数，内联错误提示 + 「有未保存的更改」状态提示，保存中防重入且保存后保留中途编辑。⑧ **时间滚轮草稿与关于页**：`TimePickerDialog` 每次打开重置滚轮草稿、补取消/确定双按钮；关于页图标/版本信息 IO 解码不卡主线程，外链打开失败自动复制到剪贴板并 Snackbar 提示，滚动状态壳层保留。App 编译走 CI，本机无 Android SDK/模拟器未真机点验。
>
> **v0.5.49**：**同步上游 v3.9.15 + main `d2d55832`（3.9.16-dev）签到/凭证/积分加固**，后端对齐基线由 v3.9.12 推进到上游 main `d2d55832`（覆盖 v3.9.13～v3.9.15 及 main 未发版修复中属于本端范围的部分）。① **刷新限流不误判死号**：WB 刷新接口 `429`/`408` 与 5xx 一样归 `Network` 瞬态（上游 `classify_refresh_status`）——此前所有 4xx 都归 `Auth`，刷新端点一限流就会把健康账号永久标成「需重新登录」。② **永久失败结构化归因与只重试可恢复项**：WB 失败事件带显式 `permanent` 字段（`Auth`/`NoRefreshToken` 刷新失败、刷新后仍 401、`needs_relogin` 跳过、无凭证为 `true`；`Network`/`BadResponse`/普通业务失败为 `false`），`done` 与 `RoundRecord` 记 `permanent_failed`，`closed_today`/`next_due` 只看可重试失败（`failed - permanent_failed`）：纯永久失败轮当日闭环到明天（对齐上游 `retryable == 0 → Ok(done)`），不再对死号一天空转 8 轮；`traeclockd` 轮内断网退避也跳过纯永久失败轮（Trae 冷却跳过解冻再试语义不变）。③ **`needs_relogin` 闭环（上游 #298 / M16）**：惰性续期段遇 `Auth` 拒绝即置位；积分查询链新增「401 → 刷新一次 → 重试」自愈，刷新被 `Auth` 拒绝时置位并显示「凭证可能已失效（刷新被上游拒绝），请重新登录」；6h 近期 401 窗口持久化到 `Account.last_401_at`（上游是进程内静态表，本端 daemon 与一次性 CLI credits 分属不同进程故落盘共享），命中窗口绕过惰性门强制探活刷新、成功即清除；reason 主干去重（抖动 detail 不覆盖首次原因、不重复刷日志），刷新落库失败显式记日志。④ **边缘 HTML 401 防误杀（#278 双特征）**：APISIX/openresty HTML 401（HTML 结构 + 网关指纹/`Authorization Required` 同现）按可重试风控拦截处理，不进刷新判死链、不标重登（上游用于对话网关，本端防御性扩展到签到与积分）。⑤ **错误详情与异常响应脱敏日志（#118 + 3.9.15）**：`refresh_fail_detail` 六键合并去重 + 原文回退（先净化再按字符截 160），`refresh_fail_hint` 区分封禁/会话失效（封禁词优先、不把 forbidden 误判封禁）；移植上游无正则净化器 `sanitize_upstream_body_for_log`，WB 签到/刷新/积分摘要与 Trae status/claim 的非 2xx、200 非 JSON 响应脱敏后落 `logs/checkin.log`（App 日志可见）。⑥ **其他对齐与 UI 便利**：WB UA 对齐上游实测 `WorkBuddy/5.8.4`（旧 5.5.6 是弱风控特征）；补 `credit_delayed` 次日到账识别（不再误报奖励未识别、不空查差值，上游 #180）；账号卡显示脱敏后的 `relogin_reason`；WB 新增「刷新凭证」按钮与 `traeclockctl wb-refresh <uid>` 子命令；`clear-cooldown`（WB 标记态按钮显示「解除重登标记」）同时清 WB `needs_relogin` 与 401 标记（`clear-cooldown all` 修正为清全部）。测试 94 → **105**（新增 11 项 Rust 单测全过、0 警告）；App 编译走 CI，本机无 Android SDK/模拟器未真机点验。
>
> **v0.5.48**：**修复添加账号底部面板被玻璃底栏 / FAB 遮挡**。根因：v0.5.46 把底栏与根级 FAB 放在根 Box 中 Scaffold 之后，而 GlassBottomSheet 由 Miuix Scaffold 的 root popup host 承载（`ScaffoldLayout` 先画 body、最后画 popup）——Scaffold 之外的兄弟节点永远画在弹层上方。修复：把 `GlassNavigationBar` 和 `GlassFloatingActionButton` 原样移进 Scaffold 的 content（新 `Box(Modifier.fillMaxSize())` 内、仍位于 `layerBackdrop` 采样 Box 之外）；弹层与遮罩现在盖在底栏 / FAB 之上并拦截触摸，Trae / WorkBuddy 两行完整可见；登录授权 / 清理确认 / 时间选择 / 致谢等 GlassDialog 与设置页下拉弹层同样获得正确层级。无 daemon / 数据改动，测试仍 94。
>
> **v0.5.47**：主页「近期积分变动」卡片默认折叠。默认只显示表头一行「今日 +N」（今日签到前后积分净变动，正数主题色 / 负数错误色，右侧「展开明细」提示）；点击表头整行展开，显示最近 20 条逐笔明细（应用 · 账号、日期时间、每次增减值、变动前后余额），再点收起（同样的淡入/展开、淡出/收起动画）。无记录时的说明也收进展开区。实时积分与「包明细」折叠互不影响；仅 App UI 改动，daemon / 数据格式不变，测试仍 94。
>
> **v0.5.46**：**WB 积分到期读取修正** ＋ **界面能换的全部换成 miuix-material / miuix-glass 玻璃质感**。① 积分到期：`get-user-resource-summary` 的 `Packages[]` 只有额度没有到期字段（之前解析不到就落成 2100-01-01「长期有效」，到期读数不对、额度数字是对的）；现在按 `PackageCode` 回查 `get-user-resource-paid-packages` / `get-user-resource-free-packages` 拿真实到期（`DeductionEndTime` 等 12 个别名；毫秒/秒时间戳、`yyyy-MM-dd HH:mm:ss`、纯日期按 UTC+8 当天 23:59:59，不再按 UTC 0 点）；「体验版」免费额度改为显示次月 1 日 00:00（UTC+8）重置；paid/free 结果优先、summary 同 code 不再重复；包按到期升序（无到期排最后），7 天内到期在明细里标红「即将到期」，无到期显示「到期未知」。余额取值逻辑完全不动（`TotalCredits` 优先，Σ 包兜底）。② 样式：21 张卡片全部换成 `AppCard`（`Card` + `glassShadow` + `drawEdgeStroke`，深浅自适应投影/描边），登录授权 / 清理确认 / 致谢 / 时间选择改为常驻 `GlassDialog`（保留退场动画）+ `GlassDialogButton`，添加账号面板改 `GlassBottomSheet` + `GlassCard` 行，指纹模式改 `GlassDropdownPreference`、账号间隔改 `GlassTextField`，两个 FAB 收拢成根级 `GlassFloatingActionButton`（按页面切换「添加账号 / 刷新日志」），弹窗/面板/下拉/FAB 共用根层 `LocalAppBackdrop`；应用内 WebView/WindowDialog/WindowBottomSheet/TextField/旧 FloatingActionButton 引用清零。测试 88 → 94。
>
> **v0.5.45**：**登录只剩一件事：点一下 → 系统浏览器**（应用内 WebView、粘贴 JWT、本机导入、导入自检全部从 App 移除）＋ **定时任务三处修复** ＋ 同步上游 **v3.9.12**。① 添加账号面板只有两行：**Trae · 用浏览器登录**（本机 17388 接回调）与 **WorkBuddy · 用浏览器登录**（`wb-start` → 系统浏览器 → 每 3 秒 `wb-poll`，5 分钟超时）；打开走 `createChooser`，不会被 Trae 客户端的 App Link 抢走授权页；对话框可「重新打开浏览器 / 取消」，取消或离开页面会停监听与轮询。移除约 750 行（`EmbeddedLoginWebview`/`LoginWebviewContent`、JWT 对话框、清 Cookie 开关、废弃的 RootCtl 包装）；`trae-add-jwt` / `trae-import-local` / `trae-import-probe` 的 daemon 子命令保留给命令行。② 调度判定收敛到 `tc-core::schedule::next_due`，daemon 与 `traeclockctl status` 共用：修掉「全部账号冷却 / 没启用账号 / 8 次机会用完」后每 60 秒空转刷日志；随机窗口模式失败重试改为固定 30 分钟（上游 3.9.12），冷却中的账号等到解冻再试；状态页倒计时不再漂移（旧代码把「明天 pick 早于现在钟点」算成整 24h、窗口内未到 pick 报 0、窗口后未跑报「明天」而 daemon 实际立即补签）；DST 用 `.earliest()` 兜底。③ `PlanLimit` 冷却取 `min(12h, 下一个北京 04:00)`（上游 3.9.12），深夜命中不再白锁到次日上午；`done` 事件补上 `skipped`（冷却跳过数）。测试 79 → 88。
>
> **v0.5.44**：**导入自检**（把「导不进去」变成可解释的结论）。新增 `trae-import-probe`：①逐个应用目录报 `exists / 读到的文件数 / 字节数 / JWT 命中数 / 首个错误`（读不动时是哪个文件、什么错误）；②遍历 `/proc` 列出进程的 `pid / cmdline / matched / mem(open 结果) / maps 区域数 / 可读字节`，其中 `mem` 是 `ok` 或 `PermissionDenied`/`NotFound` —— **`matched=true` 但 `mem` 不是 ok，就说明是 SELinux/权限挡在 `open` 上**，不是「客户端没登录」；③带 `selinux_enforce` 与 `uid`。`--all` 列出所有进程。账号页新增「Trae · 导入自检」直接把这个结论显示出来（不返回 token）。
>
> **v0.5.43**：**登录凭证改「两级取」——磁盘读不到就读运行中进程内存**（参考 [Buddy2api 的 `wb_atrest.py`](https://github.com/wicm84266964/Buddy2api/blob/HEAD/wb_atrest.py)：桌面客户端把 token 换成 `$wbEncrypted` 信封后，明文只剩在运行中的进程里，它是 `OpenProcess`+`VirtualQueryEx` 从内存回收密钥）。Android 上 root 能直读 `/proc/<pid>/mem`，所以连「先找密钥再解密」都省了：新增 `tc-core::proc_import`——遍历 `/proc/*/cmdline` 命中 trae 的进程（排除本模块 manager 包），解析 `maps` 只读可读的匿名/堆段（跳过 `.so`、`[vvar]` 等），1 MiB 分块 + 8 KiB 重叠扫 `eyJ…` JWT，单进程默认上限 96 MiB，结果按 token 去重、按剩余有效期排序。`trae-import-local` 现在**先扫文件、扫不到自动回退内存**，JSON 里多 `via: files|proc` 与 `mem_pids_matched/mem_regions/mem_bytes` 便于真机排查；`TRAECLOCK_PROC_ROOT` 可指向假 proc 树自测。
>
> **v0.5.42**：**底栏两处按库的真实排版对齐**（v0.5.41 留下的两个边界问题）。① 大字模式：库在 `fontScale >= 1.6` 时把标签从 11sp 切成 16sp（`GlassNavigationBar.kt:265`），固定 52dp 会把标签裁掉 —— 现在按字体缩放自动取 **52dp / 68dp**。② 页面让位：库自己会在胶囊下方补一段系统条间距（映射 `≤16dp→20dp`、`≥28dp→原值`、否则 `12dp+值`，见 `GlassNavigationBar.kt:337-342`），`barSpace` 现在复算同一套映射（之前固定 `52+12`，手势导航下比实际 footprint 少 8dp，最后一张卡会被悬浮胶囊压住）。
>
> **v0.5.41**：**底栏收短 + 全局动效**。底栏从 54dp 贴边胶囊改成 52dp **悬浮胶囊**（左右各 14dp 留边，不再拉满整屏宽），`barSpace` 从 `54+16` 降到 `52+12`，页面底部让位随之收紧。动效：① 页面切换 `AnimatedContent`——淡入 + 26 分之一的轻微上浮（前进从下、返回从上，220/260/140ms），关于页与返回手势同一条曲线；② 首页积分数字 `animateFloatAsState` 650ms 滚动，刷新后不再硬跳；③ 登录/导入结果卡片 `AnimatedVisibility` + `expandVertically/shrinkVertically`，出现和清除都不再让顶部内容瞬移；④ 账号卡片与日志行 `animateItem()`，新增/删除/筛选切换时平滑推移。底栏自身的指示器弹簧、按压透明度仍由 miuix-glass 提供。
>
> **v0.5.40**：**免网页登录——直接读本机 Trae 客户端的登录态**。新增 `trae-import-local`：root 扫 `/data/data/*trae*`、`/data/user/0/*trae*`、`/sdcard/Android/data/*trae*`，从 shared_prefs / files / databases 里抓 `eyJ...` 形状的 JWT（跳过 >8 MiB 的文件、按 token 去重、按剩余有效期排序），取期限最长的一条直接建账号（复用 `add_trae_jwt`：含 `refresh_token_invalid=false`、清冷却）。手机上的 Trae 客户端已登录 → 账号页点「从本机 Trae 应用导入」即可，完全不经过那个被风控卡死的授权页。CLI 也支持显式目录 `trae-import-local <dir>` 便于排查。
>
> **v0.5.39**：登录页三件事。① **JS 层抓「被拒的具体 URL」**——在页面里包一层 `fetch`/`XMLHttpRequest`，失败时把 URL + 原因记进 `window.__tcNetFail`，页面加载完读回来放进诊断的 `JS拒绝` 行（之前 JS 只报 `Network request failed`，没有 URL）；同时用 `shouldInterceptRequest` 记下 WebView 真去过的 `HOSTS`。② **401/403 自动暖场重试一次**：主框架被 WAF 拒时先访问站点首页拿会话 cookie，再回原登录 URL（WorkBuddy 的 `www.codebuddy.cn 401` 走这条）。③ 豆包页卡住时给替代入口：页面下方直接出现「改用 TRAE 账号登录」→ `console.enterprise.trae.cn/login`（豆包自己在 `extra_login_methods` 里给的那条）。
>
> **v0.5.38**：应用内登录页再收拾一轮。① 顶栏只留「关闭 / 标题 / 诊断 / 浏览器」，**UA 三档挪进诊断面板**（切完自动重载），标题不再被按钮挤掉。② 诊断条目改名 `FAIL`，现在同时记录**子资源传输层失败**（host + `netErr=errorCode`，DNS/TLS/连接被拒）和 HTTP 4xx/5xx——之前只记 HTTP 码，JS 里的 `Network request failed` 对不上号；白屏判定会直接带上这些失败项。③ 清掉删除自绘视觉层后遗留的 7 个无用 import（`defaultMinSize`/`pointerInput`/`detectTapGestures`/`async`/`Icon`/`IconButton`/`onGloballyPositioned`）。
>
> **v0.5.37**：修「登录页看不到」和「白屏但无解释」。① 应用内登录页的日志不再是常驻大块——诊断默认收起成顶栏一个「诊断」按钮，展开后固定 128dp 可滚动、摆在网页**下方**，WebView 改用 `weight(1f)` 拿满剩余高度（之前 `fillMaxSize` 在 Column 里溢出，网页被上方日志挤到看不见）。② UA 改成三档循环：**Chrome 手机 UA（默认，去掉 WebView 自带的 `; wv)` 标记）** → 设备原样 → 桌面。字节风控 SDK 见到 `wv` 会判非浏览器环境，白屏 + `Network request failed` 多半来自这里。③ 子资源 4xx/5xx 现在逐个记录（host + 状态码，最多 4 条）并进「复制」文本，白屏能直接看出是哪个 API 被拒；同时补上 `setAcceptCookie(true)` + `CookieManager.flush()`。
>
> **v0.5.36**：**视觉效果全部改由 miuix 自己提供**——新增依赖 `miuix-glass`，顶栏换 `GlassTopAppBar`（`progressiveBlur` 采样 backdrop，替掉原来的 Haze 渐进模糊）、底栏换 `GlassNavigationBar`（玻璃胶囊 + 拖拽指示器 + 库自带渲染与回退），玻璃材质/描边全部来自 `miuix-material`。删掉了自绘实现：`ui/liquid/`（液态玻璃底栏、Lens、InnerShadow、InteractiveHighlight、CombinedBackdrop、DampedDragAnimation、Vibrancy，共 7 文件 ≈1.28k 行）与 `ui/effect/`（OS2/OS3 背景 shader，7 文件 ≈0.81k 行），Haze 依赖一并移除。「关于」页背景改为纯主题底色（深色纯黑 / 浅色 palette 背景），技术栈标注 `Miuix Glass`。
>
> **v0.5.35**：Trae 登录多了**粘贴 JWT** 通道——把 Trae 客户端的 `Cloud-IDE-JWT` 粘进「添加账号 › Trae · 粘贴 JWT 登录」就直接建账号（`traeclockctl trae-add-jwt` 从 payload 的 `data.id`/`auth_id`/`sub` 解 user_id，重复粘贴只更新不重复建，并顺带解除旧凭证留下的永久冷却）。授权页那条 WebView 路仍保留为主路径，白屏时**不必**再跳浏览器。
>
> **v0.5.34**：Trae 登录**回到应用内为主**——WebView 默认改用设备真实 UA（不再伪装桌面 UA）、放行第三方 cookie、开启 `useWideViewPort`；工具栏加了「UA:设备/桌面」一键切换与「复制诊断」，并会显示 console/JS 报错和白屏判定（`body` 无文字即判渲染失败并给出原因）。
>
> **v0.5.32**：修复「Trae 登录页在应用内 WebView 白屏」——授权页是 React SPA（脚本走 `lf-cdn.trae.com.cn`）且挂了字节风控 SDK，WebView 里常不出内容，而系统浏览器正常。现在 `添加账号` 多了 **Trae · 浏览器授权** 一行：应用自己在 `127.0.0.1:17388` 起一次性监听接住浏览器重定向（`/authorize?code=…`），再交给 `traeclockctl trae-callback`；WebView 路径同时补上 `window.open` 建窗转发与主框架 4xx/5xx 诊断，「浏览器打开」按钮也改为走同一条监听路径。
>
> **v0.5.31**：配色改成**莫奈取色**（`ColorSchemeMode.MonetSystem`，Android 12+ 从系统壁纸派生主题色、13+ 读 theme overlay 的种子色，低于 12 回落默认调色板），页面/卡片底色全部取自 palette，不再写死 hex；底部玻璃栏的描边预设改为 `GlassEdgeStrokes.forTheme(isDark)`（深色用暗描边），滑动指示器补回按压缩放时的描边光；「关于」页技术栈显示 `Miuix 0.9.5`（去掉 `-rc04` 后缀，版本仍来自 `BuildConfig`）。
>
> **v0.5.30**：「关于」页的技术栈版本改为从构建期同步（`BuildConfig.MIUIX_VERSION`），不再手写死 `Miuix 0.9.4` 这类字面量——以后升 Miuix 不会再出现显示与实际依赖不一致。
>
> **v0.5.29**：管理器 App 升级到 Miuix（HyperOS Compose）**0.9.5-rc04**——Kotlin/CMP 基线抬到 2.5.0 / 1.13.0；图标库换成 `miuix-icons-symbol`（`MiuixIcons.Symbol.*`）；`RuntimeShader`/`isRuntimeShaderSupported`/`asBrush` 等渲染原语迁到 `miuix-material`；旧 `blur.highlight`（BloomStroke/LightSource/LightPosition）整体下线，底部液体玻璃栏的描边光改用 `EdgeStrokes.MiddleLight` + `Modifier.edgeStroke`；`Backdrop.drawBackdrop` 的 `downscaleFactor` 由 `Int` 改为 `Float`。守护进程与签到逻辑无改动。
>
> **v0.5.28**：Qoder 签到由官方取消（2026-11-19 起体验版不再签发送积分），该产品线已整体移除；同时移植上游 3.9.9 的 Trae「JWT 损坏归永久失败」与 WB `expiresIn` 宽容解析，并给账号加了「解除冷却」（此前永久冷却无任何解除入口）。
>
> **上游同步**：后端（签到 / 积分 / 凭证 / 风控）逻辑对齐 `smart-open/TraeWorkAssistant` **v3.9.15 + main `de5082ec`（上游 Cargo 版本 3.9.16-dev，2027-01-02 同步核对；上游最新 Release 仍为 v3.9.15）**，替代 v3.9.15 + main `d2d55832` 基线。已移植的相关上游修复：#76 设备绑定上限转译、#110 设备当日已签、#114 claim 最小头家族、#118 刷新失败详情透传与提示词分级、#128 服务端拒绝认证（AuthRejected）、#132 campaigns 空表最小头复取、#140 Qoder 直连 SSO 登录页、#141 空表盲发试领兜底、#143 Qoder 续期兼容 `device_token`/`expires_at`、3.9.12 `PlanLimit` 冷却 `min(12h, 次日北京 04:00)`、3.9.12 随机模式整轮失败固定 30 分钟再试、WB 积分到期回查（paid/free packages + 体验版次月 1 日 UTC+8，v0.5.46），以及 v0.5.49 同步的：2026-12-24 刷新状态分类批（429/408 归 Network 瞬态）、M16 永久失败 `permanent` 字段化与 `retryable` 调度口径、issue #298 `needs_relogin` 置位闭环与 6h 近期 401 探活（本端以 `last_401_at` 落盘实现跨进程共享）、#278 边缘 HTML 401 双特征识别、3.9.15 上游异常响应脱敏详情日志（落 `checkin.log`）、`WB_DESKTOP_UA` `WorkBuddy/5.8.4` 对齐，以及 v0.5.54 同步的（`d2d55832`→`de5082ec`）：#312 `refresh_fail_hint` `revoked`/`rotated` 整族吊销专属提示（先断其它刷新源再重登）、`rt_fp12` RT 指纹（SHA-256 前 6 字节）刷新被拒/轮换/落库失败诊断日志与 `needs_relogin` reason 后缀、#316 落库失败退避重试精神的本端落地（`persist_creds` 短退避重试 3 次 + 轮换失败新旧 fp 留痕）。看过但**不移植**：上游独立 Buddy 国际版（`buddy_ai` 池：网页会话 + 沙箱 ACP 跑任务）签到改版 #275（本端无此池；本端 WB Global 域名仍走 `billing/meter/daily-checkin`，上游 `wb_checkin.rs` 签到协议自 v3.9.12 起未变，截至 `de5082ec` 亦未改）、Trae 对话网关 `cloud_agent` 通道与图片上传/工具分片合并（#277/#296/#299，LLM 转发链路非签到链路）及 **Trae `create_agent_task` U002 准入头/工具名册补足（#314，对话任务接口，本端仅调 `checkin_credits/claim|status`）**、**WB CN 聊天 `x-device-token` 与 UA `CLI/<v>` bundle 解析（#312 对话侧：`wb_device_token.rs` 经本机 Windows 闭源 `turing_sdk.node` + Node 子进程获取约 5 分钟轮换的 Turing 令牌，仅挂 `build_chat_headers` 聊天请求；签到/积分/刷新共用的 `wb_common::build_auth_headers` 未加该头，Android 无此 SDK/Node 运行环境）**、WB 模型目录同步真 uid 反查与顺延选号（#297/#286，本模块无模型目录功能，且本端 `X-User-Id` 一直用真实 uid）、账号×模型 429 冷却持久化与跨池移交（#309/#289/#305，网关调度）、WB/BuddyAI 账号级独立出站代理贯通（3.9.16 11140 风控批：桌面按账号指定 HTTP 代理出口；本端 Android 当前全账号共享设备直连出口、以确定性设备指纹隔离，如需单账号独立出口再单独立项）、桌面客户端 WorkBuddy Code / WorkBuddy 5.13.2 进程与安装目录改名适配（#290/#310）及 **WorkBuddy 慢启动 120s 确认窗口/90s 进程门控与保存未运行告警（Windows 切换器，2026-12-27 提交）**、**CodeArts 护栏拒答归请求级 400（#317）与 CodeArts 续期落库自愈/vault 写锁 10s→30s（#316 主体：本模块不支持 CodeArts，存储为原子替换 JSON 而非 Stronghold vault）**、**Qoder 10605 排队租约协议（`384d294e`）**、CodeArts / Qoder / 豆包专有链路（本模块不支持或已下线），以及既有桌面专有项（账号级每日随机时刻、积分池快照回写、桌面 auth 文件换源兜底 #271（Android 无桌面 auth 文件双源）、vault/DPAPI、跨进程命名互斥等）。

## 低功耗设计

- 守护进程**无 wake lock**，主循环即「算下次时刻 → nanosleep」；深度睡眠推迟定时器，醒来补签
- RSS 目标 < 5MB（release + opt-level=z + lto + strip），CPU 占用≈0
- 每日签到窗口（默认 08:00–10:00）内**按天确定性抖动选点**，三应用选点互不相同
- 断网退避 15 分钟、每轮最多 3 次重试；网络类失败不杀凭证

## 构建（CI 自动）

推送到 GitHub 即出产物（Actions artifact）；打 `v*` tag 自动发 Release：

- `TraeClock.zip` — KernelSU 模块（arm64-v8a / armeabi-v7a / x86_64）
- `app-release-signed.apk` — 管理器（配置 `TRAECLOCK_KEYSTORE_B64` 等 secrets 后自动签名，否则为未签名包）

### 版本号

唯一来源是仓库根的 `VERSION`，改版本只跑一条命令：

```bash
scripts/bump-version.sh 0.5.22
```

- `versionCode = X*10000 + Y*100 + Z`（0.5.21 → 521），每段必须 < 100
- `app/app/build.gradle.kts` 的 `versionName`/`versionCode` 直接读 `VERSION`，不需要改
- 脚本同步 `daemon/Cargo.toml` 与 `module/module.prop`（这两处 cargo / KernelSU 只能读字面量）
- CI 的 `version-guard` job 会校验三处一致，并检查打 tag 时 `tag == v$VERSION`；不一致直接挡住构建
- 管理器「关于」页显示的版本是**运行时读取**的（APK 走 PackageManager，模块读 `module.prop`），不是写死的字符串

## 安装与使用

1. KernelSU 管理器刷入 `TraeClock.zip` → 重启（守护进程自启）。
   - **管理器 App 会自动装好**：zip 里带了 `manager/TraeClockManager.apk`，
     安装时比对 versionCode —— 没装就装、装的是旧版就覆盖升级、已是最新则跳过。
     刷模块 = 模块 + 管理器一起更新，不用再单独下载 APK。
2. 打开「TraeClock」→ 授予 root。
3. 「账号」页右下角 + 添加账号（三应用都是网页登录，无需电脑）。
4. 「主页」确认下次签到时间；需要立即签点「立即签到（全部）」。

### 自动更新（KernelSU / Magisk）

`module.prop` 的 `updateJson` 指向
`https://raw.githubusercontent.com/JingWen983/traeclock-ksu/main/update.json`，
模块管理器里点「检查更新」即可拉到最新版 zip。

- `update.json` 是标准 JSON（两空格缩进），含 `version`、`versionCode`（整数）、`zipUrl`（Release 的 `TraeClock.zip`）与 `changelog` 四个字段
- `changelog` **必须**指向本仓库 main 分支的纯 Markdown 日志 `CHANGELOG.md`（`https://raw.githubusercontent.com/JingWen983/traeclock-ksu/main/CHANGELOG.md`）：KernelSU 会 GET 该地址的原始响应体并按 Markdown 渲染，填 GitHub Release 网页链接会把 HTML 网页源码贴进弹窗；最新版本放在 `CHANGELOG.md` 顶部第一屏
- `version-guard` 每次 CI 都硬校验 `update.json` 的 JSON 格式、字段类型、`version`/`versionCode` 自洽、URL 形态与 `CHANGELOG.md` 非空；发版前 `main` 上的 `update.json` 允许暂时指向上一个已发布版本，避免新 zip 未就绪时给旧用户推 404
- CI 在打 tag 发版时**先创建 Release 并上传 `TraeClock.zip` / `app-release-signed.apk`，再自动用 `jq` 生成并回提交 `update.json`** 到 main，清单版本不需要手改，也不会出现清单领先于 zip 的窗口
- 只想更守护进程、不想重启：`su -c 'sh /data/adb/traeclock/update.sh <zip>'`

## 数据与隐私

- 全部数据在设备本地 `/data/adb/traeclock/`（仅 root 可读），**不上传任何服务器**。
- JWT / token 绝不进日志与事件流（源项目的脱敏红线完整保留）。
- 卸载模块默认保留数据目录，彻底清除：`su -c rm -rf /data/adb/traeclock`。

## License

MIT（沿用上游 TraeWorkAssistant 的授权与版权声明；派生项目说明：以
[smart-open/TraeWorkAssistant](https://github.com/smart-open/TraeWorkAssistant) 为基础移植）。


## 许可

本项目管理器 App 的液态玻璃底栏组件移植自 [HyperNavBar](https://github.com/HyperNavBar/HyperNavBar)（其又移植自 SukiSU-Ultra），该部分以 **GPL-3.0** 授权；因此本项目整体以 **GPL-3.0** 发布（原 MIT 许可的其余历史版本不受影响）。
