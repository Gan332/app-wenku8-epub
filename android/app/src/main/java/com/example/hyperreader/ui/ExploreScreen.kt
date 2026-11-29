package com.example.hyperreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.hyperreader.MessageCard
import com.example.hyperreader.core.ExplorePage
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.ui.cover.CoverImage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 探索页（0.19.0 起在 LNR 信息结构上重做 MiuiX 视觉）。
 *
 * 结构：标题区（标题 + 搜索入口）→ 分区（本地书目 / 榜单 / 标签），
 * 每个分区都是「标题行 + 内容」；榜单分区里每行是**横向滑动书卡**，
 * 行尾箭头进入全屏榜单展开页（`ExploreExpandedScreen`，对应 LNR 的 `ExpandedPage`）。
 *
 * 视觉结构：主视觉搜索入口 → 本地索引状态 → 榜单标签 → 带序号的封面轨道。
 * 封面尺寸与间距按 UiDimens 的探索令牌，不复制 LNR 的 Material 卡片参数。
 *
 * 数据来源与合规边界不变：年度/月度榜单走匿名公开页，排行榜与官方标签走用户本人会话
 * （AGENTS §4.2 / §4.5.2）。
 */
@Composable
fun ExploreScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onLogin: () -> Unit,
    onGoToCatalog: () -> Unit,
    onOpenSearch: () -> Unit,
    /**
     * 探索页滚动位置由宿主持有（`StudioApp` 按 tab 缓存），
     * 避免切走 tab 再回来时列表跳回顶部。
     */
    listState: LazyListState,
) {
    // 进入探索页即自动抓取公开榜（AGENTS §4.5）；只触发一次，切回 tab 不重复请求。
    LaunchedEffect(Unit) { viewModel.ensureExploreLoaded() }
    // 换页不重置滚动位置：榜单切换器就在页顶，强制回顶会把用户刚点的标签滚出视野；
    // 榜单变短时 LazyColumn 会自行夹紧滚动位置。
    // 下拉刷新：对应 LNR ExplorePage 的 PullToRefreshBox。MiuiX 0.9.4 自带 PullToRefresh，
    // 之前 ExploreExpandedScreen 注释说「没有等价组件」是误判。
    PullToRefresh(
        // 首次加载用列表内骨架，不再叠加下拉刷新指示器（避免两套加载提示）。
        isRefreshing = state.exploreRefreshing,
        // 没有选中榜单一律回落到第一个（ViewModel 里同样兜底）：首屏尚未加载时
        // activeExplorePage 还是 null，下拉手势不该静默失效。
        onRefresh = viewModel::refreshExplore,
    ) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                // 左右内边距由宿主给一次（StudioApp 的 Column 已 padding(pagePadding)）。
                // 这里再写一遍的话实际左右各 32dp，与书架页的 16dp 不一致。
                contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
            ) {
                item(key = "header") { ExploreTitleRow(onOpenSearch = onOpenSearch) }

                item(key = "catalog") {
                    CatalogSectionCard(state = state, onGoToCatalog = onGoToCatalog)
                }

                if (!state.loggedIn) {
                    item(key = "login-hint") { LoginHintCard(onLogin = onLogin) }
                }

                // 榜单切换用 TabRow（对应 LNR 的 PrimaryTabRow）。
                // 形状差异：LNR 的 Material TabRow 用「下划线指示器」，MiuiX TabRow 用
                // 「选中项胶囊高亮」且没有指示器插槽，本工程界面统一 MiuiX，故不复刻下划线；
                // 行高取触摸下限 48dp（MiuiX 默认 42dp，LNR 的 Tab 是 48dp）。
                item(key = "page-switcher") {
                    val pages = viewModel.explorePages
                    val selectedPageId = state.activeExplorePage?.id
                        ?: pages.firstOrNull { state.loggedIn || !it.requiresAuth }?.id
                    val selectedIndex = pages.indexOfFirst { it.id == selectedPageId }.coerceAtLeast(0)
                    // MiuiX TabRow 的项宽是固定值（默认 76dp），装不下「今日更新」「2026 年度精选」
                    // 这样的标签就会省略成「今日更…」。按最长标题实测后把 min/max 一起放宽，
                    // 项宽仍然统一，只是整行更宽、继续横向滚动。
                    val tabWidth = rememberExploreTabWidth(pages)
                    TabRow(
                        tabs = pages.map { it.title },
                        selectedTabIndex = selectedIndex,
                        onTabSelected = { index -> pages.getOrNull(index)?.let { page -> viewModel.loadExplore(page) } },
                        modifier = Modifier.fillMaxWidth(),
                        minWidth = tabWidth,
                        maxWidth = tabWidth,
                        height = UiDimens.touchMin,
                    )
                }

                if (state.exploreBusy && state.exploreRows.isEmpty()) {
                    item(key = "explore-loading") { ExploreRowsSkeleton() }
                }

                // 标签结果放在榜单之前：点标签后用户正在等待这组结果，
                // 不应被整条榜单轨道推到首屏之外。
                state.activeTag?.let { activeTag ->
                    item(key = "tag-results") {
                        TagResultSection(
                            tag = activeTag,
                            books = state.tagResults,
                            busy = state.tagBusy,
                            message = state.tagMessage,
                            onOpenBook = { viewModel.openSearchBook(it) },
                        )
                    }
                }

                itemsIndexed(state.exploreRows, key = { index, row -> row.expandedPageId ?: "row-$index" }) { _, row ->
                    val page = row.expandedPageId?.let { id -> viewModel.explorePages.firstOrNull { it.id == id } }
                        ?: state.activeExplorePage
                    ExploreRowSection(
                        title = row.title,
                        books = row.books,
                        loading = state.exploreBusy,
                        onOpenBook = { viewModel.openSearchBook(it) },
                        onMore = page?.let { target -> { viewModel.openExploreExpanded(target) } },
                    )
                }

                // 有错误提示时不再叠一屏「还没有可浏览的内容」：那会把“被拦截/解析失败”
                // 误报成“本地没有内容”。
                if (!state.exploreBusy && state.exploreRows.isEmpty() && state.catalogSize == 0 && state.exploreMessage == null) {
                    item(key = "empty") {
                        EmptyState(
                            title = "还没有可浏览的内容",
                            description = "更新本地书目缓存，或在设置里配置中继后再来。",
                            actionLabel = "前往设置",
                            onAction = onGoToCatalog,
                        )
                    }
                }

                // —— 标签浏览（0.14.x 起，官方标签需登录，未登录回落到本地索引）——
                if (state.exploreTags.isNotEmpty()) {
                    item(key = "tags") {
                        TagSection(
                            tags = state.exploreTags,
                            activeTag = state.activeTag,
                            onSelect = viewModel::selectTag,
                            onClear = viewModel::clearTag,
                        )
                    }
                }

                state.exploreMessage?.let { message -> item(key = "explore-message") { MessageCard(message) } }
            }
            AppScrollBar(listState)
        }
    }
}

/** MiuiX `TabItem` 在标签文字左右各留 12dp（库内常量，未公开为 token）。 */
private val EXPLORE_TAB_ITEM_PADDING = 12.dp

/**
 * 榜单切换标签的项宽：按**最长标题**实测，而不是用 MiuiX 的默认固定宽度。
 *
 * 缺陷背景：MiuiX `TabRow` 默认项宽 76dp，且标签只显示一行、超出即省略；
 * 榜单标题里的「今日更新」「热门轻小说」「2026 年度精选」都超过这个宽度，
 * 首屏标签会变成「今日更…」。这里用与 `TabItem` 相同的字号（body1）和
 * 选中态字重（Bold）测量，再补上它内部的左右内边距——系统字体放大时
 * `Density.fontScale` 变化会触发重测，不会再次截断。
 */
@Composable
private fun rememberExploreTabWidth(pages: List<ExplorePage>): Dp {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val textStyle = MiuixTheme.textStyles.body1
    return remember(pages, textStyle, density) {
        val longest = pages.maxOfOrNull { page ->
            textMeasurer.measure(
                text = AnnotatedString(page.title),
                style = textStyle.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
            ).size.width
        } ?: 0
        with(density) { longest.toDp() } + EXPLORE_TAB_ITEM_PADDING * 2
    }.coerceAtLeast(TabRowDefaults.TabRowMinWidth)
}

/**
 * 探索页主视觉：不重复顶栏页名，只提供来源说明与站内搜索入口。
 */
@Composable
private fun ExploreTitleRow(onOpenSearch: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
        ) {
            Text(
                "发现下一段故事",
                fontSize = UiDimens.title,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "公开榜单无需登录，搜索使用你自己的会话。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
        }
        Button(
            onClick = onOpenSearch,
            cornerRadius = UiDimens.panelCorner,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(com.example.hyperreader.R.drawable.search_24px),
                contentDescription = null,
                modifier = Modifier.size(UiDimens.spaceL),
            )
            Spacer(Modifier.size(UiDimens.spaceXS))
            Text("搜索")
        }
    }
}

/** 未登录提示：榜单与官方标签需要会话，站内搜索同理（AGENTS §4.2）。 */
@Composable
private fun LoginHintCard(onLogin: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "登录后可查看排行榜、站内搜索与官方标签",
            modifier = Modifier.weight(1f),
            fontSize = UiDimens.caption,
            color = secondaryTextColor(),
        )
        TextButton(
            text = "登录",
            onClick = onLogin,
            modifier = Modifier.heightIn(min = UiDimens.touchMin),
        )
    }
}

/** 榜单骨架：分区头按 48dp 触控高度、书卡按真实封面与标题行占位，数据到达时不跳位。 */
@Composable
private fun ExploreRowsSkeleton() {
    ShimmerGroup {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            ShimmerBlock(Modifier.fillMaxWidth(0.35f).height(UiDimens.touchMin))
            Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                repeat(2) {
                    Column(
                        modifier = Modifier.width(EXPLORE_CARD_WIDTH),
                        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                    ) {
                        ShimmerBlock(Modifier.fillMaxWidth().height(UiDimens.exploreCoverHeight))
                        ShimmerLine(heightDp = 12)
                        ShimmerLine(modifier = Modifier.fillMaxWidth(0.7f), heightDp = 12)
                    }
                }
            }
        }
    }
}

/** 本地书目分区：缓存规模、更新时间与入口。 */
@Composable
private fun CatalogSectionCard(state: StudioUiState, onGoToCatalog: () -> Unit) {
    val updated = state.catalogUpdatedAt.takeIf { it > 0 }
        ?.let { "上次更新 ${java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}" }
        ?: "尚未更新"
    Card(
        Modifier.fillMaxWidth(),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceM),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS)) {
                Text("本地书目", fontSize = UiDimens.captionSmall, color = secondaryTextColor(), fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        state.catalogSize.toString(),
                        fontSize = UiDimens.title,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        " 本可用",
                        fontSize = UiDimens.caption,
                        color = secondaryTextColor(),
                        modifier = Modifier.padding(bottom = UiDimens.spaceXXS),
                    )
                }
                Text(
                    "$updated · 断网也能搜索",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
                state.catalogProgress?.let { (done, total) ->
                    Text("正在抓取 $done / $total", fontSize = UiDimens.captionSmall, color = MiuixTheme.colorScheme.primary)
                }
            }
            TextButton(
                text = if (state.catalogSize == 0) "建立索引" else "管理",
                onClick = onGoToCatalog,
                modifier = Modifier.heightIn(min = UiDimens.touchMin),
            )
        }
    }
}

/**
 * 榜单分区：标题行 + 序号封面轨道 + 行尾进入完整榜单。
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ExploreRowSection(
    title: String,
    books: List<SearchBook>,
    onOpenBook: (SearchBook) -> Unit,
    onMore: (() -> Unit)?,
    loading: Boolean = false,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(UiDimens.spaceXXS)
                    .clip(RoundedCornerShape(UiDimens.spaceXXS))
                    .background(MiuixTheme.colorScheme.primary),
            )
            Text(
                title,
                modifier = Modifier.weight(1f).padding(start = UiDimens.spaceS),
                fontSize = UiDimens.section,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onMore != null) {
                IconButton(onClick = onMore, modifier = Modifier.size(UiDimens.touchMin)) {
                    Icon(
                        imageVector = ImageVector.vectorResource(com.example.hyperreader.R.drawable.arrow_forward_24px),
                        contentDescription = "查看全部 $title",
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (books.isEmpty()) {
            if (loading) {
                ShimmerGroup {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = UiDimens.spaceL),
                        horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
                    ) {
                        repeat(3) {
                            ShimmerBlock(
                                Modifier
                                    .width(UiDimens.exploreCardWidth)
                                    .height(UiDimens.exploreCoverHeight),
                            )
                        }
                    }
                }
            } else {
                EmptyState(title = "这一栏暂时没有内容")
            }
        } else {
            val rowState = rememberLazyListState()
            LazyRow(
                state = rowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalFadingEdge()
                    .padding(bottom = UiDimens.spaceL),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
                // LNR 用 rememberSnapFlingBehavior：横滑一次吸附一张卡，不会停在半张卡上。
                flingBehavior = rememberSnapFlingBehavior(rowState),
            ) {
                itemsIndexed(books, key = { _, book -> book.id }) { index, book ->
                    ExploreBookCard(book = book, rank = index + 1, onClick = { onOpenBook(book) })
                }
            }
        }
    }
}

/**
 * 横排书卡：带描边的封面浮层 + 左上角排名 + 固定两行标题。
 */
@Composable
private fun ExploreBookCard(book: SearchBook, rank: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val titleHeight = with(LocalDensity.current) { (UiDimens.caption * LnrDimens.exploreTitleHeightFactor).toDp() }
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
                .clip(RoundedCornerShape(UiDimens.panelCorner))
                .background(colors.surfaceContainerHigh)
                .border(BorderStroke(UiDimens.hairline, colors.outline.copy(alpha = 0.22f)), RoundedCornerShape(UiDimens.panelCorner))
                .padding(UiDimens.spaceXXS),
        ) {
            CoverImage(
                url = book.coverUrl,
                contentDescription = book.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(UiDimens.exploreCoverHeight)
                    .clip(RoundedCornerShape(UiDimens.panelCorner - UiDimens.spaceXXS)),
                targetWidthDp = UiDimens.exploreCoverWidth.value.toInt(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(UiDimens.spaceXS)
                    .clip(RoundedCornerShape(UiDimens.cardCorner))
                    .background(colors.surface)
                    .padding(horizontal = UiDimens.spaceXS, vertical = UiDimens.spaceXXS),
            ) {
                Text(
                    rank.toString().padStart(2, '0'),
                    fontSize = UiDimens.badge,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Column(
            modifier = Modifier.width(EXPLORE_CARD_WIDTH).padding(top = UiDimens.spaceS),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
        ) {
            Text(
                book.title,
                modifier = Modifier.height(titleHeight).wrapContentHeight(Alignment.Top),
                fontSize = UiDimens.caption,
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

/** 横排书卡总宽。 */
private val EXPLORE_CARD_WIDTH = UiDimens.exploreCardWidth

/** 标签分区：横向标签行，选中态带勾。 */
@Composable
private fun TagSection(tags: List<String>, activeTag: String?, onSelect: (String) -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        SectionHeader("按标签浏览", trailing = if (activeTag != null) ({ TextButton(text = "清除", onClick = onClear) }) else null)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            items(tags, key = { it }) { tag ->
                val selected = tag == activeTag
                Box(
                    modifier = Modifier
                        .heightIn(min = UiDimens.touchMin)
                        .clip(RoundedCornerShape(UiDimens.panelCorner))
                        .background(
                            if (selected) MiuixTheme.colorScheme.surfaceContainerHigh
                            else MiuixTheme.colorScheme.surfaceContainer,
                        )
                        .border(
                            BorderStroke(
                                UiDimens.hairline,
                                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MiuixTheme.colorScheme.outline.copy(alpha = 0.2f),
                            ),
                            RoundedCornerShape(UiDimens.panelCorner),
                        )
                        .clickable { onSelect(tag) }
                        .padding(horizontal = UiDimens.spaceM, vertical = UiDimens.spaceS),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (selected) "✓ $tag" else tag,
                        fontSize = UiDimens.caption,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/**
 * 标签结果区：与榜单书行同构，用纵向行承载站点结果。
 *
 * 这里不再起第二个网络请求；[StudioViewModel.selectTag] 已经把本地结果立即写入，
 * 登录后再由服务端结果合并覆盖。
 */
@Composable
private fun TagResultSection(
    tag: String,
    books: List<SearchBook>,
    busy: Boolean,
    message: String?,
    onOpenBook: (SearchBook) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        SectionHeader("标签 · $tag")
        when {
            books.isNotEmpty() -> TagResultList(books = books, onOpenBook = onOpenBook)
            busy -> LoadingBlock("正在从站点补齐…")
            message != null -> MessageCard(message)
            else -> EmptyState(
                title = "这个标签下还没有本地书目",
                description = "登录后会尝试从站点补齐；也可以先更新本地书目缓存。",
            )
        }
        if (busy && books.isNotEmpty()) LoadingBlock("正在从站点补齐…")
        if (message != null && books.isNotEmpty()) MessageCard(message)
    }
}

/**
 * 标签结果行：探索页外层已经是 LazyColumn，这里不再嵌一层可滚列表（无法测高）。
 * 只展示前 [TAG_RESULT_VISIBLE_LIMIT] 条，其余在提示里说明，避免一次构建站点全量结果。
 */
@Composable
private fun TagResultList(books: List<SearchBook>, onOpenBook: (SearchBook) -> Unit) {
    val shown = books.take(TAG_RESULT_VISIBLE_LIMIT)
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        // 固定 [TAG_RESULT_VISIBLE_LIMIT] 行，直接 Column 比再嵌一个 LazyColumn 更轻；高度不会失控。
        shown.forEach { book -> TagBookRow(book = book, onClick = { onOpenBook(book) }) }
        if (books.size > shown.size) {
            Text(
                "还有 ${books.size - shown.size} 本未显示",
                fontSize = UiDimens.captionSmall,
                color = tertiaryTextColor(),
            )
        }
    }
}

/** 标签结果最多展示的行数；超出部分只给提示，避免把整个探索页拉得过长。 */
private const val TAG_RESULT_VISIBLE_LIMIT = 8

/** 标签结果行：封面 + 书名/作者 + 分类，整行可点进详情。 */
@Composable
private fun TagBookRow(book: SearchBook, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceS),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = book.coverUrl,
                contentDescription = book.title,
                modifier = Modifier
                    .width(UiDimens.exploreCoverWidth)
                    .height(UiDimens.exploreCoverHeight)
                    .clip(RoundedCornerShape(UiDimens.cardCorner)),
                targetWidthDp = UiDimens.exploreCoverWidth.value.toInt(),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
            ) {
                Text(
                    book.title,
                    fontSize = UiDimens.bodyStrong,
                    fontWeight = FontWeight.Bold,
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
                if (book.category.isNotBlank()) {
                    Text(book.category, fontSize = UiDimens.captionSmall, color = tertiaryTextColor())
                }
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
