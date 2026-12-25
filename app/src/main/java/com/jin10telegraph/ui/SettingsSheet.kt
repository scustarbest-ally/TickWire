package com.jin10telegraph.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jin10telegraph.data.AiProviderPreset
import com.jin10telegraph.data.AppSettings
import com.jin10telegraph.data.AppUpdater
import com.jin10telegraph.data.MultiSourceAggregator
import com.jin10telegraph.data.NewsBus
import com.jin10telegraph.data.SettingsStore
import com.jin10telegraph.data.SourceHealthResult
import com.jin10telegraph.data.SourceHealthStatus
import com.jin10telegraph.data.UpdateCheckResult
import com.jin10telegraph.notify.NotificationHelper
import com.jin10telegraph.service.NewsMonitorService
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    store: SettingsStore,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pushLogs by NewsBus.pushLogs.collectAsState()

    var group1Name by remember(settings.group1Name) { mutableStateOf(settings.group1Name) }
    var group1Kw by remember(settings.group1Keywords) { mutableStateOf(settings.group1Keywords) }

    var customRssName by remember(settings.customRssName) { mutableStateOf(settings.customRssName) }
    var customRssUrl by remember(settings.customRssUrl) { mutableStateOf(settings.customRssUrl) }

    var includeKw by remember(settings.includeKeywords) { mutableStateOf(settings.includeKeywords) }
    var excludeKw by remember(settings.excludeKeywords) { mutableStateOf(settings.excludeKeywords) }
    var apiUrl by remember(settings.apiUrl) { mutableStateOf(settings.apiUrl) }
    var appId by remember(settings.appIdHeader) { mutableStateOf(settings.appIdHeader) }

    var selectedProvider by remember(settings.aiBaseUrl) {
        mutableStateOf(AiProviderPreset.detectFromUrl(settings.aiBaseUrl))
    }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var showAdvancedAi by remember { mutableStateOf(false) }
    var aiBaseUrl by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
    var aiModel by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var aiApiKey by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }
    var showLogs by remember { mutableStateOf(false) }
    val healthResults by MultiSourceAggregator.healthResults.collectAsState()
    var checkingHealth by remember { mutableStateOf(false) }
    val currentVersion = remember { AppUpdater.getCurrentVersionName(context) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }

    val notifAllowed = remember { NotificationHelper.areNotificationsEnabled(context) }
    val batteryIgnored = remember { isIgnoringBatteryOptimizations(context) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "TickWire 设置",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // 1. 全品牌安卓息屏保活与锁屏叠放自检卡片
            val oemProfile = remember { OemKeepAliveHelper.currentProfile() }
            SettingsSectionCard(
                title = "息屏保活与锁屏叠放检查",
                subtitle = "当前识别机型：${oemProfile.brandLabel}"
            ) {
                Text(
                    text = "系统通知：${if (notifAllowed) "已开启" else "未开启"}   ·   电池无限制：${if (batteryIgnored) "已放行" else "未放行（息屏易被杀）"}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (notifAllowed && batteryIgnored) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                )
                Text(
                    text = oemProfile.guideText,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { OemKeepAliveHelper.openAutoStartSettings(context) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(oemProfile.buttonLabel, fontSize = 13.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { openNotificationSettings(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("锁屏/横幅权限", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = { requestBatteryOptimizationExemption(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("电池优化白名单", fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showLogs = !showLogs }) {
                        Text(if (showLogs) "收起推送诊断日志 (${pushLogs.size})" else "查看推送诊断日志 (${pushLogs.size})", fontSize = 12.sp)
                    }
                    if (showLogs && pushLogs.isNotEmpty()) {
                        TextButton(onClick = { NewsBus.clearPushLogs() }) {
                            Text("清空", fontSize = 12.sp)
                        }
                    }
                }
                if (showLogs) {
                    if (pushLogs.isEmpty()) {
                        Text(
                            "暂无后台推送评估记录（收到新快讯后将在此显示已推送或被拦截原因）",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            pushLogs.take(20).forEach { line ->
                                Text(
                                    text = line,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 2. 权威多信源选择
            SettingsSectionCard(
                title = "权威资讯信源",
                subtitle = "国内信源优先秒级回传，海外 RSS 超时自动跳过不卡顿"
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = settings.srcJin10,
                        onClick = { scope.launch { store.update { it.copy(srcJin10 = !it.srcJin10) } } },
                        label = { Text("金十数据") }
                    )
                    FilterChip(
                        selected = settings.srcWallstreetCn,
                        onClick = { scope.launch { store.update { it.copy(srcWallstreetCn = !it.srcWallstreetCn) } } },
                        label = { Text("华尔街见闻") }
                    )
                    FilterChip(
                        selected = settings.srcCls,
                        onClick = { scope.launch { store.update { it.copy(srcCls = !it.srcCls) } } },
                        label = { Text("财联社") }
                    )
                    FilterChip(
                        selected = settings.srcBloomberg,
                        onClick = { scope.launch { store.update { it.copy(srcBloomberg = !it.srcBloomberg) } } },
                        label = { Text("Bloomberg") }
                    )
                    FilterChip(
                        selected = settings.srcWsj,
                        onClick = { scope.launch { store.update { it.copy(srcWsj = !it.srcWsj) } } },
                        label = { Text("WSJ 华尔街日报") }
                    )
                    FilterChip(
                        selected = settings.srcFt,
                        onClick = { scope.launch { store.update { it.copy(srcFt = !it.srcFt) } } },
                        label = { Text("FT 金融时报") }
                    )
                    FilterChip(
                        selected = settings.srcFed,
                        onClick = { scope.launch { store.update { it.copy(srcFed = !it.srcFed) } } },
                        label = { Text("美联储 Fed") }
                    )
                    FilterChip(
                        selected = settings.srcEcb,
                        onClick = { scope.launch { store.update { it.copy(srcEcb = !it.srcEcb) } } },
                        label = { Text("欧央行 ECB") }
                    )
                    FilterChip(
                        selected = settings.srcHkma,
                        onClick = { scope.launch { store.update { it.copy(srcHkma = !it.srcHkma) } } },
                        label = { Text("香港金管局") }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                checkingHealth = true
                                val currentSettings = settings.copy(
                                    apiUrl = apiUrl,
                                    appIdHeader = appId,
                                    customRssName = customRssName,
                                    customRssUrl = customRssUrl
                                )
                                MultiSourceAggregator.checkSourcesHealth(currentSettings, includeDisabled = false)
                                checkingHealth = false
                            }
                        },
                        enabled = !checkingHealth,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (checkingHealth) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("体检中…", fontSize = 12.5.sp)
                        } else {
                            Text("信源健康体检", fontSize = 12.5.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                checkingHealth = true
                                val currentSettings = settings.copy(
                                    apiUrl = apiUrl,
                                    appIdHeader = appId,
                                    customRssName = customRssName,
                                    customRssUrl = customRssUrl
                                )
                                MultiSourceAggregator.checkSourcesHealth(currentSettings, includeDisabled = true)
                                checkingHealth = false
                            }
                        },
                        enabled = !checkingHealth,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("全量检测", fontSize = 12.5.sp)
                    }
                }

                if (healthResults.isNotEmpty()) {
                    SourceHealthResultPanel(results = healthResults)
                }
            }

            // 3. 大模型配置（下拉选择 DeepSeek / Kimi / GPT，填入 API Key 即用）
            SettingsSectionCard(
                title = "AI 大模型配置",
                subtitle = "下拉选择模型厂商，填入对应 API Key 保存后即可使用 AI 解读与综述"
            ) {
                ExposedDropdownMenuBox(
                    expanded = providerMenuExpanded,
                    onExpandedChange = { providerMenuExpanded = !providerMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedProvider.label}（${aiModel.ifBlank { selectedProvider.defaultModel }}）",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("大模型服务商") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerMenuExpanded)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                    )
                    ExposedDropdownMenu(
                        expanded = providerMenuExpanded,
                        onDismissRequest = { providerMenuExpanded = false }
                    ) {
                        AiProviderPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = preset.label,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "默认模型：${preset.subtitle}",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedProvider = preset
                                    aiBaseUrl = preset.baseUrl
                                    aiModel = preset.defaultModel
                                    providerMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = aiApiKey,
                    onValueChange = { aiApiKey = it },
                    label = { Text("${selectedProvider.label} API Key") },
                    placeholder = { Text("粘贴你的 API Key，留空时盘前简报自动退化为本地精选") },
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                TextButton(
                    onClick = { showAdvancedAi = !showAdvancedAi },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = if (showAdvancedAi) "收起高级模型/接口微调" else "高级：自定义接口地址或模型名",
                        fontSize = 12.sp
                    )
                }

                if (showAdvancedAi) {
                    OutlinedTextField(
                        value = aiBaseUrl,
                        onValueChange = { aiBaseUrl = it },
                        label = { Text("接口地址（兼容 OpenAI Chat Completions）") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = aiModel,
                        onValueChange = { aiModel = it },
                        label = { Text("模型名称（如 deepseek-chat / moonshot-v1-8k / gpt-4o-mini）") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }

            // 4. 推送策略与轮询频率
            SettingsSectionCard(title = "推送与轮询策略") {
                SettingSwitchRow(
                    title = "开启后台实时推送",
                    subtitle = "息屏后台拉取、锁屏叠放速览，打开 App 自动静默防轰炸",
                    checked = settings.pushEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            store.update { it.copy(pushEnabled = enabled) }
                            if (enabled) NewsMonitorService.start(context)
                            else NewsMonitorService.stop(context)
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "仅推送标红要闻",
                    subtitle = "仅推标红要闻与命中关键词快讯；测试息屏推送时可先关闭",
                    checked = settings.pushImportantOnly,
                    onCheckedChange = { v -> scope.launch { store.update { it.copy(pushImportantOnly = v) } } }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "息屏来要闻时自动亮屏（3秒）",
                    subtitle = "收到新推送时短暂亮屏，抬眼即可扫读锁屏叠放消息",
                    checked = settings.wakeScreenOnAlert,
                    onCheckedChange = { v -> scope.launch { store.update { it.copy(wakeScreenOnAlert = v) } } }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "盘前定时简报推送",
                    subtitle = "交易日 09:00（A股盘前）与 21:00（美股盘前）自动推送主线速览",
                    checked = settings.preMarketBriefEnabled,
                    onCheckedChange = { v -> scope.launch { store.update { it.copy(preMarketBriefEnabled = v) } } }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "周末休市自动降频省电",
                    subtitle = "周六 06:00 至周一 08:30 自动降为 5 分钟轮询一次",
                    checked = settings.weekendThrottleEnabled,
                    onCheckedChange = { v -> scope.launch { store.update { it.copy(weekendThrottleEnabled = v) } } }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                SettingSwitchRow(
                    title = "夜间静默（23:00 - 07:00）",
                    subtitle = "静默期间暂停普通/要闻推送，关键词白名单可穿透",
                    checked = settings.quietHoursEnabled,
                    onCheckedChange = { v -> scope.launch { store.update { it.copy(quietHoursEnabled = v) } } }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("交易日轮询间隔", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "5秒/10秒准实时（较费电），日常盯盘推荐 15秒 或 30秒",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(5, 10, 15, 30, 60).forEach { sec ->
                            FilterChip(
                                selected = settings.pollIntervalSeconds == sec,
                                onClick = {
                                    scope.launch {
                                        store.update { it.copy(pollIntervalSeconds = sec) }
                                        NewsMonitorService.resetPollTimer(context)
                                    }
                                },
                                label = { Text("${sec}秒") }
                            )
                        }
                    }
                }
            }

            // 5. 阅读与外观
            SettingsSectionCard(title = "阅读与外观") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("阅读字号", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "紧凑", 1 to "标准", 2 to "大字").forEach { (lvl, label) ->
                            FilterChip(
                                selected = settings.fontSizeLevel == lvl,
                                onClick = { scope.launch { store.update { it.copy(fontSizeLevel = lvl) } } },
                                label = { Text(label) }
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("外观主题", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "跟随系统", 1 to "浅色模式", 2 to "深色模式").forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { scope.launch { store.update { it.copy(themeMode = mode) } } },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // 6. 龙头盯盘与关键词过滤
            SettingsSectionCard(
                title = "龙头盯盘与关键词过滤",
                subtitle = "底部「龙头」标签按此列表筛选并支持单标的秒切，命中同步正文高亮"
            ) {
                OutlinedTextField(
                    value = group1Name,
                    onValueChange = { group1Name = it },
                    label = { Text("盯盘标签名称（默认：龙头）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = group1Kw,
                    onValueChange = { group1Kw = it },
                    label = { Text("关注标的列表（逗号分隔）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                OutlinedTextField(
                    value = includeKw,
                    onValueChange = { includeKw = it },
                    label = { Text("关键词强提醒（命中必推 + 正文高亮）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                OutlinedTextField(
                    value = excludeKw,
                    onValueChange = { excludeKw = it },
                    label = { Text("屏蔽词黑名单（流和推送均过滤）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }

            // 7. 进阶：自定义 RSS 与金十接口配置
            SettingsSectionCard(title = "自定义 RSS 与金十接口") {
                OutlinedTextField(
                    value = customRssName,
                    onValueChange = { customRssName = it },
                    label = { Text("自定义信源简称") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = customRssUrl,
                    onValueChange = { customRssUrl = it },
                    label = { Text("自定义 RSS URL（留空不启用）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it },
                    label = { Text("金十快讯接口地址") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it },
                    label = { Text("请求头 x-app-id") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // 8. 关于与 GitHub Releases 版本更新
            SettingsSectionCard(
                title = "关于与版本更新",
                subtitle = "当前版本：v$currentVersion（正式签名版） · 仓库：${AppUpdater.REPO_SLUG}"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                checkingUpdate = true
                                updateError = null
                                val res = AppUpdater.checkLatestRelease(context)
                                res.onSuccess { updateResult = it }
                                    .onFailure { updateError = it.message ?: "检查更新失败" }
                                checkingUpdate = false
                            }
                        },
                        enabled = !checkingUpdate,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (checkingUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("检查中…", fontSize = 12.5.sp)
                        } else {
                            Text("检查更新", fontSize = 12.5.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("GitHub 发布页 ↗", fontSize = 12.5.sp)
                    }
                }

                if (updateError != null) {
                    Text(
                        text = updateError!!,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                updateResult?.let { info ->
                    if (info.hasUpdate) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "发现新版本 v${info.latestVersion}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (info.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = info.releaseNotes.take(260),
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Button(
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "无法打开下载链接", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("下载新版 v${info.latestVersion} APK", fontSize = 12.5.sp)
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "当前已是最新版本（v${info.currentVersion}）",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                Text(
                    text = "注：所有资讯聚合与 AI 研判仅供个人参考，不构成任何投资建议。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { NotificationHelper.sendTestStackNotifications(context) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("测试叠放", fontSize = 12.5.sp)
                }
                FilledTonalButton(
                    onClick = { NewsMonitorService.triggerTestBrief(context) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("测试简报", fontSize = 12.5.sp)
                }
                Button(
                    onClick = {
                        scope.launch {
                            store.update {
                                it.copy(
                                    group1Name = group1Name,
                                    group1Keywords = group1Kw,
                                    customRssName = customRssName,
                                    customRssUrl = customRssUrl,
                                    includeKeywords = includeKw,
                                    excludeKeywords = excludeKw,
                                    apiUrl = apiUrl,
                                    appIdHeader = appId,
                                    aiBaseUrl = aiBaseUrl,
                                    aiModel = aiModel,
                                    aiApiKey = aiApiKey
                                )
                            }
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

private fun openHuaweiAppLaunchSettings(context: Context) {
    val candidates = listOf(
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
    )
    for (cn in candidates) {
        try {
            val intent = Intent().apply {
                component = cn
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }
    try {
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(appDetails)
        Toast.makeText(context, "请进入「应用启动管理」关闭自动管理并全选允许", Toast.LENGTH_LONG).show()
    } catch (_: Exception) {
        Toast.makeText(context, "请手动打开：设置 → 应用和服务 → 应用启动管理 → TickWire", Toast.LENGTH_LONG).show()
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    return try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Exception) {
        false
    }
}

private fun requestBatteryOptimizationExemption(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(context, "请在手机系统设置 → 电池中将 TickWire 设为不限制", Toast.LENGTH_LONG).show()
        }
    }
}

private fun openNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "请在系统设置 → 通知管理中开启 TickWire 横幅与锁屏通知", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SourceHealthResultPanel(results: List<SourceHealthResult>) {
    val okCount = results.count { it.status == SourceHealthStatus.OK }
    val slowCount = results.count { it.status == SourceHealthStatus.SLOW }
    val failCount = results.count { it.status == SourceHealthStatus.FAILED || it.status == SourceHealthStatus.TIMEOUT }
    val checkedAt = results.firstOrNull()?.checkedAt.orEmpty()
    val hasOverseasIssue = results.any {
        it.region == "海外" && (it.status == SourceHealthStatus.FAILED || it.status == SourceHealthStatus.TIMEOUT)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "正常 $okCount · 偏慢 $slowCount · 异常 $failCount",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (checkedAt.isNotBlank()) {
                    Text(
                        text = "检测于 $checkedAt",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            results.forEach { item ->
                val dotColor = when (item.status) {
                    SourceHealthStatus.OK -> Color(0xFF16A34A)
                    SourceHealthStatus.SLOW -> Color(0xFFD97706)
                    SourceHealthStatus.TIMEOUT, SourceHealthStatus.FAILED -> Color(0xFFDC2626)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = item.name,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val tag = if (item.enabled) item.region else "${item.region}·未启用"
                        Text(
                            text = tag,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${item.latencyMs}ms",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = item.detail,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = dotColor
                        )
                    }
                }
            }

            if (hasOverseasIssue) {
                Text(
                    text = "提示：海外信源受当前网络影响可能超时，日常拉取时会自动跳过，不拖慢国内快讯。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
