package com.example.hyperreader.ui

import com.example.hyperreader.core.ExploreBookDetail
import com.example.hyperreader.core.ExploreBookSeed
import com.example.hyperreader.core.ExploreFeed
import com.example.hyperreader.core.ExploreFeedRow
import com.example.hyperreader.core.ExploreSection
import com.example.hyperreader.model.SearchBook
import java.time.YearMonth

/**
 * 探索页的某一行（某一年度 / 某个月份）的展示状态。
 *
 * 公开榜按行取数：每行可以独立处于加载中、已加载或失败，后到的行不会阻塞前面的行。
 */
data class ExploreRowState(
    val row: ExploreFeedRow,
    val books: List<SearchBook> = emptyList(),
    val busy: Boolean = false,
    val loaded: Boolean = false,
    val failed: Boolean = false,
    val message: String? = null,
)

/** 探索页的一个分区（年度精选 / 月度新书）及其行状态。 */
data class ExploreSectionState(
    val section: ExploreSection,
    val rows: List<ExploreRowState> = section.rows.map { ExploreRowState(row = it) },
)

/**
 * 探索页的状态迁移（纯函数，便于 JVM 单测）。
 *
 * 页面本身只读 `StudioUiState`；这里把「开始请求 / 丢弃旧响应 / 按行落地 / 标签结果」
 * 的规则从 ViewModel 里拆出来，避免状态规则散落在协程块中。
 *
 * 0.19.0 全量重构后，探索页不再是「一次一个榜单」，而是两个分区同屏、每行独立取数：
 * - 年度精选：当前年往前 5 年，每年一行；
 * - 月度新书：当前月往前 3 月，每月一行。
 */
object ExploreState {
    /** 默认分区结构；ViewModel 初始化状态时调用。 */
    fun initialSections(today: YearMonth = YearMonth.now()): List<ExploreSectionState> =
        ExploreFeed.sections(today).map { section ->
            ExploreSectionState(
                section = section,
                // 首帧先占位：避免数据还没回来时每行先闪一帧「暂无内容」。
                rows = section.rows.map { ExploreRowState(row = it, busy = true) },
            )
        }

    /**
     * 开始一轮新的探索请求。
     *
     * 请求序号必须**只在状态迁移里**分配：登录/登出会先清掉上一轮状态，随后若在
     * ViewModel 里再自行 `requestId += 1`，刚写入的页面状态会立刻被判定为「旧请求」。
     * 统一从这里分配，任何调用方都不需要维护另一份计数器。
     *
     * [refreshing] 只用于下拉刷新：保留各行已显示的卡片，只把 `busy` 打开并显示顶部指示器。
     */
    fun begin(
        state: StudioUiState,
        refreshing: Boolean = false,
    ): StudioUiState {
        val sections = state.exploreSections.ifEmpty { initialSections() }
        return state.copy(
            exploreSections = sections.map { section ->
                section.copy(
                    rows = section.rows.map { row ->
                        row.copy(
                            books = if (refreshing) row.books else emptyList(),
                            busy = true,
                            loaded = if (refreshing) row.loaded else false,
                            failed = false,
                            message = null,
                        )
                    },
                )
            },
            exploreRequestId = state.exploreRequestId + 1,
            exploreRefreshing = refreshing,
            // 换一轮时上一轮的提示必须清掉：否则旧榜的补全失败提示会挂在新榜下面。
            exploreMessage = null,
            exploreLoadedOnce = true,
        )
    }

    /**
     * 一行公开榜的页面返回。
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

    /** 一行公开榜失败：只标记这一行，其余行仍可继续展示。 */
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
            exploreLoadedOnce = true,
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
            exploreLoadedOnce = true,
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
     * 登录成功：作废公开榜仍在途的旧响应，下一次进入探索页按新登录态重载。
     *
     * 四类内容必须一起清：行卡片、每行状态、标签结果与标签请求态。只改 `loggedIn`
     * 会让用户继续看到登录前的补全进度，而 `exploreLoadedOnce` 又阻止重新加载。
     * 分区结构（年度/月份）与登录态无关，保留不重建。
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
                )
            },
            exploreRefreshing = false,
            exploreMessage = null,
            exploreLoadedOnce = false,
            activeTag = null,
            tagResults = emptyList(),
            tagMessage = null,
            tagBusy = false,
        )
    }

    fun isCurrent(requestId: Long, current: Long): Boolean = requestId == current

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
