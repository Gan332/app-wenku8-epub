package com.example.hyperreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.example.hyperreader.model.BookshelfEntry
import com.example.hyperreader.reader.BookmarkGroup
import com.xyreader.core.BookmarkEntity
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 书签中心（0.19.0）：跨书聚合全部书签。
 *
 * 入口在阅读首页与设置页，**不占一级导航**（AGENTS §4.6.1 第 1 条：底部导航固定四项）。
 *
 * 数据来自两个阅读器 Bridge 共用的 `xy_reader_bookmarks` 键，按书分组。
 * 点击一条书签：
 * - 本地 EPUB → 用书架条目的 `localUri` 开本地阅读器（页跳转见调用方）；
 * - 在线书 → 以书籍编号开在线阅读器。在线页进度只与「按某起始章打开的页轴」配对
 *   （AGENTS §4.8），因此这里不承诺恢复到具体页，由在线阅读器按已存进度续读。
 *
 * @param bookshelf 用于本地书签回查 URI；书已移出书架时本地书签无法跳转，明示禁用。
 */
@Composable
fun BookmarkCenterScreen(
    groups: List<BookmarkGroup>,
    bookshelf: List<BookshelfEntry>,
    onOpenBookmark: (BookmarkGroup, BookmarkEntity) -> Unit,
    onRemoveBookmark: (Long) -> Unit,
    onEditNote: (Long, String) -> Unit,
    onClearBook: (String) -> Unit,
    /** 已由顶栏返回图标与系统返回键接管（0.19.0-alpha05）；保留参数以维持调用契约。 */
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
) {
    val now = remember(groups) { System.currentTimeMillis() }
    val localUriByBookId = remember(bookshelf) { bookshelf.associate { it.bookId to it.localUri } }
    var pendingRemoveBookmark by remember { mutableStateOf<BookmarkEntity?>(null) }
    var pendingClearGroup by remember { mutableStateOf<BookmarkGroup?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(top = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        // 页名与返回由顶栏给（PageChrome，0.19.0-alpha05）；页内不再画返回按钮。

        if (groups.isEmpty()) {
            EmptyState(
                title = "还没有书签",
                description = "在阅读器里点书签按钮就会出现在这里，按书分组，方便回到上次读到的地方。",
            )
        } else {
            val listState = rememberLazyListState()
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
                    contentPadding = PaddingValues(bottom = UiDimens.spaceL),
                ) {
                    items(groups, key = { "${it.bookSource}:${it.hostBookId}" }) { group ->
                        BookmarkGroupCard(
                            group = group,
                            now = now,
                            // 书已移出书架时本地书签定位不到文件，明确说明而不是点了没反应。
                            canOpen = !group.isLocal || localUriByBookId[group.hostBookId] != null,
                            onOpenBookmark = { bookmark -> onOpenBookmark(group, bookmark) },
                            onRemoveBookmark = { bookmark -> pendingRemoveBookmark = bookmark },
                            onEditNote = onEditNote,
                            onClearBook = { pendingClearGroup = group },
                        )
                    }
                }
                AppScrollBar(listState)
            }
        }
    }
    OverlayDialog(
        show = pendingRemoveBookmark != null,
        title = "删除书签",
        summary = pendingRemoveBookmark?.let { bookmark ->
            "将删除第 ${bookmark.pageIndex + 1} 页的书签" +
                (if (bookmark.note.isNotBlank()) "与备注" else "") +
                "，操作不可撤销。"
        } ?: "",
        onDismissRequest = { pendingRemoveBookmark = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            Button(
                onClick = {
                    pendingRemoveBookmark?.let { onRemoveBookmark(it.id) }
                    pendingRemoveBookmark = null
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("确认删除") }
            TextButton(
                text = "取消",
                onClick = { pendingRemoveBookmark = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
        }
    }
    OverlayDialog(
        show = pendingClearGroup != null,
        title = "清空书签",
        summary = pendingClearGroup?.let { group ->
            "将删除《${group.displayTitle}》的全部 ${group.bookmarks.size} 条书签与备注，操作不可撤销。"
        } ?: "",
        onDismissRequest = { pendingClearGroup = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            Button(
                onClick = {
                    pendingClearGroup?.let { onClearBook(it.hostBookId) }
                    pendingClearGroup = null
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("确认清空") }
            TextButton(
                text = "取消",
                onClick = { pendingClearGroup = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
            )
        }
    }
}

/** 一本书的书签组：组头（书名 + 数量 + 清空），组内每条书签。 */
@Composable
private fun BookmarkGroupCard(
    group: BookmarkGroup,
    now: Long,
    canOpen: Boolean,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onRemoveBookmark: (BookmarkEntity) -> Unit,
    onEditNote: (Long, String) -> Unit,
    onClearBook: (BookmarkGroup) -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceM),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.rowMin),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS),
                ) {
                    Text(
                        group.displayTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = UiDimens.bodyStrong,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${group.bookmarks.size} 条 · ${formatRelativeReadTime(now, group.latestAt)}",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
                }
                TextButton(
                    text = "清空",
                    onClick = { onClearBook(group) },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }

            if (!canOpen) {
                Text(
                    "这本书已不在书架中，无法跳转。",
                    fontSize = UiDimens.captionSmall,
                    color = secondaryTextColor(),
                )
            }

            group.bookmarks.forEach { bookmark ->
                BookmarkRow(
                    bookmark = bookmark,
                    now = now,
                    onClick = { onOpenBookmark(bookmark) },
                    onRemove = { onRemoveBookmark(bookmark) },
                    onEditNote = { note -> onEditNote(bookmark.id, note) },
                )
            }
        }
    }
}

/** 单条书签：第 N 页 + 摘录（或「本页无正文」）+ 备注 + 删除。 */
@Composable
private fun BookmarkRow(
    bookmark: BookmarkEntity,
    now: Long,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onEditNote: (String) -> Unit,
) {
    var editing by remember(bookmark.id) { mutableStateOf(false) }
    var draft by remember(bookmark.id) { mutableStateOf(bookmark.note) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = UiDimens.rowMin)
                .clickable(onClick = onClick)
                .padding(vertical = UiDimens.spaceXS),
            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS)) {
                Text(
                    "第 ${bookmark.pageIndex + 1} 页 · ${formatRelativeReadTime(now, bookmark.createdAt)}",
                    fontSize = UiDimens.caption,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = bookmark.snippet.ifBlank { "（本页无正文）" },
                    fontSize = UiDimens.captionSmall,
                    color = secondaryTextColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (bookmark.note.isNotBlank() && !editing) {
                    Text(
                        text = "备注：${bookmark.note}",
                        fontSize = UiDimens.captionSmall,
                        color = MiuixTheme.colorScheme.primary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(
                text = if (editing) "取消" else if (bookmark.note.isBlank()) "备注" else "改备注",
                onClick = {
                    draft = bookmark.note
                    editing = !editing
                },
                modifier = Modifier.heightIn(min = UiDimens.touchMin),
            )
            TextButton(
                text = "删除",
                onClick = onRemove,
                modifier = Modifier.heightIn(min = UiDimens.touchMin),
            )
        }
        if (editing) {
            Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                TextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = "写一条备注（如：此处伏笔）",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        onEditNote(draft)
                        editing = false
                    }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                    TextButton(
                        text = "保存",
                        onClick = {
                            onEditNote(draft)
                            editing = false
                        },
                        modifier = Modifier.heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "清空",
                        onClick = { draft = "" },
                        modifier = Modifier.heightIn(min = UiDimens.touchMin),
                    )
                }
            }
        }
    }
}
