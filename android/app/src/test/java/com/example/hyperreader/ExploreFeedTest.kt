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
 * 信息架构（LNR 复刻）：首页 / 全部 / 分类三个标签页；
 * 「全部」由公开年/月榜与登录后的 toplist 榜单组成。公开榜只有 ID，卡片来自
 * 本地索引或逐本补全；补全顺序若按到达顺序追加，榜单排名会被打乱。这里锁定
 * 「按榜单 ID 顺序合并、本地字段优先、逐本补全去重」。
 */
class ExploreFeedTest {

    @Test
    fun sectionsExposeThreeLnrTabs() {
        val sections = ExploreFeed.sections(YearMonth.of(2026, 11))

        assertEquals("探索页固定三个标签页", 3, sections.size)
        assertEquals(listOf(ExploreFeed.TAB_HOME, ExploreFeed.TAB_ALL, ExploreFeed.TAB_TAGS), sections.map { it.id })
        assertEquals(listOf("首页", "全部", "分类"), sections.map { it.title })
        assertTrue("首页行由站点主页动态替换", sections[0].rows.isEmpty())
        assertTrue("分类行由标签列表动态替换", sections[2].rows.isEmpty())
    }

    @Test
    fun allTabOrdersAnnualThenMonthlyThenTopList() {
        val rows = ExploreFeed.allRows(YearMonth.of(2026, 11))

        assertEquals(
            listOf("sugoi-2026", "sugoi-2025", "sugoi-2024", "sugoi-2023", "sugoi-2022"),
            rows.take(5).map { it.id },
        )
        assertEquals(
            "行标题不带「年度精选」前缀（分区名由页面给一次）",
            listOf("2026 年度", "2025 年度", "2024 年度", "2023 年度", "2022 年度"),
            rows.take(5).map { it.title },
        )
        assertEquals(
            listOf("booklist-202611", "booklist-202610", "booklist-202609"),
            rows.drop(5).take(3).map { it.id },
        )
        assertEquals(
            listOf("top-allvisit", "top-anime", "top-lastupdate", "top-postdate"),
            rows.drop(8).map { it.id },
        )
        assertTrue(rows.take(8).all { it.expandable && !it.requiresSession })
        assertTrue("榜单行需要会话，未登录时由 UI 隐藏而不是弹登录墙", rows.drop(8).all { it.requiresSession })
    }

    @Test
    fun monthlySectionCrossesYearBoundary() {
        val rows = ExploreFeed.monthlyRows(YearMonth.of(2026, 1))
        assertEquals(
            listOf("2026 年 1 月", "2025 年 12 月", "2025 年 11 月"),
            rows.map { it.title },
        )
        assertEquals(
            listOf("booklist-202601", "booklist-202512", "booklist-202511"),
            rows.map { it.id },
        )
    }

    @Test
    fun tagRowsAreTrimmedDistinctAndCapped() {
        val tags = (0 until 60).map { "标签$it" } + listOf(" 标签1 ", "")
        val rows = ExploreFeed.tagRows(tags)

        assertEquals(ExploreFeed.TAG_ROW_LIMIT, rows.size)
        assertEquals("标签1", rows[1].title)
        assertTrue(rows.all { it.kind == com.example.hyperreader.core.ExploreRowKind.TAG })
    }

    @Test
    fun tagRowsMergeCaseOnlyDuplicates() {
        val rows = ExploreFeed.tagRows(listOf("Fantasy", "fantasy", "奇幻", " 奇幻 "))

        assertEquals(
            "官方标签与本地标签只差大小写时不能占两行",
            listOf("Fantasy", "奇幻"),
            rows.map { it.title },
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
