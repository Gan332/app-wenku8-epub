package com.example.hyperreader

import com.example.hyperreader.model.Chapter
import com.example.hyperreader.ui.ChapterVolumes
import org.junit.Assert.assertEquals
import org.junit.Test

/** 详情页目录按卷分组的夹具：顺序、空卷名归并、先过滤再分组。 */
class ChapterVolumesTest {

    private fun chapter(id: Int, volume: String) = Chapter(
        id = id.toString(),
        title = "第${id}章",
        url = "https://www.wenku8.net/novel/2/2365/$id.htm",
        volume = volume,
        order = id,
    )

    @Test
    fun groupsByFirstAppearanceAndKeepsChapterOrder() {
        val chapters = listOf(
            chapter(1, "第二卷"),
            chapter(2, "第一卷"),
            chapter(3, "第二卷"),
            chapter(4, "第一卷"),
        )
        val grouped = ChapterVolumes.group(chapters)
        assertEquals(listOf("第二卷", "第一卷"), grouped.map { it.title })
        assertEquals(listOf("1", "3"), grouped[0].chapters.map { it.id })
        assertEquals(listOf("2", "4"), grouped[1].chapters.map { it.id })
    }

    @Test
    fun blankVolumeFallsBackToBodyAndMergesWithExistingBody() {
        val chapters = listOf(
            chapter(1, ""),
            chapter(2, "  "),
            chapter(3, "正文"),
            chapter(4, "番外"),
        )
        val grouped = ChapterVolumes.group(chapters)
        assertEquals(listOf("正文", "番外"), grouped.map { it.title })
        assertEquals(listOf("1", "2", "3"), grouped[0].chapters.map { it.id })
    }

    @Test
    fun filteringHappensBeforeGrouping() {
        val chapters = listOf(
            chapter(1, "第一卷"),
            chapter(2, "第二卷"),
            chapter(3, "第二卷"),
        )
        val grouped = ChapterVolumes.grouped(chapters, "第2章")
        assertEquals(listOf("第二卷"), grouped.map { it.title })
        assertEquals(listOf("2"), grouped[0].chapters.map { it.id })
    }

    @Test
    fun emptyInputReturnsNoVolumes() {
        assertEquals(emptyList<Any>(), ChapterVolumes.group(emptyList()))
        assertEquals(emptyList<Any>(), ChapterVolumes.grouped(emptyList(), "任意"))
    }
}
