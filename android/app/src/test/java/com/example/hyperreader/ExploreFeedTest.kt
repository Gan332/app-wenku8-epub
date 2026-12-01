package com.example.hyperreader

import com.example.hyperreader.core.ExploreCardCache
import com.example.hyperreader.core.ExploreFeed
import com.example.hyperreader.model.SearchBook
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 探索分区定义与卡片合并的回归基线。
 *
 * 信息架构（0.19.0 全量重构）：年度精选与月度新书两个分区**同屏**展示，
 * 每行是一个独立榜单。公开榜只有 ID，卡片来自本地索引或逐本补全；
 * 补全顺序若按到达顺序追加，榜单排名会被打乱。这里锁定
 * 「按榜单 ID 顺序合并、本地字段优先、逐本补全去重」。
 */
class ExploreFeedTest {

    @Test
    fun sectionsCoverAnnualThenMonthlyInDisplayOrder() {
        val sections = ExploreFeed.sections(YearMonth.of(2026, 11))

        assertEquals("探索页固定两个分区", 2, sections.size)
        assertEquals(ExploreFeed.SECTION_ANNUAL, sections[0].id)
        assertEquals("年度精选", sections[0].title)
        assertEquals(ExploreFeed.SECTION_MONTHLY, sections[1].id)
        assertEquals("月度新书", sections[1].title)

        assertEquals(
            listOf("sugoi-2026", "sugoi-2025", "sugoi-2024", "sugoi-2023", "sugoi-2022"),
            sections[0].rows.map { it.id },
        )
        assertEquals(
            "行标题不带分区名（分区名由分组标题给一次）",
            listOf("2026 年度", "2025 年度", "2024 年度", "2023 年度", "2022 年度"),
            sections[0].rows.map { it.title },
        )

        assertEquals(
            listOf("booklist-202611", "booklist-202610", "booklist-202609"),
            sections[1].rows.map { it.id },
        )
        assertEquals(
            listOf("2026 年 11 月", "2026 年 10 月", "2026 年 9 月"),
            sections[1].rows.map { it.title },
        )
        assertTrue(sections[0].rows.all { it.url.endsWith(".php") })
        assertTrue(sections[1].rows.first().url.endsWith("202611.php"))
    }

    @Test
    fun monthlySectionCrossesYearBoundary() {
        val sections = ExploreFeed.sections(YearMonth.of(2026, 1))
        assertEquals(
            listOf("2026 年 1 月", "2025 年 12 月", "2025 年 11 月"),
            sections[1].rows.map { it.title },
        )
        assertEquals(
            listOf("booklist-202601", "booklist-202512", "booklist-202511"),
            sections[1].rows.map { it.id },
        )
    }

    @Test
    fun mergeCardsKeepsRankOrderDedupesAndPrefersCatalog() {
        val ids = listOf("2", "1", "2", "3")
        val catalog = mapOf(
            "1" to book("1", "本地一"),
            "3" to book("3", "本地三"),
        )
        val remote = mapOf(
            "2" to book("2", "远程二"),
            "3" to book("3", "远程三"),
        )

        val merged = ExploreFeed.mergeCards(ids, catalog::get, remote)

        assertEquals(listOf("2", "1", "3"), merged.map { it.id })
        assertEquals("远程二", merged[0].title)
        assertEquals("本地一", merged[1].title)
        assertEquals("本地字段优先", "本地三", merged[2].title)
    }

    @Test
    fun mergeCardsFillsMissingLocalFieldsFromFetchedCard() {
        val local = SearchBook(
            id = "1",
            title = "本地标题",
            sourceUrl = "https://www.wenku8.net/book/1.htm",
        )
        val remote = completeBook("1", "远程标题")

        val merged = ExploreFeed.mergeCards(listOf("1"), { local }, mapOf("1" to remote))

        assertEquals("本地已有字段优先", "本地标题", merged.single().title)
        assertEquals("本地缺失的作者由补全结果填充", "作者 1", merged.single().author)
        assertEquals(
            "本地缺失的封面由补全结果填充",
            "https://img.wenku8.com/image/1.jpg",
            merged.single().coverUrl,
        )
    }

    @Test
    fun missingIdsSkipsCardsWithAuthorAndCover() {
        val ids = listOf("1", "2", "3", "2", "4")
        val catalog = mapOf("1" to completeBook("1"))
        val remote = mapOf("2" to completeBook("2"))

        assertEquals(
            "本地与缓存中字段完整的卡片不再逐本请求",
            listOf("3", "4"),
            ExploreFeed.missingIds(ids, catalog::get, remote, limit = 2),
        )
        assertEquals(
            "limit 只截断待补列表，不改变榜单顺序",
            listOf("3"),
            ExploreFeed.missingIds(ids, catalog::get, remote, limit = 1),
        )
    }

    @Test
    fun fetchedCardsSurviveAcrossRefreshBatches() {
        val ids = (1..25).map { it.toString() }
        val cache = ExploreCardCache()
        val catalog: (String) -> SearchBook? = { null }

        val firstBatch = ExploreFeed.missingIds(ids, catalog, cache.snapshot(), limit = 20)
        assertEquals((1..20).map { it.toString() }, firstBatch)
        firstBatch.forEach { id -> cache.put(completeBook(id, "远程 $id")) }

        val secondBatch = ExploreFeed.missingIds(ids, catalog, cache.snapshot(), limit = 20)
        assertEquals("第二轮必须从第 21 本继续，而不是重新补前 20 本", (21..25).map { it.toString() }, secondBatch)
        secondBatch.forEach { id -> cache.put(completeBook(id, "远程 $id")) }

        val merged = ExploreFeed.mergeCards(ids, catalog, cache.snapshot())
        assertEquals(ids, merged.map { it.id })
        assertEquals("远程 1", merged.first().title)
    }

    @Test
    fun cardCacheKeepsMostRecentCardsBeyondCapacity() {
        val cache = ExploreCardCache(capacity = 2)
        cache.put(book("1", "一"))
        cache.put(book("2", "二"))
        cache.put(book("3", "三"))

        assertEquals(2, cache.size())
        assertNull("最早写入的卡片应被淘汰", cache.get("1"))
        assertEquals("二", cache.get("2")?.title)
        assertEquals("三", cache.get("3")?.title)
    }

    @Test
    fun publicIdsFollowPageOrderAndDropDuplicates() {
        val html = """
            <html><body>
            <a href="/book/7.htm">七</a>
            <a href="/book/3.htm">三</a>
            <a href="/book/7.htm">重复</a>
            <a href="/news/">非书籍链接</a>
            </body></html>
        """.trimIndent()

        assertEquals(
            listOf("7", "3"),
            ExploreFeed.parsePublicIds(html, "https://www.wenku8.net/zt/sugoi/2026.php"),
        )
    }

    private fun book(id: String, title: String = "书 $id") = SearchBook(
        id = id,
        title = title,
        sourceUrl = "https://www.wenku8.net/book/$id.htm",
    )

    private fun completeBook(id: String, title: String = "书 $id") = SearchBook(
        id = id,
        title = title,
        author = "作者 $id",
        coverUrl = "https://img.wenku8.com/image/$id.jpg",
        sourceUrl = "https://www.wenku8.net/book/$id.htm",
    )
}
