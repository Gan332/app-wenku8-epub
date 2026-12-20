package com.example.hyperreader.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.hyperreader.R
import com.example.hyperreader.core.ExploreBookDetail
import com.example.hyperreader.core.ExploreBookSeed
import com.example.hyperreader.model.Chapter
import com.example.hyperreader.settings.EpubEngine
import com.example.hyperreader.ui.cover.CoverImage
import com.example.hyperreader.ui.cover.CoverViewerDialog
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 探索页书籍详情：**全屏独立页面**，与创建导出流程彻底分开。
 *
 * 0.19.0 起版式对齐 LNR `DetailScreen`：
 * - 封面 + 书名 + 作者/状态/字数的主视觉，不再把书籍档案、标签、简介、目录
 *   全部套进一张张大卡片；
 * - 加入书架 / 作品信息 / 同作者 / 导出四个等宽快捷操作；
 * - 简介默认 4 行，可展开；
 * - 目录按卷分组，卷头可折叠；章节搜索在过滤后再分组；
 * - 右下角固定「开始阅读 / 继续阅读」，内容底部预留按钮高度，避免遮住末章。
 *
 * 数据来自 [ExploreBookDetail]（只调公开 API，见 `ExploreDetailRepository`）。
 * 页面自己不发起任何请求：加载/重试都走 [StudioViewModel]。
 *
 * @param detail 接口返回的完整数据；为 null 时用 [seed] 先渲染标题/作者等已知字段。
 * @param seed 进入页面时已有的信息（点击来源的榜单/索引条目）。
 * @param hasReadingProgress 是否已有在线阅读进度，决定悬浮按钮文案。
 * @param onShelf 是否已在书架；由宿主实时计算，加入后按钮立即变为「已在书架」。
 */
@Composable
fun ExploreDetailScreen(
    seed: ExploreBookSeed?,
    detail: ExploreBookDetail?,
    loading: Boolean,
    error: String?,
    /** 页内返回已由顶栏接管（0.19.0-alpha05）；保留参数以维持调用契约。 */
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onRetry: () -> Unit,
    onAddToShelf: () -> Unit,
    onReadOnline: () -> Unit,
    onSameAuthor: () -> Unit,
    onTagClick: (String) -> Unit,
    /** 点目录里的某一章直接在线读这一章（0.18.0）。 */
    onReadChapter: (Chapter) -> Unit = {},
    /** 直接用指定引擎导出 EPUB（弹层里两个按钮各对应一个引擎）。 */
    onExport: (EpubEngine) -> Unit = {},
    /** 哔哩轻小说暂不支持导出与同作者聚合；为 false 时隐藏这两个入口。 */
    supportsWenku8Extras: Boolean = true,
    hasReadingProgress: Boolean = false,
    onShelf: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val book = detail?.book
    val title = book?.title ?: seed?.title.orEmpty()
    val author = book?.author ?: seed?.author.orEmpty()
    val category = book?.category ?: seed?.category.orEmpty()
    val coverUrl = book?.coverUrl ?: seed?.coverUrl
    val summary = book?.summary.orEmpty()
    val tags = book?.tags.orEmpty()
    val status = (book?.status ?: seed?.status.orEmpty()).ifBlank { if (book?.isComplete == true) "完结" else "" }
    val wordCount = book?.wordCount ?: seed?.wordCount
    val updatedAt = book?.updatedAt ?: seed?.updatedAt.orEmpty()
    val latestChapter = book?.latestChapter.orEmpty()
    val bookId = book?.id ?: seed?.id.orEmpty()
    val sourceLabel = if (com.example.hyperreader.core.BilinovelIds.isBilinovel(bookId)) {
        "哔哩轻小说"
    } else {
        "Wenku8 轻小说文库"
    }
    val tagChips = remember(category, tags) {
        (listOf(category) + tags)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    var showCover by remember(bookId) { mutableStateOf(false) }
    var showInfo by remember(bookId) { mutableStateOf(false) }
    var showExport by remember(bookId) { mutableStateOf(false) }
    var chapterQuery by rememberSaveable(bookId) { mutableStateOf("") }
    var summaryExpanded by rememberSaveable(bookId) { mutableStateOf(false) }

    val chapters = detail?.chapters.orEmpty()
    val filteredCount = remember(chapters, chapterQuery) { ChapterPreview.filter(chapters, chapterQuery).size }
    val volumes = remember(chapters, chapterQuery) { ChapterVolumes.grouped(chapters, chapterQuery) }
    val volumeExpanded = remember(bookId) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(chapterQuery) { volumeExpanded.clear() }

    val fullFailure = detail == null && seed == null && !loading && error != null
    if (fullFailure) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                title = "无法加载书籍详情",
                description = error,
                actionLabel = "重试",
                onAction = onRetry,
            )
        }
        return
    }

    val emptyLoading = loading && detail == null && seed == null
    // `error` 是详情接口整体失败；`indexError` 是目录页单独失败。两者都就地提示，
    // 不把已经拿到的书籍信息整页丢掉（AGENTS §4.6 的降级要求）。
    val inlineError = if (detail == null) error else detail.indexError
    val listState = rememberLazyListState()

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // 左右内边距由宿主给一次（StudioApp 的 Column 已 padding(pagePadding)）。
            // 底部额外留出悬浮按钮的高度，最后一章不会被「开始阅读」挡住。
            contentPadding = PaddingValues(
                top = UiDimens.spaceL,
                bottom = LnrDimens.detailFabInset + UiDimens.touchMin + UiDimens.spaceL,
            ),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
        ) {
            if (emptyLoading) {
                item(key = "skeleton") { DetailSkeleton() }
            } else {
                item(key = "hero") {
                    DetailHero(
                        title = title,
                        author = author,
                        status = status,
                        latestChapter = latestChapter,
                        wordCount = wordCount,
                        updatedAt = updatedAt,
                        coverUrl = coverUrl,
                        onCoverClick = { showCover = true },
                    )
                }

                if (tagChips.isNotEmpty()) {
                    item(key = "tags") {
                        DetailTags(tags = tagChips, onTagClick = onTagClick)
                    }
                }

                item(key = "quick-actions") {
                    DetailQuickActions(
                        onShelf = onShelf,
                        canAddToShelf = detail != null && !onShelf,
                        supportsWenku8Extras = supportsWenku8Extras,
                        canSameAuthor = bookId.isNotBlank(),
                        canExport = chapters.isNotEmpty(),
                        onAddToShelf = onAddToShelf,
                        onShowInfo = { showInfo = true },
                        onSameAuthor = onSameAuthor,
                        onShowExport = { showExport = true },
                    )
                }

                if (inlineError != null && !loading) {
                    item(key = "error") {
                        DetailErrorNotice(message = inlineError, onRetry = onRetry)
                    }
                }

                // 有 seed 时先用已知字段铺满首屏，只在快捷操作下方留一个加载指示；
                // 不再让骨架和转圈同屏出现（AGENTS §4.4 状态呈现）。
                if (loading && detail == null) {
                    item(key = "refreshing") { LoadingBlock("正在获取完整详情…") }
                }

                item(key = "intro") {
                    DetailIntroduction(
                        summary = summary,
                        loading = loading && detail == null,
                        expanded = summaryExpanded,
                        onToggle = { summaryExpanded = !summaryExpanded },
                    )
                }

                item(key = "toc-header") {
                    DetailTocHeader(
                        chapterCount = chapters.size,
                        filteredCount = filteredCount,
                        loading = loading && detail == null,
                        query = chapterQuery,
                        onQueryChange = { chapterQuery = it },
                    )
                }

                when {
                    chapters.isEmpty() -> item(key = "toc-empty") {
                        Text(
                            text = when {
                                loading && detail == null -> "正在获取目录…"
                                inlineError != null -> "目录加载失败，可点上方「重试」重新获取。"
                                else -> "源站没有返回章节目录。"
                            },
                            fontSize = UiDimens.body,
                            color = tertiaryTextColor(),
                        )
                    }

                    volumes.isEmpty() -> item(key = "toc-no-match") {
                        Text("没有匹配的章节。", fontSize = UiDimens.body, color = tertiaryTextColor())
                    }

                    else -> volumes.forEach { volume ->
                        val expanded = volumeExpanded[volume.title] ?: true
                        item(key = "volume-${volume.title}") {
                            VolumeHeader(
                                volume = volume,
                                expanded = expanded,
                                onToggle = { volumeExpanded[volume.title] = !expanded },
                            )
                        }
                        if (expanded) {
                            items(
                                items = volume.chapters,
                                key = { chapter -> "chapter-${volume.title}-${chapter.id}" },
                            ) { chapter ->
                                ChapterRow(
                                    chapter = chapter,
                                    onClick = { onReadChapter(chapter) },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(Motion.duration()),
                                        placementSpec = tween(Motion.duration()),
                                        fadeOutSpec = tween(Motion.duration(UiDimens.MOTION_FAST)),
                                    ),
                                )
                            }
                        }
                    }
                }

                item(key = "footer") {
                    Text(
                        "本页面只读取源站公开信息，不经过导出解析流程。",
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                    )
                }
            }
        }
        AppScrollBar(listState)

        // 目录/详情还没回来时不显示主按钮：此时 onReadOnline 没有可用的 Book，点了也不会打开阅读器。
        if (!emptyLoading && detail != null && bookId.isNotBlank()) {
            Button(
                onClick = onReadOnline,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = LnrDimens.detailFabInset, bottom = LnrDimens.detailFabInset)
                    .heightIn(min = UiDimens.touchMin),
                cornerRadius = UiDimens.panelCorner,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.play_arrow_24px),
                    contentDescription = null,
                    modifier = Modifier.size(LnrDimens.detailQuickActionIcon),
                )
                Spacer(Modifier.width(UiDimens.spaceXS))
                Text(if (hasReadingProgress) "继续阅读" else "开始阅读")
            }
        }
    }

    if (showCover && coverUrl != null) {
        CoverViewerDialog(url = coverUrl, title = title, onDismiss = { showCover = false })
    }
    DetailInfoSheet(
        show = showInfo,
        title = title,
        status = status,
        wordCount = wordCount,
        updatedAt = updatedAt,
        chapterCount = chapters.size,
        latestChapter = latestChapter,
        tags = tagChips,
        sourceLabel = sourceLabel,
        onDismiss = { showInfo = false },
    )
    DetailExportSheet(
        show = showExport,
        bookTitle = title,
        canExport = chapters.isNotEmpty(),
        onExport = onExport,
        onDismiss = { showExport = false },
    )
}

/** LNR `BookCardBlock`：122×178 封面 + 书名/作者/状态/字数的主视觉。 */
@Composable
private fun DetailHero(
    title: String,
    author: String,
    status: String,
    latestChapter: String,
    wordCount: Long?,
    updatedAt: String,
    coverUrl: String?,
    onCoverClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = LnrDimens.detailHeroVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(LnrDimens.detailHeroGap),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(LnrDimens.detailCoverWidth)
                .height(LnrDimens.detailCoverHeight)
                .clip(RoundedCornerShape(LnrDimens.coverCorner))
                .background(colors.surfaceContainer)
                .clickable(enabled = coverUrl != null, onClick = onCoverClick),
        ) {
            CoverImage(
                url = coverUrl,
                contentDescription = if (coverUrl != null) "查看《${title.ifBlank { "未命名" }}》封面" else null,
                modifier = Modifier.fillMaxSize(),
                targetWidth = LnrDimens.detailCoverWidth,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
        ) {
            Text(
                title.ifBlank { "未命名" },
                fontSize = UiDimens.display,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (author.isNotBlank()) {
                Text(
                    author,
                    fontSize = UiDimens.caption,
                    color = colors.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status.isNotBlank()) {
                Text(
                    status,
                    fontSize = UiDimens.captionSmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val meta = buildList {
                wordCount?.let { add("${formatWordCount(it)} 字") }
                updatedAt.takeIf { it.isNotBlank() }?.let { add("更新 $it") }
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, fontSize = UiDimens.captionSmall, color = secondaryTextColor())
            }
            if (latestChapter.isNotBlank()) {
                Text(
                    "最新：$latestChapter",
                    fontSize = UiDimens.captionSmall,
                    color = secondaryTextColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 分类 + 标签合并成一行胶囊；点击进入探索页对应标签。 */
@Composable
private fun DetailTags(tags: List<String>, onTagClick: (String) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
    ) {
        items(tags, key = { it }) { tag ->
            StudioChip(label = tag, selected = false, onClick = { onTagClick(tag) })
        }
    }
}

/** LNR `QuickOperationsBlock`：等宽、72dp 高的快捷操作。 */
@Composable
private fun DetailQuickActions(
    onShelf: Boolean,
    canAddToShelf: Boolean,
    supportsWenku8Extras: Boolean,
    canSameAuthor: Boolean,
    canExport: Boolean,
    onAddToShelf: () -> Unit,
    onShowInfo: () -> Unit,
    onSameAuthor: () -> Unit,
    onShowExport: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
    ) {
        DetailQuickAction(
            iconRes = R.drawable.outline_bookmark_24px,
            label = if (onShelf) "已在书架" else "加入书架",
            enabled = canAddToShelf,
            onClick = onAddToShelf,
            modifier = Modifier.weight(1f),
        )
        DetailQuickAction(
            iconRes = R.drawable.info_24px,
            label = "作品信息",
            enabled = true,
            onClick = onShowInfo,
            modifier = Modifier.weight(1f),
        )
        if (supportsWenku8Extras) {
            DetailQuickAction(
                iconRes = R.drawable.account_circle_24px,
                label = "同作者",
                enabled = canSameAuthor,
                onClick = onSameAuthor,
                modifier = Modifier.weight(1f),
            )
            DetailQuickAction(
                iconRes = R.drawable.output_24px,
                label = "导出",
                enabled = canExport,
                onClick = onShowExport,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DetailQuickAction(
    iconRes: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
    Column(
        modifier = modifier
            .height(LnrDimens.detailQuickActionHeight)
            .clip(RoundedCornerShape(UiDimens.panelCorner))
            .background(colors.surfaceContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = UiDimens.spaceS),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(iconRes),
            contentDescription = null,
            tint = if (enabled) colors.primary else contentColor,
            modifier = Modifier.size(LnrDimens.detailQuickActionIcon),
        )
        Spacer(Modifier.height(UiDimens.spaceXS))
        Text(label, fontSize = UiDimens.captionSmall, color = contentColor, maxLines = 1)
    }
}

@Composable
private fun DetailErrorNotice(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UiDimens.panelCorner))
            .background(MiuixTheme.colorScheme.error.copy(alpha = 0.1f))
            .padding(UiDimens.spaceM),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
    ) {
        Text(message, fontSize = UiDimens.caption, color = MiuixTheme.colorScheme.error)
        TextButton(
            text = "重试",
            onClick = onRetry,
            modifier = Modifier.heightIn(min = UiDimens.touchMin),
        )
    }
}

/** LNR `IntroBlock`：默认 4 行，超出才显示展开按钮。 */
@Composable
private fun DetailIntroduction(
    summary: String,
    loading: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    var canExpand by remember(summary) { mutableStateOf(false) }
    val placeholder = when {
        loading -> "正在获取简介…"
        else -> "源站没有提供简介。"
    }
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
        DetailSectionTitle("简介")
        Text(
            text = summary.ifBlank { placeholder },
            fontSize = UiDimens.body,
            color = if (summary.isBlank()) tertiaryTextColor() else secondaryTextColor(),
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (!expanded) canExpand = result.hasVisualOverflow
            },
        )
        if (canExpand || expanded) {
            TextButton(
                text = if (expanded) "收起简介" else "展开简介",
                onClick = onToggle,
                modifier = Modifier.heightIn(min = UiDimens.touchMin),
            )
        }
    }
}

/** 目录头：标题、章节总数；章节数超过预览上限时出现搜索框。 */
@Composable
private fun DetailTocHeader(
    chapterCount: Int,
    filteredCount: Int,
    loading: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        DetailSectionTitle(
            title = "目录",
            trailing = when {
                chapterCount > 0 -> "共 $chapterCount 章"
                loading -> "获取中…"
                else -> "暂无章节"
            },
        )
        if (chapterCount > ChapterPreview.PREVIEW_LIMIT) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                label = "搜索章节",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        if (query.isNotBlank()) {
            Text("匹配 $filteredCount 章", fontSize = UiDimens.captionSmall, color = tertiaryTextColor())
        }
    }
}

/** 卷头：可折叠，右侧显示本章节数与展开箭头。 */
@Composable
private fun VolumeHeader(
    volume: ChapterVolume,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(Motion.duration(UiDimens.MOTION_FAST)),
        label = "volumeChevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = UiDimens.touchMin)
            .clip(RoundedCornerShape(UiDimens.cardCorner))
            .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f))
            .clickable(onClick = onToggle)
            .padding(horizontal = UiDimens.spaceM, vertical = UiDimens.spaceXS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            volume.title,
            modifier = Modifier.weight(1f),
            fontSize = UiDimens.bodyStrong,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("${volume.chapters.size} 章", fontSize = UiDimens.captionSmall, color = tertiaryTextColor())
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.expand_more_24px),
            contentDescription = if (expanded) "收起本卷" else "展开本卷",
            tint = tertiaryTextColor(),
            modifier = Modifier
                .padding(start = UiDimens.spaceXS)
                .size(LnrDimens.detailChevron)
                .rotate(rotation),
        )
    }
}

/** 目录章节行：整行可点，直接以该章为起始章在线读。 */
@Composable
private fun ChapterRow(
    chapter: Chapter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = UiDimens.rowMin)
            .clickable(onClick = onClick)
            .padding(horizontal = UiDimens.spaceM, vertical = UiDimens.spaceXS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            chapter.title,
            modifier = Modifier.weight(1f),
            fontSize = UiDimens.body,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (chapter.isIllustration) {
            Text(
                "插图",
                modifier = Modifier.padding(start = UiDimens.spaceXS),
                fontSize = UiDimens.badge,
                color = tertiaryTextColor(),
            )
        }
    }
}

/** 区块标题：详情页的「简介」「目录」共用，右侧可带次要说明。 */
@Composable
private fun DetailSectionTitle(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)
        if (!trailing.isNullOrBlank()) {
            Spacer(Modifier.weight(1f))
            Text(trailing, fontSize = UiDimens.captionSmall, color = tertiaryTextColor())
        }
    }
}

/** 首屏骨架：尺寸与真实主视觉 + 快捷操作一致，数据到达时不整屏跳动。 */
@Composable
private fun DetailSkeleton() {
    ShimmerGroup {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = LnrDimens.detailHeroVerticalPadding),
                horizontalArrangement = Arrangement.spacedBy(LnrDimens.detailHeroGap),
            ) {
                ShimmerBlock(
                    Modifier
                        .width(LnrDimens.detailCoverWidth)
                        .height(LnrDimens.detailCoverHeight),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                ) {
                    ShimmerLine(heightDp = 32, modifier = Modifier.fillMaxWidth(0.85f))
                    ShimmerLine(heightDp = 18, modifier = Modifier.fillMaxWidth(0.45f))
                    ShimmerLine(heightDp = 16, modifier = Modifier.fillMaxWidth(0.35f))
                    ShimmerLine(heightDp = 16, modifier = Modifier.fillMaxWidth(0.6f))
                    ShimmerLine(heightDp = 16, modifier = Modifier.fillMaxWidth(0.7f))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
            ) {
                repeat(4) {
                    ShimmerBlock(
                        Modifier
                            .weight(1f)
                            .height(LnrDimens.detailQuickActionHeight),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                ShimmerLine(heightDp = 24, modifier = Modifier.fillMaxWidth(0.25f))
                ShimmerLine(heightDp = 20)
                ShimmerLine(heightDp = 20)
                ShimmerLine(heightDp = 20, modifier = Modifier.fillMaxWidth(0.7f))
            }
        }
    }
}

/** 作品信息弹层：原本整块常驻在页内的字段收进 LNR 的「信息」快捷操作。 */
@Composable
private fun DetailInfoSheet(
    show: Boolean,
    title: String,
    status: String,
    wordCount: Long?,
    updatedAt: String,
    chapterCount: Int,
    latestChapter: String,
    tags: List<String>,
    sourceLabel: String,
    onDismiss: () -> Unit,
) {
    OverlayBottomSheet(show = show, title = "作品信息", onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .heightIn(max = UiDimens.spaceXL * 16)
                .verticalScroll(rememberScrollState())
                .padding(vertical = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            if (title.isNotBlank()) {
                Text(title, fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold, maxLines = 2)
            }
            if (status.isNotBlank()) StudioFactRow("状态", status)
            wordCount?.let { StudioFactRow("全文字数", "${formatWordCount(it)} 字") }
            if (updatedAt.isNotBlank()) StudioFactRow("最后更新", updatedAt)
            StudioFactRow("章节数", if (chapterCount > 0) "$chapterCount" else "未知")
            if (latestChapter.isNotBlank()) StudioFactRow("最新章节", latestChapter)
            StudioFactRow("来源", sourceLabel)
            if (tags.isNotEmpty()) {
                Text("标签", fontSize = UiDimens.caption, color = tertiaryTextColor())
                Text(tags.joinToString(" · "), fontSize = UiDimens.body, color = secondaryTextColor())
            }
        }
    }
}

/** 导出弹层：沿用详情页已加载的目录，按引擎创建任务。 */
@Composable
private fun DetailExportSheet(
    show: Boolean,
    bookTitle: String,
    canExport: Boolean,
    onExport: (EpubEngine) -> Unit,
    onDismiss: () -> Unit,
) {
    OverlayBottomSheet(show = show, title = "导出 EPUB", onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.padding(vertical = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
        ) {
            Text(
                if (canExport) {
                    "选择导出引擎。任务会使用本页已加载的目录，不经过创建向导的选章步骤。"
                } else {
                    "目录尚未就绪，暂时无法导出。"
                },
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
            if (bookTitle.isNotBlank()) {
                Text("《$bookTitle》", fontSize = UiDimens.caption, color = tertiaryTextColor(), maxLines = 1)
            }
            EpubEngine.entries.forEach { option ->
                TextButton(
                    text = option.label,
                    onClick = {
                        onExport(option)
                        onDismiss()
                    },
                    enabled = canExport,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
            }
        }
    }
}