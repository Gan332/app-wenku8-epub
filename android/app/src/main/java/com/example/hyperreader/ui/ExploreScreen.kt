package com.example.hyperreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.example.hyperreader.MessageCard
import com.example.hyperreader.core.ExploreFeed
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 探索页（LNR 复刻）：三个标签页 首页 / 全部 / 分类。
 *
 * - **首页**：站点主页 `#centers` 的推荐块，未登录时回落到公开年度榜；
 * - **全部**：公开年/月榜 + 登录后的 toplist 榜单；
 * - **分类**：官方 / 本地标签行。
 *
 * 每行横向滑动，行标题右侧的箭头进入全屏展开页；行与行独立取数，互不阻塞。
 * 页名与搜索入口都在顶栏（`PageChrome` / `StudioApp`），页内不画大标题。
 */
@Composable
fun ExploreScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    /**
     * 探索页滚动位置由宿主持有（`StudioApp` 按 tab 缓存），
     * 避免切走 tab 再回来时列表跳回顶部。
     */
    listState: LazyListState,
) {
    // 进入探索页即自动抓取当前标签页（AGENTS §4.5）；切回 tab 不重复请求。
    LaunchedEffect(Unit) { viewModel.ensureExploreLoaded() }

    val sections = state.exploreSections
    val selectedIndex = sections.indexOfFirst { it.section.id == state.selectedExploreTabId }
        .coerceAtLeast(0)
    val section = sections.getOrNull(selectedIndex)
    val isTagTab = section?.section?.id == ExploreFeed.TAB_TAGS
    // 分类页标签很多（最多 49 行），本地筛选只过滤行标题，不发请求、不改变行顺序。
    val tagQuery = rememberSaveable { mutableStateOf("") }
    val visibleRows = remember(section, state.loggedIn, tagQuery.value) {
        val rows = section?.let { ExploreState.visibleRows(state, it) }.orEmpty()
        if (isTagTab) ExploreState.filterTagRows(rows, tagQuery.value) else rows
    }
    // 输入筛选词时回到顶部；首次组合或从覆盖页返回时不重置，保留该子标签的滚动位置。
    val lastTagQuery = remember { mutableStateOf(tagQuery.value) }
    LaunchedEffect(tagQuery.value) {
        if (lastTagQuery.value != tagQuery.value) {
            lastTagQuery.value = tagQuery.value
            listState.scrollToItem(0)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (sections.isNotEmpty()) {
            TabRow(
                tabs = sections.map { it.section.title },
                selectedTabIndex = selectedIndex,
                onTabSelected = { index -> sections.getOrNull(index)?.let { viewModel.selectExploreTab(it.section.id) } },
                modifier = Modifier.fillMaxWidth(),
                height = UiDimens.touchMin,
            )
        }
        if (isTagTab && section != null && section.rows.isNotEmpty()) {
            TextField(
                value = tagQuery.value,
                onValueChange = { tagQuery.value = it },
                label = "筛选标签",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                trailingIcon = if (tagQuery.value.isBlank()) null else {
                    {
                        IconButton(
                            onClick = { tagQuery.value = "" },
                            modifier = Modifier.size(UiDimens.touchMin),
                        ) {
                            Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1), contentDescription = "清空标签筛选")
                        }
                    }
                },
            )
        }
        PullToRefresh(
            // 首次加载用行内骨架，不再叠加下拉刷新指示器（避免两套加载提示）。
            isRefreshing = state.exploreRefreshing,
            onRefresh = viewModel::refreshExplore,
        ) {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    // 左右内边距由宿主给一次（StudioApp 的 Column 已 padding(pagePadding)）。
                    contentPadding = PaddingValues(
                        top = UiDimens.spaceL,
                        bottom = UiDimens.spaceL + LocalFloatingBarInset.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
                ) {
                    state.exploreMessage?.let { message ->
                        item(key = "explore-message") { MessageCard(message) }
                    }
                    val current = section
                    val currentError = current?.error
                    when {
                        current == null -> item(key = "missing") { LoadingBlock("正在准备探索页…") }
                        current.rows.isEmpty() && current.busy -> item(key = "loading") {
                            LoadingBlock("正在加载${current.section.title}…")
                        }
                        currentError != null && current.rows.all { it.books.isEmpty() } -> item(key = "error") {
                            EmptyState(
                                title = "这一页暂时不可用",
                                description = currentError,
                                actionLabel = "重试",
                                onAction = { viewModel.refreshExplore() },
                            )
                        }
                        isTagTab && tagQuery.value.isNotBlank() && current.rows.isNotEmpty() && visibleRows.isEmpty() -> item(key = "tag-filter-empty") {
                            EmptyState(
                                title = "没有匹配的标签",
                                description = "当前筛选没有命中标签，可以换个关键词或清空筛选。",
                                actionLabel = "清空筛选",
                                onAction = { tagQuery.value = "" },
                            )
                        }
                        current.rows.isEmpty() && current.loaded -> item(key = "empty") {
                            EmptyState(
                                title = "暂时没有内容",
                                description = if (state.selectedExploreTabId == ExploreFeed.TAB_TAGS) {
                                    "还没有可用的标签，先更新书目缓存或登录站点。"
                                } else {
                                    "下拉刷新可重试。"
                                },
                                actionLabel = "刷新",
                                onAction = { viewModel.refreshExplore() },
                            )
                        }
                        else -> {
                            items(
                                items = visibleRows,
                                key = { it.row.id },
                                contentType = { "explore-row" },
                            ) { row ->
                                ExploreRowSection(
                                    rowState = row,
                                    onOpenBook = { viewModel.openSearchBook(it) },
                                    onExpand = { viewModel.openExploreExpanded(row.row) },
                                    onRetry = viewModel::refreshExplore,
                                )
                            }
                        }
                    }
                }
                AppScrollBar(listState)
            }
        }
    }
}
