package com.example.hyperreader.core

import com.example.hyperreader.model.Book
import com.example.hyperreader.model.Chapter
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 哔哩轻小说详情：公开页两次请求（详情 + 目录），与导出管线完全分开。 */
class BilinovelDetailRepository(context: android.content.Context) {
    private val http = Wenku8HttpClient(File(context.cacheDir, "bilinovel-detail"))
    private val lock = Mutex()
    private val cache = LinkedHashMap<String, ExploreBookDetail>()

    suspend fun load(bookId: String, fallback: ExploreBookSeed? = null): ExploreBookDetail =
        withContext(Dispatchers.IO) {
            val raw = BilinovelIds.decode(bookId) ?: throw IllegalArgumentException("书籍 ID 无效。")
            lock.withLock { cache[bookId] }?.let { return@withContext it }

            // 详情与目录互不依赖，并发发出：交互档 120ms 间隔下总耗时只等一次往返。
            coroutineScope {
                val index = async { fetchCatalog(bookId, raw) }
                val detail = http.fetchTextInteractive(
                    BilinovelUrls.detail(raw),
                    "bili:detail:$raw",
                    BilinovelUrls.BASE,
                )
                if (Wenku8Parser.looksLikeChallenge(detail.html)) {
                    throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
                }
                val info = BilinovelParser.parseDetail(detail.html, detail.finalUrl)
                val indexResult = index.await()

                var order = 0
                val chapters = indexResult.getOrNull().orEmpty().flatMap { volume ->
                    volume.chapters.map { chapter ->
                        Chapter(
                            id = chapter.id,
                            title = chapter.title,
                            url = chapter.url,
                            volume = volume.title,
                            order = order++,
                            isIllustration = chapter.isIllustration,
                        )
                    }
                }
                val book = Book(
                    id = info.bookId,
                    title = info.title.ifBlank { fallback?.title.orEmpty() },
                    author = info.author.ifBlank { fallback?.author.orEmpty() }.ifBlank { "未知作者" },
                    category = info.category.ifBlank { fallback?.category.orEmpty() }.ifBlank { "轻小说" },
                    status = info.status.ifBlank { fallback?.status.orEmpty() },
                    updatedAt = info.updatedAt.ifBlank { fallback?.updatedAt.orEmpty() },
                    wordCount = info.wordCount.takeIf { it > 0 } ?: fallback?.wordCount,
                    latestChapter = info.latestChapter,
                    isComplete = info.status.contains("完结"),
                    tags = info.tags,
                    summary = info.description,
                    coverUrl = info.coverUrl.takeIf { it.isNotBlank() } ?: fallback?.coverUrl,
                    sourceUrl = info.sourceUrl,
                    bookUrl = info.sourceUrl,
                    directoryUrl = BilinovelUrls.catalog(raw),
                )
                val value = ExploreBookDetail(
                    book = book,
                    chapters = chapters,
                    indexError = indexResult.exceptionOrNull()?.message,
                    cachedAt = System.currentTimeMillis(),
                )
                lock.withLock {
                    cache[bookId] = value
                    while (cache.size > MAX_CACHED) {
                        val oldest = cache.keys.firstOrNull() ?: break
                        cache.remove(oldest)
                    }
                }
                value
            }
        }

    /** 目录页单独失败只记录原因；取消必须继续向上传播。 */
    private suspend fun fetchCatalog(bookId: String, raw: String): Result<List<BilinovelVolume>> = try {
        val catalog = http.fetchTextInteractive(
            BilinovelUrls.catalog(raw),
            "bili:detail-index:$raw",
            BilinovelUrls.BASE,
        )
        if (Wenku8Parser.looksLikeChallenge(catalog.html)) {
            throw Wenku8Exception("哔哩轻小说当前网络被 Cloudflare 拦截，请稍后重试。", "UPSTREAM_CHALLENGE")
        }
        Result.success(BilinovelParser.parseCatalog(catalog.html, bookId, catalog.finalUrl))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    suspend fun invalidate(bookId: String) {
        lock.withLock { cache.remove(bookId) }
    }

    private companion object {
        const val MAX_CACHED = 32
    }
}
