package com.example.hyperreader.core

import com.example.hyperreader.model.ContentBlock
import com.example.hyperreader.model.ParsedChapter
import com.example.hyperreader.model.SearchBook
import com.example.hyperreader.model.SearchField
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.net.URI
import java.net.URLEncoder

/**
 * 哔哩轻小说（bilinovel / linovelib）书源常量。
 *
 * `www.linovelib.com` 在部分网络会被 Cloudflare 挑战，`w.linovelib.com` 是同一站点的
 * 移动端入口，内容一致；因此抓取统一走 `w.` 入口，展示用的规范 URL 也用 `w.`。
 */
object BilinovelUrls {
    // 移动端入口对榜单/文库列表更稳定；详情、目录与正文走桌面入口，
    // 因为移动端正文会在章节中途截断并插入「内容加载失败」占位。
    const val MOBILE = "https://w.linovelib.com"
    const val DESKTOP = "https://www.linovelib.com"
    const val BASE = MOBILE
    const val COVER_BASE = "https://www.bilinovel.net"

    fun detail(bookId: String) = "$DESKTOP/novel/${digits(bookId)}.html"

    fun catalog(bookId: String) = "$DESKTOP/novel/${digits(bookId)}/catalog"

    fun chapter(bookId: String, chapterId: String) = "$DESKTOP/novel/${digits(bookId)}/${digits(chapterId)}.html"

    fun chapterPage(bookId: String, chapterId: String, page: Int) =
        if (page <= 1) chapter(bookId, chapterId) else "$DESKTOP/novel/${digits(bookId)}/${digits(chapterId)}_$page.html"

    fun search(keyword: String, page: Int = 1): String {
        val encoded = URLEncoder.encode(keyword, Charsets.UTF_8.name())
        val pagePart = if (page > 1) "&page=$page" else ""
        return "$MOBILE/search.html?searchkey=$encoded&searchtype=all$pagePart"
    }

    fun searchPost() = "$MOBILE/search.html"

    fun top() = "$MOBILE/top.html"

    fun topList(kind: String, page: Int = 1) = "$MOBILE/top/$kind/$page.html"

    fun wenku(page: Int = 1) = "$MOBILE/wenku/lastupdate_0_0_0_0_0_0_0_${page}_0.html"

    // 顺序：order_tagid_isfull_anime_rgroupid_sortid_typeid_words_page_update
    fun tag(tagId: Int, page: Int = 1) = "$MOBILE/wenku/lastupdate_${tagId}_0_0_0_0_0_0_${page}_0.html"

    fun cover(bookId: String): String {
        val id = digits(bookId).toLongOrNull() ?: return ""
        val bucket = id / 1000
        return "$COVER_BASE/files/article/image/$bucket/$id/${id}s.jpg"
    }

    fun resolve(base: String, value: String?): String? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (raw.startsWith("//")) return "https:$raw"
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return Wenku8Url.canonicalizeImage(raw)
        }
        return try {
            URI(base).resolve(raw).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun digits(value: String) = value.filter(Char::isDigit)
}

/** 书源 id 编码：在原始数字 id 上加偏移，避免与 wenku8 的书籍 id 撞车。 */
object BilinovelIds {
    private const val OFFSET = 2_000_000_000L

    fun encode(raw: String): String {
        val id = raw.filter(Char::isDigit).toLongOrNull() ?: return raw
        return (id + OFFSET).toString()
    }

    fun decode(value: String): String? {
        val id = value.filter(Char::isDigit).toLongOrNull() ?: return null
        return if (id >= OFFSET) (id - OFFSET).toString() else id.toString()
    }

    fun isBilinovel(value: String): Boolean =
        value.filter(Char::isDigit).toLongOrNull()?.let { it >= OFFSET } == true
}

/** 与 Android `CookieManager` 共用 Cookie 的 OkHttp CookieJar。 */
class AndroidCookieJar : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val manager = android.webkit.CookieManager.getInstance()
        cookies.forEach { manager.setCookie(url.toString(), it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val header = android.webkit.CookieManager.getInstance().getCookie(url.toString()).orEmpty()
        if (header.isBlank()) return emptyList()
        return header.split(';').mapNotNull { part ->
            val name = part.substringBefore('=', "").trim()
            val value = part.substringAfter('=', "").trim()
            if (name.isBlank()) return@mapNotNull null
            runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(url.host)
                    .path("/")
                    .build()
            }.getOrNull()
        }
    }
}

data class BilinovelRow(val title: String, val url: String, val books: List<SearchBook>)

data class BilinovelChapter(
    val id: String,
    val title: String,
    val url: String,
    val isIllustration: Boolean,
)

data class BilinovelVolume(val title: String, val chapters: List<BilinovelChapter>)

data class BilinovelBookInfo(
    val bookId: String,
    val title: String,
    val author: String,
    val coverUrl: String,
    val description: String,
    val category: String,
    val status: String,
    val updatedAt: String,
    val wordCount: Long,
    val latestChapter: String,
    val sourceUrl: String,
    val tags: List<String>,
)

data class BilinovelBookList(
    val books: List<SearchBook>,
    val page: Int,
    val hasNext: Boolean,
)

data class BilinovelCaptcha(
    val challenge: String,
    val imageUrl: String,
    val keyword: String,
    val field: SearchField,
)

class BilinovelCaptchaRequired(val captcha: BilinovelCaptcha) : Exception("哔哩轻小说搜索需要图片验证。")

object BilinovelParser {
    private val chapterIdRegex = Regex("/novel/\\d+/(\\d+)\\.html")
    private val bookIdRegex = Regex("/novel/(\\d+)\\.html")
    private val wordCountRegex = Regex("([\\d.]+)\\s*万")
    private val dateRegex = Regex("\\d{4}-\\d{2}-\\d{2}(?: \\d{2}:\\d{2}:\\d{2})?")
    private val rawWordCountRegex = Regex("([\\d,]+)\\s*字")

    fun parseDetail(html: String, url: String): BilinovelBookInfo {
        val doc = Jsoup.parse(html, url)
        val bookId = bookIdOf(url) ?: url.substringAfterLast('/').substringBefore('.')
        val ogTitle = meta(doc, "og:novel:book_name").ifBlank { meta(doc, "og:title") }
        val title = ogTitle.ifBlank {
            doc.selectFirst("h1.book-title, h1.book-name")?.text()?.trim().orEmpty()
        }
        val author = meta(doc, "og:novel:author").ifBlank {
            doc.selectFirst("meta[name=author]")?.attr("content")?.trim().orEmpty()
        }.ifBlank {
            cleanText(doc.selectFirst("span.authorname a, .book-info .au-name a"))
        }
        val coverRaw = meta(doc, "og:image").ifBlank {
            doc.selectFirst("img.book-cover, .book-img img")?.let {
                BilinovelUrls.resolve(url, it.attr("src"))
            }.orEmpty()
        }
        val cover = BilinovelUrls.resolve(url, coverRaw).orEmpty()
        val mobileDescription = doc.selectFirst("#bookSummary content")?.text()?.trim()
        val desktopDescription = doc.selectFirst("div.book-dec")?.let { element ->
            val clone = element.clone()
            clone.select("aside, .backupname, script, style").remove()
            clone.text().trim()
        }
        val description = mobileDescription?.takeIf { it.isNotBlank() }
            ?: desktopDescription?.takeIf { it.isNotBlank() }
            ?: meta(doc, "og:description")
        val metaText = (
            doc.select("p.book-meta.book-layout-inline").map { it.text() } +
                doc.select("div.nums").map { it.text() } +
                doc.select(".au-words").map { it.text() }
            ).joinToString(" | ")
        val status = meta(doc, "og:novel:status").ifBlank {
            cleanText(doc.selectFirst("a.state, .book-label .state")).ifBlank {
                when {
                    metaText.contains("完结") -> "完结"
                    metaText.contains("连载") -> "连载"
                    else -> ""
                }
            }
        }
        val updatedAt = meta(doc, "og:novel:update_time").ifBlank {
            dateRegex.find(metaText)?.value.orEmpty()
        }
        val wordCount = parseWordCount(metaText)
        val latestChapter = meta(doc, "og:novel:latest_chapter_name").ifBlank {
            doc.selectFirst("a.book-status")?.text()?.trim().orEmpty()
        }
        val category = meta(doc, "og:novel:category").ifBlank {
            doc.selectFirst("span.tag-small.yellow")?.text()?.trim().orEmpty()
        }
        val tags = buildList {
            addAll(doc.select("p.book-meta span.tag-small-group a, p.book-meta em.tag-small a")
                .map { it.text().trim() })
            addAll(doc.select("div.book-label span a").map { it.text().trim() })
            addAll(meta(doc, "og:novel:tags").split(Regex("[\\s,]+")))
            addAll(doc.select("meta[name=tags]").map { it.attr("content") }
                .flatMap { it.split(Regex("[\\s,]+")) })
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return BilinovelBookInfo(
            bookId = BilinovelIds.encode(bookId),
            title = title.ifBlank { "未命名" },
            author = author.ifBlank { "未知作者" },
            coverUrl = cover.ifBlank { BilinovelUrls.cover(bookId) },
            description = description,
            category = category,
            status = status,
            updatedAt = updatedAt,
            wordCount = wordCount,
            latestChapter = latestChapter,
            sourceUrl = BilinovelUrls.detail(bookId),
            tags = tags,
        )
    }

    fun parseCatalog(html: String, bookId: String, url: String): List<BilinovelVolume> {
        val doc = Jsoup.parse(html, url)
        val rawId = BilinovelIds.decode(bookId) ?: bookId
        val volumes = doc.select("div.catalog-volume, div.volume").mapNotNull { volume ->
            val title = volume.selectFirst(
                "li.chapter-bar h3, .chapter-bar h3, div.volume-info h2, .volume-info h2",
            )?.text()?.trim()?.takeIf { it.isNotBlank() } ?: "正文"
            val chapters = volume.select("li.chapter-li a[href], ul.chapter-list li a[href]").mapNotNull { anchor ->
                chapterOf(anchor, rawId, url)
            }.distinctBy { it.id }
            if (chapters.isEmpty()) null else BilinovelVolume(title, chapters)
        }
        if (volumes.isNotEmpty()) return volumes
        val fallback = doc.select("li.chapter-li a[href], ul.chapter-list li a[href]")
            .mapNotNull { chapterOf(it, rawId, url) }
            .distinctBy { it.id }
        return if (fallback.isEmpty()) emptyList() else listOf(BilinovelVolume("正文", fallback))
    }

    fun parseBookList(html: String, url: String, requestedPage: Int): BilinovelBookList {
        val doc = Jsoup.parse(html, url)
        val books = doc.select("li.book-li, div.book-li, li.book-item, div.book-item").mapNotNull { item ->
            val anchor = item.selectFirst("a.book-layout[href*=/novel/], a[href*=/novel/]") ?: return@mapNotNull null
            val href = BilinovelUrls.resolve(url, anchor.attr("href")) ?: return@mapNotNull null
            val rawId = bookIdOf(href) ?: return@mapNotNull null
            val title = cleanText(item.selectFirst("h4.book-title, .book-title")) ?: anchor.text().trim()
            val author = cleanText(item.selectFirst(".book-author, .author"))
            val cover = item.selectFirst("img")?.let { img ->
                BilinovelUrls.resolve(url, img.attr("data-src").ifBlank { img.attr("src") })
            } ?: BilinovelUrls.cover(rawId)
            val status = item.selectFirst(".tag-small.red, span.tag-small.red")?.text()?.trim().orEmpty()
            val category = item.selectFirst(".tag-small.yellow, span.tag-small.yellow")?.text()?.trim().orEmpty()
            val wordText = item.selectFirst(".tag-small.blue, span.tag-small.blue")?.text()?.trim().orEmpty()
            val description = item.selectFirst("p.book-intro, p.book-desc, .book-intro")?.text()?.trim().orEmpty()
            SearchBook(
                id = BilinovelIds.encode(rawId),
                title = title.ifBlank { "未命名" },
                author = author.ifBlank { "未知作者" },
                category = category,
                status = status,
                updatedAt = "",
                wordCount = parseWordCount(wordText),
                coverUrl = cover,
                latestChapter = "",
                sourceUrl = href,
            )
        }
        val page = paginationCurrent(doc) ?: requestedPage
        val last = paginationLast(doc)
        val hasNextLink = doc.selectFirst(
            "div.pagelink a:contains(下一页), div.pagination a:contains(下一页), ul.pagination a:contains(下一页), a.next",
        ) != null
        return BilinovelBookList(
            books = books,
            page = page,
            hasNext = (last != null && page < last) || (last == null && hasNextLink),
        )
    }

    fun parseTopRows(html: String, url: String): List<BilinovelRow> {
        val doc = Jsoup.parse(html, url)
        return doc.select("div.category-list").mapNotNull { block ->
            val header = block.selectFirst("a.fl-header") ?: return@mapNotNull null
            val title = cleanText(header.selectFirst(".fl-header-l")) ?: header.text().trim()
            val href = BilinovelUrls.resolve(url, header.attr("href")) ?: return@mapNotNull null
            val books = block.select("ul.fl-content li.fl-content-li a[href*=/novel/]").mapNotNull { anchor ->
                val bookUrl = BilinovelUrls.resolve(url, anchor.attr("href")) ?: return@mapNotNull null
                val rawId = bookIdOf(bookUrl) ?: return@mapNotNull null
                val bookTitle = anchor.text().trim().ifBlank { anchor.attr("title").trim() }
                if (bookTitle.isBlank()) return@mapNotNull null
                SearchBook(
                    id = BilinovelIds.encode(rawId),
                    title = bookTitle,
                    author = "未知作者",
                    category = "",
                    status = "",
                    updatedAt = "",
                    wordCount = 0,
                    coverUrl = BilinovelUrls.cover(rawId),
                    latestChapter = "",
                    sourceUrl = bookUrl,
                )
            }
            if (books.isEmpty()) null else BilinovelRow(title.ifBlank { "排行榜" }, href, books)
        }
    }

    fun parseTagRows(html: String, url: String): List<BilinovelRow> {
        val doc = Jsoup.parse(html, url)
        return doc.select("a.jsTag[data-filter-type=tagid]").mapNotNull { anchor ->
            val id = anchor.attr("data-filter-value").toIntOrNull() ?: return@mapNotNull null
            if (id <= 0) return@mapNotNull null
            val title = anchor.text().trim()
            if (title.isBlank()) return@mapNotNull null
            BilinovelRow(title, BilinovelUrls.tag(id), emptyList())
        }.distinctBy { it.title }
    }

    fun parseSearch(html: String, url: String, page: Int): BilinovelBookList =
        parseBookList(html, url, page)

    fun parseCaptcha(html: String, url: String, keyword: String, field: SearchField): BilinovelCaptcha? {
        val doc = Jsoup.parse(html, url)
        val challenge = doc.selectFirst("input[name=search_challenge]")?.attr("value").orEmpty()
        if (challenge.isBlank()) return null
        val image = doc.selectFirst("img#search-captcha, img.search-captcha, img[src*=checkcode]")
        val imageUrl = image?.let { BilinovelUrls.resolve(url, it.attr("src")) }.orEmpty()
        return BilinovelCaptcha(challenge, imageUrl, keyword, field)
    }

    fun looksLikeCaptcha(html: String): Boolean =
        html.contains("搜索验证") || html.contains("search_challenge") || html.contains("checkcode.php?scope=search")

    fun parseChapter(html: String, url: String, chapter: BilinovelChapter): ParsedChapter {
        val doc = Jsoup.parse(html, url)
        val content = doc.selectFirst("#acontent, #TextContent")
            ?: throw Wenku8Exception("章节内容为空。", "EMPTY_CHAPTER")
        val blocks = mutableListOf<ContentBlock>()
        val images = mutableListOf<String>()
        walkContent(content, url, blocks, images)
        if (blocks.isEmpty()) throw Wenku8Exception("章节内容为空。", "EMPTY_CHAPTER")
        val title = doc.selectFirst("h1#atitle, #mlfy_main_text h1, h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: chapter.title
        return ParsedChapter(
            id = chapter.id,
            title = title,
            volume = "",
            order = 0,
            sourceUrl = url,
            imageUrls = images,
            blocks = blocks,
            textLength = blocks.filterIsInstance<ContentBlock.Text>().sumOf { it.value.length },
        )
    }

    fun nextPageUrl(html: String, url: String, chapterId: String): String? {
        val match = Regex("url_next\\s*:\\s*['\"]([^'\"]+)['\"]").find(html) ?: return null
        val next = BilinovelUrls.resolve(url, match.groupValues[1]) ?: return null
        val raw = BilinovelIds.decode(chapterId) ?: chapterId
        return if (Regex("/novel/\\d+/${Regex.escape(raw)}_\\d+\\.html").containsMatchIn(next)) next else null
    }

    private fun bookIdOf(url: String): String? =
        chapterIdRegex.find(url)?.groupValues?.get(1)
            ?: bookIdRegex.find(url)?.groupValues?.get(1)

    fun pageNumber(url: String): Int =
        Regex("_(\\d+)\\.html").find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 1

    private fun chapterOf(anchor: Element, rawBookId: String, base: String): BilinovelChapter? {
        val href = BilinovelUrls.resolve(base, anchor.attr("href")) ?: return null
        val id = chapterIdRegex.find(href)?.groupValues?.get(1) ?: return null
        if (id == rawBookId) return null
        val title = anchor.selectFirst("span.chapter-index")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: anchor.text().trim()
        if (title.isBlank()) return null
        return BilinovelChapter(
            id = id,
            title = title,
            url = href,
            isIllustration = title.contains("插图") || title.contains("插圖"),
        )
    }

    private fun walkContent(
        element: Element,
        base: String,
        blocks: MutableList<ContentBlock>,
        images: MutableList<String>,
    ) {
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> {
                    val text = cleanChapterText(node.text())
                    if (text.isNotBlank()) blocks += ContentBlock.Text(text)
                }

                is Element -> when (node.tagName().lowercase()) {
                    "p" -> {
                        val text = cleanChapterText(node.text())
                        if (text.isNotBlank()) blocks += ContentBlock.Text(text)
                        node.select("img").forEach { addImage(it, base, blocks, images) }
                    }

                    "div", "section", "article" -> walkContent(node, base, blocks, images)
                    "img" -> addImage(node, base, blocks, images)
                    "br", "script", "style" -> Unit
                    else -> {
                        val text = cleanChapterText(node.text())
                        if (text.isNotBlank()) blocks += ContentBlock.Text(text)
                        node.select("img").forEach { addImage(it, base, blocks, images) }
                    }
                }
            }
        }
    }

    private fun addImage(
        img: Element,
        base: String,
        blocks: MutableList<ContentBlock>,
        images: MutableList<String>,
    ) {
        val raw = img.attr("data-src").ifBlank { img.attr("src") }
        val url = BilinovelUrls.resolve(base, raw) ?: return
        if (url.contains("book-cover-no") || url.endsWith(".svg")) return
        if (images.contains(url)) return
        blocks += ContentBlock.Image(images.size)
        images += url
    }

    private fun cleanChapterText(value: String): String =
        value.replace("（內容加載失敗！請刷新或更換瀏覽器）", "")
            .replace("（内容加载失败！请刷新或更换浏览器）", "")
            .replace('\u00a0', ' ')
            .trim()

    private fun cleanText(element: Element?): String {
        if (element == null) return ""
        val clone = element.clone()
        clone.select("svg, rt, script, style").remove()
        return clone.text().replace(Regex("\\s+"), " ").trim()
    }

    private fun meta(doc: Document, property: String): String =
        doc.selectFirst("meta[property=\"$property\"]")?.attr("content")?.trim().orEmpty()

    private fun parseWordCount(value: String): Long {
        if (value.isBlank()) return 0L
        wordCountRegex.find(value)?.let { match ->
            val number = match.groupValues[1].toDoubleOrNull() ?: return@let
            return (number * 10_000).toLong()
        }
        rawWordCountRegex.find(value)?.let { match ->
            return match.groupValues[1].replace(",", "").toLongOrNull() ?: 0L
        }
        return 0L
    }

    private fun paginationCurrent(doc: Document): Int? =
        doc.selectFirst(
            "div.pagelink strong, div.pagelink .current, div.pagination .current, ul.pagination .active",
        )?.text()?.toIntOrNull()

    private fun paginationLast(doc: Document): Int? =
        doc.select("div.pagelink a, div.pagination a, ul.pagination a")
            .mapNotNull { it.text().toIntOrNull() }
            .maxOrNull()
}
