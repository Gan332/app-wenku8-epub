package com.example.hyperreader.core

import com.example.hyperreader.model.SearchBook

/**
 * 探索页一行的数据来源。
 *
 * LNR 的探索页由三个标签页组成：首页（站点主页推荐块）、全部（榜单 + 公开年/月榜）、
 * 分类（`tags.php` 的标签行）。行类型决定取数地址、是否需要会话，以及能否进入全屏展开页。
 */
enum class ExploreRowKind {
    /** 站点主页的推荐块（`/` 的 `#centers`），不展开。 */
    HOME,

    /** 匿名公开榜（`/zt/sugoi/`、`/zt/booklist/`），可展开看整页。 */
    PUBLIC,

    /** 登录墙内的 `toplist.php?sort=…` 榜单，可翻页展开。 */
    TOP_LIST,

    /** `tags.php?t=…` 标签行；未登录时用本地索引兜底。 */
    TAG,
}

/**
 * 探索页的一行。
 *
 * 只描述“从哪里取、叫什么”，不携带书卡；书卡由 [ExploreSectionSource.loadRowPage]
 * 返回。这样同一份定义可以同时喂给 LNR 的 `ExplorePageProvider` 和本工程的 UI。
 *
 * [requiresSession] 只用于**隐藏**未登录时的登录墙行，不会把登录页当成错误弹窗；
 * [expandable] 决定行尾是否出现展开箭头。
 */
data class ExploreFeedRow(
    val id: String,
    val title: String,
    val url: String = "",
    val kind: ExploreRowKind = ExploreRowKind.PUBLIC,
    val expandable: Boolean = false,
    val requiresSession: Boolean = false,
    /** `toplist.php?sort=` 的排序键。 */
    val sort: String = "",
    /** `tags.php?t=` 的标签名。 */
    val tag: String = "",
    /** 首页推荐块在 `#centers` 中的序号。 */
    val homeIndex: Int = -1,
)

/** 探索页的一个标签页（首页 / 全部 / 分类）及其行定义。 */
data class ExploreSection(
    val id: String,
    val title: String,
    val rows: List<ExploreFeedRow>,
)

/**
 * 按**当前**公开基址重新生成行 URL。
 *
 * `ExploreFeedRow.url` 在构造时快照了 `publicBase()`；用户在设置里切换中继后，
 * 静态行定义不会重建，若继续用旧 URL 会绕过中继。公开年/月榜与首页在每次
 * 请求前用本函数解析一次，保证设置即时生效。
 */
fun ExploreFeedRow.resolveUrl(): String = when (kind) {
    ExploreRowKind.HOME -> Wenku8Urls.HOME
    ExploreRowKind.PUBLIC -> when {
        id.startsWith("sugoi-") -> id.removePrefix("sugoi-").toIntOrNull()?.let { year -> Wenku8Urls.sugoi(year) } ?: url
        id.startsWith("booklist-") -> id.removePrefix("booklist-").takeIf { it.length == 6 }
            ?.let { stamp -> Wenku8Urls.booklist(stamp) } ?: url
        else -> url
    }
    ExploreRowKind.TOP_LIST -> Wenku8Urls.toplist(sort)
    ExploreRowKind.TAG -> Wenku8Urls.tag(tag)
}

/** 一页书卡；[hasNext] 只对可翻页的登录墙榜单/标签页有意义。 */
data class ExploreRowPage(
    val books: List<SearchBook>,
    val hasNext: Boolean = false,
)

/**
 * 探索页分区数据源。
 *
 * 由 [Wenku8BookSource] 的 LNR 探索提供者实现：
 * - [homeRows] 抓站点主页并解析推荐块标题；
 * - [loadRowPage] 按行类型选择公开链路或用户自己的会话链路；
 * - [sections] 提供三个标签页的静态骨架（首页/分类的行在加载后替换）。
 */
interface ExploreSectionSource {
    /** 当前书源标识；探索页据此选择「官方标签 / 本地索引」等分支。 */
    fun sourceId(): String = Wenku8BookSource.NAMESPACE

    fun sections(): List<ExploreSection>
    suspend fun loadRow(row: ExploreFeedRow): List<SearchBook>

    /** 「全部」标签页的静态行定义（书源可覆盖）。 */
    fun allRows(): List<ExploreFeedRow> =
        sections().firstOrNull { it.id == ExploreFeed.TAB_ALL }?.rows.orEmpty()

    /** 首页推荐块；未登录/失败时由调用方回落到公开年榜。 */
    suspend fun homeRows(): List<ExploreFeedRow> = emptyList()

    /** 首页失败时的兜底行（书源可覆盖）。 */
    fun homeFallbackRows(): List<ExploreFeedRow> = ExploreFeed.homeFallbackRows()

    /** 分类页可用的标签名（官方在前、本地在后）；默认空。 */
    suspend fun tagNames(): List<String> = emptyList()

    /** 分类页的行定义（书源可覆盖；默认按标签名生成 wenku8 标签行）。 */
    suspend fun tagRows(): List<ExploreFeedRow> = ExploreFeed.tagRows(tagNames())

    /** 一页书卡。默认实现只取第一页，兼容旧的单页数据源。 */
    suspend fun loadRowPage(row: ExploreFeedRow, page: Int = 1): ExploreRowPage =
        ExploreRowPage(loadRow(row))
}

/**
 * 数据源契约（登录墙内的可选增强）。
 *
 * 公开年/月榜由 [ExploreSectionSource] 的匿名链路提供；本接口负责
 * `tags.php` 官方标签与 `toplist.php` 榜单，只在用户本人已登录时取数，
 * 匿名实现返回空页。
 */
interface NovelDataSource {
    val id: String
    val displayName: String

    /**
     * 官方标签列表（登录墙内的可选增强）。匿名场景返回空列表，
     * 由调用方回落到本地书目索引；wenku8 实现走用户自己的会话。
     */
    suspend fun officialTags(): List<String> = emptyList()

    /** 单个官方标签下的书（登录墙内）。同上：匿名源返回空，调用方兜底。 */
    suspend fun tagBooks(tag: String): List<SearchBook> = tagPage(tag, 1).books

    /** 官方标签的一页；默认实现返回空页，避免与 [tagBooks] 互相递归。 */
    suspend fun tagPage(tag: String, page: Int): ExploreRowPage = ExploreRowPage(emptyList())

    /** 登录墙内榜单的一页（`toplist.php`）；匿名源返回空页。 */
    suspend fun topList(sort: String, page: Int): ExploreRowPage = ExploreRowPage(emptyList())
}
