package com.example.hyperreader.core

import com.example.hyperreader.model.SearchBook

/**
 * 登录墙内的数据源：官方标签与 toplist 榜单。
 *
 * 探索公开榜（年/月/首页）仍由 [ExploreSectionSource] 的无会话链路提供；
 * 这里只在用户已登录时按本人会话访问 `toplist.php` / `tags.php`，
 * 不在匿名场景内置任何凭据，也不碰 `articlelist.php`。
 */
class Wenku8DataSource(
    private val http: Wenku8HttpClient,
    private val sessionStore: SessionGate,
) : NovelDataSource {
    override val id = "wenku8"
    override val displayName = "Wenku8 轻小说文库"

    /**
     * 官方标签列表（`tags.php` 首页的标签锚点）。只在用户**已登录**时抓取——
     * 该接口匿名会被 302 到登录页；无会话时返回空，由本地书目索引兜底。
     */
    override suspend fun officialTags(): List<String> {
        if (!sessionStore.hasSession()) return emptyList()
        val result = http.fetchTextInteractive(Wenku8Urls.TAGS, "explore:tags", Wenku8Urls.BASE)
        requireLoggedInPage(result.html)
        return Wenku8Parser.parseTagList(result.html, result.finalUrl)
    }

    /** 单个标签的书（`tags.php?t=X` 第 1 页）。需要用户自己的会话，不内置任何凭据。 */
    override suspend fun tagBooks(tag: String): List<SearchBook> = tagPage(tag, 1).books

    /** 标签分页：`tags.php` 与站内搜索一样用 `page=` 翻页。 */
    override suspend fun tagPage(tag: String, page: Int): ExploreRowPage {
        if (!sessionStore.hasSession()) throw Wenku8Exception("浏览标签需要登录 wenku8。", "AUTH_REQUIRED")
        val result = http.fetchTextInteractive(Wenku8Urls.tag(tag, page), "explore:tag:$tag:$page", Wenku8Urls.BASE)
        requireLoggedInPage(result.html)
        val parsed = Wenku8Parser.parseSearchPage(result.html, result.finalUrl, page)
        return ExploreRowPage(parsed.books, parsed.hasNextPage)
    }

    /** 登录墙内榜单：`toplist.php?sort=…&page=N`。 */
    override suspend fun topList(sort: String, page: Int): ExploreRowPage {
        if (!sessionStore.hasSession()) throw Wenku8Exception("查看榜单需要登录 wenku8。", "AUTH_REQUIRED")
        val result = http.fetchTextInteractive(
            Wenku8Urls.toplist(sort, page),
            "explore:toplist:$sort:$page",
            Wenku8Urls.BASE,
        )
        requireLoggedInPage(result.html)
        val parsed = Wenku8Parser.parseTopListPage(result.html, result.finalUrl, page)
        return ExploreRowPage(parsed.books, parsed.hasNextPage)
    }

    /** 会话失效时清本地会话并抛出登录提示；**不尝试绕过**登录墙。 */
    private fun requireLoggedInPage(html: String) {
        if (Wenku8Parser.looksLikeLoginPage(html)) {
            sessionStore.clear()
            throw Wenku8Exception("wenku8 登录已过期，请重新登录。", "AUTH_REQUIRED")
        }
    }
}

/**
 * 匿名公开榜单的传输层。
 *
 * 与 [Wenku8DataSource] 分开：它**不带会话 Cookie**，只允许 `cf_clearance` 这类
 * 人机验证凭证（由 Application 注入 `clearanceCookieJar()`）。这样即使用户已登录，
 * 公开榜也不会把 `jieqiUserInfo` / `PHPSESSID` 发到匿名页面。
 *
 * 节奏：用户切到探索页触发的行/首页块走交互档（120ms 间隔、6 秒 6 次后自动退回 1 秒），
 * 榜单不再逐行等满 1 秒；后台逐本补全 [loadBook] 仍走批量档，避免把 20 次补全挤成突刺。
 */
class ExplorePublicSource(private val http: Wenku8HttpClient) : ExploreSectionSource {
    /** 与 [ExploreFeed] 同源的分区定义；书源侧提供者以它注册 LNR tap page。 */
    override fun sections(): List<ExploreSection> = ExploreFeed.sections()

    /**
     * 抓取一个公开榜单行（某年度 / 某月份）。
     *
     * 公开页页眉自带登录表单，不能按 HTML 里的表单判登录墙；只看是否被重定向到登录页。
     * 卡片解析走 [Wenku8Parser.parsePublicCards]（跳过登录表单启发式，但仍识别风控页）。
     */
    override suspend fun loadRow(row: ExploreFeedRow): List<SearchBook> {
        val result = http.fetchTextInteractive(row.resolveUrl(), "explore-public:${row.id}", Wenku8Urls.BASE)
        if (Wenku8Url.isLoginUrl(result.finalUrl)) {
            throw Wenku8Exception("公开榜单需要先完成站点登录或浏览器验证。", "AUTH_REQUIRED")
        }
        return Wenku8Parser.parsePublicCards(result.html, result.finalUrl)
    }

    /** 站点主页推荐块（LNR 首页）；匿名可访问，但主页不在中继白名单内，始终直连。 */
    suspend fun loadHomeBlocks(): List<Wenku8Parser.HomeBlock> {
        val result = http.fetchTextInteractive(Wenku8Urls.HOME, "explore-public:home", Wenku8Urls.BASE)
        if (Wenku8Url.isLoginUrl(result.finalUrl)) {
            throw Wenku8Exception("站点主页需要先完成浏览器验证。", "AUTH_REQUIRED")
        }
        return Wenku8Parser.parseHomeBlocks(result.html, result.finalUrl)
    }

    /**
     * 公开书籍卡片：`articleinfo.php` 是免登录端点，但详情页仍可能返回登录/风控页，
     * 因此解析前显式识别，避免把错误 HTML 当成“空卡片”缓存下来。
     *
     * 这里只返回展示字段，不碰目录/正文；探索详情仍由 `ExploreDetailRepository` 负责。
     */
    suspend fun loadBook(bookId: String): SearchBook {
        val id = bookId.filter(Char::isDigit)
        require(id.isNotBlank()) { "书籍 ID 无效。" }
        val url = Wenku8Urls.articleInfo(id)
        val result = http.fetchText(url, "explore-public:book:$id", Wenku8Urls.BASE)
        // 同上：`articleinfo.php` 页眉也带登录表单，只认最终 URL 被重定向到登录页。
        if (Wenku8Url.isLoginUrl(result.finalUrl)) {
            throw Wenku8Exception("公开书籍详情需要先完成站点登录或浏览器验证。", "AUTH_REQUIRED")
        }
        val entry = Wenku8Parser.parseCatalogEntry(result.html, result.finalUrl)
        // 解析失败时 id 会为空；不能把空 key 写进跨轮缓存，否则该 ID 永远补不上。
        if (entry.id.isBlank()) throw Wenku8Exception("公开书籍详情解析失败。", "PARSE_FAILED")
        return SearchBook(
            id = entry.id,
            title = entry.title,
            author = entry.author,
            category = entry.category,
            status = entry.status,
            updatedAt = entry.updatedAt,
            wordCount = entry.wordCount,
            coverUrl = entry.coverUrl,
            sourceUrl = entry.sourceUrl,
        )
    }
}

/**
 * 探索页的宿主入口。
 *
 * 公开榜的分区与行定义由 [ExploreSectionSource]（书源侧的提供者）负责；
 * 这里保留两件仍按登录态区分的事：官方标签与缺字段卡片的公开补全。
 */
class ExploreRepository(
    private val dataSource: NovelDataSource,
    private val publicSource: ExplorePublicSource? = null,
) {
    val sourceId = dataSource.id
    val sourceName = dataSource.displayName

    /** 匿名公开榜缺失卡片的补全：只走无会话客户端，绝不回落到带用户 Cookie 的书源。 */
    suspend fun loadPublicBook(bookId: String): SearchBook =
        requireNotNull(publicSource) { "公开榜单数据源未装配。" }.loadBook(bookId)

    /** 官方标签列表；匿名源返回空列表，由本地索引兜底。 */
    suspend fun officialTags(): List<String> = dataSource.officialTags()

    /** 官方标签下的书；登录过期由数据源抛 AUTH_REQUIRED，调用方回落本地结果。 */
    suspend fun tagBooks(tag: String): List<SearchBook> = dataSource.tagBooks(tag)
}
