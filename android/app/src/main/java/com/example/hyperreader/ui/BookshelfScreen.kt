package com.example.hyperreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import com.example.hyperreader.model.BookshelfEntry
import com.example.hyperreader.model.BookshelfSource
import com.example.hyperreader.model.buildShelfTagIndex
import com.example.hyperreader.model.matchesShelfQuery
import com.example.hyperreader.model.matchesShelfTag
import com.example.hyperreader.model.normalizeShelfTag
import com.example.hyperreader.reader.onlineReaderIntent
import com.example.hyperreader.settings.BookshelfSort
import com.example.hyperreader.settings.ReadingProgress
import com.example.hyperreader.ui.cover.CoverImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun BookshelfScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onImportEpub: () -> Unit,
    onOpenLocal: (BookshelfEntry) -> Unit,
    onOpenRemote: (BookshelfEntry) -> Unit,
    /** 远程书的详情：复用探索详情那条公开数据通路（0.17.0 起菜单项「查看详情」）。 */
    onOpenDetail: (BookshelfEntry) -> Unit,
    /** 空书架时「去探索」的出口（0.19.0 UI 优化）：空态给下一步动作，而不是只留一句说明。 */
    onOpenExplore: () -> Unit,
    /**
     * 书架滚动位置由宿主持有（`StudioApp` 按 tab 缓存）。
     * 在本屏内 `remember` 的话，切走 tab 时列表会离开组合、位置被丢弃，
     * 回到书架就总是跳回顶部。
     */
    listState: LazyListState,
) {
    // 「更多」操作菜单对应的条目 id（null = 关闭）。
    // 交互：点卡片主体直接打开书，行尾 More 打开操作 Sheet。
    var menuEntryId by remember { mutableStateOf<String?>(null) }
    // 排序选择 Sheet（0.19.0-alpha03）：编辑型设置用轻量 Sheet，不占二级页（AGENTS §4.12）
    var sortSheet by remember { mutableStateOf(false) }
    // 书架内筛选：纯 UI 关注点，不进 ViewModel，也不持久化（换 tab 后由 rememberSaveable 保留）
    var filter by rememberSaveable { mutableStateOf("") }
    // 快捷筛选：与文字筛选叠加；有更新/远程/本地四档。
    var quickFilterName by rememberSaveable { mutableStateOf(ShelfQuickFilter.ALL.name) }
    val quickFilter = ShelfQuickFilter.entries.firstOrNull { it.name == quickFilterName } ?: ShelfQuickFilter.ALL
    // 自定义标签筛选；空串表示不筛选（用空串而不是 null，避免 rememberSaveable 的可空陷阱）。
    var tagFilterName by rememberSaveable { mutableStateOf("") }
    // 标签编辑 Sheet 的目标书 id（null = 关闭）。
    var tagEditorEntryId by remember { mutableStateOf<String?>(null) }
    // 批量操作选择（置顶 / 导出 / 删除）；Sheet 关闭后保留选择，方便再次打开。
    var batchSheet by remember { mutableStateOf(false) }
    var batchSelection by remember { mutableStateOf(emptySet<String>()) }
    var batchTagInput by remember { mutableStateOf("") }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    var pendingShelfConfirm by remember { mutableStateOf<ShelfConfirm?>(null) }
    var shownShelfConfirm by remember { mutableStateOf<ShelfConfirm?>(null) }
    LaunchedEffect(pendingShelfConfirm) { if (pendingShelfConfirm != null) shownShelfConfirm = pendingShelfConfirm }
    // 阅读断点（第 x 章 · 第 y 段）：reader_progress_ 前缀键的全量视图
    val readingProgress by viewModel.readingProgress.collectAsStateWithLifecycle(initialValue = emptyMap())
    // 数据变化时刷新「N 分钟前」的基准时刻，避免长开应用后相对时间停在启动瞬间
    val now = remember(state.bookshelf, readingProgress) { System.currentTimeMillis() }
    // 菜单目标从列表状态反查：sheet 挂在页面层，条目被滚出视口或书架变化时不会悬空。
    val menuEntry = state.bookshelf.firstOrNull { it.id == menuEntryId }
    val tagEditorEntry = state.bookshelf.firstOrNull { it.id == tagEditorEntryId }
    // Sheet 的退出动画需要内容在 show=false 期间继续存在，故保留最后一次非空条目。
    var shownMenuEntry by remember { mutableStateOf<BookshelfEntry?>(null) }
    var shownTagEntry by remember { mutableStateOf<BookshelfEntry?>(null) }
    LaunchedEffect(menuEntry) { if (menuEntry != null) shownMenuEntry = menuEntry }
    LaunchedEffect(tagEditorEntry) { if (tagEditorEntry != null) shownTagEntry = tagEditorEntry }
    // 标签索引按书架内容重算；筛选只影响列表呈现，不影响索引。
    val tagIndex = remember(state.bookshelf) { buildShelfTagIndex(state.bookshelf) }
    val activeTag = remember(tagIndex, tagFilterName) {
        tagIndex.firstOrNull { it.name == tagFilterName }?.name
    }
    // 分组按书架内容记忆，放在 LazyColumn **之外**：`LazyListScope` 的 DSL 块不是
    // @Composable 上下文，在里面调 `remember` 会直接编译失败。
    // 筛选只影响列表呈现：置顶、分组与排序仍由完整书架决定。
    val visibleEntries = remember(state.bookshelf, filter, quickFilter, activeTag) {
        val query = filter.trim()
        state.bookshelf.filter { entry ->
            entry.matchesQuickFilter(quickFilter) &&
                entry.matchesShelfTag(activeTag) &&
                entry.matchesShelfQuery(query)
        }
    }
    val sections = remember(visibleEntries) { groupBookshelf(visibleEntries) }
    val selectedBatchBooks = remember(state.bookshelf, batchSelection) {
        state.bookshelf.filter { it.id in batchSelection }
    }
    val selectedRemoteBooks = remember(selectedBatchBooks) {
        selectedBatchBooks.filter { it.isRemoteSource && it.sourceUrl.isNotBlank() }
    }
    // 折叠状态是纯 UI 关注点，不进 ViewModel（AGENTS §4.6.1）。
    var collapsed by remember { mutableStateOf(emptySet<BookshelfGroup>()) }
    // 单滚动容器：页头（标题 / 说明 / 导入 / 导出 / 分割线）与书籍列表放在同一个
    // LazyColumn 里。此前页头在 Column 中常驻、列表是内层 LazyColumn，导致
    // stickyHeader 只能钉在内层列表顶部——分组头会停在页头下方约 200dp 处不滚，
    // 视觉上与页头割裂。合并后分组头真正钉到视口顶，页头也随滚动离开
    // （insets 仍由 Scaffold 在 StudioApp 消费一次，这里只管页内间距）。
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        item(key = "page-actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onImportEpub,
                    modifier = Modifier.weight(1f),
                    cornerRadius = UiDimens.panelCorner,
                ) { Text("导入本地 EPUB") }
                // 排序入口只在有书时出现：空书架没有可排的东西
                if (state.bookshelf.isNotEmpty()) {
                    TextButton(
                        text = "排序：${state.bookshelfSort.label}",
                        onClick = { sortSheet = true },
                        modifier = Modifier.heightIn(min = UiDimens.touchMin),
                    )
                }
            }
        }
        if (state.bookshelf.isNotEmpty()) {
            item(key = "bookshelf-summary") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (filter.isBlank() && quickFilter == ShelfQuickFilter.ALL && activeTag == null) "${state.bookshelf.size} 本书"
                        else "${visibleEntries.size} / ${state.bookshelf.size} 本",
                        fontSize = UiDimens.title,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        " · 点书即读，详情与导出在更多菜单",
                        modifier = Modifier.weight(1f),
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.bookshelf.any { it.isRemoteSource }) {
                        TextButton(
                            text = if (state.checkingUpdates) "检查中…" else "检查更新",
                            onClick = viewModel::checkAllUpdates,
                            modifier = Modifier.heightIn(min = UiDimens.touchMin),
                        )
                    }
                }
            }
            // 书少时不占地方；书多了才需要筛选入口。
            if (state.bookshelf.size >= FILTER_MIN_BOOKS) {
                item(key = "bookshelf-filter") {
                    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                        ) {
                            ShelfQuickFilter.entries.forEach { option ->
                                StudioChip(
                                    label = option.label,
                                    selected = option == quickFilter,
                                    onClick = { quickFilterName = option.name },
                                )
                            }
                        }
                        TextField(
                            value = filter,
                            onValueChange = { filter = it },
                            label = "筛选书名、作者或标签",
                            useLabelAsPlaceholder = true,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            trailingIcon = if (filter.isBlank()) null else {
                                {
                                    IconButton(
                                        onClick = { filter = "" },
                                        modifier = Modifier.size(UiDimens.touchMin),
                                    ) {
                                        Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1), contentDescription = "清空筛选")
                                    }
                                }
                            },
                        )
                    }
                }
            }
            if (tagIndex.isNotEmpty()) {
                item(key = "bookshelf-tags") {
                    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                        Text(
                            "标签",
                            fontSize = UiDimens.captionSmall,
                            color = tertiaryTextColor(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                        ) {
                            StudioChip(
                                label = "全部",
                                selected = activeTag == null,
                                onClick = { tagFilterName = "" },
                            )
                            tagIndex.forEach { tag ->
                                StudioChip(
                                    label = "#${tag.name} ${tag.count}",
                                    selected = activeTag == tag.name,
                                    onClick = { tagFilterName = tag.name },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (state.bookshelf.isNotEmpty()) {
            item(key = "batch-export-entry") {
                TextButton(
                    text = "批量操作（${state.bookshelf.size} 本可选）",
                    onClick = { batchSheet = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
            }
        }
        item(key = "export-section") {
            ActiveExportSection(
                jobs = state.jobs,
                onOpen = { jobId -> viewModel.route(StudioViewModel.ROUTE_EXPORT_PROGRESS, jobId) },
                onCancel = { jobId -> viewModel.cancel(jobId) },
            )
        }
        item(key = "online-cache-section") {
            ActiveOnlineCacheSection(
                jobs = state.cacheJobs,
                onCancel = viewModel::cancelOnlineCache,
                onDismiss = viewModel::dismissOnlineCache,
            )
        }
        // 三态：读 DataStore 中 → 读到了且为空 → 有书。
        // 少了中间那一态，冷启动会先闪一屏「书架还是空的」再被真实列表替换。
        if (!state.bookshelfLoaded) {
            item(key = "bookshelf-skeleton") { BookshelfSkeleton() }
        } else if (state.bookshelf.isEmpty()) {
            item(key = "bookshelf-empty") {
                EmptyState(
                    title = "书架还是空的",
                    description = "可以从「探索」加入 Wenku8 书籍，或导入本地 EPUB。",
                    actionLabel = "去探索",
                    onAction = onOpenExplore,
                )
            }
        } else if (visibleEntries.isEmpty()) {
            item(key = "bookshelf-no-match") {
                EmptyState(
                    title = "没有匹配的书",
                    description = "试试书名或作者的其他关键词，或清空筛选。",
                )
            }
        } else {
            sections.forEach { section ->
                stickyHeader(key = "header-${section.group}") {
                    BookshelfGroupHeader(
                        section = section,
                        expanded = section.group !in collapsed,
                        onToggle = { collapsed = if (section.group in collapsed) collapsed - section.group else collapsed + section.group },
                    )
                }
                if (section.group !in collapsed) {
                    // 一个分组是一个 item：分组头以外的卡片共用同一个 LazyColumn 项，
                    // 于是 `Column` 里的 `Modifier.animateItem()` 依然生效（0.19.0 起），
                    // 又不必为每张卡单独建项——后者会让 stickyHeader 与卡片之间
                    // 多出一个可滚动的项边界，分组头会把上一组的最后一张卡盖住。
                    item(key = "section-${section.group}") {
                        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                            section.entries.forEach { entry ->
                                BookshelfCard(
                                    entry = entry,
                                    resume = readingProgress[entry.bookId],
                                    now = now,
                                    cachedChapters = state.cacheCounts[entry.bookId] ?: 0,
                                    modifier = Modifier
                                        // 显式给 spec：不传时 Compose 用默认 spring，
                                        // 与同一次交互里 alpha/scale 的 tween 手感不一致，
                                        // 且不响应系统动画缩放。
                                        .animateItem(
                                            fadeInSpec = tween(Motion.duration()),
                                            placementSpec = tween(Motion.duration()),
                                            fadeOutSpec = tween(Motion.duration(UiDimens.MOTION_FAST)),
                                        ),
                                    onMore = { menuEntryId = entry.id },
                                    onOpen = {
                                        // 点卡片主体直接读：本地书进阅读器并记阅读，远程书进在线阅读（AGENTS §4.6.1）
                                        if (entry.localUri != null) {
                                            viewModel.markShelfRead(entry.id)
                                            onOpenLocal(entry)
                                        } else {
                                            onOpenRemote(entry)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    AppScrollBar(listState)
    // 排序选择：与设置页「EPUB 导出引擎」同一套轻量 Sheet 范式（AGENTS §4.12）。
    // 保持常驻组合、用 show 控制显隐：MiuiX 在 show=false 时会先播退出动画再卸载内容。
    OverlayBottomSheet(show = sortSheet, onDismissRequest = { sortSheet = false }) {
        Column(
            modifier = Modifier.padding(UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            Text("书架排序", fontSize = UiDimens.section, fontWeight = FontWeight.Bold)
            Text(
                "置顶的书始终排在最前，排序只影响各分组内部。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
            BookshelfSort.entries.forEach { option ->
                ChoiceButton(
                    text = option.label,
                    selected = option == state.bookshelfSort,
                    onClick = { viewModel.setBookshelfSort(option) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                state.bookshelfSort.summary,
                fontSize = UiDimens.captionSmall,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
    // 批量操作：与排序 Sheet 同一套轻量 Sheet 范式。
    OverlayBottomSheet(
        show = batchSheet,
        title = "批量操作",
        onDismissRequest = { if (!state.batchExportBusy) batchSheet = false },
    ) {
        Column(
            modifier = Modifier.padding(vertical = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            Text(
                "可批量置顶、加标签、导出或移出书架。导出只处理 Wenku8 书，按当前全局引擎逐本加入队列。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                TextButton(
                    text = "全选",
                    enabled = !state.batchExportBusy,
                    onClick = { batchSelection = state.bookshelf.map { it.id }.toSet() },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
                TextButton(
                    text = "清空",
                    enabled = !state.batchExportBusy && batchSelection.isNotEmpty(),
                    onClick = { batchSelection = emptySet() },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = UiDimens.spaceXL * 14)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
            ) {
                state.bookshelf.forEach { entry ->
                    val checked = entry.id in batchSelection
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = UiDimens.spaceS, vertical = UiDimens.spaceXXS),
                        onClick = {
                            if (!state.batchExportBusy) {
                                batchSelection = if (checked) batchSelection - entry.id else batchSelection + entry.id
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                state = if (checked) ToggleableState.On else ToggleableState.Off,
                                onClick = {
                                    if (!state.batchExportBusy) {
                                        batchSelection = if (checked) batchSelection - entry.id else batchSelection + entry.id
                                    }
                                },
                            )
                            Column(Modifier.weight(1f).padding(vertical = UiDimens.spaceXS)) {
                                Text(entry.title, fontSize = UiDimens.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (entry.isRemoteSource) entry.author else "本地 EPUB",
                                    fontSize = UiDimens.captionSmall,
                                    color = secondaryTextColor(),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = batchTagInput,
                    onValueChange = { batchTagInput = it },
                    label = "批量加标签",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                TextButton(
                    text = "加标签",
                    enabled = selectedBatchBooks.isNotEmpty() && normalizeShelfTag(batchTagInput) != null,
                    onClick = {
                        viewModel.addShelfTagBatch(selectedBatchBooks, batchTagInput)
                        batchTagInput = ""
                        batchSheet = false
                    },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }
            if (state.batchExportBusy) {
                Text(
                    "正在准备 ${state.batchExportDone}/${state.batchExportTotal}…",
                    fontSize = UiDimens.caption,
                    color = MiuixTheme.colorScheme.primary,
                )
            } else {
                Button(
                    onClick = {
                        viewModel.startBatchExport(selectedRemoteBooks)
                        batchSheet = false
                    },
                    enabled = selectedRemoteBooks.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (selectedRemoteBooks.isEmpty()) "所选里没有可导出的 Wenku8 书"
                        else "导出 ${selectedRemoteBooks.size} 本 EPUB",
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                ) {
                    TextButton(
                        text = "置顶",
                        enabled = selectedBatchBooks.isNotEmpty(),
                        onClick = {
                            viewModel.setPinnedBatch(selectedBatchBooks, true)
                            batchSheet = false
                        },
                        modifier = Modifier.weight(1f).heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "取消置顶",
                        enabled = selectedBatchBooks.isNotEmpty(),
                        onClick = {
                            viewModel.setPinnedBatch(selectedBatchBooks, false)
                            batchSheet = false
                        },
                        modifier = Modifier.weight(1f).heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "删除",
                        enabled = selectedBatchBooks.isNotEmpty(),
                        onClick = { confirmBatchDelete = true },
                        colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
                        modifier = Modifier.weight(1f).heightIn(min = UiDimens.touchMin),
                    )
                }
            }
        }
    }
    OverlayDialog(
        show = confirmBatchDelete,
        title = "移出书架",
        summary = "将把选中的 ${selectedBatchBooks.size} 本书从书架移除，不会删除本地 EPUB 文件或已导出的 EPUB。",
        onDismissRequest = { confirmBatchDelete = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            Button(
                onClick = {
                    confirmBatchDelete = false
                    viewModel.removeBatch(selectedBatchBooks)
                    batchSheet = false
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("确认移除") }
            TextButton(
                text = "取消",
                onClick = { confirmBatchDelete = false },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
        }
    }
    val shelfConfirm = pendingShelfConfirm ?: shownShelfConfirm
    OverlayDialog(
        show = pendingShelfConfirm != null,
        title = if (shelfConfirm is ShelfConfirm.Remove) "移出书架" else "删除离线缓存",
        summary = when (val confirm = shelfConfirm) {
            is ShelfConfirm.Remove -> "将把《${confirm.entry.title}》从书架移除，不会删除本地 EPUB 文件或已导出的 EPUB。"
            is ShelfConfirm.ClearCache -> "将删除《${confirm.entry.title}》已缓存的章节正文，再次阅读时会重新下载。"
            null -> ""
        },
        onDismissRequest = { pendingShelfConfirm = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            Button(
                onClick = {
                    when (val confirm = shelfConfirm) {
                        is ShelfConfirm.Remove -> viewModel.removeFromShelf(confirm.entry.id)
                        is ShelfConfirm.ClearCache -> viewModel.clearOnlineBookCache(confirm.entry.bookId)
                        null -> Unit
                    }
                    pendingShelfConfirm = null
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (shelfConfirm is ShelfConfirm.Remove) "确认移除" else "删除缓存") }
            TextButton(
                text = "取消",
                onClick = { pendingShelfConfirm = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
        }
    }
    // 书籍操作：与排序 Sheet 同一套轻量 Sheet 范式（AGENTS §4.12）。
    // 此前是锚在卡片行尾的 `Popup`，偏移写死 120dp——换字号/换机型后菜单会错位，
    // 而且它随列表项一起进出组合，滚动时会被卡片裁掉。
    shownMenuEntry?.let { entry ->
        BookEntryMenu(
            entry = entry,
            show = menuEntry != null,
            viewModel = viewModel,
            onOpenLocal = { onOpenLocal(it); menuEntryId = null },
            onOpenRemote = { onOpenRemote(it); menuEntryId = null },
            onOpenDetail = { onOpenDetail(it); menuEntryId = null },
            onManageTags = { target -> menuEntryId = null; tagEditorEntryId = target.id },
            onRequestClearCache = { target -> menuEntryId = null; pendingShelfConfirm = ShelfConfirm.ClearCache(target) },
            onRequestRemove = { target -> menuEntryId = null; pendingShelfConfirm = ShelfConfirm.Remove(target) },
            onDismiss = { menuEntryId = null },
        )
    }
    shownTagEntry?.let { entry ->
        ShelfTagEditorSheet(
            entry = entry,
            show = tagEditorEntry != null,
            allTags = tagIndex.map { it.name },
            onAddTag = { viewModel.addShelfTag(entry.id, it) },
            onRemoveTag = { viewModel.removeShelfTag(entry.id, it) },
            onDismiss = { tagEditorEntryId = null },
        )
    }
}

@Composable
private fun BookshelfGroupHeader(section: BookshelfSection, expanded: Boolean, onToggle: () -> Unit) {
    // stickyHeader：跟随 LNR BookshelfHomeContent 的分组头，滚动时钉在顶部。
    // 直接给 Column 上背景色，不套 `Surface`：Surface 需要额外的 contentColor 参数，
    // 缺省时会做一次颜色复制并多出一层合成，这里只需要一块不透明底色挡住滚过去的卡片。
    Column(Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface)) {
        Row(
            // 不加 horizontal 内边距：宿主（StudioApp 的 Column）已给过 pagePadding，
            // 再加一遍会让分组头比页内标题与卡片多缩进 16dp。
            modifier = Modifier.fillMaxWidth().height(UiDimens.rowMin).clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                section.group.title(section.entries.size),
                fontSize = UiDimens.section,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            // 展开 / 收起用两个图标而不是旋转箭头：MiuiX 图标集里没有可旋转的展开箭头，
            // 故自带 expand_more_24px（Material chevron），只靠 rotate() 表达状态。
            val rotation by animateFloatAsState(
                targetValue = if (expanded) 0f else 180f,
                animationSpec = tween(Motion.duration(UiDimens.MOTION_FAST), easing = FastOutSlowInEasing),
                label = "bookshelfGroupArrow",
            )
            Icon(
                imageVector = ImageVector.vectorResource(com.example.hyperreader.R.drawable.expand_more_24px),
                contentDescription = if (expanded) "收起" else "展开",
                tint = tertiaryTextColor(),
                modifier = Modifier.size(UiDimens.indicator).rotate(rotation),
            )
        }
    }
}

/**
 * 书架卡片：MiuiX 浮层行，封面更紧凑、元信息纯文本化，操作入口固定在行尾。
 *
 * 「点卡片即读、菜单挂行尾」的交互模型不变（AGENTS §4.6.1 第 2 条）。
 */
@Composable
private fun BookshelfCard(
    entry: BookshelfEntry,
    resume: ReadingProgress?,
    now: Long,
    cachedChapters: Int = 0,
    modifier: Modifier = Modifier,
    onMore: () -> Unit,
    onOpen: (BookshelfEntry) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = UiDimens.shelfCardMinHeight)
            .clickable(interactionSource = interaction, indication = null) { onOpen(entry) }
            .pressableScale(interaction),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceS),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = entry.coverUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(UiDimens.shelfCoverWidth, UiDimens.shelfCoverHeight)
                    .clip(RoundedCornerShape(UiDimens.cardCorner)),
                targetWidth = UiDimens.shelfCoverWidth,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = UiDimens.spaceM, end = UiDimens.spaceXS),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
            ) {
                Text(
                    entry.title,
                    fontSize = UiDimens.bodyStrong,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // 作者行：W600 + primary（与 LNR 一致），右侧可接连载状态角标。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.author,
                        fontSize = UiDimens.caption,
                        color = MiuixTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.isPinned) {
                        Badge(containerColor = MiuixTheme.colorScheme.primary) {
                            Text("置顶", fontSize = UiDimens.badge)
                        }
                    }
                    if (entry.hasUnreadChapters) {
                        Badge(containerColor = MiuixTheme.colorScheme.error) {
                            Text("+${entry.unreadChapters}", fontSize = UiDimens.badge)
                        }
                    }
                }
                // 元信息行：LNR 是「图标 + 文字」两组（更新日期 / 字数），本工程对应
                // 来源与规模（章节数 / 字数）。图标底板尺寸与圆角照 LNR `TagChip`。
                Row(
                    horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.source.displayLabel(),
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("·", color = tertiaryTextColor(), fontSize = UiDimens.captionSmall)
                    Text(
                        buildString {
                            if (entry.chapterCount > 0) append("${entry.chapterCount} 章")
                            entry.wordCount?.let { append(" · ${formatWordCount(it)} 字") }
                        }.ifBlank { "章节未知" },
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (cachedChapters > 0) {
                        Text("·", color = tertiaryTextColor(), fontSize = UiDimens.captionSmall)
                        Text(
                            "已缓存 $cachedChapters 章",
                            fontSize = UiDimens.captionSmall,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (entry.tags.isNotEmpty()) {
                    Text(
                        buildString {
                            entry.tags.take(3).forEachIndexed { index, tag ->
                                if (index > 0) append("  ")
                                append('#').append(tag)
                            }
                            if (entry.tags.size > 3) append("  +").append(entry.tags.size - 3)
                        },
                        fontSize = UiDimens.captionSmall,
                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 末行：LNR 放简介或最新章节；本工程放「上次读到哪儿」，这是差异里
                // 唯一必须保留的本工程语义（AGENTS §4.8 页进度是续读唯一依据）。
                if (entry.lastReadAt > 0L) {
                    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS)) {
                        Text(
                            "上次阅读 ${formatRelativeReadTime(now, entry.lastReadAt)}",
                            fontSize = UiDimens.captionSmall,
                            color = tertiaryTextColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        resume?.let { progress ->
                            Text(
                                "第 ${progress.chapterIndex + 1} 章 · 第 ${progress.paragraphIndex + 1} 段",
                                fontSize = UiDimens.captionSmall,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Text(
                        "尚未开始阅读",
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(UiDimens.touchMin)
                    .clip(RoundedCornerShape(UiDimens.cardCorner))
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                    contentDescription = "更多",
                    tint = tertiaryTextColor(),
                    modifier = Modifier.size(UiDimens.indicator),
                )
            }
        }
    }
}

/** 书架来源的显示名（「本地 EPUB」/「Wenku8」），用于卡片元信息行。 */
private fun BookshelfSource.displayLabel(): String = when (this) {
    BookshelfSource.LOCAL_EPUB -> "本地 EPUB"
    BookshelfSource.WENKU8 -> "Wenku8"
    BookshelfSource.BILINOVEL -> "哔哩轻小说"
}

private sealed interface ShelfConfirm {
    val entry: BookshelfEntry

    data class ClearCache(override val entry: BookshelfEntry) : ShelfConfirm

    data class Remove(override val entry: BookshelfEntry) : ShelfConfirm
}

/**
 * 书架条目「更多」操作菜单。
 *
 * 用轻量 `OverlayBottomSheet` 而不是锚在卡片上的 `Popup`：Sheet 由根 Scaffold 的
 * 弹层承载，不受列表项组合与裁剪影响，条目滚出视口也不会留下悬空的菜单
 * （AGENTS §4.12 同款范式：书架排序、EPUB 导出引擎）。
 *
 * 按书籍来源分组：本地 EPUB 只有打开类操作，Wenku8 书多出详情 / 在线 / 导出 / 同作者。
 */
@Composable
private fun BookEntryMenu(
    entry: BookshelfEntry,
    show: Boolean,
    viewModel: StudioViewModel,
    onOpenLocal: (BookshelfEntry) -> Unit,
    onOpenRemote: (BookshelfEntry) -> Unit,
    onOpenDetail: (BookshelfEntry) -> Unit,
    onManageTags: (BookshelfEntry) -> Unit,
    onRequestClearCache: (BookshelfEntry) -> Unit,
    onRequestRemove: (BookshelfEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    fun act(block: () -> Unit) {
        block()
        onDismiss()
    }
    // 标题交给 Sheet 自己的 title 槽位（有对齐与内边距），正文不再重复一遍书名。
    OverlayBottomSheet(show = show, title = entry.title, onDismissRequest = onDismiss) {
        Column(
            // 上下再留一点：Sheet 的 `insideMargin` 只给左右（24dp）与底部，
            // 顶部贴着手柄会太挤。水平方向不再补，否则左右各 40dp。
            modifier = Modifier
                .heightIn(max = UiDimens.spaceXL * 14)
                .verticalScroll(rememberScrollState())
                .padding(vertical = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            Text(
                "${entry.source.displayLabel()} · ${entry.author}",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.localUri != null) {
                TextButton(
                    text = "打开阅读",
                    onClick = { act { viewModel.markShelfRead(entry.id); onOpenLocal(entry) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
            } else {
                TextButton(
                    text = "查看详情",
                    onClick = { act { onOpenDetail(entry) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                TextButton(
                    text = "开始阅读",
                    onClick = {
                        act {
                            context.startActivity(
                                onlineReaderIntent(
                                    context = context,
                                    bookId = entry.bookId,
                                    title = entry.title,
                                    author = entry.author,
                                    bookshelfId = entry.id,
                                ),
                            )
                            viewModel.markShelfRead(entry.id)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                if (entry.source != BookshelfSource.BILINOVEL) {
                    // 0.17.0：导出从「创建 tab」下沉为书籍菜单里的次级动作
                    TextButton(
                        text = "导出 EPUB",
                        onClick = { act { viewModel.startExportFromShelf(entry) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "同作者作品",
                        onClick = { act { viewModel.expandAuthor(entry.bookId) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                }
                TextButton(
                    text = "检查更新",
                    onClick = { act { viewModel.checkUpdate(entry) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                val hasCache = remember(entry.bookId) { viewModel.hasOnlineCache(entry.bookId) }
                TextButton(
                    text = if (hasCache) "继续缓存（离线）" else "缓存全书（离线）",
                    onClick = { act { viewModel.startOnlineCache(entry) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                if (hasCache) {
                    TextButton(
                        text = "删除离线缓存",
                        onClick = { act { onRequestClearCache(entry) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                }
            }
            TextButton(
                text = "管理标签",
                onClick = { act { onManageTags(entry) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
            TextButton(
                text = if (entry.isPinned) "取消置顶" else "置顶",
                onClick = { act { viewModel.setPinned(entry.id, !entry.isPinned) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
            TextButton(
                text = "移出书架",
                onClick = { act { onRequestRemove(entry) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
            )
        }
    }
}

/**
 * 标签编辑 Sheet：已有标签点一下切换，输入框可新建标签。
 *
 * 标签直接写进 DataStore，不做「保存」按钮——开关本身就是保存动作，
 * 与阅读器设置里的即时生效一致。
 */
@Composable
private fun ShelfTagEditorSheet(
    entry: BookshelfEntry,
    show: Boolean,
    allTags: List<String>,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 输入框按书重置：连续管理多本书时不应把上一本没提交的标签带过去。
    var input by rememberSaveable(entry.id) { mutableStateOf("") }
    // 当前书的标签排在前面，其余标签按索引顺序跟在后面。
    val orderedTags = remember(entry.tags, allTags) {
        (entry.tags + allTags).distinctBy { it.lowercase() }
    }
    OverlayBottomSheet(show = show, title = "标签 · ${entry.title}", onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.padding(vertical = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            Text(
                "标签只保存在本机，可用来筛选书架，也可以在批量操作里给多本书加同一个标签。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    label = "新标签",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                TextButton(
                    text = "添加",
                    enabled = normalizeShelfTag(input) != null,
                    onClick = {
                        onAddTag(input)
                        input = ""
                    },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }
            if (orderedTags.isEmpty()) {
                Text(
                    "还没有标签。输入一个标签名开始。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = UiDimens.spaceXL * 12)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
                ) {
                    orderedTags.forEach { tag ->
                        val assigned = entry.tags.any { it.equals(tag, ignoreCase = true) }
                        ChoiceButton(
                            text = "#$tag",
                            selected = assigned,
                            onClick = {
                                if (assigned) onRemoveTag(tag) else onAddTag(tag)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            TextButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
        }
    }
}

/**
 * 书架首屏骨架，1:1 照搬 LNR `BookCardContentSkeleton` 的尺寸构成。
 *
 * 骨架与真实卡片同构：`128dp` 卡高、`10dp` 内边距、`74×104` 封面，
 * 文字栏四行依次是标题（40dp，90% 宽）、作者（18dp，43% 宽）、
 * 元信息（16dp，70% 宽）与上次阅读（16dp，55% 宽）。
 *
 * 骨架与内容同尺寸是硬要求（AGENTS §4.4）：否则数据到达时整屏跳位。
 */
@Composable
private fun BookshelfSkeleton() {
    ShimmerGroup {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            repeat(2) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = UiDimens.shelfCardMinHeight),
                    cornerRadius = UiDimens.panelCorner,
                    insideMargin = PaddingValues(UiDimens.spaceS),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShimmerBlock(
                            Modifier
                                .size(UiDimens.shelfCoverWidth, UiDimens.shelfCoverHeight)
                                .clip(RoundedCornerShape(UiDimens.cardCorner)),
                        )
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = UiDimens.spaceM, end = UiDimens.spaceXS),
                            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                        ) {
                            ShimmerLine(Modifier.fillMaxWidth(0.9f), heightDp = 40)
                            ShimmerLine(Modifier.fillMaxWidth(0.43f), heightDp = 18)
                            ShimmerLine(Modifier.fillMaxWidth(0.7f), heightDp = 16)
                            ShimmerLine(Modifier.fillMaxWidth(0.55f), heightDp = 16)
                        }
                    }
                }
            }
        }
    }
}

/** 书架少于这个数量时不显示筛选框：几本书翻一眼就找得到，输入框只会占地方。 */
private const val FILTER_MIN_BOOKS = 6

