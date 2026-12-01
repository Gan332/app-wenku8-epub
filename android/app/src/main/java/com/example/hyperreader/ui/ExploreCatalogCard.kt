package com.example.hyperreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 本地书目分区：缓存规模、更新时间与入口。
 *
 * 探索页的榜单不再依赖本地索引（卡片缺字段时会逐本补全），但本地索引仍承担
 * 断网搜索与标签兜底，所以首屏保留这张入口卡。
 */
@Composable
internal fun ExploreCatalogCard(state: StudioUiState, onGoToCatalog: () -> Unit) {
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
