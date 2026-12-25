package com.jin10telegraph.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jin10telegraph.data.AiBriefService
import com.jin10telegraph.data.AppSettings
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.MarketSessionHelper
import com.jin10telegraph.data.StoryStatus
import com.jin10telegraph.data.Storyline
import com.jin10telegraph.data.StorylineAiReport
import com.jin10telegraph.data.StorylineEngine
import kotlinx.coroutines.launch

@Composable
fun StorylinesTabView(
    allItems: List<FlashItem>,
    settings: AppSettings,
    nowMs: Long,
    onOpenStoryline: (Storyline) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var trackQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("全部") }

    var aiOverview by remember { mutableStateOf<String?>(null) }
    var aiOverviewLoading by remember { mutableStateOf(false) }

    val allStorylines = remember(allItems, settings.group1Keywords, nowMs / 60_000L) {
        StorylineEngine.buildAutoStorylines(allItems, settings.group1KeywordList, nowMs)
    }

    val categories = listOf("全部", "央行/宏观", "美股/科技", "A股/港股", "大宗/汇率", "自选")
    val visibleStorylines = remember(allStorylines, selectedCategory) {
        if (selectedCategory == "全部") allStorylines
        else allStorylines.filter { it.category == selectedCategory }
    }

    val quickChips = remember(settings.group1Keywords) {
        (listOf("美联储", "中国央行", "英伟达", "黄金", "原油", "关税", "港股") + settings.group1KeywordList.take(4))
            .distinct()
    }

    fun triggerTrack(keyword: String) {
        val q = keyword.trim()
        if (q.isBlank()) return
        val custom = StorylineEngine.buildCustomStoryline(q, allItems, nowMs)
        if (custom != null) {
            onOpenStoryline(custom)
        } else {
            Toast.makeText(context, "近 48 小时快讯中暂无「$q」相关进展", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Google Material 3 风格自定义标的 / 主题脉络研究卡片
        item(key = "track_bar") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Timeline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "自定义标的 / 主题脉络研究",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (settings.aiApiKey.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.clickable(enabled = !aiOverviewLoading) {
                                    scope.launch {
                                        aiOverviewLoading = true
                                        val res = AiBriefService.summarizeMarket(allItems, settings)
                                        res.onSuccess { aiOverview = it }
                                            .onFailure { Toast.makeText(context, it.message ?: "提炼失败", Toast.LENGTH_SHORT).show() }
                                        aiOverviewLoading = false
                                    }
                                }
                            ) {
                                Text(
                                    text = if (aiOverviewLoading) "提炼中…" else "AI 主线速览",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = trackQuery,
                            onValueChange = { trackQuery = it },
                            placeholder = {
                                Text(
                                    "输入标的或主题，如 英伟达 / 美联储 / 原油…",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(28.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { triggerTrack(trackQuery) },
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text("追踪", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        quickChips.forEach { chip ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.clickable {
                                    trackQuery = chip
                                    triggerTrack(chip)
                                }
                            ) {
                                Text(
                                    text = chip,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (aiOverview != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    "今日核心主线速览",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    aiOverview!!,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Material 3 色调分类胶囊
        item(key = "cat_filter") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                categories.forEach { cat ->
                    val selected = selectedCategory == cat
                    val count = if (cat == "全部") allStorylines.size else allStorylines.count { it.category == cat }
                    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest
                    val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = bg,
                        modifier = Modifier.clickable { selectedCategory = cat }
                    ) {
                        Text(
                            text = if (count > 0) "$cat ($count)" else cat,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 3. 事件脉络卡片列表
        if (visibleStorylines.isEmpty()) {
            item(key = "empty_story") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "该分类近 48 小时暂无成规模事件脉络，可切换分类或上方输入任意主题追踪",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(items = visibleStorylines, key = { it.id }) { story ->
                StorylineCard(
                    storyline = story,
                    nowMs = nowMs,
                    onClick = { onOpenStoryline(story) },
                    onTapEntity = { entity -> triggerTrack(entity) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorylineCard(
    storyline: Storyline,
    nowMs: Long,
    onClick: () -> Unit,
    onTapEntity: (String) -> Unit
) {
    val rel = remember(storyline.latestTimestampMs, nowMs) {
        MarketSessionHelper.computeRelativeTime(storyline.latestTimestampMs, nowMs)
    }

    val statusContainer = when (storyline.status) {
        StoryStatus.HEATING -> MaterialTheme.colorScheme.errorContainer
        StoryStatus.ACTIVE -> MaterialTheme.colorScheme.tertiaryContainer
        StoryStatus.SETTLED -> MaterialTheme.colorScheme.surfaceContainer
    }
    val statusContent = when (storyline.status) {
        StoryStatus.HEATING -> MaterialTheme.colorScheme.onErrorContainer
        StoryStatus.ACTIVE -> MaterialTheme.colorScheme.onTertiaryContainer
        StoryStatus.SETTLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val barColor = when (storyline.status) {
        StoryStatus.HEATING -> MaterialTheme.colorScheme.error
        StoryStatus.ACTIVE -> MaterialTheme.colorScheme.tertiary
        StoryStatus.SETTLED -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        color = barColor,
                        topLeft = Offset.Zero,
                        size = Size(4.dp.toPx(), size.height)
                    )
                }
                .padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StoryTonalPill(storyline.status.label, statusContainer, statusContent)
                        StoryTonalPill(
                            storyline.themeTag,
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (storyline.sourceCount >= 2) {
                            StoryTonalPill(
                                "${storyline.sourceCount}源印证",
                                MaterialTheme.colorScheme.tertiaryContainer,
                                MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                    Text(
                        text = "${storyline.count} 条" + (rel.label?.let { " · $it" } ?: ""),
                        fontSize = 11.5.sp,
                        color = if (rel.isFresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (rel.isFresh) FontWeight.SemiBold else FontWeight.Normal
                    )
                }

                Text(
                    text = storyline.title,
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (storyline.count >= 2 && storyline.originSummary != storyline.latestSummary) {
                            Text(
                                text = "起点：${storyline.originSummary}",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "最新：${storyline.latestSummary}",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (storyline.mentionedEntities.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        storyline.mentionedEntities.take(4).forEach { ent ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.clickable { onTapEntity(ent) }
                            ) {
                                Text(
                                    text = ent,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = storyline.sourcesLabel,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "演化时间轴 →",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StorylineDetailSheet(
    storyline: Storyline,
    settings: AppSettings,
    onOpenFlash: (FlashItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ascending by remember(storyline.id) { mutableStateOf(false) }
    val cacheKey = "${storyline.id}_${storyline.count}_${storyline.latestTimestampMs}"
    var aiReport by remember(cacheKey) { mutableStateOf(AiBriefService.getCachedStorylineReport(cacheKey)) }
    var aiLoading by remember(cacheKey) { mutableStateOf(false) }
    var aiError by remember(cacheKey) { mutableStateOf<String?>(null) }

    val orderedItems = remember(storyline.items, ascending) {
        if (ascending) storyline.items.reversed() else storyline.items
    }
    val oldestId = remember(storyline.items) { storyline.items.lastOrNull()?.id }

    val statusContainer = when (storyline.status) {
        StoryStatus.HEATING -> MaterialTheme.colorScheme.errorContainer
        StoryStatus.ACTIVE -> MaterialTheme.colorScheme.tertiaryContainer
        StoryStatus.SETTLED -> MaterialTheme.colorScheme.surfaceContainer
    }
    val statusContent = when (storyline.status) {
        StoryStatus.HEATING -> MaterialTheme.colorScheme.onErrorContainer
        StoryStatus.ACTIVE -> MaterialTheme.colorScheme.onTertiaryContainer
        StoryStatus.SETTLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StoryTonalPill(storyline.status.label, statusContainer, statusContent)
                    StoryTonalPill(
                        storyline.themeTag,
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (storyline.sourceCount >= 2) {
                        StoryTonalPill(
                            "${storyline.sourceCount}源印证",
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                Text(
                    text = "共 ${storyline.count} 条进展",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = storyline.title,
                fontSize = 18.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (storyline.count >= 2) {
                        Text(
                            text = "起点脉络：${storyline.originSummary}",
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "最新进展：${storyline.latestSummary}",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (storyline.mentionedEntities.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            storyline.mentionedEntities.forEach { ent ->
                                StoryTonalPill(
                                    ent,
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { ascending = !ascending },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (ascending) "时间正序 ↑" else "最新优先 ↓", fontSize = 12.5.sp)
                }
                Button(
                    onClick = {
                        scope.launch {
                            aiLoading = true
                            aiError = null
                            val res = AiBriefService.summarizeStoryline(storyline, settings)
                            res.onSuccess { aiReport = it }
                                .onFailure { aiError = it.message ?: "生成失败" }
                            aiLoading = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("AI 深度综述", fontSize = 12.5.sp)
                }
            }

            // 结构化 AI 深度综述卡片（1.阶段综述 2.最新进展 3.后续关注 4.事件影响 + A股利好/利空研判）
            if (aiLoading || aiReport != null || aiError != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            aiLoading -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "正在生成五维深度综述与 A股标的利好/利空研判…",
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            aiError != null -> {
                                Text(aiError!!, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                            }
                            aiReport != null -> {
                                val report = aiReport!!
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "AI 深度综述与 A股映射",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("tickwire_report", report.toPlainText(storyline.title)))
                                            Toast.makeText(context, "已复制 AI 深度综述", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.ContentCopy,
                                                contentDescription = "复制综述",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text("复制", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }

                                SelectionContainer {
                                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                        ReportSectionBlock("1. 阶段综述", report.stageOverview)
                                        ReportSectionBlock("2. 最新进展", report.latestProgress)
                                        ReportSectionBlock("3. 后续关注", report.watchNext)
                                        ReportSectionBlock("4. 事件影响", report.marketImpact)

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                                        Text(
                                            text = "5. A股相关标的利好 / 利空判断",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )

                                        // A股习惯：红涨（利好）/ 绿跌（利空）
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = "▲ 潜在利好（受益方向与标的）",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                Text(
                                                    text = report.aShareBullish,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 19.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = "▼ 潜在利空 / 承压方向",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.tertiary
                                                )
                                                Text(
                                                    text = report.aShareBearish,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 19.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }

                                        Text(
                                            text = "注：以上研判由大模型基于近 48 小时快讯自动生成，仅供参考，不构成投资建议。",
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "演化时间线（点击任意节点阅读全文）",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            orderedItems.forEach { node ->
                val isOrigin = node.id == oldestId
                val cleanBody = remember(node.id) { StorylineEngine.cleanWireText(node.fullText) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenFlash(node) }
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(18.dp)
                            .fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .size(if (isOrigin) 9.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isOrigin -> MaterialTheme.colorScheme.primary
                                        node.isImportant -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.secondary
                                    }
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .weight(1f)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StoryTonalPill(
                                text = if (isOrigin) "起点" else "进展",
                                containerColor = if (isOrigin) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (isOrigin) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${node.dateHeader.takeLast(5)} ${node.displayTime.take(5)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StoryTonalPill(
                                node.source,
                                MaterialTheme.colorScheme.surfaceContainer,
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (node.corroboratedCount > 0) {
                                StoryTonalPill(
                                    "+${node.corroboratedCount}源",
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                        Text(
                            text = cleanBody,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = if (node.isImportant) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ReportSectionBlock(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun StoryTonalPill(text: String, containerColor: Color, contentColor: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}
