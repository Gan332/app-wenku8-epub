package com.example.hyperreader.core

import android.net.Uri
import androidx.core.net.toUri
import com.example.hyperreader.model.Chapter
import com.example.hyperreader.model.ContentBlock
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.model.SearchField
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.get
import io.nightfish.lightnovelreader.api.book.BookInformation
import io.nightfish.lightnovelreader.api.book.BookVolumes
import io.nightfish.lightnovelreader.api.book.ChapterContent
import io.nightfish.lightnovelreader.api.book.ChapterInformation
import io.nightfish.lightnovelreader.api.book.Volume
import io.nightfish.lightnovelreader.api.book.WordCount
import io.nightfish.lightnovelreader.api.content.builder.buildContent
import io.nightfish.lightnovelreader.api.content.builder.image
import io.nightfish.lightnovelreader.api.content.builder.paragraph
import io.nightfish.lightnovelreader.api.error.WebRequestError
import io.nightfish.lightnovelreader.api.explore.ExploreBooksRow
import io.nightfish.lightnovelreader.api.explore.ExploreDisplayBook
import io.nightfish.lightnovelreader.api.identifier.Identifier
import io.nightfish.lightnovelreader.api.util.Cache
import io.nightfish.lightnovelreader.api.util.local
import io.nightfish.lightnovelreader.api.web.WebBookDataSource
import io.nightfish.lightnovelreader.api.web.explore.AbstractDefaultExplorePageProvider
import io.nightfish.lightnovelreader.api.web.explore.ExplorePageProvider
import io.nightfish.lightnovelreader.api.web.explore.ExploreTapPageDataSource
import io.nightfish.lightnovelreader.api.web.search.SearchProvider
import io.nightfish.lightnovelreader.api.web.search.SearchResult
import io.nightfish.lightnovelreader.api.web.search.SearchType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * 哔哩轻小说书源。
 *
 * 与 wenku8 共用同一套 LNR 契约与本工程的限流/白名单基础设施，但**没有登录墙**：
 * 详情、目录、正文、榜单、分类全部是公开页，因此不需要会话 Cookie，也不需要
 * `NovelDataSource` 的登录增强。搜索需要站点的图片验证码，由用户手动输入，
 * 不做任何自动绕过。
 */
class BilinovelBookSource(
    private val http: Wenku8HttpClient,
    private val search: BilinovelSearchProvider,
    private val explore: BilinovelExploreSource,
) : WebBookDataSource {

    override val id: Identifier = Identifier(NAMESPACE, "Bilinovel")

    override val permits: Int = 2

    override val cache: Cache = Cache(maxCountEachType = CACHE_MAX_COUNT, timeout = CACHE_TTL_MS)

    private val offlineFlow = MutableStateFlow(false)
    override val isOffLineFlow: StateFlow<Boolean> = offlineFlow.asStateFlow()

    override var offLine: Boolean = false
        private set

    private data class CachedVolumes(val value: BookVolumes, val at: Long)
    private val volumesCache = java.util.concurrent.ConcurrentHashMap<String, CachedVolumes>()

    override suspend fun isOffLine(): Boolean {
        val down = try {
            http.fetchTextInteractive(BilinovelUrls.top(), PROBE_JOB_ID, BilinovelUrls.BASE)
            false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            true
        }
        offLine = down
        offlineFlow.value = down
        return down
    }

    override suspend fun getBookInformation(id: String): Result<BookInformation, WebRequestError> =
        withContext(Dispatchers.IO) {
            val raw = BilinovelIds.decode(id)
            if (raw.isNullOrBlank()) return@withContext err("参数错误", "书本编号无效：$id")
            request("获取书本详情失败") {
                val url = BilinovelUrls.detail(raw)
                val page = http.fetchTextInteractive(url, "bili:info:$raw", BilinovelUrls.BASE)
                ensureReadable(page.html)
                val info = BilinovelParser.parseDetail(page.html, page.finalUrl)
                BookInformation(
                    id = BilinovelIds.encode(raw),
                    title = info.title,
                    author = info.author,
                    coverUri = info.coverUrl.toUriOrNull() ?: Uri.EMPTY,
                    description = info.description,
                    tags = info.tags,
                    publishingHouse = info.category,
                    wordCount = if (info.wordCount > 0) WordCount(info.wordCount.toInt()) else WordCount(-1),
                    lastUpdated = parseUpdatedAt(info.updatedAt),
                    isComplete = info.status.contains("完结"),
                )
            }
        }

    override suspend fun getBookVolumes(id: String): Result<BookVolumes, WebRequestError> =
        withContext(Dispatchers.IO) {
            val raw = BilinovelIds.decode(id)
            if (raw.isNullOrBlank()) return@withContext err("参数错误", "书本编号无效：$id")
            val cached = volumesCache[raw]
            if (cached != null && System.currentTimeMillis() - cached.at < VOLUME_CACHE_TTL_MS) {
                return@withContext Ok(cached.value)
            }
            request("获取目录失败") {
                val url = BilinovelUrls.catalog(raw)
                val page = http.fetchTextInteractive(url, "bili:index:$raw", BilinovelUrls.BASE)
                ensureReadable(page.html)
                val volumes = BilinovelParser.parseCatalog(page.html, id, page.finalUrl).map { volume ->
                    Volume(
                        volumeId = volume.title,
                        volumeTitle = volume.title,
                        chapters = volume.chapters.map { ChapterInformation(it.id, it.title) },
                    )
                }
                if (volumes.isEmpty()) throw Wenku8Exception("目录为空。", "EMPTY_INDEX")
                BookVolumes(BilinovelIds.encode(raw), volumes).also {
                    volumesCache[raw] = CachedVolumes(it, System.currentTimeMillis())
                }
            }
        }

    override suspend fun getChapterContent(
        chapterId: String,
        bookId: String,
    ): Result<ChapterContent, WebRequestError> = withContext(Dispatchers.IO) {
        val rawBook = BilinovelIds.decode(bookId)
        val rawChapter = BilinovelIds.decode(chapterId)
        if (rawBook.isNullOrBlank() || rawChapter.isNullOrBlank()) {
            return@withContext err("参数错误", "章节或书本编号无效：$bookId/$chapterId")
        }
        request("获取章节失败") {
            var url = BilinovelUrls.chapter(rawBook, rawChapter)
            val blocks = mutableListOf<ContentBlock>()
            val images = mutableListOf<String>()
            var title = ""
            var page = 0
            while (page < MAX_CHAPTER_PAGES) {
                page += 1
                val resource = http.fetchTextInteractive(url, "bili:chapter:$rawChapter:$page", BilinovelUrls.BASE)
                ensureReadable(resource.html)
                val parsed = BilinovelParser.parseChapter(
                    html = resource.html,
                    url = resource.finalUrl,
                    chapter = BilinovelChapter(rawChapter, title, url, false),
                )
                if (title.isBlank()) title = parsed.title
                val offset = images.size
                parsed.blocks.forEach { block ->
                    blocks += if (block is ContentBlock.Image) ContentBlock.Image(block.index + offset) else block
                }
                images += parsed.imageUrls
                val next = BilinovelParser.nextPageUrl(resource.html, resource.finalUrl, rawChapter) ?: break
                if (next == url) break
                url = next
            }
            val content = buildContent {
                blocks.forEach { block ->
                    when (block) {
                        is ContentBlock.Text -> paragraph { text(block.value) }
                        is ContentBlock.Rich -> paragraph { text(block.html) }
                        is ContentBlock.Image -> images.getOrNull(block.index)?.toUriOrNull()?.let { image(it) }
                    }
                }
            }
            val neighbours = neighbourChapters(rawBook, rawChapter)
            ChapterContent(
                id = rawChapter,
                title = title.ifBlank { rawChapter },
                content = content,
                prevChapter = neighbours.first,
                nextChapter = neighbours.second,
            )
        }
    }

    override val searchProvider: SearchProvider = search

    override val explorePageProvider: ExplorePageProvider = explore.lnrProvider

    val exploreSectionSource: ExploreSectionSource = explore

    val searchProviderApi: BilinovelSearchProvider = search

    private suspend fun neighbourChapters(bookId: String, chapterId: String): Pair<String?, String?> {
        val volumes = getBookVolumes(BilinovelIds.encode(bookId)).get() ?: return null to null
        val flat = volumes.volumes.flatMap { it.chapters }
        val index = flat.indexOfFirst { it.id == chapterId }
        if (index < 0) return null to null
        return flat.getOrNull(index - 1)?.id to flat.getOrNull(index + 1)?.id
    }

    private fun ensureReadable(html: String) {
        if (Wenku8Parser.looksLikeChallenge(html)) {
            throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
        }
    }

    private suspend fun <T> request(
        message: String,
        block: suspend () -> T,
    ): Result<T, WebRequestError> = try {
        Ok(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        err(message, error.message ?: "网络请求时出现了错误", error)
    }

    private fun err(title: String, message: String, cause: Throwable? = null): Result<Nothing, WebRequestError> =
        Err(WebRequestError(title, message, cause))

    private fun String.toUriOrNull(): Uri? = runCatching { toUri() }.getOrNull()

    private fun parseUpdatedAt(raw: String): LocalDateTime {
        val value = raw.trim()
        if (value.isBlank()) return LocalDateTime.MIN
        return runCatching { LocalDateTime.parse(value, DATE_TIME_FORMATTER) }
            .recoverCatching { LocalDate.parse(value, DATE_FORMATTER).atStartOfDay() }
            .getOrElse { LocalDateTime.MIN }
    }

    companion object {
        const val NAMESPACE = "bilinovel"
        private const val PROBE_JOB_ID = "bili:probe"
        private const val CACHE_MAX_COUNT = 32
        private const val CACHE_TTL_MS = 30 * 60 * 1000
        private const val VOLUME_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CHAPTER_PAGES = 30
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        private val DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}

/** 哔哩轻小说搜索：图片验证码由用户手动输入，通过后站点自身给 30 分钟免验证窗口。 */
class BilinovelSearchProvider(private val http: Wenku8HttpClient) : SearchProvider {

    override val searchTypes: List<SearchType> = listOf(
        SearchType("all", "书名或作者".local(), "输入书名或作者".local()),
    )

    override fun search(searchType: SearchType, keyword: String): Flow<SearchResult> = flow {
        val query = keyword.trim()
        if (query.isBlank()) {
            emit(SearchResult.Empty())
            return@flow
        }
        try {
            val page = search(query, SearchField.TITLE, 1)
            if (page.books.isEmpty()) emit(SearchResult.Empty())
            else {
                page.books.forEach { emit(SearchResult.MultipleBook(it.id)) }
                emit(SearchResult.End())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            emit(SearchResult.Error(error))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun search(keyword: String, field: SearchField, page: Int): BilinovelBookList {
        val url = BilinovelUrls.search(keyword, page)
        val resource = http.fetchTextInteractive(url, "bili:search", BilinovelUrls.BASE)
        if (Wenku8Parser.looksLikeChallenge(resource.html)) {
            throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
        }
        if (BilinovelParser.looksLikeCaptcha(resource.html)) {
            val captcha = BilinovelParser.parseCaptcha(resource.html, resource.finalUrl, keyword, field)
                ?: throw Wenku8Exception("搜索验证页解析失败。", "CAPTCHA_PARSE")
            throw BilinovelCaptchaRequired(captcha)
        }
        return BilinovelParser.parseSearch(resource.html, resource.finalUrl, page)
    }

    suspend fun verify(captcha: BilinovelCaptcha, code: String): BilinovelBookList {
        val fields = mapOf(
            "searchkey" to captcha.keyword,
            "searchtype" to "all",
            "search_challenge" to captcha.challenge,
            "search_code" to code.trim(),
        )
        val resource = http.postForm(BilinovelUrls.searchPost(), fields, "bili:search:verify", BilinovelUrls.BASE)
        if (Wenku8Parser.looksLikeChallenge(resource.html)) {
            throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
        }
        if (BilinovelParser.looksLikeCaptcha(resource.html)) {
            val next = BilinovelParser.parseCaptcha(resource.html, resource.finalUrl, captcha.keyword, captcha.field)
                ?: throw Wenku8Exception("验证码错误，请重试。", "CAPTCHA_INVALID")
            throw BilinovelCaptchaRequired(next)
        }
        return BilinovelParser.parseSearch(resource.html, resource.finalUrl, 1)
    }

    suspend fun captchaImage(captcha: BilinovelCaptcha): ByteArray {
        val url = captcha.imageUrl + if (captcha.imageUrl.contains('?')) "&refresh=" else "?refresh="
        return http.fetchBytes(url + System.currentTimeMillis(), "bili:captcha", BilinovelUrls.BASE, image = true)
    }
}

/**
 * 哔哩轻小说探索页数据源。
 *
 * 站点公开页没有登录墙：首页取 `/top.html` 的 6 个推荐块；全部页取各类榜单；
 * 分类页取 `/wenku/` 的标签筛选（tagid）。全部都是匿名请求。
 */
class BilinovelExploreSource(private val http: Wenku8HttpClient) : ExploreSectionSource {

    private data class CachedHome(val rows: List<ExploreFeedRow>, val books: Map<String, List<SearchBook>>, val at: Long)

    private var cachedHome: CachedHome? = null
    private var cachedTagRows: List<ExploreFeedRow>? = null

    private val topDefinitions: List<ExploreFeedRow> = listOf(
        "monthflower" to "月鲜花榜",
        "monthvisit" to "月点击榜",
        "monthvote" to "月推荐榜",
        "goodnum" to "收藏榜",
        "newhot" to "新书榜",
        "lastupdate" to "最近更新",
    ).map { (kind, title) ->
        ExploreFeedRow(
            id = "bili-top-$kind",
            title = title,
            url = BilinovelUrls.topList(kind),
            kind = ExploreRowKind.PUBLIC,
            expandable = true,
        )
    }

    private val fallbackTags = listOf(
        "恋爱" to 64,
        "后宫" to 48,
        "校园" to 63,
        "百合" to 27,
        "转生" to 26,
        "异世界" to 47,
        "奇幻" to 15,
        "冒险" to 61,
        "欢乐向" to 222,
        "女性视角" to 231,
    )

    private val provider = BilinovelExploreProvider(this)

    val lnrProvider: ExplorePageProvider get() = provider

    override fun sourceId(): String = BilinovelBookSource.NAMESPACE

    override fun sections(): List<ExploreSection> = listOf(
        ExploreSection(ExploreFeed.TAB_HOME, "首页", emptyList()),
        ExploreSection(ExploreFeed.TAB_ALL, "全部", topDefinitions),
        ExploreSection(ExploreFeed.TAB_TAGS, "分类", emptyList()),
    )

    override fun allRows(): List<ExploreFeedRow> = topDefinitions

    override fun homeFallbackRows(): List<ExploreFeedRow> = topDefinitions

    override suspend fun loadRow(row: ExploreFeedRow): List<SearchBook> = loadRowPage(row).books

    override suspend fun homeRows(): List<ExploreFeedRow> {
        val cached = cachedHome
        if (cached != null && System.currentTimeMillis() - cached.at < HOME_CACHE_TTL_MS) {
            return cached.rows
        }
        val resource = http.fetchTextInteractive(BilinovelUrls.top(), "bili:explore:home", BilinovelUrls.BASE)
        ensureReadable(resource.html)
        val parsed = BilinovelParser.parseTopRows(resource.html, resource.finalUrl)
        if (parsed.isEmpty()) return topDefinitions
        val rows = parsed.take(6).mapIndexed { index, block ->
            ExploreFeedRow(
                id = "bili-home-$index",
                title = block.title,
                url = block.url,
                kind = ExploreRowKind.HOME,
                homeIndex = index,
            )
        }
        cachedHome = CachedHome(rows, parsed.take(6).mapIndexed { index, block -> "bili-home-$index" to block.books }.toMap(), System.currentTimeMillis())
        return rows
    }

    override suspend fun tagNames(): List<String> = tagRows().map { it.title }

    override suspend fun tagRows(): List<ExploreFeedRow> {
        cachedTagRows?.let { return it }
        val resource = try {
            http.fetchTextInteractive(BilinovelUrls.wenku(), "bili:explore:tags", BilinovelUrls.BASE)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val parsed = resource?.let { BilinovelParser.parseTagRows(it.html, it.finalUrl) }.orEmpty()
        val rows = if (parsed.isNotEmpty()) {
            parsed.map { block ->
                ExploreFeedRow(
                    id = "bili-tag-${block.title}",
                    title = block.title,
                    url = block.url,
                    kind = ExploreRowKind.PUBLIC,
                    expandable = true,
                    tag = block.title,
                )
            }
        } else {
            fallbackTags.map { (title, id) ->
                ExploreFeedRow(
                    id = "bili-tag-$title",
                    title = title,
                    url = BilinovelUrls.tag(id),
                    kind = ExploreRowKind.PUBLIC,
                    expandable = true,
                    tag = title,
                )
            }
        }
        cachedTagRows = rows.take(MAX_TAG_ROWS)
        return cachedTagRows!!
    }

    override suspend fun loadRowPage(row: ExploreFeedRow, page: Int): ExploreRowPage {
        require(page >= 1)
        if (row.kind == ExploreRowKind.HOME) {
            val cached = cachedHome?.books?.get(row.id)
            if (cached != null) return ExploreRowPage(if (page == 1) cached else emptyList())
        }
        // 详情页点标签时只知道标签名，没有筛选链接；按名称从 /wenku/ 的 tagid 映射里找一次。
        val target = if (row.kind == ExploreRowKind.TAG) {
            tagRows().firstOrNull { it.title.equals(row.tag, ignoreCase = true) }
                ?: return ExploreRowPage(emptyList())
        } else {
            row
        }
        if (target.url.isBlank()) return ExploreRowPage(emptyList())
        val url = pageUrl(target.url, page)
        val resource = http.fetchTextInteractive(url, "bili:explore:${target.id}:$page", BilinovelUrls.BASE)
        ensureReadable(resource.html)
        val parsed = BilinovelParser.parseBookList(resource.html, resource.finalUrl, page)
        return ExploreRowPage(parsed.books, parsed.hasNext)
    }

    private fun ensureReadable(html: String) {
        if (Wenku8Parser.looksLikeChallenge(html)) {
            throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
        }
    }

    private fun pageUrl(url: String, page: Int): String {
        if (page <= 1) return url
        if (url.contains("/top/")) return url.replace(Regex("/\\d+\\.html$"), "/$page.html")
        if (url.contains("/wenku/")) return url.replace(Regex("_\\d+_0\\.html$"), "_${page}_0.html")
        return url
    }

    companion object {
        private const val HOME_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_TAG_ROWS = 49
    }
}

private class BilinovelExploreProvider(
    private val source: BilinovelExploreSource,
) : AbstractDefaultExplorePageProvider() {

    private val definitions = source.sections()

    init {
        definitions.forEach { section ->
            registerTapPage(section.id, BilinovelSectionTapPage(section, source))
        }
    }
}

private class BilinovelSectionTapPage(
    private val section: ExploreSection,
    private val source: BilinovelExploreSource,
) : ExploreTapPageDataSource {

    override val title: String = section.title

    override fun getRowsFlow(): Flow<List<ExploreBooksRow>> = flow {
        val rows = when (section.id) {
            ExploreFeed.TAB_HOME -> try {
                source.homeRows().ifEmpty { source.homeFallbackRows() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                source.homeFallbackRows()
            }
            ExploreFeed.TAB_TAGS -> source.tagRows()
            else -> source.allRows()
        }
        val emitted = mutableListOf<ExploreBooksRow>()
        for (row in rows) {
            val books = try {
                source.loadRowPage(row, page = 1).books
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                emptyList()
            }
            emitted += ExploreBooksRow(
                title = row.title,
                bookList = books.map {
                    ExploreDisplayBook(
                        id = it.id,
                        title = it.title,
                        author = it.author,
                        coverUri = it.coverUrl?.let { url -> runCatching { url.toUri() }.getOrNull() } ?: Uri.EMPTY,
                    )
                },
            )
            emit(emitted.toList())
        }
    }.flowOn(Dispatchers.IO)
}
