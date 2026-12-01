package com.example.hyperreader.core

import com.example.hyperreader.model.SearchBook

/**
 * 探索页的一行：某一年度精选或某个月新书。
 *
 * 只描述“从哪里取、叫什么”，不携带书卡；书卡由 [ExploreSectionSource.loadRow] 返回，
 * 再与本地书目索引、跨轮卡片缓存合并。这样同一份定义可以同时喂给
 * `ExplorePageProvider`（LNR 契约）和本工程的分区 UI。
 */
data class ExploreFeedRow(
    val id: String,
    val title: String,
    val url: String,
)

/** 探索页的一个分区：年度精选 / 月度新书。 */
data class ExploreSection(
    val id: String,
    val title: String,
    val rows: List<ExploreFeedRow>,
)

/**
 * 探索页分区数据源。
 *
 * 由 [Wenku8BookSource] 的 LNR 探索提供者实现：分区与行定义来自 [ExploreFeed]，
 * 取数走**无会话**的 [ExplorePublicSource]，与登录墙内链路彻底分开。
 */
interface ExploreSectionSource {
    fun sections(): List<ExploreSection>
    suspend fun loadRow(row: ExploreFeedRow): List<SearchBook>
}

/**
 * 数据源契约（当前只保留登录墙内的标签增强）。
 *
 * 探索公开榜已改由 [ExploreSectionSource] 提供，不再按登录态裁剪；
 * `articlelist.php` / `toplist.php` 不在探索页使用。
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
    suspend fun tagBooks(tag: String): List<SearchBook> = emptyList()
}
