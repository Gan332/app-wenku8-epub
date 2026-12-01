package com.example.hyperreader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.hyperreader.MessageCard
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.ui.cover.CoverImage
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 标签浏览入口：横向标签 chips，选中态带勾。
 *
 * 标签本身与登录态无关：官方标签需要登录，未登录时只剩本地索引标签，
 * 选中后只影响标签结果区，不改变榜单分区（用户清除标签即可回到榜单）。
 */
@Composable
internal fun ExploreTagSection(
    tags: List<String>,
    activeTag: String?,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
        SectionHeader(
            title = "按标签浏览",
            trailing = if (activeTag != null) ({ TextButton(text = "清除", onClick = onClear) }) else null,
        )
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
internal fun ExploreTagResultSection(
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
