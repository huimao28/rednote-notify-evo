# v1.0.9

## 新增 Material 3 检查更新与匿名使用统计

- **应用内检查更新与更新弹窗**：
  - 关于页新增「应用更新」卡片组，支持手动检查更新、切换更新通道（正式版 / 预发布版 / 全部版本）、切换更新源（自动 / GitHub 直连 / 国内镜像）及开关启动时自动检查更新。
  - 优先读取 `update-manifests` 静态更新清单（规避 GitHub API 匿名限流），自动模式下直连超时或失败自动切国内镜像，必要时回退至 GitHub Releases API；检测到新版本时弹出 Material 3 更新弹窗，支持应用内显示进度下载并调起系统安装器。
  - Release 工作流发版后自动更新 `official.json` / `beta.json` 静态更新清单。
- **匿名使用统计与隐私开关**：
  - 在「设置 → 隐私与本地记录」新增「匿名使用统计」开关（关闭后完全不上报）及白名单字段说明。
  - 仅通过独立中转接口上报本地随机 UUID 及白名单基础字段（`app_id`、`app_version`、`android_version`、`device_brand`、`feature`、`engagement_time_msec`、`session_id`），通知处理事件按 6 小时节流；绝不收集任何通知标题/正文、联系人、账号、设备标识、IP 或 UA。

---

# v1.0.8

## 修复会话改名不刷新与重启后偶发不折叠

- **会话 Shortcut 与渠道改名自动刷新**：修复 `ConversationShortcuts` 只校验 `id` 与跳转目标而忽略标题变化的问题；联系人修改昵称/备注或群聊改名时，自动原地刷新系统会话 Shortcut 的 `shortLabel / longLabel` 与会话通知渠道名（不改 `id`、不重置气泡与通知偏好）。
- **结合真实通知栏状态的防失忆折叠**：将折叠摘要统计改为合并「内存活跃会话」与「系统通知栏中当前可见同组通知」，解决服务重连、进程回收或覆盖安装后因内存丢失把摘要误删导致 2 个及以上会话不再折叠的问题；同时排除已在气泡中隐藏的通知并消除取消竞态。

---

# v1.0.7

## 单活跃气泡自动互斥与 2 会话折叠

- **打开新气泡时自动关闭已有气泡**：通过通知栏打开新的小红书消息气泡时，直接调用 `NotificationManager.cancel` 关闭本应用创建的其他已有气泡，避免多气泡竞争单一任务栈导致空白页；同时完整保留通知栏中尚未打开的普通未读通知、会话 Shortcut 与渠道偏好。
- **精细区分触发场景**：从悬浮气泡栈切换或跳板启动时仅关闭其他已打开过的气泡，避免误删通知栏中未点开的未读通知；同会话收到新消息更新与服务重连时自动保持状态一致。
- **超过 1 个会话自动折叠**：将通知栏统一折叠阈值调整为 **2 个会话**，当活跃未读会话达到 2 个及以上时自动合并为「小红书通知进化」折叠摘要，降回 1 个或清空时立即取消摘要并恢复独立通知。

---

# v1.0.6

## 应用包名变更

- 应用包名（`applicationId` / `namespace`）统一迁移为 `com.huimaotech.rednotenotifyevo`。
- **升级提示**：因包名变更，本版本会作为新应用安装，请先卸载旧包名版本（`com.huimao.rednotenotifyevo`），并重新授予「通知使用权」与「发送通知」权限。

---

# v1.0.5

## 修复底部导航栏偶发隐藏与诊断报告主线程闪退

- **修复打开 App 偶发不显示底部三 Tab**：首页（`HomeRoute`）与设置页（`SettingsRouteKey`）始终使用 `defaultSuiteType` 固定显示底部导航栏；仅 AI 助手页（`AiRoute`）依据实时 `WindowInsets.ime.getBottom(density) > 0` 在键盘弹出时隐藏底栏，避免切回应用时残留 IME insets 导致底栏消失。
- **修复诊断中心预览/分享/复制报告闪退**：将 `DiagnosticsPlatform.report()` 与文件写入/FileProvider 组装拆分并移至 `Dispatchers.IO` 后台执行，彻底消除主线程访问 Room 数据库导致的 `IllegalStateException` 崩溃；同时为「脱敏报告预览」弹窗补充垂直滚动支持。

---

# v1.0.4

## 增强小红书通知头像提取

- 新增多源头像提取器（`RedNoteAvatarExtractor`）：除标准 `getLargeIcon()` 外，按优先级自动兼容提取 `EXTRA_LARGE_ICON` / `EXTRA_LARGE_ICON_BIG` 位图、`MessagingStyle` / `EXTRA_PEOPLE_LIST` 中的 `Person` 头像，以及小红书自定义布局（`RemoteViews`）中的头像位图。
- 诊断中心的「最近小红书通知结构（脱敏）」新增 `avatar=` 字段，便于确认实际命中的头像来源。

---

# v1.0.3

## 修复点击进化通知无法直接拉起小红书

- 新增前台点击中转页（`NotificationClickTrampolineActivity`）：解决小红书原通知使用广播型 `PendingIntent` 在 Android 14+ 因后台启动限制（BAL）只能写入跳转目标、无法直接把小红书拉到前台的问题。
- 点击进化通知后先以 `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` 触发小红书原入口；若 350ms 内小红书未自动来到前台，则由前台页自动拉起小红书主入口，直接进入对应会话/页面。

---

# v1.0.2

## 修复通知丢失与增强诊断

- **防止吞通知**：在取消小红书原通知前先校验 `POST_NOTIFICATIONS` 与系统通知总开关，且改为**先成功发布进化通知、再取消原通知**；任何权限缺失或发布异常都会完整保留小红书原通知，绝不出现“两边都没通知”。
- **修复取消回调误删**：改为监听 3 参数 `onNotificationRemoved(..., reason)`，遇到 `REASON_LISTENER_CANCEL` 时绝不误删刚刚发布的进化版通知。
- **增强文本回退与诊断**：补充 `EXTRA_TEXT_LINES` 正文提取；诊断中心新增脱敏的「最近小红书通知结构」与 `RECEIVED / MISSING_POST_PERMISSION / POST_FAILED` 事件记录，便于第一时间定位厂商 ROM 或渠道格式差异。

---

# v1.0.1

## 应用图标与通知状态栏图标更新

- 应用桌面自适应图标与状态栏通知图标直接采用小红书官方图标，提升桌面与通知栏辨识度。
- 小红书图标/商标素材仅用于兼容识别，不按 GPL 授权，权利归行吟信息科技（上海）有限公司及/或相关权利人；项目其余代码仍为 `GPL-3.0-only`。

---

# v1.0.0

## 首个版本：免 ROOT 独立版小红书（RedNote）通知进化

- **全量演进与四渠道管理**：监听小红书（`com.xingin.xhs`）通知，自动识别私信消息、群聊消息、评论与互动（评论/回复/@我/赞和收藏/新增关注）以及推荐与营销推送。私信与群聊以现代 `MessagingStyle` 会话渠道呈现；互动通知归入独立互动渠道；推荐与营销推送默认忽略（可在设置中按需开启并归入低优先级推送渠道）。
- **头像缓存与圆形头像兼容**：自动缓存会话与发送者头像（内存 LRU + 私有磁盘 PNG），并默认裁剪为透明圆形头像，改善各厂商通知栏、气泡与快捷方式展示。
- **稳定不可逆会话 ID 与统一折叠**：使用本机随机盐 + HMAC-SHA256 生成稳定会话 shortcut ID 与 Android 11+ 会话子渠道；活跃未读会话达到 3 个及以上时统一折叠进入摘要组。
- **气泡内直达聊天与自动学习**：默认关闭；支持通过系统气泡 trampoline 转发原通知入口或学习公开启动路由。
- **Android Auto 会话展示与兼容动作**：声明车载通知消息能力，基于 AndroidX `CarConnection` 实时检测车机连接状态，优先透传真实回复/已读入口，并支持自动/手动补齐本地模拟动作。
- **本地加密消息记录（默认关闭）**：Room + Android Keystore AES-GCM 本地加密保存进化消息，支持保留天数、条目上限、搜索、日期筛选与会话排除。
- **BYOK 多 Provider 流式 AI 助手**：支持 OpenAI、DeepSeek、OpenRouter 与自定义 OpenAI-compatible 端点，API Key 由 Android Keystore AES-GCM 保护，仅在用户确认后联网请求。
- **Material 3 Expressive 界面与隐私安全诊断**：小红书红主题配色（支持 Android 12+ 动态取色）、3 Tab 导航（首页、AI 助手、设置）、隐私安全诊断中心与可选后台保活。
