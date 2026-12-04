package com.example.hyperreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.hyperreader.MessageCard
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.PullToRefresh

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
    // 切换标签页时回到顶部：三个标签页的行数差异很大，沿用旧偏移会落在半空。
    // 只在**本次组合内**真的换了 tab 时滚；从别的底部 tab 切回探索页时保留宿主持有的位置。
    val lastTabId = remember { mutableStateOf(state.selectedExploreTabId) }
    LaunchedEffect(state.selectedExploreTabId) {
        if (lastTabId.value != state.selectedExploreTabId) {
            listState.scrollToItem(0)
            lastTabId.value = state.selectedExploreTabId
        }
    }

    val sections = state.exploreSections
    val selectedIndex = sections.indexOfFirst { it.section.id == state.selectedExploreTabId }
        .coerceAtLeast(0)
    val section = sections.getOrNull(selectedIndex)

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
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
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
                        current.rows.isEmpty() && current.loaded -> item(key = "empty") {
                            EmptyState(
                                title = "暂时没有内容",
                                description = if (state.selectedExploreTabId == com.example.hyperreader.core.ExploreFeed.TAB_TAGS) {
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
                                items = ExploreState.visibleRows(state, current),
                                key = { it.row.id },
                            ) { row ->
                                ExploreRowSection(
                                    rowState = row,
                                    onOpenBook = { viewModel.openSearchBook(it) },
                                    onExpand = { viewModel.openExploreExpanded(row.row) },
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
