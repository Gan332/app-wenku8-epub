package com.example.hyperreader.ui

import com.example.hyperreader.model.Chapter

/** 详情页目录的一卷：卷名 + 该卷下的章节（保持源站顺序）。 */
internal data class ChapterVolume(
    val title: String,
    val chapters: List<Chapter>,
)

/**
 * 详情页目录的按卷分组（对齐 LNR `BookDetailScreen` 的目录）。
 *
 * 规则：
 * - 先按搜索词过滤（[ChapterPreview.filter]），再分组，避免空卷留在结果里；
 * - 卷名做 trim，空卷名统一归到「正文」；
 * - 卷按**首次出现顺序**排列，卷内章节保持源站顺序，不额外排序。
 *
 * 纯逻辑抽出来便于单测：目录动辄上千章，分组写错会让整卷章节消失。
 */
internal object ChapterVolumes {
    const val DEFAULT_TITLE = "正文"

    fun group(chapters: List<Chapter>): List<ChapterVolume> {
        if (chapters.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<Chapter>>()
        chapters.forEach { chapter ->
            val title = chapter.volume.trim().ifBlank { DEFAULT_TITLE }
            grouped.getOrPut(title) { mutableListOf() }.add(chapter)
        }
        return grouped.map { (title, items) -> ChapterVolume(title, items) }
    }

    /** 搜索过滤后再分组；查询为空时等价于 [group]。 */
    fun grouped(chapters: List<Chapter>, query: String): List<ChapterVolume> =
        group(ChapterPreview.filter(chapters, query))
}
