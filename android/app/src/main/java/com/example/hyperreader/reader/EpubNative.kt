package com.example.hyperreader.reader

/**
 * Rust 解析核心（`rust/epub-core` → `libepub_core.so`）的 JNI 入口。
 *
 * 职责边界：Rust 完成**结构解析**（container/OPF/nav/NCX）与**章节 HTML → 内容块**
 * （html5ever/scraper，语义对齐 Kotlin Jsoup legacy）；Kotlin 负责图片字节与渲染。
 *
 * **native 是加速路径，不是单点依赖**：
 * - so 缺失（装载失败）→ [available] = false，全部走 legacy zip+Jsoup
 * - `parse` 返回 null（结构解析失败、超限、JSON 序列化失败）→ 调用方回退 legacy
 *
 * 对应 Rust：`Java_com_example_hyperreader_reader_EpubNative_parse`。
 */
object EpubNative {
    val available: Boolean = try {
        System.loadLibrary("epub_core")
        true
    } catch (_: Throwable) {
        false
    }

    /**
     * @param stripCjkGaps 是否删除汉字之间的多余空格；由宿主读设置后传入，
     *   避免 Rust 侧再碰 DataStore。
     * @return JSON（`{"packageDir", "title", "author", "language", "chapters":[…]}`），失败返回 null。
     */
    external fun parse(path: String, stripCjkGaps: Boolean): String?
}

/** [EpubNative.parse] 返回 JSON 的 Kotlin 映射（字段名与 Rust serde 序列化一一对应）。 */
@kotlinx.serialization.Serializable
internal data class NativeEpubJson(
    val packageDir: String,
    val title: String = "EPUB 阅读",
    val author: String = "",
    val language: String = "zh-CN",
    val chapters: List<NativeChapterJson> = emptyList(),
)

@kotlinx.serialization.Serializable
internal data class NativeChapterJson(
    val id: String,
    val title: String,
    val href: String,
    /** 旧版 native 的原始 HTML；新 native 已直接给出 [blocks]。 */
    val html: String = "",
    val blocks: List<NativeBlockJson> = emptyList(),
)

@kotlinx.serialization.Serializable
internal data class NativeBlockJson(
    val kind: String,
    val level: Int = 0,
    val text: String = "",
    val path: String = "",
    val alt: String = "",
)
