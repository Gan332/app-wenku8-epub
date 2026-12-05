package com.example.hyperreader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.hyperreader.MessageCard
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.ui.cover.CoverImage
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 探索页的一行榜单：行标题 + 横向封面轨道。
 *
 * 行标题右侧的箭头进入全屏展开页（LNR `ExpandableRowTitle`）；公开年/月榜与
 * 登录墙榜单可展开，首页推荐块不可展开。每行独立取数，加载 / 失败 / 空态
 * 都只作用于本行，不阻塞其它行。
 */
@Composable
internal fun ExploreRowSection(
    rowState: ExploreRowState,
    onOpenBook: (SearchBook) -> Unit,
    onExpand: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = UiDimens.touchMin)
                .clickable(enabled = rowState.row.expandable, onClick = onExpand),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                rowState.row.title,
                modifier = Modifier.weight(1f),
                fontSize = UiDimens.section,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (rowState.row.expandable) {
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = "展开${rowState.row.title}",
                    tint = tertiaryTextColor(),
                    modifier = Modifier.padding(start = UiDimens.spaceXS),
                )
            }
        }
        when {
            rowState.books.isNotEmpty() -> ExploreRowTrack(
                books = rowState.books,
                onOpenBook = onOpenBook,
            )
            rowState.busy -> ExploreRowSkeleton()
            rowState.failed -> Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS)) {
                Text(
                    rowState.message ?: "这一栏加载失败，下拉刷新可重试。",
                    fontSize = UiDimens.caption,
                    color = secondaryTextColor(),
                )
                TextButton(
                    text = "刷新全部栏目",
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }
            rowState.loaded -> Text(
                "这一栏暂时没有内容。",
                fontSize = UiDimens.caption,
                color = tertiaryTextColor(),
            )
            else -> ExploreRowSkeleton()
        }
    }
}

/** 横向封面轨道：滑一次吸附一张卡，两端渐隐提示还能继续滑。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExploreRowTrack(
    books: List<SearchBook>,
    onOpenBook: (SearchBook) -> Unit,
) {
    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalFadingEdge()
            .padding(bottom = LnrDimens.exploreRowBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(LnrDimens.exploreCardGap),
        flingBehavior = rememberSnapFlingBehavior(rowState),
    ) {
        itemsIndexed(books.take(EXPLORE_ROW_CARD_LIMIT), key = { _, book -> book.id }) { _, book ->
            ExploreBookCard(book = book, onClick = { onOpenBook(book) })
        }
    }
}

/**
 * 横排书卡：带描边的封面 + 固定两行标题，与 LNR 的 `ExploreBookCard` 同尺寸。
 *
 * 卡片尺寸取 `LnrDimens` 的探索令牌，标题预留高度用 [LnrDimens.exploreTitleHeightFactor]，
 * 保证行内卡片等高、数据到达时列表不跳位。
 */
@Composable
private fun ExploreBookCard(book: SearchBook, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val titleHeight = with(LocalDensity.current) { (UiDimens.section * LnrDimens.exploreTitleHeightFactor).toDp() }
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .width(EXPLORE_CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .pressableScale(interaction),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LnrDimens.cardCorner))
                .background(colors.surfaceContainerHigh)
                .border(
                    BorderStroke(UiDimens.hairline, colors.outline.copy(alpha = 0.22f)),
                    RoundedCornerShape(LnrDimens.cardCorner),
                )
                .padding(LnrDimens.exploreCoverInset),
        ) {
            CoverImage(
                url = book.coverUrl,
                contentDescription = book.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LnrDimens.exploreCoverHeight)
                    .clip(RoundedCornerShape(LnrDimens.coverCorner)),
                targetWidthDp = LnrDimens.exploreCoverWidth.value.toInt(),
            )
        }
        Column(
            modifier = Modifier.width(EXPLORE_CARD_WIDTH).padding(top = UiDimens.spaceS),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
        ) {
            Text(
                book.title,
                modifier = Modifier.height(titleHeight).wrapContentHeight(Alignment.Top),
                fontSize = UiDimens.section,
                lineHeight = UiDimens.section,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.author.isNotBlank()) {
                Text(
                    book.author,
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 单行骨架：封面与真实卡片同宽高，标题行数与真实卡片一致。
 *
 * 尺寸不一致会让数据到达时整行跳位（AGENTS §4.4 的骨架约束）。
 */
@Composable
private fun ExploreRowSkeleton() {
    ShimmerGroup {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = LnrDimens.exploreRowBottomPadding),
            horizontalArrangement = Arrangement.spacedBy(LnrDimens.exploreCardGap),
        ) {
            repeat(3) {
                Column(
                    modifier = Modifier.width(EXPLORE_CARD_WIDTH),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                ) {
                    ShimmerBlock(
                        Modifier
                            .fillMaxWidth()
                            .height(LnrDimens.exploreCoverHeight + LnrDimens.exploreCoverInset * 2),
                    )
                    ShimmerLine(heightDp = 16)
                    ShimmerLine(modifier = Modifier.fillMaxWidth(0.7f), heightDp = 16)
                    ShimmerLine(modifier = Modifier.fillMaxWidth(0.55f), heightDp = 12)
                }
            }
        }
    }
}

/** 横排轨道首屏最多展示的卡片数（LNR `slice(0..5)`）；完整列表在全屏展开页。 */
private const val EXPLORE_ROW_CARD_LIMIT = 6

/** 横排书卡总宽：封面宽 + 两侧内边距。 */
private val EXPLORE_CARD_WIDTH = LnrDimens.exploreCoverWidth + LnrDimens.exploreCoverInset * 2

/**
 * 全屏展开页（LNR `ExpandedPageScreen`）：某一行全部书目的纵向书卡列表。
 *
 * 顶部是本地筛选（完成度 / 字数），列表滚到接近末尾时自动追加下一页；
 * 公开年/月榜在行里已经是整页内容，不显示加载更多。
 */
@Composable
internal fun ExploreExpandedScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
) {
    val expanded = state.exploreExpanded ?: return
    val books = ExploreState.filterExpandedBooks(expanded.books, state.exploreExpandedFilter)
    val filterCounts = remember(expanded.books) { ExploreState.filterCounts(expanded.books) }
    val expandedError = expanded.error
    val listState = rememberLazyListState()
    // 换筛选后回到顶部：从 50 本的「全部」切到 2 本的「已完结」时，
    // 旧偏移会落在列表外，出现一段空白。
    LaunchedEffect(state.exploreExpandedFilter) { listState.scrollToItem(0) }

    LaunchedEffect(expanded.row.id) { listState.scrollToItem(0) }
    LaunchedEffect(listState, books.size, expanded.hasNext, expanded.loading) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                // 筛选后列表为空时不要继续翻页：否则会在没有任何可见项的空屏上
                // 反复请求后续页，既看不到进度也浪费全局限流额度。
                if (last >= 0 && books.isNotEmpty() && last >= books.size - 5) viewModel.appendExploreExpanded()
            }
    }

    Column(Modifier.fillMaxSize()) {
        ExploreFilterRow(
            selected = state.exploreExpandedFilter,
            counts = filterCounts,
            total = expanded.books.size,
            onSelect = viewModel::setExploreExpandedFilter,
        )
        PullToRefresh(
            // 只有「刷新第 1 页」显示顶部指示器；追加下一页用底部加载项，避免两处转圈。
            isRefreshing = expanded.loading && expanded.page == 0 && books.isNotEmpty(),
            onRefresh = viewModel::refreshExploreExpanded,
        ) {
            Box(Modifier.fillMaxSize()) {
                when {
                    books.isEmpty() && expanded.loading -> LoadingBlock("正在加载…")
                    books.isEmpty() && expandedError != null -> EmptyState(
                        title = "加载失败",
                        description = expandedError,
                        actionLabel = "重试",
                        onAction = { viewModel.refreshExploreExpanded() },
                    )
                    books.isEmpty() && expanded.books.isNotEmpty() -> EmptyState(
                        title = "没有符合条件的书",
                        description = "当前筛选下没有书目，换一个条件试试。",
                        actionLabel = "查看全部",
                        onAction = { viewModel.setExploreExpandedFilter(ExploreExpandedFilter.ALL) },
                    )
                    books.isEmpty() -> EmptyState(
                        title = "这个栏目暂时没有内容",
                        description = "下拉刷新可重试。",
                        actionLabel = "刷新",
                        onAction = { viewModel.refreshExploreExpanded() },
                    )
                    else -> Box(Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                top = UiDimens.spaceL,
                                bottom = UiDimens.spaceL,
                            ),
                            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                        ) {
                            items(books, key = { it.id }) { book ->
                                ExploreListCard(book = book, onClick = { viewModel.openSearchBook(book) })
                            }
                            if (expanded.loading && expanded.page > 0) {
                                item(key = "loading-more") {
                                    LoadingBlock("正在加载更多…")
                                }
                            } else if (expandedError != null) {
                                item(key = "load-error") {
                                    MessageCard(expandedError)
                                }
                            }
                        }
                        AppScrollBar(listState)
                    }
                }
            }
        }
    }
}

/** 展开页筛选条：本地过滤，不发请求。 */
@Composable
private fun ExploreFilterRow(
    selected: ExploreExpandedFilter,
    counts: Map<ExploreExpandedFilter, Int>,
    total: Int,
    onSelect: (ExploreExpandedFilter) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
    ) {
        itemsIndexed(ExploreExpandedFilter.entries, key = { _, filter -> filter.name }) { _, filter ->
            val active = filter == selected
            val count = counts[filter] ?: 0
            Box(
                modifier = Modifier
                    .heightIn(min = UiDimens.touchMin)
                    .clip(RoundedCornerShape(UiDimens.panelCorner))
                    .background(
                        if (active) MiuixTheme.colorScheme.surfaceContainerHigh
                        else MiuixTheme.colorScheme.surfaceContainer,
                    )
                    .border(
                        BorderStroke(
                            UiDimens.hairline,
                            if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MiuixTheme.colorScheme.outline.copy(alpha = 0.2f),
                        ),
                        RoundedCornerShape(UiDimens.panelCorner),
                    )
                    .clickable { onSelect(filter) }
                    .padding(horizontal = UiDimens.spaceM, vertical = UiDimens.spaceS),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    // 计数让筛选条本身说明「点下去有没有结果」；总数 0 时不画无意义的 0。
                    if (total > 0) "${filter.label} · $count" else filter.label,
                    fontSize = UiDimens.caption,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 展开页列表卡：封面在左、标题/作者/元信息在右，对齐 LNR `BookCardItem`。 */
@Composable
private fun ExploreListCard(book: SearchBook, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val titleHeight = with(LocalDensity.current) { (UiDimens.section * LnrDimens.exploreTitleHeightFactor).toDp() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UiDimens.panelCorner))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .pressableScale(interaction)
            .padding(LnrDimens.cardPadding),
        verticalAlignment = Alignment.Top,
    ) {
        CoverImage(
            url = book.coverUrl,
            contentDescription = book.title,
            modifier = Modifier
                .width(LnrDimens.coverWidth)
                .height(LnrDimens.coverHeight)
                .clip(RoundedCornerShape(LnrDimens.coverCorner)),
            targetWidthDp = LnrDimens.coverWidth.value.toInt(),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = LnrDimens.textGutter),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
        ) {
            Text(
                book.title,
                modifier = Modifier.height(titleHeight).wrapContentHeight(Alignment.Top),
                fontSize = UiDimens.section,
                fontWeight = FontWeight.SemiBold,
                lineHeight = UiDimens.section,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.author.isNotBlank()) {
                Text(
                    book.author,
                    fontSize = UiDimens.caption,
                    color = secondaryTextColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = listOfNotNull(
                book.status.takeIf { it.isNotBlank() },
                book.wordCount?.let { "${formatWordCount(it)} 字" },
                book.category.takeIf { it.isNotBlank() },
            )
            if (meta.isNotEmpty()) {
                Text(
                    meta.joinToString(" · "),
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 横滑行两端渐隐。
 *
 * 与 LNR `utils/Extentions.kt` 的 `fadingEdge` 同一做法：离屏合成 + `DstIn` 蒙版，
 * 两端用 `Color.White` 的 alpha 做遮罩（颜色本身被 `DstIn` 丢弃，只看 alpha）。
 * 滚动内容超出视口时不是硬切断，而是渐隐，提示「还能继续滑」。
 */
private fun Modifier.horizontalFadingEdge(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.horizontalGradient(
                0.01f to Color.Transparent,
                0.03f to Color.White,
                0.97f to Color.White,
                0.99f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
