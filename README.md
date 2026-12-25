# 小红书通知进化（独立版 / RNE）

免 ROOT、不依赖 Nevolution 主应用的小红书（RedNote，`com.xingin.xhs`）通知增强工具。本应用通过 `NotificationListenerService` 监听小红书通知，按私信、群聊、评论与互动、推荐与营销推送分渠道处理，并以现代 `MessagingStyle` 重发，同时集成头像缓存与圆形头像兼容、统一折叠、气泡内直达、本地加密消息记录、多 Provider 流式 AI 助手、隐私安全诊断与 Android Auto 会话展示。

## 工作原理

1. 监听小红书（`com.xingin.xhs`）发出的通知，自动跳过正在进行的上传/发布/播放等常驻与进度类通知。
2. 独立解析小红书通知格式：
   - **私信消息**：单聊会话，支持 `MessagingStyle` / `CarExtender` 与文本格式，自动剥离 `[N条]` 计数前缀。
   - **群聊消息**：群会话，识别发送者与 `@我` 标记，按群聊分渠道展示。
   - **评论与互动**：识别评论/回复、`@我`、赞和收藏、新增关注，归入独立「评论与互动」渠道。
   - **推荐与营销推送**：识别官方推荐、热门笔记、直播提醒、活动/商城营销推送，**默认忽略不进化**（可在设置中按需开启并归入低优先级推送渠道）。
3. 取消被进化的原通知，按对应渠道重发进化版通知，并在 Android 11+ 为私信与群聊创建会话专属子渠道与快捷方式。
4. 点击进化版通知默认沿用小红书原生 `contentIntent`；原通知被小红书移除时同步清理进化通知。

## 核心功能

- **四渠道精细管理**：提供「私信消息 / 群聊消息 / 评论与互动 / 推荐与营销推送」四个原生通知渠道，可分别开关群聊进化、互动进化、推荐推送进化，并在系统中自定义各渠道的提示音、震动与重要性。
- **头像缓存与圆形头像兼容**：将通知大图标按不可逆哈希文件名缓存在应用私有缓存目录（内存 LRU + 磁盘 PNG，可随时清理），默认中心裁剪为透明圆形位图（最长边限制 256 px）。
- **稳定不可逆会话 ID 与统一折叠**：使用应用私有随机盐与 HMAC-SHA256 生成稳定 shortcut ID，保留用户为单个会话设置的优先/默认/静音与气泡状态；活跃未读会话达到 3 个及以上时统一折叠进入摘要组，降回后自动取消摘要。
- **气泡内直达聊天与自动学习**：默认关闭；开启前需确认风险，仅对新消息生效。可通过系统气泡 trampoline 转发原通知入口，或在回调提供公开路由标识时自动学习并更新指向小红书公开入口的会话 shortcut；具备 60 秒冷却、每小时最多 6 次限频与 5 秒超时保护。
- **Android Auto 会话展示与可选兼容动作**：声明通知型车载能力，优先透传真实 `Notification.Action` / `RemoteInput` / `CarExtender` 入口；使用 AndroidX `CarConnection` 实时检测车机连接状态，默认在连接车机时自动补齐本地模拟回复与模拟已读（模拟回复仅在本进程历史中回显 `【仅车机本地回显，未发送小红书】我：…`，绝不调用小红书内部组件）。
- **本地加密消息记录（默认关闭）**：仅记录开启后由通知捕获到的进化消息，采用 Room + Android Keystore AES-GCM 加密；支持保留天数、条目上限、搜索与日期范围筛选、按会话删除与一键清空。
- **BYOK 多 Provider 流式 AI 助手**：支持 OpenAI、DeepSeek、OpenRouter 及自定义 OpenAI-compatible 端点（Chat Completions / Responses API），API Key 由 Android Keystore AES-GCM 加密保护；默认不自动发送，用户选择范围并确认后才联网请求。
- **隐私安全诊断中心与可选后台保活**：展示小红书与 Android Auto 安装/连接状态、渠道与 Shortcut 统计、头像缓存统计、厂商后台引导、一键重绑监听服务与脱敏 Markdown 诊断报告；提供可选低优先级前台保活服务（FGS + `JobScheduler` watchdog）与标准 Android 多用户/工作资料隔离。
- **Material 3 Expressive UI**：3 Tab（首页、AI 助手、设置）与 Google Settings 风格分组卡片、动态取色（默认小红书红配色）、深浅色模式及预测式返回过渡。

## 权限说明

- **通知使用权**：监听、解析并替换为进化版通知。
- **发送通知权限（Android 13+）**：显示进化版通知与可选前台保活通知。
- **网络权限（`INTERNET`）**：仅用于用户主动发起的 AI 问答、连接测试与模型列表刷新，不后台上传任何通知内容。

## 匿名使用统计与隐私

可在「设置 → 隐私与本地记录」中随时关闭「匿名使用统计」，关闭后完全不上报。开启时仅通过独立转发接口上报本地随机生成的 UUID（`client_id`）及白名单字段（`app_id`、`app_version`、`android_version`、`device_brand`、`feature`、`engagement_time_msec`、`session_id`），事件仅限 `app_open`、`notification_processed`（按 6 小时节流）、`feature_used`、`app_update`；绝不收集任何通知标题或正文、联系人、账号、设备硬件标识、IP 或 UA。

## 构建与测试

- 本地：Android Studio（`minSdk 26`、`compileSdk 36`、`targetSdk 35`、Java 17、Gradle 8.11.1）。
- 单元测试与调试构建：`gradle testDebugUnitTest assembleDebug`。
- CI：`.github/workflows/android.yml` 自动运行单元测试并构建 debug APK；`.github/workflows/release.yml` 在推送 `v*` 标签后使用 Secrets 签名发布 Release APK。

## 致谢与来源

- 感谢 Oasis Feng 开发 [Nevolution](https://github.com/Nevolution)（“女娲石·通知进化”）以及由此推动的通知进化理念与生态。
- 本项目基于 [WeChat Notify Evolution（微信通知进化）](https://github.com/huimao28/wechat-notify-evo)（`GPL-3.0-only`）的独立通知进化底座演进而来。
- 感谢 [Fahrmony](https://github.com/nexen33/Fahrmony)（CC BY-NC 4.0）用于 Android Auto 通知兼容行为研究；RNE 未复制其代码或素材。

## 许可证

本项目自有代码与原创矢量资源以 **GNU General Public License v3.0 only (`GPL-3.0-only`)** 发布。详见 [LICENSE](LICENSE)、[NOTICE](NOTICE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。本项目与小红书（行吟信息科技）无隶属、授权或背书关系。
