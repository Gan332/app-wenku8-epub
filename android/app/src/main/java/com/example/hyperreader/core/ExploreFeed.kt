package com.example.hyperreader.core

import com.example.hyperreader.model.SearchBook
import java.time.YearMonth

/**
 * 探索页的分区与取数定义。
 *
 * 信息架构（0.19.0 全量重构）：
 * - **年度精选**：当前年份往前 5 年，每年一行；
 * - **月度新书**：当前月份往前 3 个月，每月一行。
 *
 * 两个分区同屏展示，不再用 TabRow 一次只看一个榜。所有行都是匿名公开页
 * （`/zt/sugoi/{year}.php`、`/zt/booklist/{yyyyMM}.php`），无登录门控。
 *
 * 这里只负责“分区 / 行 → 卡片 ID / 卡片”的纯数据规则；页面状态在
 * [com.example.hyperreader.ui.ExploreState]，网络取数由
 * [com.example.hyperreader.core.Wenku8ExplorePageProvider] 走无会话客户端。
 */
object ExploreFeed {
    /** 年度精选分区 ID。 */
    const val SECTION_ANNUAL = "annual"

    /** 月度新书分区 ID。 */
    const val SECTION_MONTHLY = "monthly"

    /**
     * 生成两个分区。顺序固定：年度精选在前，月度新书在后。
     *
     * 行标题不再带分区名（避免「年度精选」出现两次）：
     * 年度行叫「2026 年度」，月度行叫「2026 年 11 月」。
     */
    fun sections(today: YearMonth = YearMonth.now()): List<ExploreSection> {
        val year = today.year
        val annual = (0 until 5).map { offset ->
            val value = year - offset
            ExploreFeedRow(
                id = "sugoi-$value",
                title = "$value 年度",
                url = Wenku8Urls.sugoi(value),
            )
        }
        val monthly = (0 until 3).map { offset ->
            val value = today.minusMonths(offset.toLong())
            val stamp = "${value.year}${value.monthValue.toString().padStart(2, '0')}"
            ExploreFeedRow(
                id = "booklist-$stamp",
                title = "${value.year} 年 ${value.monthValue} 月",
                url = Wenku8Urls.booklist(stamp),
            )
        }
        return listOf(
            ExploreSection(SECTION_ANNUAL, "年度精选", annual),
            ExploreSection(SECTION_MONTHLY, "月度新书", monthly),
        )
    }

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
 * 这里只缓存**展示字段**，不参与会话、目录或导出；容量上限按 8 个公开榜单的常见规模取值，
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
