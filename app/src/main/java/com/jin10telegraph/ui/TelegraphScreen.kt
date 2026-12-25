package com.jin10telegraph.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jin10telegraph.data.AiBrief
import com.jin10telegraph.data.AiBriefService
import com.jin10telegraph.data.AppSettings
import com.jin10telegraph.data.FlashFilter
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.Jin10Repository
import com.jin10telegraph.data.MarketCategoryClassifier
import com.jin10telegraph.data.MarketSessionHelper
import com.jin10telegraph.data.MarketSessionInfo
import com.jin10telegraph.data.MarketState
import com.jin10telegraph.data.MultiSourceAggregator
import com.jin10telegraph.data.NewsBus
import com.jin10telegraph.data.SettingsStore
import com.jin10telegraph.data.Storyline
import com.jin10telegraph.service.NewsMonitorService
import com.jin10telegraph.ui.theme.BookmarkGold
import com.jin10telegraph.ui.theme.MarketAmber
import com.jin10telegraph.widget.TickWireWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegraphScreen(
    settings: AppSettings,
    store: SettingsStore,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allItems by NewsBus.items.collectAsState()
    val bookmarks by NewsBus.bookmarks.collectAsState()
    val lastReadId by NewsBus.lastReadId.collectAsState()
    val serviceRunning by NewsBus.serviceRunning.collectAsState()
    val lastSync by NewsBus.lastSyncText.collectAsState()
    val selectedFlash by NewsBus.selectedFlash.collectAsState()

    val listState = rememberLazyListState()
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    // 规范化当前主视图：仅保留 0=快讯, 4=脉络, 1=龙头（兼容旧版 DataStore 中 2/3 值自动回落到 0）
    val currentTab = when (settings.activeTab) {
        0, 1, 4 -> settings.activeTab
        else -> 0
    }

    var selectedFlashFilter by remember { mutableStateOf(FlashFilter.ALL) }
    var selectedLeaderKw by remember { mutableStateOf<String?>(null) }
    var showBookmarksSheet by remember { mutableStateOf(false) }

    var isRefreshing by remember { mutableStateOf(false) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val globalSessions = remember(nowMs) { MarketSessionHelper.getGlobalSessions(nowMs) }
    var searchQuery by remember { mutableStateOf("") }

    var selectedStoryline by remember { mutableStateOf<Storyline?>(null) }
    var showSummarySheet by remember { mutableStateOf(false) }
    var summaryLoading by remember { mutableStateOf(false) }
    var summaryText by remember { mutableStateOf<String?>(null) }
    var summaryError by remember { mutableStateOf<String?>(null) }

    val expandedBriefs = remember { mutableStateMapOf<String, Boolean>() }
    val loadingBriefs = remember { mutableStateMapOf<String, Boolean>() }
    val briefResults = remember { mutableStateMapOf<String, AiBrief>() }
    val briefErrors = remember { mutableStateMapOf<String, String>() }

    val bookmarkIdSet = remember(bookmarks) { bookmarks.map { it.id }.toSet() }

    fun refreshNow(manual: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            isRefreshing = true
            errorMsg = null
            NewsBus.setLastSyncText("同步中…")
            var gotFirstBatch = false
            val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            try {
                val res = MultiSourceAggregator.fetchAllEnabled(
                    settings = settings,
                    onBatchReady = { partial ->
                        NewsBus.mergeNewItems(context, partial)
                        if (!gotFirstBatch) {
                            gotFirstBatch = true
                            val nowStr = fmt.format(Date())
                            NewsBus.setLastSyncText(nowStr)
                            scope.launch(Dispatchers.Main) {
                                isRefreshing = false
                            }
                        }
                    }
                )
                res.onSuccess { list ->
                    NewsBus.mergeNewItems(context, list)
                    NewsBus.setLastSyncText(fmt.format(Date()))
                    TickWireWidgetProvider.updateAllWidgets(context)
                    if (manual) {
                        NewsMonitorService.resetPollTimer(context)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "已同步最新快讯", Toast.LENGTH_SHORT).show()
                        }
                    }
                }.onFailure { err ->
                    if (!gotFirstBatch) {
                        errorMsg = "拉取失败: ${err.message ?: "请检查网络或接口配置"}"
                        NewsBus.setLastSyncText("同步失败")
                        if (manual) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "同步超时，请检查网络", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    fun loadOlder() {
        val oldestTime = allItems.lastOrNull()?.rawTime ?: return
        scope.launch {
            isLoadingMore = true
            val res = Jin10Repository.fetchFlashList(
                apiUrl = settings.apiUrl,
                appIdHeader = settings.appIdHeader,
                maxTime = oldestTime
            )
            res.onSuccess { list ->
                NewsBus.mergeNewItems(context, list, appendOlder = true)
            }.onFailure { err ->
                Toast.makeText(context, "加载更早快讯失败: ${err.message}", Toast.LENGTH_SHORT).show()
            }
            isLoadingMore = false
        }
    }

    fun triggerMarketSummary() {
        showSummarySheet = true
        summaryLoading = true
        summaryError = null
        scope.launch {
            val res = AiBriefService.summarizeMarket(allItems, settings)
            res.onSuccess { text ->
                summaryText = text
            }.onFailure { err ->
                summaryError = err.message ?: "汇总生成失败"
            }
            summaryLoading = false
        }
    }

    fun requestAiBrief(item: FlashItem) {
        val cached = briefResults[item.id] ?: AiBriefService.getCached(item.id)
        if (cached != null) {
            briefResults[item.id] = cached
            return
        }
        if (settings.aiApiKey.isBlank()) {
            briefErrors[item.id] = "尚未配置 AI API Key，请点击右上角设置选择大模型并填写 Key。"
            return
        }
        scope.launch {
            loadingBriefs[item.id] = true
            briefErrors.remove(item.id)
            val res = AiBriefService.analyze(item, settings)
            res.onSuccess { brief -> briefResults[item.id] = brief }
                .onFailure { err -> briefErrors[item.id] = err.message ?: "简评生成失败" }
            loadingBriefs[item.id] = false
        }
    }

    fun toggleAiBrief(item: FlashItem) {
        val currentlyOpen = expandedBriefs[item.id] == true
        if (currentlyOpen) {
            expandedBriefs[item.id] = false
            return
        }
        expandedBriefs[item.id] = true
        requestAiBrief(item)
    }

    LaunchedEffect(Unit) {
        refreshNow()
    }

    val excludeList = settings.excludeKeywordList
    val group1Kws = settings.group1KeywordList
    val highlightKws = settings.allHighlightKeywords

    val visibleItems = remember(
        allItems,
        currentTab,
        selectedFlashFilter,
        selectedLeaderKw,
        settings.onlyImportantUi,
        searchQuery,
        excludeList,
        group1Kws
    ) {
        allItems.filter { item ->
            val passExclude = excludeList.none { kw -> item.fullText.contains(kw, ignoreCase = true) }
            val passSearch = searchQuery.isBlank() || item.fullText.contains(searchQuery.trim(), ignoreCase = true)
            val passTab = when (currentTab) {
                0 -> MarketCategoryClassifier.matches(item, selectedFlashFilter)
                1 -> {
                    val passImportant = !settings.onlyImportantUi || item.isImportant
                    val passLeader = when {
                        !selectedLeaderKw.isNullOrBlank() -> item.fullText.contains(selectedLeaderKw!!, ignoreCase = true)
                        group1Kws.isEmpty() -> true
                        else -> group1Kws.any { kw -> item.fullText.contains(kw, ignoreCase = true) }
                    }
                    passImportant && passLeader
                }
                else -> true
            }
            passExclude && passSearch && passTab
        }
    }

    var displayLimit by remember(currentTab, selectedFlashFilter, selectedLeaderKw, settings.onlyImportantUi, searchQuery) {
        mutableStateOf(80)
    }
    val displayedItems = remember(visibleItems, displayLimit) {
        if (visibleItems.size > displayLimit) visibleItems.take(displayLimit) else visibleItems
    }

    val unreadDividerIndex = remember(displayedItems, lastReadId, currentTab, selectedFlashFilter) {
        if (currentTab != 0 || selectedFlashFilter != FlashFilter.ALL || lastReadId == null) -1
        else {
            val idx = displayedItems.indexOfFirst { it.id == lastReadId }
            if (idx > 0) idx else -1
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { scope.launch { store.update { it.copy(activeTab = 0) } } },
                    icon = { Icon(Icons.Rounded.Bolt, contentDescription = "快讯") },
                    label = { Text("快讯", fontWeight = if (currentTab == 0) FontWeight.SemiBold else FontWeight.Medium) },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = currentTab == 4,
                    onClick = { scope.launch { store.update { it.copy(activeTab = 4) } } },
                    icon = { Icon(Icons.Rounded.Timeline, contentDescription = "脉络") },
                    label = { Text("脉络", fontWeight = if (currentTab == 4) FontWeight.SemiBold else FontWeight.Medium) },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { scope.launch { store.update { it.copy(activeTab = 1) } } },
                    icon = { Icon(Icons.Rounded.TrendingUp, contentDescription = settings.group1Name) },
                    label = { Text(settings.group1Name, fontWeight = if (currentTab == 1) FontWeight.SemiBold else FontWeight.Medium) },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        },
        floatingActionButton = {
            AnimatedVisibility(visible = currentTab != 4 && showScrollTop) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(0)
                            NewsBus.markTopAsRead(context)
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "回到最新")
                }
            }
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "TickWire",
                                fontWeight = FontWeight.Bold,
                                fontSize = 21.sp,
                                letterSpacing = (-0.4).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier.clickable { refreshNow(manual = true) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (serviceRunning) MaterialTheme.colorScheme.tertiary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            )
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = lastSync,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { triggerMarketSummary() }) {
                            Icon(Icons.Rounded.Summarize, contentDescription = "AI 要闻汇总")
                        }
                        IconButton(onClick = { showBookmarksSheet = true }) {
                            if (bookmarks.isNotEmpty()) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ) {
                                            Text(
                                                text = if (bookmarks.size > 99) "99+" else bookmarks.size.toString(),
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        Icons.Rounded.StarOutline,
                                        contentDescription = "收藏夹",
                                        tint = BookmarkGold
                                    )
                                }
                            } else {
                                Icon(Icons.Rounded.StarOutline, contentDescription = "收藏夹")
                            }
                        }
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(
                                imageVector = if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "搜索"
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Rounded.Tune, contentDescription = "设置")
                        }
                    }
                )

                // Google 风格圆角胶囊搜索栏
                AnimatedVisibility(visible = showSearch) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "搜索快讯关键词、公司或宏观事件…",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // Google Finance 风格全球交易时段胶囊条
                GlobalMarketSessionBar(sessions = globalSessions)

                // 二级上下文筛选栏：快讯页按市场/重要度分类，龙头页按单个龙头标的秒切
                if (currentTab == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlashFilter.entries.forEach { filter ->
                            val isSelected = selectedFlashFilter == filter
                            if (filter == FlashFilter.IMPORTANT) {
                                ImportantPill(
                                    label = filter.label,
                                    selected = isSelected,
                                    onClick = { selectedFlashFilter = filter }
                                )
                            } else {
                                TabPill(
                                    label = filter.label,
                                    selected = isSelected,
                                    onClick = { selectedFlashFilter = filter }
                                )
                            }
                        }
                    }
                } else if (currentTab == 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            TabPill(
                                label = "全部${settings.group1Name}",
                                selected = selectedLeaderKw == null,
                                onClick = { selectedLeaderKw = null }
                            )
                            group1Kws.forEach { kw ->
                                TabPill(
                                    label = kw,
                                    selected = selectedLeaderKw == kw,
                                    onClick = {
                                        selectedLeaderKw = if (selectedLeaderKw == kw) null else kw
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        ImportantPill(
                            label = "仅要闻",
                            selected = settings.onlyImportantUi,
                            onClick = {
                                scope.launch { store.update { it.copy(onlyImportantUi = !it.onlyImportantUi) } }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                refreshNow(manual = true)
                NewsBus.markTopAsRead(context)
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (currentTab == 4) {
                StorylinesTabView(
                    allItems = allItems,
                    settings = settings,
                    nowMs = nowMs,
                    onOpenStoryline = { selectedStoryline = it }
                )
            } else if (errorMsg != null && visibleItems.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(onClick = { refreshNow() }) { Text("重试") }
                    }
                }
            } else if (visibleItems.isEmpty() && !isRefreshing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (currentTab == 1) "近 48 小时暂无命中当前龙头标的的快讯，可切换标的或下拉刷新"
                        else "当前分类下暂无匹配快讯，可切换筛选胶囊或下拉刷新",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
                ) {
                    itemsIndexed(
                        items = displayedItems,
                        key = { _, item -> "${currentTab}_${selectedFlashFilter.name}_${item.id}" },
                        contentType = { _, _ -> "flash_row" }
                    ) { index, item ->
                        if (index == unreadDividerIndex) {
                            UnreadDivider(unreadCount = unreadDividerIndex)
                        }
                        val prevDate = displayedItems.getOrNull(index - 1)?.dateHeader
                        if (item.dateHeader.isNotBlank() && item.dateHeader != prevDate) {
                            DateDividerHeader(item.dateHeader)
                        }
                        TelegraphRow(
                            item = item,
                            nowMs = nowMs,
                            fontSizeLevel = settings.fontSizeLevel,
                            highlightKeywords = highlightKws,
                            isBookmarked = bookmarkIdSet.contains(item.id),
                            isBriefExpanded = expandedBriefs[item.id] == true,
                            isBriefLoading = loadingBriefs[item.id] == true,
                            brief = briefResults[item.id],
                            briefError = briefErrors[item.id],
                            onOpenDetail = { NewsBus.openFlashDetail(item) },
                            onToggleBookmark = { NewsBus.toggleBookmark(context, item) },
                            onToggleBrief = { toggleAiBrief(item) },
                            onCopy = { copyToClipboard(context, "[${item.displayTime}] ${item.fullText}") }
                        )
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (visibleItems.size > displayLimit) {
                                FilledTonalButton(onClick = { displayLimit += 80 }) {
                                    Text("展开更多本地缓存（剩余 ${visibleItems.size - displayLimit} 条）", fontSize = 13.sp)
                                }
                            } else if (isLoadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = {
                                    displayLimit += 80
                                    loadOlder()
                                }) {
                                    Text("加载更早快讯（仅保留近 48 小时）", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 右上角收藏夹抽屉
    if (showBookmarksSheet) {
        BookmarksSheet(
            bookmarks = bookmarks,
            onOpenFlash = { flash ->
                showBookmarksSheet = false
                NewsBus.openFlashDetail(flash)
            },
            onRemoveBookmark = { flash -> NewsBus.toggleBookmark(context, flash) },
            onClearAll = { NewsBus.clearBookmarks(context) },
            onDismiss = { showBookmarksSheet = false }
        )
    }

    selectedStoryline?.let { story ->
        StorylineDetailSheet(
            storyline = story,
            settings = settings,
            onOpenFlash = { flash -> NewsBus.openFlashDetail(flash) },
            onDismiss = { selectedStoryline = null }
        )
    }

    selectedFlash?.let { detailItem ->
        FlashDetailSheet(
            item = detailItem,
            highlightKeywords = highlightKws,
            isBookmarked = bookmarkIdSet.contains(detailItem.id),
            isBriefLoading = loadingBriefs[detailItem.id] == true,
            brief = briefResults[detailItem.id],
            briefError = briefErrors[detailItem.id],
            onToggleBookmark = { NewsBus.toggleBookmark(context, detailItem) },
            onRequestBrief = { requestAiBrief(detailItem) },
            onCopy = { copyToClipboard(context, "[${detailItem.displayTime}] ${detailItem.fullText}") },
            onShareText = { shareFlash(context, "[${detailItem.displayTime}] ${detailItem.fullText}") },
            onShareCard = {
                scope.launch {
                    val res = ShareCardRenderer.renderAndShareCard(context, detailItem, briefResults[detailItem.id])
                    res.onFailure { err ->
                        Toast.makeText(context, "生成卡片失败: ${err.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { NewsBus.openFlashDetail(null) }
        )
    }

    if (showSummarySheet) {
        ModalBottomSheet(
            onDismissRequest = { showSummarySheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI 市场核心主线速览", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    FilledTonalButton(onClick = { triggerMarketSummary() }) {
                        Text("重新汇总", fontSize = 12.5.sp)
                    }
                }

                when {
                    summaryLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 18.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("正在提炼近期要闻主线…", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    summaryError != null -> {
                        Text(summaryError!!, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.error)
                    }
                    summaryText != null -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            SelectionContainer {
                                Text(
                                    text = summaryText!!,
                                    fontSize = 14.5.sp,
                                    lineHeight = 23.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarksSheet(
    bookmarks: List<FlashItem>,
    onOpenFlash: (FlashItem) -> Unit,
    onRemoveBookmark: (FlashItem) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(Icons.Rounded.Star, contentDescription = null, tint = BookmarkGold, modifier = Modifier.size(20.dp))
                    Text("收藏复盘（${bookmarks.size}）", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                if (bookmarks.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("清空", fontSize = 12.5.sp)
                    }
                }
            }

            if (bookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无收藏，点击任意快讯右上角 ★ 即可永久保留以便复盘",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                bookmarks.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFlash(item) }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                    Text(
                                        text = "${item.dateHeader.takeLast(5)} ${item.displayTime}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TonalBadge(
                                        text = item.source,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "取消收藏",
                                    tint = BookmarkGold,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onRemoveBookmark(item) }
                                )
                            }
                            Text(
                                text = item.fullText,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = if (item.isImportant) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun UnreadDivider(unreadCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = "以上为新快讯 · $unreadCount 条",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlashDetailSheet(
    item: FlashItem,
    highlightKeywords: List<String>,
    isBookmarked: Boolean,
    isBriefLoading: Boolean,
    brief: AiBrief?,
    briefError: String?,
    onToggleBookmark: () -> Unit,
    onRequestBrief: () -> Unit,
    onCopy: () -> Unit,
    onShareText: () -> Unit,
    onShareCard: () -> Unit,
    onDismiss: () -> Unit
) {
    val hlBg = MaterialTheme.colorScheme.primaryContainer
    val hlFg = MaterialTheme.colorScheme.onPrimaryContainer

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = listOf(item.dateHeader, item.displayTime).filter { it.isNotBlank() }.joinToString(" "),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TonalBadge(
                        text = item.source,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.corroboratedCount > 0) {
                        TonalBadge(
                            text = "+${item.corroboratedCount}源印证",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (item.isImportant) {
                        TonalBadge(
                            text = "要闻",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                IconButton(onClick = onToggleBookmark) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "收藏",
                        tint = if (isBookmarked) BookmarkGold else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.corroboratedCount > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "多源交叉印证：${item.allSourcesLabel}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.title.isNotBlank()) {
                        Text(
                            text = highlightText("【${item.title}】", highlightKeywords, hlBg, hlFg),
                            fontSize = 18.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (item.isImportant) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = highlightText(item.content, highlightKeywords, hlBg, hlFg),
                        fontSize = 15.5.sp,
                        lineHeight = 25.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (isBriefLoading || brief != null || briefError != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when {
                            isBriefLoading -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("正在生成 AI 研判与 A股标的映射…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            briefError != null -> {
                                Text(briefError, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                            }
                            brief != null -> {
                                AiBriefContent(brief)
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(onClick = onRequestBrief, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI 简评", fontSize = 13.sp)
                    }
                    FilledTonalButton(onClick = onCopy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("复制文字", fontSize = 13.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onShareText, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享文字", fontSize = 13.sp)
                    }
                    Button(onClick = onShareCard, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享卡片", fontSize = 13.sp)
                    }
                }
            }

            if (item.sourceUrl.startsWith("http", ignoreCase = true)) {
                val ctx = LocalContext.current
                TextButton(
                    onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.sourceUrl)))
                        } catch (_: Exception) {
                            Toast.makeText(ctx, "无法打开原文链接", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("在浏览器中阅读 ${item.source} 原文 ↗", fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest
    val textColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ImportantPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLowest
    val textColor = if (selected) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun DateDividerHeader(dateText: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = dateText,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun GlobalMarketSessionBar(sessions: List<MarketSessionInfo>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sessions.forEach { s ->
            val dotColor = when (s.state) {
                MarketState.OPEN -> MaterialTheme.colorScheme.tertiary
                MarketState.EXTENDED -> MarketAmber
                MarketState.CLOSED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            }
            val textColor = when (s.state) {
                MarketState.OPEN -> MaterialTheme.colorScheme.onSurface
                MarketState.EXTENDED -> MarketAmber
                MarketState.CLOSED -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val chipBg = when (s.state) {
                MarketState.OPEN -> MaterialTheme.colorScheme.surfaceContainerLowest
                MarketState.EXTENDED -> MaterialTheme.colorScheme.surfaceContainerLowest
                MarketState.CLOSED -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = chipBg
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "${s.name} ${s.statusText}",
                        fontSize = 11.sp,
                        fontWeight = if (s.state == MarketState.OPEN) FontWeight.SemiBold else FontWeight.Normal,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun TelegraphRow(
    item: FlashItem,
    nowMs: Long,
    fontSizeLevel: Int,
    highlightKeywords: List<String>,
    isBookmarked: Boolean,
    isBriefExpanded: Boolean,
    isBriefLoading: Boolean,
    brief: AiBrief?,
    briefError: String?,
    onOpenDetail: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleBrief: () -> Unit,
    onCopy: () -> Unit
) {
    val bodyColor = if (item.isImportant) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val hlBg = MaterialTheme.colorScheme.primaryContainer
    val hlFg = MaterialTheme.colorScheme.onPrimaryContainer

    val titleSize = when (fontSizeLevel) { 0 -> 14.sp; 2 -> 17.sp; else -> 15.5.sp }
    val bodySize = when (fontSizeLevel) { 0 -> 13.5.sp; 2 -> 16.sp; else -> 14.5.sp }
    val lineHeight = when (fontSizeLevel) { 0 -> 20.sp; 2 -> 25.sp; else -> 22.sp }

    val dotColor = if (item.isImportant) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val errorBarColor = MaterialTheme.colorScheme.error

    val relTime = remember(item.timestampMs, item.rawTime, nowMs) {
        MarketSessionHelper.computeRelativeTime(item.effectiveTimestampMs, nowMs)
    }
    val cardColor = if (relTime.isFresh) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = 18.dp.toPx()
                val dotCenterY = 24.dp.toPx()
                val dotRadius = if (item.isImportant) 4.dp.toPx() else 3.dp.toPx()
                drawCircle(color = dotColor, radius = dotRadius, center = Offset(railX, dotCenterY))
                val lineTop = dotCenterY + dotRadius + 4.dp.toPx()
                if (size.height > lineTop) {
                    drawLine(
                        color = railColor,
                        start = Offset(railX, lineTop),
                        end = Offset(railX, size.height),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }
            .padding(start = 30.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDetail),
            shape = RoundedCornerShape(18.dp),
            color = cardColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (item.isImportant) {
                            drawRect(
                                color = errorBarColor,
                                topLeft = Offset.Zero,
                                size = Size(4.dp.toPx(), size.height)
                            )
                        }
                    }
                    .padding(
                        start = if (item.isImportant) 16.dp else 14.dp,
                        end = 14.dp,
                        top = 12.dp,
                        bottom = 12.dp
                    )
            ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.displayTime,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (item.isImportant) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (relTime.label != null) {
                                Text(
                                    text = relTime.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (relTime.isFresh) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (relTime.isFresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TonalBadge(
                                text = item.source,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.corroboratedCount > 0) {
                                TonalBadge(
                                    text = "+${item.corroboratedCount}源",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            if (item.isImportant) {
                                TonalBadge(
                                    text = "要闻",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isBriefExpanded) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.clickable(onClick = onToggleBrief)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "AI 解读",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = if (isBriefExpanded) "收起" else "解读",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Icon(
                                imageVector = if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "收藏复盘",
                                tint = if (isBookmarked) BookmarkGold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable(onClick = onToggleBookmark)
                            )

                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "复制快讯",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(onClick = onCopy)
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))

                    val highlightedTitle = remember(item.id, item.title, highlightKeywords, hlBg, hlFg) {
                        if (item.title.isNotBlank()) highlightText("【${item.title}】", highlightKeywords, hlBg, hlFg) else null
                    }
                    val highlightedBody = remember(item.id, item.content, highlightKeywords, hlBg, hlFg) {
                        highlightText(item.content, highlightKeywords, hlBg, hlFg)
                    }

                    if (highlightedTitle != null) {
                        Text(
                            text = highlightedTitle,
                            fontSize = titleSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.Bold,
                            color = bodyColor
                        )
                        Spacer(Modifier.height(3.dp))
                    }

                    Text(
                        text = highlightedBody,
                        fontSize = bodySize,
                        lineHeight = lineHeight,
                        fontWeight = if (item.isImportant) FontWeight.Medium else FontWeight.Normal,
                        color = bodyColor
                    )

                    AnimatedVisibility(visible = isBriefExpanded) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                when {
                                    isBriefLoading -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("正在生成 AI 研判与 A股标的映射…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    briefError != null -> {
                                        Text(briefError, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                    brief != null -> {
                                        AiBriefContent(brief)
                                    }
                                }
                            }
                        }
                    }
            }
        }
    }
}

private fun highlightText(
    source: String,
    keywords: List<String>,
    bgColor: Color,
    fgColor: Color
): AnnotatedString {
    if (keywords.isEmpty() || source.isEmpty()) return AnnotatedString(source)
    return buildAnnotatedString {
        append(source)
        val lower = source.lowercase()
        for (kw in keywords) {
            val target = kw.lowercase()
            if (target.isEmpty()) continue
            var start = lower.indexOf(target)
            while (start >= 0) {
                addStyle(
                    style = SpanStyle(
                        background = bgColor,
                        color = fgColor,
                        fontWeight = FontWeight.SemiBold
                    ),
                    start = start,
                    end = start + target.length
                )
                start = lower.indexOf(target, start + target.length)
            }
        }
    }
}

@Composable
private fun TonalBadge(text: String, containerColor: Color, contentColor: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun AiBriefContent(brief: AiBrief) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        BriefLine("核心与影响", brief.coreImpact)
        BriefLine("后续催化", brief.watchNext)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "▲ A股潜在利好",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = brief.aShareBullish,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "▼ A股潜在利空 / 承压",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = brief.aShareBearish,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun BriefLine(label: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = "$label：",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("tickwire_flash", text))
    Toast.makeText(context, "已复制快讯", Toast.LENGTH_SHORT).show()
}

private fun shareFlash(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, "$text\n— 来自 TickWire")
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(sendIntent, "分享快讯"))
}
