package com.example.hyperreader.ui

import androidx.compose.foundation.clickable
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
import com.example.hyperreader.model.ExportJob
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 书架首页顶部的「进行中导出」区。
 *
 * 没有进行中的任务时不渲染任何节点，因此不会占据任何空间。
 * 任务结束后 [jobs] 里的对应条目状态变化，卡片会自动消失。
 */
@Composable
fun ActiveExportSection(
    jobs: List<ExportJob>,
    onOpen: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    val active = activeExportJobs(jobs)
    if (active.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
    ) {
        Text(
            "正在导出",
            fontSize = UiDimens.section,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
        )
        active.forEach { job ->
            ExportProgressRow(job = job, onOpen = onOpen, onCancel = onCancel)
        }
    }
}

/** 单个进行中任务的进度卡片。 */
@Composable
fun ExportProgressRow(
    job: ExportJob,
    onOpen: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    val progress = job.progress
    val percent = progress.percent.coerceIn(0, 100)
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpen(job.id) },
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceM),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    job.book.title,
                    modifier = Modifier.weight(1f),
                    fontSize = UiDimens.bodyStrong,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
                Text(
                    "$percent%",
                    fontSize = UiDimens.caption,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            LinearProgressIndicator(
                progress = percent / 100f,
                modifier = Modifier.fillMaxWidth(),
            )
            // 阶段 + 预计剩余：阶段是结构化状态，比 message 更稳（message 含具体章节名）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    phaseLabel(progress.phase),
                    fontSize = UiDimens.captionSmall,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                )
                if (progress.etaSeconds >= 0) {
                    Text(
                        "剩余约 ${formatEta(progress.etaSeconds)}",
                        fontSize = UiDimens.captionSmall,
                        color = tertiaryTextColor(),
                    )
                }
            }
            if (progress.message.isNotBlank()) {
                Text(
                    progress.message,
                    fontSize = UiDimens.captionSmall,
                    maxLines = 2,
                    color = secondaryTextColor(),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    buildString {
                        append("章节 ")
                        append(progress.completed)
                        append("/")
                        append(if (progress.total > 0) progress.total else job.chapterCount)
                        append(" · 插图 ")
                        append(progress.imageCompleted)
                        if (progress.imageTotal > 0) {
                            append("/")
                            append(progress.imageTotal)
                        }
                        append(" 张")
                        if (progress.cacheHits > 0) {
                            append(" · 缓存命中 ")
                            append(progress.cacheHits)
                        }
                    },
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
                TextButton(
                    text = "取消",
                    onClick = { onCancel(job.id) },
                    modifier = Modifier.heightIn(min = UiDimens.touchMin),
                )
            }
            if (progress.currentTitle.isNotBlank()) {
                Text(
                    "当前：${progress.currentTitle}",
                    fontSize = UiDimens.captionSmall,
                    maxLines = 1,
                    color = tertiaryTextColor(),
                )
            }
        }
    }
}
