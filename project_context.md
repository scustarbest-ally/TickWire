# TickWire 项目记忆与协作指南（PROJECT_CONTEXT）

> **给未来新对话 / AI 协作者的说明**：在修改本仓库任何代码前，请先完整阅读本文件。本文档记录了 TickWire 的产品红线、技术架构、避坑清单、版本演进与自动发版流程，确保跨对话持续迭代不跑偏、不破坏既有体验。

## 1. 产品定位与核心红线

- **应用名称**：TickWire（`applicationId = "com.jin10telegraph"`）
- **目标用户**：A 股与美股实战投资者
- **核心定位**：极简、轻快、高信噪比的纯资讯终端，聚焦**及时准确的多源快讯 + 重大事件脉络 + 多模型 AI 研判与盘前/盘后复盘**。

### 不可违背的设计红线
1. **坚持纯资讯，零噪音**：
   - 严格过滤经济日历刷屏（`type == 1`）和广告（`extras.ad == true`）。
   - 不引入重型行情/K 线页面，保持安装包轻量（R8 压缩后约 1.6–1.7 MB）。
   - **禁止展示不可靠的自动多空标签**：快讯原文中的 `[利多]`/`[利空]`/`[中性]` 标签必须清洗剔除，多空判断仅由 AI 深度研判给出。
2. **Material 3 / Material You 视觉与导航规范**：
   - 启用 `enableEdgeToEdge()`，使用浅色 `#F0F4F9` / 深色 `#131314` tonal 表面、`18–22dp` 无边框圆角卡片、Google 风格胶囊搜索栏与 Pixel 风格分组设置页。
   - 底部固定 3 个主导航：**「快讯」**（含全部/要闻/A股·港股/美股·海外/多源印证筛选）、**「脉络」**、**「龙头」**（支持单标的快捷过滤与 AI 复盘）。
   - **「收藏（★）」固定在顶栏右上角**并带角标计数，点击弹出独立抽屉，收藏内容永久本地留存（不受 48 小时/200 条常规缓存清理影响）。
3. **性能与跨机型兼容红线**：
   - **严禁在 `LazyColumn` 子项中使用 `Modifier.height(IntrinsicSize.Min)`**（会导致多遍测量与翻页卡顿）；装饰性侧边条统一改用 `Modifier.drawBehind`。
   - 顶部全球交易时段状态栏按 60 秒低频刷新，零网络流量。
   - 兼容 Android 8.0–15（`minSdk = 26`，`targetSdk = 35`），保留前台静默防轰炸、锁屏 `InboxStyle` 堆叠通知与多品牌安卓（华为/荣耀、小米/红米、OPPO/一加/真我、vivo/iQOO、三星、魅族）保活引导。
4. **安全与签名红线**：
   - **严禁将 `app/tickwire-release.jks`、签名密码或个人 API Key 提交到公开仓库**。
   - 保持同一签名密钥 + 递增 `versionCode`，确保每次新版本均可直接覆盖安装、完整保留本地数据。

## 2. 技术栈与模块地图

- **技术栈**：Kotlin + Jetpack Compose + Material 3 + OkHttp 4.12 + Coroutines + DataStore Preferences + 原生 `org.json`（零冗余重型依赖，R8 友好）
- **构建环境**：Temurin JDK 17、Gradle 8.9、Android SDK 35、`build-tools;35.0.0`

| 文件路径（位于 `app/src/main/java/com/jin10telegraph/`） | 职责说明 |
| :--- | :--- |
| `MainActivity.kt` | 入口 Activity，启动时加载 `NewsBus` 与 `AiBriefService` 磁盘缓存，处理通知跳转 |
| `data/MultiSourceAggregator.kt` | 聚合国内（金十、华尔街见闻、财联社）与海外（Bloomberg、WSJ、FT、Fed、ECB、HKMA、自定义 RSS）信源并做 `+N源印证` 归并 |
| `data/MarketCategoryClassifier.kt` | 本地快讯自动分类器（全部 / 要闻 / A股·港股 / 美股·海外 / 多源印证） |
| `data/StorylineEngine.kt` | 13 大核心宏观/产业主题脉络引擎 + 自定义主题/标的追踪 + 文本清洗 |
| `data/AiBriefService.kt` | 多模型 AI 服务：单条快讯简评、脉络 5 段式深度综述、每日盘前/盘后复盘（内置内存+磁盘双层缓存） |
| `data/AiCacheStore.kt` | 7 天持久化本地 AI 缓存（单条简评最多 200 条、脉络综述 40 份、每日复盘 20 份） |
| `data/LocalCacheStore.kt` | 48 小时/200 条快讯本地缓存 + 永久收藏夹存储 |
| `data/AppSettings.kt` | DataStore 持久化设置 + `AiProviderPreset`（DeepSeek / Kimi / GPT 预设） |
| `data/AppUpdater.kt` | 对接 GitHub Releases API（`scustarbest-ally/TickWire`）的应用内版本更新检测 |
| `service/NewsMonitorService.kt` | 后台轮询服务与 Android 12–15 前台服务兼容封装 |
| `ui/TelegraphScreen.kt` | 主界面、底部导航、快讯流、龙头页、收藏夹抽屉与单条详情弹窗 |
| `ui/DailyReviewSheet.kt` | 一键「AI 每日复盘」弹窗（盘前策略/盘后复盘切换、龙头/收藏/全市场切换、缓存徽标与一键复制） |
| `ui/StorylineViews.kt` | 「市场脉络」列表与主题详情页（含 AI 深度综述红绿利好利空卡片） |
| `ui/SettingsSheet.kt` | Pixel 风格分组设置页（AI 厂商下拉、本地 AI 缓存统计与清空、保活引导、关于与检查更新） |
| `ui/OemKeepAliveHelper.kt` | 主流国产与海外安卓机型自启动/电池白名单跳转适配 |
| `ui/ShareCardRenderer.kt` | 快讯 + AI 简评高清分享图片卡片渲染器 |
| `widget/TickWireWidgetProvider.kt` | 桌面资讯微件 |

## 3. AI 研判体系规范

- **多模型预设**：
  - DeepSeek：`https://api.deepseek.com/chat/completions` / `deepseek-chat`
  - Kimi：`https://api.moonshot.cn/v1/chat/completions` / `moonshot-v1-8k`
  - GPT：`https://api.openai.com/v1/chat/completions` / `gpt-4o-mini`
  - 支持高级折叠区覆盖任意 OpenAI 兼容 Base URL 与 Model。
- **三层 AI 分析能力**：
  1. **单条快讯简评（`AiBrief`）**：核心与影响、后续催化、`▲ A股潜在利好`（红卡片）、`▼ A股潜在利空/承压`（绿卡片）。
  2. **脉络深度综述（`StorylineAiReport`）**：阶段综述、最新进展、后续关注、事件影响、A股利好方向与标的、A股利空/承压方向与标的。
  3. **每日盘前/盘后复盘（`DailyReviewReport`）**：按北京时间 14:30 自动默认切换「盘前策略 / 盘后复盘」，支持针对「龙头 / 收藏 / 全市场」输出一句话定调、核心驱动、重点标的/线索跟踪、A股应对与风险提示。

## 4. 版本演进记录

| 版本 | versionCode | 核心变更 |
| :--- | :---: | :--- |
| `v2.2.0` | 15 | 全面重构为 Google Material 3 / Material You 界面与 Pixel 风格设置页 |
| `v2.2.1` | 16 | AI 配置改为预设下拉框（DeepSeek / Kimi / GPT）+ 可折叠高级微调 |
| `v2.3.0` | 17 | 底部 3 导航（快讯/脉络/龙头）、收藏移至右上角、新增本地市场分类与单龙头秒切 |
| `v2.3.1` | 18 | 脉络「AI 深度综述」升级为 5 段式机构研判 + A 股标的红绿利好利空判断 |
| `v2.3.2` | 19 | 单条快讯 AI 简评与分享卡片同步升级为 4 段式 A 股标的映射 |
| `v2.4.0` | 19 | 消除 `LazyColumn` 滑动卡顿、启用 R8 正式签名构建（1.61 MB）、新增跨品牌安卓保活 |
| `v2.4.1` | 20 | 接入 `scustarbest-ally/TickWire` GitHub Releases 应用内一键检查更新 |
| `v2.4.2` | 21 | 新增 7 天 AI 解读本地持久化缓存（不重复扣 Token）与龙头/收藏/全市场一键每日盘前盘后复盘 |
| `v2.4.3` | 22 | 设置页新增信源健康体检（国内/海外/自定义 RSS 并发连通性与延迟检测）；重构 4×2 桌面微件（深浅色适配、全球交易时段徽标、要闻/全部秒切、即时刷新反馈与高度自适应） |

## 5. 自动构建与发版流程

- **GitHub 仓库**：`https://github.com/scustarbest-ally/TickWire`
- **工作流文件**：`.github/workflows/release-apk.yml`
- **GitHub Secrets（已配置）**：`TICKWIRE_KEYSTORE_BASE64`、`TICKWIRE_STORE_PASS`、`TICKWIRE_KEY_PASS`
- **每次发版标准步骤**：
  1. 在 `app/build.gradle.kts` 中将 `versionCode` +1 并更新 `versionName`。
  2. 提交并推送到 `main` 分支。
  3. 打同名标签并推送（`git tag vX.Y.Z && git push origin vX.Y.Z`），GitHub Actions 自动编译、校验 v2/v3 签名并发布到 Releases。

## 6. 后续优先演进方向（Backlog）

- **配置一键备份与迁移**：支持将自选龙头、自定义脉络与 RSS 导出/导入为 JSON 文件（不含 API Key），换机一键恢复。
- **提醒精细化**：为高危关键词与核心持仓龙头增加分级强提醒，优化夜间静默时段自定义。
