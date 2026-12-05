package com.example.hyperreader.ui

import com.example.hyperreader.core.ExploreBookDetail
import com.example.hyperreader.core.ExploreBookSeed
import com.example.hyperreader.core.ExploreFeed
import com.example.hyperreader.core.ExploreFeedRow
import com.example.hyperreader.core.ExploreRowKind
import com.example.hyperreader.core.ExploreSection
import com.example.hyperreader.model.SearchBook
import java.time.YearMonth

/**
 * 探索页的某一行（推荐块 / 年榜 / 月榜 / 榜单 / 标签）的展示状态。
 *
 * 行按需取数：每行可以独立处于加载中、已加载或失败，后到的行不会阻塞前面的行。
 */
data class ExploreRowState(
    val row: ExploreFeedRow,
    val books: List<SearchBook> = emptyList(),
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val failed: Boolean = false,
    val message: String? = null,
)

/**
 * 探索页的一个标签页（首页 / 全部 / 分类）及其行状态。
 *
 * 首页与分类的行是动态替换的：抓完站点主页/标签列表后才会有行，因此除了每行的
 * 加载态外，标签页本身也有 [busy] / [loaded] / [error]，用来区分「整页还没开始」
 * 与「某一行失败」。
 */
data class ExploreSectionState(
    val section: ExploreSection,
    val rows: List<ExploreRowState> = section.rows.map { ExploreRowState(row = it) },
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
)

/** 展开页的本地筛选；LNR 的完成度/字数筛选在本工程收敛为四档。 */
enum class ExploreExpandedFilter(val label: String) {
    ALL("全部"),
    COMPLETED("已完结"),
    LONG("10 万字+"),
    VERY_LONG("30 万字+"),
}

/** 全屏展开页：某一行的全部书目与翻页状态。 */
data class ExploreExpandedState(
    val row: ExploreFeedRow,
    val seedBooks: List<SearchBook> = emptyList(),
    val books: List<SearchBook> = emptyList(),
    val page: Int = 0,
    val hasNext: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val requestId: Long = 0,
)

/**
 * 探索页的状态迁移（纯函数，便于 JVM 单测）。
 *
 * 信息架构（LNR 复刻）：三个标签页 **首页 / 全部 / 分类**。首页与分类的行在加载后
 * 动态替换；全部页的行固定，未登录时由 UI 过滤掉登录墙行（[ExploreFeedRow.requiresSession]）。
 *
 * 页面本身只读 `StudioUiState`；这里把「开始请求 / 丢弃旧响应 / 按行落地 / 展开页翻页」
 * 的规则从 ViewModel 里拆出来，避免状态规则散落在协程块中。
 */
object ExploreState {
    /** 默认标签页结构；ViewModel 初始化状态时调用。 */
    fun initialSections(today: YearMonth = YearMonth.now()): List<ExploreSectionState> =
        initialSections(ExploreFeed.sections(today))

    /** 按书源给出的标签页定义建立初始状态（切换书源时使用）。 */
    fun initialSections(sections: List<ExploreSection>): List<ExploreSectionState> =
        sections.map { section -> ExploreSectionState(section = section) }

    /** 当前选中的标签页。 */
    fun selectedSection(state: StudioUiState): ExploreSectionState? =
        state.exploreSections.firstOrNull { it.section.id == state.selectedExploreTabId }
            ?: state.exploreSections.firstOrNull()

    /** 未登录时隐藏需要会话的行；不会把登录页当成错误弹窗。 */
    fun visibleRows(state: StudioUiState, section: ExploreSectionState): List<ExploreRowState> =
        section.rows.filter { state.loggedIn || !it.row.requiresSession }

    /**
     * 开始加载一个标签页。
     *
     * 请求序号必须**只在状态迁移里**分配：登录/登出会先清掉上一轮状态，随后若在
     * ViewModel 里再自行 `requestId += 1`，刚写入的页面状态会立刻被判定为「旧请求」。
     *
     * [refreshing] 只用于下拉刷新：保留各行已显示的卡片，只把 `busy` 打开并显示顶部指示器。
     */
    fun beginTab(
        state: StudioUiState,
        tabId: String,
        refreshing: Boolean = false,
    ): StudioUiState {
        val sections = state.exploreSections.ifEmpty { initialSections() }
        return state.copy(
            selectedExploreTabId = tabId,
            exploreSections = sections.map { section ->
                if (section.section.id != tabId) {
                    // 切换标签页会作废上一页的在途请求；旧请求不会再回来清 busy，
                    // 必须在这里收拢，否则用户切回该页时会永远看到“加载中”。
                    section.copy(
                        rows = section.rows.map { it.copy(busy = false) },
                        busy = false,
                    )
                } else section.copy(
                    rows = section.rows.map { row ->
                        row.copy(
                            books = if (refreshing) row.books else emptyList(),
                            busy = true,
                            loaded = if (refreshing) row.loaded else false,
                            failed = false,
                            message = null,
                        )
                    },
                    busy = true,
                    error = null,
                    loaded = if (refreshing) section.loaded else false,
                )
            },
            exploreRequestId = state.exploreRequestId + 1,
            exploreRefreshing = refreshing,
            // 换一轮时上一轮的提示必须清掉：否则旧榜的补全失败提示会挂在新榜下面。
            exploreMessage = null,
        )
    }

    /**
     * 替换标签页的行定义（首页推荐块 / 分类标签行）。
     *
     * 同 ID 的旧行保留已显示的卡片（下拉刷新时不闪空），新行以加载态占位。
     */
    fun rowsReplaced(
        state: StudioUiState,
        tabId: String,
        rows: List<ExploreFeedRow>,
        requestId: Long,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.copy(
            exploreSections = state.exploreSections.map { section ->
                if (section.section.id != tabId) section
                else {
                    val existing = section.rows.associateBy { it.row.id }
                    section.copy(
                        section = section.section.copy(rows = rows),
                        rows = rows.map { row ->
                            existing[row.id]?.copy(row = row, busy = true, failed = false, message = null)
                                ?: ExploreRowState(row = row, busy = true)
                        },
                        busy = true,
                        error = null,
                    )
                }
            },
        )
    }

    /** 标签页的全部行都处理完：收拢加载态并标记已加载。 */
    fun tabLoaded(
        state: StudioUiState,
        tabId: String,
        requestId: Long,
        warning: String? = null,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.copy(
            exploreSections = state.exploreSections.map { section ->
                if (section.section.id != tabId) section
                else section.copy(
                    rows = section.rows.map { it.copy(busy = false) },
                    busy = false,
                    loaded = true,
                    error = null,
                )
            },
            exploreRefreshing = false,
            exploreMessage = warning,
        )
    }

    /** 标签页整体失败（例如首页与兜底榜单都不可用）。 */
    fun tabFailed(
        state: StudioUiState,
        tabId: String,
        requestId: Long,
        message: String,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.copy(
            exploreSections = state.exploreSections.map { section ->
                if (section.section.id != tabId) section
                else section.copy(
                    rows = section.rows.map { it.copy(busy = false, loaded = true) },
                    busy = false,
                    loaded = true,
                    error = message,
                )
            },
            exploreRefreshing = false,
            // 标签页整体失败时由 section.error 呈现；不要同时再挂一条全局消息，
            // 否则空态与 MessageCard 会重复显示同一句话。
            exploreMessage = null,
        )
    }

    /**
     * 一行数据返回。
     *
     * 卡片已经与本地索引/跨轮缓存合并；[busy] 表示后面还要逐本补全，此时行内有卡片就
     * 正常显示，不再画骨架。
     */
    fun rowLoaded(
        state: StudioUiState,
        rowId: String,
        books: List<SearchBook>,
        requestId: Long,
        busy: Boolean = false,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.updateRow(rowId) {
            it.copy(
                books = books,
                busy = busy,
                loaded = true,
                failed = false,
                message = null,
            )
        }
    }

    /** 一行失败：只标记这一行，其余行仍可继续展示。 */
    fun rowFailed(
        state: StudioUiState,
        rowId: String,
        message: String,
        requestId: Long,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.updateRow(rowId) {
            it.copy(busy = false, loaded = true, failed = true, message = message)
        }
    }

    /**
     * 逐本补全进度（全局一条，不再每行各画一条）。
     *
     * [processed] 是「已处理」而不是「已成功」：失败的书也占用了一次请求，若只累计成功数，
     * 首次失败会长期显示 `0/N`，看起来像卡住。失败数另行标注，不把失败伪装成完成。
     */
    fun progress(
        state: StudioUiState,
        processed: Int,
        total: Int,
        requestId: Long,
        failures: Int = 0,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        val suffix = if (failures > 0) "（失败 $failures）" else ""
        return state.copy(exploreMessage = "正在补全 $processed/$total$suffix…")
    }

    /** 一轮请求结束：停掉刷新指示器、收拢所有行的加载态，并给出可选提示。 */
    fun completed(
        state: StudioUiState,
        requestId: Long,
        warning: String? = null,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.copy(
            exploreSections = state.exploreSections.map { section ->
                section.copy(rows = section.rows.map { it.copy(busy = false) })
            },
            exploreRefreshing = false,
            exploreMessage = warning,
        )
    }

    /** 整轮失败（所有行都没有可用内容）：同样收拢每行的加载态。 */
    fun failed(
        state: StudioUiState,
        message: String,
        requestId: Long,
    ): StudioUiState {
        if (!isCurrent(requestId, state.exploreRequestId)) return state
        return state.copy(
            exploreSections = state.exploreSections.map { section ->
                section.copy(rows = section.rows.map { it.copy(busy = false, loaded = true) })
            },
            exploreRefreshing = false,
            exploreMessage = message,
        )
    }

    /**
     * 补全结束时的非阻断提示。
     *
     * 三种情况分别说明：本轮全部失败且一张卡片都没有、部分失败、因单轮上限还有未显示的书。
     * 没有这些差异时返回 null，避免每次进入探索页都挂一条常驻提示。
     */
    fun completionWarning(total: Int, shown: Int, attempted: Int, failures: Int): String? = when {
        attempted > 0 && failures == attempted && shown == 0 -> "公开书目补全失败：可尝试浏览器验证或稍后刷新。"
        failures > 0 && shown < total -> "$failures 本公开书目补全失败；已显示 $shown/$total 本，刷新可继续。"
        failures > 0 -> "$failures 本公开书目补全失败，可稍后刷新重试。"
        shown < total -> "已显示 $shown/$total 本，刷新可继续补全。"
        else -> null
    }

    /**
     * 公开榜没有任何可展示卡片时的收尾提示。
     *
     * 榜单有 ID、但本地索引与补全都没有卡片，不等于「榜单没有内容」：
     * 通常是匿名链路被拦截，或单个详情页解析失败。提示必须可操作，不能把请求失败
     * 伪装成空榜。
     */
    fun emptyPublicResult(total: Int, attempted: Int, failures: Int): String {
        if (total <= 0) return "该榜单暂时没有内容。"
        if (attempted == 0 && failures == 0) return "该榜单暂时没有可显示的书目，刷新可重试。"
        return completionWarning(total, shown = 0, attempted = attempted, failures = failures)
            ?: "该榜单暂时没有可显示的书目，刷新可重试。"
    }

    /** 标签选择：本地结果立即展示；服务端结果只在仍选中同一标签时覆盖。 */
    fun selectTag(
        state: StudioUiState,
        tag: String,
        local: List<SearchBook>,
        loggedIn: Boolean,
        awaitingServer: Boolean = false,
    ): StudioUiState = state.copy(
        activeTag = tag,
        tagResults = local,
        tagMessage = null,
        // 未登录时服务端请求根本不会发出：必须停掉 busy，否则标签区会永久
        // 显示“正在从站点补齐…”，而本地结果为空时连空态文案都看不到。
        tagBusy = loggedIn && awaitingServer,
    )

    fun mergeTag(state: StudioUiState, tag: String, server: List<SearchBook>, local: List<SearchBook>): StudioUiState {
        if (state.activeTag != tag) return state
        // 服务端结果在前、本地索引补充在后；两边各自去重，避免同 ID 出现两行。
        val merged = linkedMapOf<String, SearchBook>()
        server.forEach { merged.putIfAbsent(it.id, it) }
        local.forEach { merged.putIfAbsent(it.id, it) }
        return state.copy(
            tagResults = merged.values.toList(),
            tagMessage = null,
            tagBusy = false,
        )
    }

    fun tagFailed(state: StudioUiState, tag: String, message: String): StudioUiState {
        if (state.activeTag != tag) return state
        return state.copy(tagMessage = message, tagBusy = false)
    }

    fun clearTag(state: StudioUiState): StudioUiState =
        state.copy(activeTag = null, tagResults = emptyList(), tagMessage = null, tagBusy = false)

    /**
     * 登录成功/登出：作废所有在途响应，下一次进入探索页按新登录态重载。
     *
     * 四类内容必须一起清：行卡片、每行状态、标签结果与标签请求态。只改 `loggedIn`
     * 会让用户继续看到登录前的补全进度，而标签页的 `loaded` 又阻止重新加载。
     * 标签页结构（首页/全部/分类）与登录态无关，保留不重建。
     */
    fun signedIn(state: StudioUiState, exploreTags: List<String>, requestId: Long): StudioUiState =
        resetForSession(state, loggedIn = true, exploreTags = exploreTags, requestId = requestId)

    /** 登出/会话失效：登录墙内容、官方标签与标签补齐结果全部不可再用。 */
    fun signedOut(state: StudioUiState, exploreTags: List<String>, requestId: Long): StudioUiState =
        resetForSession(state, loggedIn = false, exploreTags = exploreTags, requestId = requestId)

    private fun resetForSession(
        state: StudioUiState,
        loggedIn: Boolean,
        exploreTags: List<String>,
        requestId: Long,
    ): StudioUiState {
        val sections = state.exploreSections.ifEmpty { initialSections() }
        return state.copy(
            loggedIn = loggedIn,
            exploreTags = exploreTags,
            exploreRequestId = requestId,
            exploreSections = sections.map { section ->
                section.copy(
                    rows = section.rows.map { row ->
                        row.copy(books = emptyList(), busy = false, loaded = false, failed = false, message = null)
                    },
                    busy = false,
                    loaded = false,
                    error = null,
                )
            },
            exploreRefreshing = false,
            exploreMessage = null,
            exploreExpanded = null,
            exploreExpandedFilter = ExploreExpandedFilter.ALL,
            activeTag = null,
            tagResults = emptyList(),
            tagMessage = null,
            tagBusy = false,
        )
    }

    fun isCurrent(requestId: Long, current: Long): Boolean = requestId == current

    // ---- 全屏展开页 ----

    /**
     * 打开某行的全屏展开页。
     *
     * 公开年/月榜的整页内容已经在行里，直接作为种子显示，不再发请求；榜单/标签行
     * 先显示已加载的 6 张卡，再请求第 1 页。每次打开/刷新都会分配新的请求序号。
     */
    fun beginExpanded(
        state: StudioUiState,
        row: ExploreFeedRow,
        seedBooks: List<SearchBook> = emptyList(),
    ): StudioUiState {
        val noPaging = row.kind == ExploreRowKind.PUBLIC || row.kind == ExploreRowKind.HOME
        val requestId = state.exploreExpandedRequestId + 1
        return state.copy(
            exploreExpandedRequestId = requestId,
            exploreExpanded = ExploreExpandedState(
                row = row,
                seedBooks = seedBooks,
                books = seedBooks,
                page = if (noPaging) 1 else 0,
                hasNext = !noPaging,
                loading = !noPaging,
                error = null,
                requestId = requestId,
            ),
            exploreExpandedFilter = ExploreExpandedFilter.ALL,
        )
    }

    fun expandedLoading(state: StudioUiState, requestId: Long): StudioUiState {
        val expanded = state.exploreExpanded ?: return state
        if (expanded.requestId != requestId) return state
        return state.copy(exploreExpanded = expanded.copy(loading = true, error = null))
    }

    /** 一页返回：第 1 页与种子合并（种子在前），后续页追加去重。 */
    fun expandedLoaded(
        state: StudioUiState,
        requestId: Long,
        page: Int,
        books: List<SearchBook>,
        hasNext: Boolean,
    ): StudioUiState {
        val expanded = state.exploreExpanded ?: return state
        if (expanded.requestId != requestId) return state
        val merged = if (page <= 1) {
            (expanded.seedBooks + books).distinctBy { it.id }
        } else {
            (expanded.books + books).distinctBy { it.id }
        }
        return state.copy(
            exploreExpanded = expanded.copy(
                books = merged,
                page = page,
                // 空页即使页面给了「下一页」也停住，避免自动翻页在坏响应上空转。
                hasNext = hasNext && books.isNotEmpty(),
                loading = false,
                error = null,
            ),
        )
    }

    fun expandedFailed(state: StudioUiState, requestId: Long, message: String): StudioUiState {
        val expanded = state.exploreExpanded ?: return state
        if (expanded.requestId != requestId) return state
        return state.copy(exploreExpanded = expanded.copy(loading = false, error = message))
    }

    fun closeExpanded(state: StudioUiState): StudioUiState =
        state.copy(exploreExpanded = null, exploreExpandedFilter = ExploreExpandedFilter.ALL)

    fun canAppendExpanded(state: StudioUiState): Boolean {
        val expanded = state.exploreExpanded ?: return false
        return expanded.hasNext && !expanded.loading && expanded.error == null
    }

    fun filterExpandedBooks(
        books: List<SearchBook>,
        filter: ExploreExpandedFilter,
    ): List<SearchBook> = when (filter) {
        ExploreExpandedFilter.ALL -> books
        ExploreExpandedFilter.COMPLETED -> books.filter { it.isCompletedStatus() }
        ExploreExpandedFilter.LONG -> books.filter { (it.wordCount ?: 0L) >= 100_000L }
        ExploreExpandedFilter.VERY_LONG -> books.filter { (it.wordCount ?: 0L) >= 300_000L }
    }

    /**
     * 每个筛选项下的书目数。筛选条直接显示计数，用户不用逐个点开才知道有没有内容。
     *
     * 空列表也返回四项（全部为 0），调用方无需判空；计数只依赖已加载的书，
     * 不触发翻页，因此中文/字数筛选仍可在离线分页数据上使用。
     */
    fun filterCounts(books: List<SearchBook>): Map<ExploreExpandedFilter, Int> =
        ExploreExpandedFilter.entries.associateWith { filter -> filterExpandedBooks(books, filter).size }

    /**
     * 分类页标签行的本地筛选。只匹配标签名，大小写不敏感；空查询返回全部。
     *
     * 放在状态层而不是 Composable 里，是为了让「筛选不影响取数、切 tab 后行顺序不变」
     * 这条规则可以被单测锁定。
     */
    fun filterTagRows(rows: List<ExploreRowState>, query: String): List<ExploreRowState> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return rows
        return rows.filter { it.row.title.contains(keyword, ignoreCase = true) }
    }

    /**
     * 打开书籍详情并开启新一轮请求。
     *
     * 详情与榜单各有一套序号：同一本书的「重试」可能同时存在两个在途请求，
     * 只比较 bookId 无法丢弃先发后至的旧响应。
     */
    fun beginDetail(state: StudioUiState, bookId: String, seed: ExploreBookSeed?): StudioUiState =
        state.copy(
            exploreDetailId = bookId,
            exploreDetail = null,
            exploreDetailLoading = true,
            exploreDetailError = null,
            exploreDetailSeed = seed,
            exploreDetailRequestId = state.exploreDetailRequestId + 1,
        )

    /** 详情请求开始（重试也走这里）：只有仍在同一本书上时才推进序号。 */
    fun detailLoading(state: StudioUiState, bookId: String): StudioUiState =
        if (state.exploreDetailId != bookId) {
            state
        } else {
            state.copy(
                exploreDetailLoading = true,
                exploreDetailError = null,
                exploreDetailRequestId = state.exploreDetailRequestId + 1,
            )
        }

    fun detailLoaded(
        state: StudioUiState,
        bookId: String,
        requestId: Long,
        detail: ExploreBookDetail,
    ): StudioUiState {
        if (!isCurrentDetail(state, bookId, requestId)) return state
        return state.copy(
            exploreDetailLoading = false,
            exploreDetail = detail,
            exploreDetailError = detail.indexError,
        )
    }

    fun detailFailed(
        state: StudioUiState,
        bookId: String,
        requestId: Long,
        message: String,
    ): StudioUiState {
        if (!isCurrentDetail(state, bookId, requestId)) return state
        return state.copy(exploreDetailLoading = false, exploreDetailError = message)
    }

    fun isCurrentDetail(state: StudioUiState, bookId: String, requestId: Long): Boolean =
        state.exploreDetailId == bookId && state.exploreDetailRequestId == requestId

    private fun StudioUiState.updateRow(
        rowId: String,
        transform: (ExploreRowState) -> ExploreRowState,
    ): StudioUiState = copy(
        exploreSections = exploreSections.map { section ->
            section.copy(
                rows = section.rows.map { row ->
                    if (row.row.id == rowId) transform(row) else row
                },
            )
        },
    )
}

/** 源站状态文案不统一（完结 / 已完结 / 已完本 / 完成），统一按关键词判完成。 */
private fun SearchBook.isCompletedStatus(): Boolean =
    status.contains("完结") || status.contains("完本") || status.contains("完成")
