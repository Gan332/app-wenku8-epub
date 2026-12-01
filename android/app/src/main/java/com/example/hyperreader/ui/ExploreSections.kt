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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.ui.cover.CoverImage
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 探索页的一行榜单：行标题 + 横向封面轨道。
 *
 * 行标题只写「2026 年度」「2026 年 11 月」，不再重复分区名；分区名由分组标题给一次。
 * 每行独立取数，所以加载 / 失败 / 空态都只作用于本行，不阻塞其它行。
 */
@Composable
internal fun ExploreRowSection(
    rowState: ExploreRowState,
    onOpenBook: (SearchBook) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = UiDimens.touchMin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                rowState.row.title,
                modifier = Modifier.weight(1f),
                fontSize = UiDimens.bodyStrong,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (rowState.books.isNotEmpty()) {
                Text(
                    "${rowState.books.size} 本",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
            }
        }
        when {
            rowState.books.isNotEmpty() -> ExploreRowTrack(
                books = rowState.books,
                onOpenBook = onOpenBook,
            )
            rowState.busy -> ExploreRowSkeleton()
            rowState.failed -> Text(
                rowState.message ?: "这一栏加载失败，下拉刷新可重试。",
                fontSize = UiDimens.caption,
                color = secondaryTextColor(),
            )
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
            .padding(bottom = UiDimens.spaceL),
        horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
        flingBehavior = rememberSnapFlingBehavior(rowState),
    ) {
        itemsIndexed(books, key = { _, book -> book.id }) { index, book ->
            ExploreBookCard(book = book, rank = index + 1, onClick = { onOpenBook(book) })
        }
    }
}

/**
 * 横排书卡：带描边的封面浮层 + 左上角排名 + 固定两行标题。
 *
 * 卡片尺寸取 `UiDimens` 的探索令牌，标题预留高度用 [LnrDimens.exploreTitleHeightFactor]，
 * 保证行内卡片等高、数据到达时列表不跳位。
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

/**
 * 单行骨架：封面与真实卡片同宽高，标题行数与真实卡片一致。
 *
 * 尺寸不一致会让数据到达时整行跳位（AGENTS §4.4 的骨架约束）。
 */
@Composable
private fun ExploreRowSkeleton() {
    ShimmerGroup {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = UiDimens.spaceL),
            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
        ) {
            repeat(3) {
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

/** 横排书卡总宽。 */
private val EXPLORE_CARD_WIDTH = UiDimens.exploreCardWidth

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
