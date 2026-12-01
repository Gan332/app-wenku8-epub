package com.example.hyperreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.example.hyperreader.MessageCard
import top.yukonga.miuix.kmp.basic.PullToRefresh

/**
 * 探索页（0.19.0 全量重构）。
 *
 * 信息架构：两个匿名公开分区同屏展示——**年度精选**（当前年往前 5 年，每年一行）与
 * **月度新书**（当前月往前 3 月，每月一行），每行横向滑动、互不阻塞。
 * 不再有 TabRow 切换与全屏展开页：一屏之内纵向浏览全部行即可。
 *
 * 取数边界（AGENTS §4.5）：分区与行定义来自书源的
 * [com.example.hyperreader.core.ExploreSectionSource]，走**无会话**公开链路；
 * 标签增强（`tags.php`）与站内搜索才使用用户本人会话。
 *
 * 页名与搜索入口都在顶栏（`PageChrome` / `StudioApp`），页内不再画大标题。
 * 选中标签时只显示标签结果，榜单分区暂时收起，避免两套结果抢注意力。
 */
@Composable
fun ExploreScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onGoToCatalog: () -> Unit,
    /**
     * 探索页滚动位置由宿主持有（`StudioApp` 按 tab 缓存），
     * 避免切走 tab 再回来时列表跳回顶部。
     */
    listState: LazyListState,
) {
    // 进入探索页即自动抓取公开榜（AGENTS §4.5）；只触发一次，切回 tab 不重复请求。
    LaunchedEffect(Unit) { viewModel.ensureExploreLoaded() }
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
                contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
            ) {
                item(key = "catalog") {
                    ExploreCatalogCard(state = state, onGoToCatalog = onGoToCatalog)
                }

                // —— 标签浏览（0.14.x 起，官方标签需登录，未登录回落到本地索引）——
                if (state.exploreTags.isNotEmpty()) {
                    item(key = "tags") {
                        ExploreTagSection(
                            tags = state.exploreTags,
                            activeTag = state.activeTag,
                            onSelect = viewModel::selectTag,
                            onClear = viewModel::clearTag,
                        )
                    }
                }

                // 补全进度与整轮提示放在榜单之前：它是全局状态，放在列表末尾会被 8 行推得很远。
                state.exploreMessage?.let { message ->
                    item(key = "explore-message") { MessageCard(message) }
                }

                val activeTag = state.activeTag
                if (activeTag != null) {
                    item(key = "tag-results") {
                        ExploreTagResultSection(
                            tag = activeTag,
                            books = state.tagResults,
                            busy = state.tagBusy,
                            message = state.tagMessage,
                            onOpenBook = { viewModel.openSearchBook(it) },
                        )
                    }
                } else {
                    state.exploreSections.forEach { section ->
                        item(key = "section-${section.section.id}") {
                            SectionHeader(title = section.section.title, minRowHeight = true)
                        }
                        items(section.rows, key = { it.row.id }) { row ->
                            ExploreRowSection(
                                rowState = row,
                                onOpenBook = { viewModel.openSearchBook(it) },
                            )
                        }
                    }
                }
            }
            AppScrollBar(listState)
        }
    }
}
