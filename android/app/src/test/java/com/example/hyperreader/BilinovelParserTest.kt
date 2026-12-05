package com.example.hyperreader

import com.example.hyperreader.core.BilinovelIds
import com.example.hyperreader.core.BilinovelParser
import com.example.hyperreader.model.ContentBlock
import com.example.hyperreader.model.SearchField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilinovelParserTest {

    @Test
    fun idsRoundTripAndDoNotCollideWithWenku8() {
        val encoded = BilinovelIds.encode("2727")
        assertEquals("2000002727", encoded)
        assertEquals("2727", BilinovelIds.decode(encoded))
        assertTrue(BilinovelIds.isBilinovel(encoded))
        assertFalse(BilinovelIds.isBilinovel("2727"))
    }

    @Test
    fun detailReadsOgMetaAndDomFallback() {
        val info = BilinovelParser.parseDetail(DETAIL, "https://w.linovelib.com/novel/2727.html")

        assertEquals(BilinovelIds.encode("2727"), info.bookId)
        assertEquals("我们不可能成为恋人！绝对不行。", info.title)
        assertEquals("みかみてれん", info.author)
        assertEquals("集英社", info.category)
        assertEquals("连载", info.status)
        assertEquals("2026-09-19 02:36:33", info.updatedAt)
        assertEquals(120000L, info.wordCount)
        assertEquals("https://www.bilinovel.net/files/article/image/2/2727/2727s.jpg", info.coverUrl)
        assertTrue(info.description.contains("恋人"))
        assertTrue(info.tags.contains("恋爱"))
    }

    @Test
    fun catalogGroupsChaptersByVolume() {
        val volumes = BilinovelParser.parseCatalog(CATALOG, BilinovelIds.encode("2727"), "https://w.linovelib.com/novel/2727/catalog")

        assertEquals(2, volumes.size)
        assertEquals("第一卷", volumes[0].title)
        assertEquals("第一章", volumes[0].chapters[0].title)
        assertEquals("129093", volumes[0].chapters[0].id)
        assertEquals("第二卷", volumes[1].title)
    }

    @Test
    fun chapterDropsLoadFailureMarkerAndKeepsImages() {
        val chapter = BilinovelParser.parseChapter(
            CHAPTER,
            "https://w.linovelib.com/novel/2727/129093.html",
            com.example.hyperreader.core.BilinovelChapter("129093", "", "", false),
        )

        assertEquals("第一章 初见", chapter.title)
        val text = chapter.blocks.filterIsInstance<ContentBlock.Text>().joinToString("") { it.value }
        assertFalse(text.contains("加载失败"))
        assertTrue(text.contains("第一段"))
        assertEquals(1, chapter.imageUrls.size)
        assertTrue(chapter.imageUrls[0].startsWith("https://"))
        assertTrue(chapter.blocks.any { it is ContentBlock.Image })
    }

    @Test
    fun chapterPaginationUsesUrlNextOnlyForSameChapter() {
        val next = BilinovelParser.nextPageUrl(
            CHAPTER,
            "https://w.linovelib.com/novel/2727/129093.html",
            "129093",
        )
        assertEquals("https://w.linovelib.com/novel/2727/129093_2.html", next)

        val other = BilinovelParser.nextPageUrl(
            "<script>url_next:'/novel/2727/999999.html'</script>",
            "https://w.linovelib.com/novel/2727/129093.html",
            "129093",
        )
        assertEquals(null, other)
    }

    @Test
    fun bookListEncodesDetailLinks() {
        val page = BilinovelParser.parseBookList(BOOK_LIST, "https://w.linovelib.com/top/monthflower/1.html", 1)

        assertEquals(1, page.books.size)
        assertEquals(BilinovelIds.encode("2727"), page.books[0].id)
        assertEquals("我们不可能成为恋人！绝对不行。", page.books[0].title)
        assertEquals("みかみてれん", page.books[0].author)
        assertTrue(page.books[0].coverUrl!!.contains("2727s.jpg"))
    }

    @Test
    fun desktopDetailFallsBackToDesktopDom() {
        val info = BilinovelParser.parseDetail(
            DESKTOP_DETAIL,
            "https://www.linovelib.com/novel/2727.html",
        )

        assertEquals(BilinovelIds.encode("2727"), info.bookId)
        assertEquals("我们不可能成为恋人！绝对不行。", info.title)
        assertEquals("みかみてれん", info.author)
        assertEquals("连载", info.status)
        assertEquals(120000L, info.wordCount)
        assertTrue(info.description.contains("恋人"))
        assertTrue(info.tags.contains("恋爱"))
    }

    @Test
    fun desktopCatalogReadsVolumeBlocks() {
        val volumes = BilinovelParser.parseCatalog(
            DESKTOP_CATALOG,
            BilinovelIds.encode("2727"),
            "https://www.linovelib.com/novel/2727/catalog",
        )

        assertEquals(2, volumes.size)
        assertEquals("第一卷", volumes[0].title)
        assertEquals("第一章", volumes[0].chapters[0].title)
        assertEquals("129093", volumes[0].chapters[0].id)
        assertEquals("第二卷", volumes[1].title)
    }

    @Test
    fun desktopChapterReadsFullTextContent() {
        val chapter = BilinovelParser.parseChapter(
            DESKTOP_CHAPTER,
            "https://www.linovelib.com/novel/2727/129093.html",
            com.example.hyperreader.core.BilinovelChapter("129093", "", "", false),
        )

        assertEquals("第一章 初见", chapter.title)
        val text = chapter.blocks.filterIsInstance<ContentBlock.Text>().joinToString("") { it.value }
        assertTrue(text.contains("完整正文"))
        assertTrue(text.contains("第二段"))
        assertEquals(1, chapter.imageUrls.size)
    }

    @Test
    fun captchaParsingReadsChallengeAndImage() {
        val captcha = BilinovelParser.parseCaptcha(
            CAPTCHA,
            "https://w.linovelib.com/search.html",
            "恋人",
            SearchField.TITLE,
        )
        assertNotNull(captcha)
        assertEquals("abc123", captcha!!.challenge)
        assertEquals("恋人", captcha.keyword)
        assertTrue(captcha.imageUrl.contains("checkcode.php"))
        assertTrue(BilinovelParser.looksLikeCaptcha(CAPTCHA))
    }

    private companion object {
        const val DETAIL = """
            <html><head>
            <meta property="og:type" content="novel">
            <meta property="og:title" content="我们不可能成为恋人！绝对不行。">
            <meta property="og:image" content="https://www.bilinovel.net/files/article/image/2/2727/2727s.jpg">
            <meta property="og:novel:category" content="集英社">
            <meta property="og:novel:author" content="みかみてれん">
            <meta property="og:novel:book_name" content="我们不可能成为恋人！绝对不行。">
            <meta property="og:novel:status" content="连载">
            <meta property="og:novel:update_time" content="2026-09-19 02:36:33">
            <meta property="og:novel:latest_chapter_name" content="最新话">
            <meta property="og:description" content="关于恋人的故事。">
            </head><body>
            <p class="book-meta book-layout-inline">12万字</p>
            <p class="book-meta"><span class="tag-small-group"><a>恋爱</a></span></p>
            </body></html>
        """

        const val DESKTOP_DETAIL = """
            <html><head>
            <meta name="author" content="みかみてれん">
            <meta name="tags" content="恋爱 百合">
            </head><body>
            <div class="book-img"><img src="https://www.linovelib.com/files/article/image/2/2727/2727s.jpg"></div>
            <div class="book-info">
              <h1 class="book-name">我们不可能成为恋人！绝对不行。</h1>
              <div class="book-label"><a class="state">连载</a><span><a>恋爱</a><a>百合</a></span></div>
              <div class="nums"><span>最后更新：2026-09-19</span><span>字数：12 万</span></div>
              <div class="book-dec Jbook-dec"><p>关于恋人的故事。</p></div>
            </div>
            </body></html>
        """

        const val DESKTOP_CATALOG = """
            <html><body><div class="volume-list" id="volume-list">
              <div class="volume clearfix">
                <a class="volume-cover" href="/novel/2727/vol_1.html"><img src="/images/book-cover-no.svg"></a>
                <div class="volume-info"><h2 class="v-line"><a href="/novel/2727/vol_1.html">第一卷</a></h2></div>
                <ul class="chapter-list clearfix">
                  <li class="col-4"><a href="/novel/2727/129093.html">第一章</a></li>
                </ul>
              </div>
              <div class="volume clearfix">
                <a class="volume-cover" href="/novel/2727/vol_2.html"><img src="/images/book-cover-no.svg"></a>
                <div class="volume-info"><h2 class="v-line"><a href="/novel/2727/vol_2.html">第二卷</a></h2></div>
                <ul class="chapter-list clearfix">
                  <li class="col-4"><a href="/novel/2727/129094.html">第二章</a></li>
                </ul>
              </div>
            </div></body></html>
        """

        const val DESKTOP_CHAPTER = """
            <html><body><div id="mlfy_main_text">
            <h1>第一章 初见</h1>
            <div id="TextContent" class="TextContent">
              <div class="dag"><script>var ad = 1;</script><ins class="adsbygoogle"></ins></div>
              <p>完整正文第一段。</p>
              <p>第二段</p>
              <br>
              <img src="https://img3.readpai.com/2/2727/129093/1.jpg" class="imagecontent">
            </div>
            </div></body></html>
        """

        const val BOOK_LIST = """
            <html><body><ol id="list_content">
              <li class="book-li">
                <a class="book-layout" href="/novel/2727.html">
                  <div class="book-cover"><img data-src="https://www.bilinovel.net/files/article/image/2/2727/2727s.jpg"></div>
                  <div class="book-info">
                    <h4 class="book-title">我们不可能成为恋人！绝对不行。</h4>
                    <p class="book-author">みかみてれん</p>
                  </div>
                </a>
              </li>
            </ol></body></html>
        """

        const val CATALOG = """
            <html><body><div id="volumes" data-catalog-order="asc">
              <div class="catalog-volume"><ul>
                <li class="chapter-bar chapter-li"><h3>第一卷</h3></li>
                <li class="chapter-li"><a href="/novel/2727/129093.html"><span class="chapter-index">第一章</span></a></li>
              </ul></div>
              <div class="catalog-volume"><ul>
                <li class="chapter-bar chapter-li"><h3>第二卷</h3></li>
                <li class="chapter-li"><a href="/novel/2727/129094.html"><span class="chapter-index">第二章</span></a></li>
              </ul></div>
            </div></body></html>
        """

        const val CHAPTER = """
            <html><body>
            <h1 id="atitle">第一章 初见</h1>
            <div id="acontent" class="contente">
              <p>第一段（内容加载失败！请刷新或更换浏览器）</p>
              <p>第二段<img data-src="//pic.777743.xyz/1.jpg"></p>
            </div>
            <script>var ReadParams={url_next:'/novel/2727/129093_2.html'};</script>
            </body></html>
        """

        const val CAPTCHA = """
            <html><body>
            <h1>搜索验证</h1>
            <form method="post" action="">
              <input type="hidden" name="search_challenge" value="abc123">
              <input type="text" name="search_code" maxlength="4">
              <img id="search-captcha" src="/checkcode.php?scope=search&module=article&id=abc123">
            </form>
            </body></html>
        """
    }
}
