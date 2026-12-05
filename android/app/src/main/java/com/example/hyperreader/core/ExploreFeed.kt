package com.example.hyperreader.core

import com.example.hyperreader.model.SearchBook
import java.time.YearMonth

/**
 * 探索页的标签页与行定义（复刻 LNR 的 首页 / 全部 / 分类）。
 *
 * 信息架构：
 * - **首页**：站点主页 `#centers` 的三个推荐块，行标题由站点给；
 *   未登录或抓取失败时回落到公开年度榜的前三行，保证没有登录墙也能看到内容。
 * - **全部**：公开年度精选（近 5 年）+ 公开月度新书（近 3 月）+
 *   `toplist.php` 的四类榜单（热门/动画化/今日更新/新书一览，登录后显示）。
 * - **分类**：`exploreTags` 的前 49 个标签，每行一个标签；未登录时用本地索引兜底。
 *
 * 这里只负责“标签页 / 行 → 地址 / 类型”的纯数据规则；页面状态在
 * [com.example.hyperreader.ui.ExploreState]，网络取数由
 * [com.example.hyperreader.core.Wenku8ExplorePageProvider] 负责。
 */
object ExploreFeed {
    const val TAB_HOME = "home"
    const val TAB_ALL = "all"
    const val TAB_TAGS = "tags"

    /** 分类标签页最多展示的标签行数（LNR `slice(0..48)` 的 49 行）。 */
    const val TAG_ROW_LIMIT = 49

    /**
     * 三个标签页的静态骨架。
     *
     * 首页与分类的行是动态的：首页抓完主页后替换，分类由 `exploreTags` 生成。
     * 全部页的行是固定的，未登录时由 UI 过滤掉 [ExploreFeedRow.requiresSession] 的行。
     */
    fun sections(today: YearMonth = YearMonth.now()): List<ExploreSection> = listOf(
        ExploreSection(TAB_HOME, "首页", emptyList()),
        ExploreSection(TAB_ALL, "全部", allRows(today)),
        ExploreSection(TAB_TAGS, "分类", emptyList()),
    )

    /** 「全部」页：公开年/月榜在前，登录墙榜单在后。 */
    fun allRows(today: YearMonth = YearMonth.now()): List<ExploreFeedRow> =
        annualRows(today) + monthlyRows(today) + topListRows()

    /** 公开年度精选：当前年往前 5 年。 */
    fun annualRows(today: YearMonth = YearMonth.now()): List<ExploreFeedRow> =
        (0 until 5).map { offset ->
            val value = today.year - offset
            ExploreFeedRow(
                id = "sugoi-$value",
                title = "$value 年度",
                url = Wenku8Urls.sugoi(value),
                kind = ExploreRowKind.PUBLIC,
                expandable = true,
            )
        }

    /** 公开月度新书：当前月往前 3 月。 */
    fun monthlyRows(today: YearMonth = YearMonth.now()): List<ExploreFeedRow> =
        (0 until 3).map { offset ->
            val value = today.minusMonths(offset.toLong())
            val stamp = "${value.year}${value.monthValue.toString().padStart(2, '0')}"
            ExploreFeedRow(
                id = "booklist-$stamp",
                title = "${value.year} 年 ${value.monthValue} 月",
                url = Wenku8Urls.booklist(stamp),
                kind = ExploreRowKind.PUBLIC,
                expandable = true,
            )
        }

    /** LNR「全部」页的四类 toplist 榜单；需要用户自己的会话。 */
    fun topListRows(): List<ExploreFeedRow> = listOf(
        ExploreFeedRow(
            id = "top-allvisit",
            title = "热门轻小说",
            url = Wenku8Urls.toplist("allvisit"),
            kind = ExploreRowKind.TOP_LIST,
            expandable = true,
            requiresSession = true,
            sort = "allvisit",
        ),
        ExploreFeedRow(
            id = "top-anime",
            title = "动画化作品",
            url = Wenku8Urls.toplist("anime"),
            kind = ExploreRowKind.TOP_LIST,
            expandable = true,
            requiresSession = true,
            sort = "anime",
        ),
        ExploreFeedRow(
            id = "top-lastupdate",
            title = "今日更新",
            url = Wenku8Urls.toplist("lastupdate"),
            kind = ExploreRowKind.TOP_LIST,
            expandable = true,
            requiresSession = true,
            sort = "lastupdate",
        ),
        ExploreFeedRow(
            id = "top-postdate",
            title = "新书一览",
            url = Wenku8Urls.toplist("postdate"),
            kind = ExploreRowKind.TOP_LIST,
            expandable = true,
            requiresSession = true,
            sort = "postdate",
        ),
    )

    /** 首页兜底：未登录时用公开年度榜的前三行顶替站点主页推荐。 */
    fun homeFallbackRows(today: YearMonth = YearMonth.now()): List<ExploreFeedRow> =
        annualRows(today).take(3)

    /** 分类页：把标签列表转成行；空标签不生成行。 */
    fun tagRows(tags: List<String>): List<ExploreFeedRow> =
        tags.asSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            // 官方标签与本地索引可能只差大小写；先去重再截断，避免同一标签占两行。
            .distinctBy { it.lowercase() }
            .take(TAG_ROW_LIMIT)
            .map { tag ->
                ExploreFeedRow(
                    id = "tag-$tag",
                    title = tag,
                    kind = ExploreRowKind.TAG,
                    expandable = true,
                    tag = tag,
                )
            }
            .toList()

    /**
     * 公开榜单只取书籍 ID：卡片字段由本地索引或后续补全提供，避免把“匿名页的链接”
     * 误当成完整书目。解析出口与导出链路共用 [Wenku8Parser.parseBookLinks]。
     */
    fun parsePublicIds(html: String, finalUrl: String): List<String> =
        Wenku8Parser.parseBookLinks(html, finalUrl).map { it.id }

    /**
     * 合并榜单顺序与已有卡片：**保留榜单顺序**，只把有卡片的数据补进去。
     *
     * 公开榜卡片可能只有标题/链接；本地索引与逐本补全的卡片各有缺失字段。
     * 本地字段优先，但本地为空（常见于只有标题的旧索引）时必须用已补全的
     * 作者/封面填充，否则补全结果永远不会出现在页面上。
     */
    fun mergeCards(
        ids: List<String>,
        catalog: (String) -> SearchBook?,
        remote: Map<String, SearchBook> = emptyMap(),
    ): List<SearchBook> = ids.distinct().mapNotNull { id ->
        val local = catalog(id)
        val cached = remote[id]
        when {
            local == null -> cached
            cached == null -> local
            else -> local.copy(
                title = local.title.ifBlank { cached.title },
                author = local.author.ifBlank { cached.author },
                category = local.category.ifBlank { cached.category },
                status = local.status.ifBlank { cached.status },
                updatedAt = local.updatedAt.ifBlank { cached.updatedAt },
                wordCount = local.wordCount ?: cached.wordCount,
                coverUrl = local.coverUrl?.takeIf { it.isNotBlank() } ?: cached.coverUrl,
                latestChapter = local.latestChapter.ifBlank { cached.latestChapter },
                sourceUrl = local.sourceUrl.ifBlank { cached.sourceUrl },
            )
        }
    }

    /**
     * 本行应该逐本补全的 ID：本地索引与已缓存卡片都缺少展示字段的条目。
     *
     * 公开榜页面经常只给标题链接，作者/封面需要再请求 `articleinfo.php`；
     * 已补全过（作者与封面都有）的卡片不会重复请求。
     */
    fun missingIds(
        ids: List<String>,
        catalog: (String) -> SearchBook?,
        remote: Map<String, SearchBook> = emptyMap(),
        limit: Int = Int.MAX_VALUE,
    ): List<String> =
        ids.distinct()
            .filter { id ->
                val local = catalog(id)
                val cached = remote[id]
                !(local.hasDisplayDetails() || cached.hasDisplayDetails())
            }
            .take(limit)
}

/** 书卡是否已经有足够展示的字段：作者与封面至少各有一个。 */
internal fun SearchBook?.hasDisplayDetails(): Boolean =
    this != null && author.isNotBlank() && !coverUrl.isNullOrBlank()

/**
 * 公开榜卡片的进程内缓存。
 *
 * 公开榜单页面可能只给标题链接，卡片需要逐本请求 `articleinfo.php`；
 * [com.example.hyperreader.ui.StudioViewModel] 每轮只补
 * [com.example.hyperreader.ui.StudioViewModel.EXPLORE_AUTO_FETCH_LIMIT] 本。
 * 若不保留已补结果，下一次刷新会从同一批缺失项重新开始，后面的书永远轮不到。
 *
 * 这里只缓存**展示字段**，不参与会话、目录或导出；容量上限按多个公开榜单的常见规模取值，
 * 超出后淘汰最早写入的条目，避免长时间使用无限增长。
 */
class ExploreCardCache(private val capacity: Int = DEFAULT_CAPACITY) {
    init {
        require(capacity > 0) { "缓存容量必须大于 0。" }
    }

    private val cards = object : LinkedHashMap<String, SearchBook>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchBook>?): Boolean =
            size > capacity
    }

    fun get(id: String): SearchBook? = cards[id]

    fun put(book: SearchBook) {
        cards[book.id] = book
    }

    fun putAll(books: Collection<SearchBook>) {
        books.forEach(::put)
    }

    fun snapshot(): Map<String, SearchBook> = LinkedHashMap(cards)

    fun size(): Int = cards.size

    companion object {
        const val DEFAULT_CAPACITY = 600
    }
}
