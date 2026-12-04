package com.example.hyperreader

import com.example.hyperreader.core.Wenku8Exception
import com.example.hyperreader.core.Wenku8Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LNR 式探索页新增解析器的夹具。
 *
 * 首页推荐块来自站点主页 `#centers`，榜单页是 `toplist.php` 的 `table.grid`；
 * 这两处站点改版时最容易静默返回空列表，因此按真实 DOM 结构各留一份夹具。
 */
class ExploreParserTest {

    @Test
    fun homeBlocksParseTitlesCardsAndCovers() {
        val html = """
            <html><body>
            <div id="centers">
              <div>
                <div class="blocktitle">本周热门 (7)</div>
                <div class="blockcontent">
                  <div>
                    <div>
                      <a href="/book/100.htm"><img src="/image/100.jpg"></a>
                      <a href="/book/100.htm">封面 100</a>
                      <a href="/book/100.htm">书名 100</a>
                    </div>
                    <div>
                      <a href="/book/200.htm"><img src="http://img.wenku8.com/image/200.jpg"></a>
                      <a href="/book/200.htm">书名 200</a>
                    </div>
                  </div>
                </div>
              </div>
              <div>
                <div class="blocktitle">最近更新</div>
                <div class="blockcontent">
                  <div>
                    <div>
                      <a href="/book/300.htm"><img src="/image/300.jpg"></a>
                      <a href="/book/300.htm">书名 300</a>
                    </div>
                  </div>
                </div>
              </div>
            </div>
            </body></html>
        """.trimIndent()

        val blocks = Wenku8Parser.parseHomeBlocks(html, "https://www.wenku8.net/")

        assertEquals(2, blocks.size)
        assertEquals("本周热门", blocks[0].title)
        assertEquals(listOf("100", "200"), blocks[0].books.map { it.id })
        assertEquals("书名 100", blocks[0].books[0].title)
        assertEquals("https://img.wenku8.com/image/100.jpg", blocks[0].books[0].coverUrl)
        assertEquals("最近更新", blocks[1].title)
    }

    @Test
    fun topListPageParsesRowsAndPagination() {
        val html = """
            <html><body><div id="content">
            <table class="grid">
              <tr><td><div>
                <div><a href="/book/100.htm"><img src="/image/100.jpg"></a></div>
                <div><b><a href="/book/100.htm">书名一百</a></b>
                  <p>作者：作者甲 分类：轻小说 状态：连载中 字数：12345 最后更新：2026-01-02 最新章节：第一章</p>
                </div>
              </div></td></tr>
              <tr><td><div>
                <div><a href="/book/200.htm"><img src="/image/200.jpg"></a></div>
                <div><b><a href="/book/200.htm">书名二百</a></b>
                  <p>作者：作者乙 分类：轻小说 状态：已完结 字数：234K 最后更新：2026-01-03 最新章节：终章</p>
                </div>
              </div></td></tr>
            </table>
            <em id="pagestats">当前页1/3 页</em>
            <a href="?sort=allvisit&amp;page=2">下一页</a>
            </div></body></html>
        """.trimIndent()

        val page = Wenku8Parser.parseTopListPage(html, "https://www.wenku8.net/modules/article/toplist.php?sort=allvisit", 1)

        assertEquals(listOf("100", "200"), page.books.map { it.id })
        assertEquals("书名一百", page.books[0].title)
        assertEquals("作者甲", page.books[0].author)
        assertEquals("连载中", page.books[0].status)
        assertEquals(12345L, page.books[0].wordCount)
        assertEquals(234000L, page.books[1].wordCount)
        assertEquals(3, page.pageCount)
        assertTrue(page.hasNextPage)
    }

    @Test
    fun topListPageStopsAtLastPageWithoutStats() {
        val html = """
            <html><body><div id="content"><table class="grid">
              <tr><td><div>
                <div><a href="/book/100.htm"><img src="/image/100.jpg"></a></div>
                <div><b><a href="/book/100.htm">书名</a></b><p>作者：作者</p></div>
              </div></td></tr>
            </table></div></body></html>
        """.trimIndent()

        val page = Wenku8Parser.parseTopListPage(html, "https://www.wenku8.net/modules/article/toplist.php?sort=allvisit", 1)

        assertEquals(1, page.books.size)
        assertFalse("没有下一章锚点也没有页数时按末页处理", page.hasNextPage)
    }

    @Test
    fun topListPageRejectsLoginWall() {
        val html = "<html><head><title>用户登录</title></head><body><form action='/login.php'></form></body></html>"
        val error = runCatching {
            Wenku8Parser.parseTopListPage(html, "https://www.wenku8.net/login.php", 1)
        }.exceptionOrNull()

        assertTrue(error is Wenku8Exception)
        assertEquals("AUTH_REQUIRED", (error as Wenku8Exception).code)
    }
}
