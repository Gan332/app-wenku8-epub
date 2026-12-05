package com.example.hyperreader

import com.example.hyperreader.core.ExploreBookDetail
import com.example.hyperreader.core.ExploreBookSeed
import com.example.hyperreader.core.ExploreFeed
import com.example.hyperreader.core.ExploreFeedRow
import com.example.hyperreader.core.ExploreRowKind
import com.example.hyperreader.model.Book
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.ui.ExploreExpandedFilter
import com.example.hyperreader.ui.ExploreRowState
import com.example.hyperreader.ui.ExploreState
import com.example.hyperreader.ui.StudioUiState
import com.example.hyperreader.ui.StudioViewModel
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 探索页状态迁移的回归基线。
 *
 * LNR 复刻后，探索页是三个标签页：每行独立请求、独立失败，登录墙行在匿名时隐藏。
 * 这些规则此前散落在 ViewModel 的协程块里：刷新时旧响应后到、标签请求乱序、
 * 登录态切换都可能让旧数据落回页面。纯函数测试把「什么响应能写哪一行」
 * 钉死，网络层无关。
 */
class ExploreStateTest {

    private val reference = YearMonth.of(2026, 11)
    private val allRows = ExploreState.initialSections(reference)
        .first { it.section.id == ExploreFeed.TAB_ALL }
        .rows
    private val annual2026 = allRows.first { it.row.id == "sugoi-2026" }.row
    private val annual2025 = allRows.first { it.row.id == "sugoi-2025" }.row
    private val monthly202611 = allRows.first { it.row.id == "booklist-202611" }.row

    @Test
    fun initialSectionsExposeThreeLnrTabs() {
        val sections = ExploreState.initialSections(reference)

        assertEquals(3, sections.size)
        assertEquals(listOf("首页", "全部", "分类"), sections.map { it.section.title })
        assertEquals(0, sections[0].rows.size)
        assertEquals(12, sections[1].rows.size)
        assertEquals(0, sections[2].rows.size)
        assertTrue("首帧不预加载，进入标签页后才请求", sections.flatMap { it.rows }.none { it.busy })
        assertTrue(sections.flatMap { it.rows }.all { it.books.isEmpty() })
        assertEquals("2026 年度", sections[1].rows[0].row.title)
        assertEquals("2026 年 11 月", sections[1].rows[5].row.title)
    }

    @Test
    fun beginTabClearsPreviousCardsAndAllocatesANewRequestId() {
        val previous = loadedState()
        val started = ExploreState.beginTab(previous, ExploreFeed.TAB_ALL)

        assertEquals(1L, started.exploreRequestId)
        assertEquals(ExploreFeed.TAB_ALL, started.selectedExploreTabId)
        assertNull(started.exploreMessage)
        assertFalse(started.exploreRefreshing)
        assertTrue("新一轮开始时当前标签页所有行同时进入加载态", started.exploreSections[1].rows.all { it.busy })
        assertTrue("非刷新模式清空旧卡片", started.exploreSections[1].rows.all { it.books.isEmpty() })
    }

    @Test
    fun pullToRefreshKeepsCardsAndSpinsOnlyTheIndicator() {
        val loaded = loadedState()
        val refreshing = ExploreState.beginTab(loaded, ExploreFeed.TAB_ALL, refreshing = true)

        assertTrue(refreshing.exploreRefreshing)
        assertEquals(1L, refreshing.exploreRequestId)
        assertEquals(
            "刷新期间旧卡片继续显示，不闪空列表",
            listOf("2026"),
            row(refreshing, annual2026.id).books.map { it.id },
        )
        assertTrue(refreshing.exploreSections[1].rows.all { it.busy })
    }

    @Test
    fun rowLoadedOnlyTouchesItsOwnRow() {
        val started = ExploreState.beginTab(loadedState(), ExploreFeed.TAB_ALL)
        val loaded = ExploreState.rowLoaded(
            started,
            rowId = annual2025.id,
            books = listOf(book("2025-a"), book("2025-b")),
            requestId = started.exploreRequestId,
        )

        assertEquals(listOf("2025-a", "2025-b"), row(loaded, annual2025.id).books.map { it.id })
        assertTrue(row(loaded, annual2025.id).loaded)
        assertFalse(row(loaded, annual2025.id).busy)
        assertTrue("其它行仍在加载", row(loaded, annual2026.id).busy)
        assertTrue(row(loaded, monthly202611.id).books.isEmpty())
    }

    @Test
    fun rowFailedDoesNotStopOtherRows() {
        val started = ExploreState.beginTab(loadedState(), ExploreFeed.TAB_ALL)
        val failed = ExploreState.rowFailed(
            started,
            rowId = annual2026.id,
            message = "被 Cloudflare 拦截",
            requestId = started.exploreRequestId,
        )

        assertTrue(row(failed, annual2026.id).failed)
        assertFalse(row(failed, annual2026.id).busy)
        assertEquals("被 Cloudflare 拦截", row(failed, annual2026.id).message)
        assertTrue(row(failed, annual2025.id).busy)
    }

    @Test
    fun staleRowResponsesCannotOverwriteANewerBatch() {
        val current = ExploreState.beginTab(loadedState(), ExploreFeed.TAB_ALL)
        val staleId = current.exploreRequestId - 1

        assertSame(
            current,
            ExploreState.rowLoaded(current, annual2026.id, listOf(book("late")), requestId = staleId),
        )
        assertSame(
            current,
            ExploreState.rowFailed(current, annual2026.id, "旧失败", requestId = staleId),
        )
        assertSame(current, ExploreState.progress(current, 1, 3, requestId = staleId))
        assertSame(current, ExploreState.completed(current, requestId = staleId))
        assertSame(current, ExploreState.failed(current, "旧失败", requestId = staleId))
    }

    @Test
    fun progressAdvancesOnFailuresAndLabelsThem() {
        val current = ExploreState.beginTab(loadedState(), ExploreFeed.TAB_ALL)

        val first = ExploreState.progress(current, processed = 1, total = 3, requestId = 1, failures = 1)
        assertEquals("失败也计入已处理，不能停在 0/3", "正在补全 1/3（失败 1）…", first.exploreMessage)

        val second = ExploreState.progress(first, processed = 2, total = 3, requestId = 1, failures = 1)
        assertEquals("正在补全 2/3（失败 1）…", second.exploreMessage)
    }

    @Test
    fun completedClearsEveryRowBusyStateAndShowsWarning() {
        val current = ExploreState.beginTab(loadedState(), ExploreFeed.TAB_ALL)
        val completed = ExploreState.completed(current, requestId = 1, warning = "补全失败")

        assertFalse(completed.exploreRefreshing)
        assertEquals("补全失败", completed.exploreMessage)
        assertTrue(completed.exploreSections.flatMap { it.rows }.none { it.busy })
    }

    @Test
    fun anonymousHidesSessionRowsButKeepsPublicRows() {
        val anonymous = baseState()
        val all = anonymous.exploreSections.first { it.section.id == ExploreFeed.TAB_ALL }
        assertEquals("未登录只显示公开年/月榜", 8, ExploreState.visibleRows(anonymous, all).size)
        assertTrue(ExploreState.visibleRows(anonymous, all).none { it.row.requiresSession })

        val signedIn = anonymous.copy(loggedIn = true)
        assertEquals(12, ExploreState.visibleRows(signedIn, all).size)
    }

    @Test
    fun publicExpandedPageUsesSeedWithoutPaging() {
        val row = allRows.first { it.row.kind == ExploreRowKind.PUBLIC }.row
        val state = ExploreState.beginExpanded(baseState(), row, listOf(book("1"), book("2")))
        val expanded = state.exploreExpanded!!

        assertFalse(expanded.loading)
        assertEquals(1, expanded.page)
        assertFalse(expanded.hasNext)
        assertEquals(listOf("1", "2"), expanded.books.map { it.id })
    }

    @Test
    fun topListExpandedPageAppendsAndIgnoresStaleResponses() {
        val row = allRows.first { it.row.requiresSession }.row
        val opened = ExploreState.beginExpanded(baseState(), row, listOf(book("seed")))
        val expanded = opened.exploreExpanded!!
        assertTrue(expanded.loading)
        assertEquals(0, expanded.page)
        assertTrue(expanded.hasNext)

        val loading = ExploreState.expandedLoading(opened, expanded.requestId)
        val page1 = ExploreState.expandedLoaded(
            loading,
            expanded.requestId,
            page = 1,
            books = listOf(book("1")),
            hasNext = true,
        )
        assertEquals(listOf("seed", "1"), page1.exploreExpanded!!.books.map { it.id })

        val page2 = ExploreState.expandedLoaded(
            page1,
            expanded.requestId,
            page = 2,
            books = listOf(book("2"), book("1")),
            hasNext = false,
        )
        assertEquals(listOf("seed", "1", "2"), page2.exploreExpanded!!.books.map { it.id })
        assertFalse(page2.exploreExpanded!!.hasNext)

        assertSame(
            page2,
            ExploreState.expandedLoaded(page2, expanded.requestId - 1, 3, listOf(book("late")), false),
        )
    }

    @Test
    fun expandedFiltersApplyLocally() {
        val books = listOf(
            book("1").copy(status = "连载中", wordCount = 50_000),
            book("2").copy(status = "已完结", wordCount = 150_000),
            book("3").copy(status = "已完结", wordCount = 350_000),
        )
        assertEquals(3, ExploreState.filterExpandedBooks(books, ExploreExpandedFilter.ALL).size)
        assertEquals(listOf("2", "3"), ExploreState.filterExpandedBooks(books, ExploreExpandedFilter.COMPLETED).map { it.id })
        assertEquals(listOf("2", "3"), ExploreState.filterExpandedBooks(books, ExploreExpandedFilter.LONG).map { it.id })
        assertEquals(listOf("3"), ExploreState.filterExpandedBooks(books, ExploreExpandedFilter.VERY_LONG).map { it.id })
    }

    @Test
    fun filterCountsAndTagRowsKeepOrderAndIgnoreCase() {
        val books = listOf(
            book("1").copy(status = "连载中", wordCount = 50_000),
            book("2").copy(status = "已完本", wordCount = 150_000),
            book("3").copy(status = "已完结", wordCount = 350_000),
        )
        val counts = ExploreState.filterCounts(books)
        assertEquals(3, counts[ExploreExpandedFilter.ALL])
        assertEquals(2, counts[ExploreExpandedFilter.COMPLETED])
        assertEquals(2, counts[ExploreExpandedFilter.LONG])
        assertEquals(1, counts[ExploreExpandedFilter.VERY_LONG])

        val tagRows = listOf(
            ExploreRowState(row = ExploreFeedRow(id = "tag-恋爱", title = "恋爱", kind = ExploreRowKind.TAG)),
            ExploreRowState(row = ExploreFeedRow(id = "tag-校园", title = "校园", kind = ExploreRowKind.TAG)),
        )
        assertEquals(listOf("恋爱"), ExploreState.filterTagRows(tagRows, "恋").map { it.row.title })
        assertEquals("恋爱", ExploreState.filterTagRows(tagRows, "  恋  ").single().row.title)
        assertEquals(tagRows, ExploreState.filterTagRows(tagRows, ""))
        assertTrue(ExploreState.filterTagRows(tagRows, "奇幻").isEmpty())
    }

    @Test
    fun completionWarningDistinguishesFailureAndRemainingBatches() {
        assertEquals(
            "公开书目补全失败：可尝试浏览器验证或稍后刷新。",
            ExploreState.completionWarning(total = 40, shown = 0, attempted = 20, failures = 20),
        )
        assertTrue(
            ExploreState.completionWarning(total = 40, shown = 18, attempted = 20, failures = 2)
                .orEmpty()
                .contains("已显示 18/40 本"),
        )
        assertEquals(
            "上一轮已有卡片时，本轮全失败不能误报整榜不可用",
            "2 本公开书目补全失败；已显示 18/40 本，刷新可继续。",
            ExploreState.completionWarning(total = 40, shown = 18, attempted = 2, failures = 2),
        )
        assertEquals(
            "补全上限之外的条目要提示还能刷新继续",
            "已显示 20/40 本，刷新可继续补全。",
            ExploreState.completionWarning(total = 40, shown = 20, attempted = 20, failures = 0),
        )
        assertNull(ExploreState.completionWarning(total = 20, shown = 20, attempted = 0, failures = 0))
    }

    @Test
    fun emptyPublicResultDoesNotHideCompletionFailures() {
        assertEquals(
            "有 ID 但全部补全失败时，不能误报成空榜",
            "公开书目补全失败：可尝试浏览器验证或稍后刷新。",
            ExploreState.emptyPublicResult(total = 12, attempted = 3, failures = 3),
        )
        assertEquals(
            "有 ID、但一张都没补成功也没有失败时，应提示可刷新重试",
            "该榜单暂时没有可显示的书目，刷新可重试。",
            ExploreState.emptyPublicResult(total = 12, attempted = 0, failures = 0),
        )
        assertEquals(
            "确实没有 ID 时才是空榜",
            "该榜单暂时没有内容。",
            ExploreState.emptyPublicResult(total = 0, attempted = 0, failures = 0),
        )
    }

    @Test
    fun tagSelectionWaitsForServerAndMergesWithoutDuplicates() {
        val selected = ExploreState.selectTag(
            state = baseState(),
            tag = "恋爱",
            local = listOf(book("local-1"), book("shared", "本地")),
            loggedIn = true,
            awaitingServer = true,
        )

        assertEquals("恋爱", selected.activeTag)
        assertTrue(selected.tagBusy)

        val merged = ExploreState.mergeTag(
            selected,
            tag = "恋爱",
            server = listOf(book("server-1"), book("shared", "服务端"), book("server-1", "重复")),
            local = listOf(book("local-1"), book("shared", "本地")),
        )

        assertEquals(listOf("server-1", "shared", "local-1"), merged.tagResults.map { it.id })
        assertEquals("服务端", merged.tagResults[1].title)
        assertFalse(merged.tagBusy)
        assertNull(merged.tagMessage)
    }

    @Test
    fun staleTagResponsesAreIgnoredAfterSwitchingOrClearing() {
        val love = ExploreState.selectTag(
            state = baseState(),
            tag = "恋爱",
            local = listOf(book("love")),
            loggedIn = true,
            awaitingServer = true,
        )
        val campus = ExploreState.selectTag(
            state = love,
            tag = "校园",
            local = emptyList(),
            loggedIn = true,
            awaitingServer = true,
        )

        assertSame(campus, ExploreState.mergeTag(campus, "恋爱", listOf(book("late")), emptyList()))
        assertSame(campus, ExploreState.tagFailed(campus, "恋爱", "旧失败"))

        val failed = ExploreState.tagFailed(campus, "校园", "网络错误")
        assertEquals("网络错误", failed.tagMessage)
        assertFalse(failed.tagBusy)
        assertTrue(failed.tagResults.isEmpty())

        val cleared = ExploreState.clearTag(failed)
        assertNull(cleared.activeTag)
        assertFalse(cleared.tagBusy)
        assertTrue(cleared.tagResults.isEmpty())
        assertNull(cleared.tagMessage)
    }

    @Test
    fun anonymousTagSelectionDoesNotStayBusyForever() {
        val selection = ExploreState.selectTag(
            state = baseState(),
            tag = "恋爱",
            local = emptyList(),
            loggedIn = false,
            awaitingServer = true,
        )

        assertFalse(selection.tagBusy)
        assertEquals("恋爱", selection.activeTag)
        assertTrue(selection.tagResults.isEmpty())
    }

    @Test
    fun signingInOrOutClearsCardsButKeepsSectionStructure() {
        val sessionContent = loadedState().copy(
            loggedIn = true,
            exploreMessage = "正在补全 1/3…",
            activeTag = "恋爱",
            tagResults = listOf(book("tag")),
            tagMessage = "旧标签提示",
            tagBusy = true,
            exploreTags = listOf("恋爱", "校园"),
        )

        val signedIn = ExploreState.signedIn(sessionContent, exploreTags = listOf("恋爱", "校园", "奇幻"), requestId = 41)
        assertTrue(signedIn.loggedIn)
        assertEquals(41L, signedIn.exploreRequestId)
        assertEquals("首页/全部/分类与登录态无关，保留标签页结构", 3, signedIn.exploreSections.size)
        assertTrue(signedIn.exploreSections.flatMap { it.rows }.all { it.books.isEmpty() })
        assertTrue(signedIn.exploreSections.flatMap { it.rows }.none { it.busy || it.loaded || it.failed })
        assertNull(signedIn.exploreMessage)
        assertNull(signedIn.activeTag)
        assertTrue(signedIn.tagResults.isEmpty())
        assertFalse(signedIn.tagBusy)
        assertEquals(listOf("恋爱", "校园", "奇幻"), signedIn.exploreTags)

        val signedOut = ExploreState.signedOut(sessionContent, exploreTags = listOf("恋爱"), requestId = 42)
        assertFalse(signedOut.loggedIn)
        assertEquals(42L, signedOut.exploreRequestId)
        assertTrue(signedOut.exploreSections.flatMap { it.rows }.all { it.books.isEmpty() })
        assertNull(signedOut.activeTag)
        assertTrue(signedOut.tagResults.isEmpty())
        assertEquals(listOf("恋爱"), signedOut.exploreTags)
        assertNull("登出后展开页也不能停留在登录墙内容上", signedOut.exploreExpanded)
    }

    @Test
    fun staleDetailResponseCannotOverwriteANewerLoadOfTheSameBook() {
        val seed = ExploreBookSeed(id = "42", title = "旧标题")
        val opened = ExploreState.beginDetail(StudioUiState(), "42", seed)
        val first = ExploreState.detailLoading(opened, "42")
        val retried = ExploreState.detailLoading(first, "42")

        assertEquals(3L, retried.exploreDetailRequestId)
        assertSame(
            "第一次请求迟到时不能覆盖重试后的状态",
            retried,
            ExploreState.detailLoaded(retried, "42", first.exploreDetailRequestId, detail("旧结果")),
        )
        assertSame(
            "第一次请求的失败也不能把重试状态改成失败",
            retried,
            ExploreState.detailFailed(retried, "42", first.exploreDetailRequestId, "旧错误"),
        )

        val loaded = ExploreState.detailLoaded(retried, "42", retried.exploreDetailRequestId, detail("新结果"))
        assertFalse(loaded.exploreDetailLoading)
        assertEquals("新结果", loaded.exploreDetail?.book?.title)
    }

    @Test
    fun detailResponseForAnotherBookIsIgnored() {
        val opened = ExploreState.beginDetail(StudioUiState(), "42", ExploreBookSeed(id = "42"))
        val other = ExploreState.beginDetail(opened, "43", ExploreBookSeed(id = "43"))

        assertSame(
            other,
            ExploreState.detailLoaded(other, "42", opened.exploreDetailRequestId, detail("旧书")),
        )
        assertSame(
            other,
            ExploreState.detailFailed(other, "42", opened.exploreDetailRequestId, "旧错误"),
        )
    }

    @Test
    fun publicFetchStopsAfterThreeConsecutiveFailures() {
        assertFalse(StudioViewModel.shouldStopPublicFetch(0))
        assertFalse(StudioViewModel.shouldStopPublicFetch(2))
        assertTrue(StudioViewModel.shouldStopPublicFetch(3))
        assertTrue(StudioViewModel.shouldStopPublicFetch(4))
    }

    private fun baseState() = StudioUiState(exploreSections = ExploreState.initialSections(reference))

    /** 一个「已加载一轮」的状态：2026 年度行有一本书，请求序号 0。 */
    private fun loadedState(): StudioUiState {
        val state = baseState()
        return ExploreState.rowLoaded(
            state = state,
            rowId = annual2026.id,
            books = listOf(book("2026", "2026 的书")),
            requestId = state.exploreRequestId,
        )
    }

    private fun row(state: StudioUiState, rowId: String) =
        state.exploreSections.flatMap { it.rows }.first { it.row.id == rowId }

    private fun detail(title: String) = ExploreBookDetail(
        book = Book(
            id = "42",
            title = title,
            sourceUrl = "https://www.wenku8.net/book/42.htm",
            bookUrl = "https://www.wenku8.net/book/42.htm",
        ),
    )

    private fun book(id: String, title: String = "书 $id") = SearchBook(
        id = id,
        title = title,
        sourceUrl = "https://www.wenku8.net/book/$id.htm",
    )
}
