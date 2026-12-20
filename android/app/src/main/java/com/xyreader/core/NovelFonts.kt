package com.xyreader.core

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * 小说字体解析与「导入字体」管理。
 *
 * - MiSans 不再随 APK 打包：由宿主按需下载到 filesDir/fonts/misansvf.ttf，
 *   未下载时 [NovelFontFamily.BUNDLED_MISANS] 回退系统无衬线；
 * - 系统三族用 Typeface.create 的家庭名；
 * - 用户导入的字体（本地 ttf/otf/ttc）复制进 filesDir/fonts 私有目录，
 *   [ReaderPrefs.novelCustomFont] 存文件名，非空时优先于字体族枚举。
 *
 * resolve 结果按 key 缓存（Typeface 构建较贵）；任何加载失败都退回系统无衬线，
 * 绝不把异常带进排版管线。
 */
object NovelFonts {

    /** 可选下载的 MiSans 文件名；与导入字体共用 fonts 目录但不算导入字体。 */
    const val MISANS_FILE_NAME = "misansvf.ttf"

    private const val IMPORT_DIR = "fonts"

    private val cache = mutableMapOf<String, Typeface>()

    // ---------- 导入字体目录 ----------

    /** 导入字体目录（可能尚不存在） */
    fun importedDir(context: Context): File = File(context.filesDir, IMPORT_DIR)

    /** 已下载的 MiSans 字体文件（可能尚不存在） */
    fun misansFile(context: Context): File = File(importedDir(context), MISANS_FILE_NAME)

    fun hasMisans(context: Context): Boolean = misansFile(context).isFile

    /** 已导入字体文件（仅字体后缀，按文件名排序；不含下载的 MiSans） */
    fun listImported(context: Context): List<File> =
        importedDir(context)
            .listFiles { f ->
                f.isFile && isFontFile(f.name) && !f.name.equals(MISANS_FILE_NAME, ignoreCase = true)
            }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

    /** 列表显示名：去掉扩展名 */
    fun displayName(file: File): String = file.name.substringBeforeLast('.')

    fun isFontFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc")
    }

    /**
     * 从 SAF Uri 导入字体：复制进私有目录 → 用 Typeface 实际加载校验
     * （失败即删除并报错）→ 返回落地文件。重名时追加时间戳后缀。
     */
    fun import(context: Context, uri: Uri): Result<File> = runCatching {
        val dir = importedDir(context)
        if (!dir.exists() && !dir.mkdirs()) error("无法创建字体目录")
        val rawName = queryDisplayName(context, uri) ?: "font_${System.currentTimeMillis()}"
        val sanitized = rawName
            .replace(Regex("[^0-9A-Za-z._\\-\\u4e00-\\u9fa5]"), "_")
            .take(64)
            .ifBlank { "font" }
        val base = (if (isFontFile(sanitized)) sanitized else "$sanitized.ttf")
            .let { if (it.equals(MISANS_FILE_NAME, ignoreCase = true)) "imported_$it" else it }
        var target = File(dir, base)
        if (target.exists()) {
            val ts = System.currentTimeMillis() % 100000
            target = File(dir, "${base.substringBeforeLast('.')}_$ts.${base.substringAfterLast('.')}")
        }
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取所选文件")
        // 校验：能构建 Typeface 才算有效字体；否则删除脏文件
        try {
            Typeface.createFromFile(target)
        } catch (e: Exception) {
            target.delete()
            error("不是有效的字体文件（支持 ttf / otf / ttc）")
        }
        target
    }

    /** 删除导入字体文件（不删除下载的 MiSans） */
    fun delete(file: File): Boolean = runCatching {
        if (file.name.equals(MISANS_FILE_NAME, ignoreCase = true)) {
            false
        } else {
            file.delete()
        }
    }.getOrDefault(false)

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()

    // ---------- Typeface 解析 ----------

    /**
     * 解析当前生效的 Typeface：导入字体 > 已下载 MiSans > 系统族；失败逐级回退。
     * [bold] 为 true 时用合成加粗（Typeface.create(base, BOLD)），与旧行为一致。
     */
    fun resolve(
        context: Context,
        family: NovelFontFamily,
        customFont: String?,
        bold: Boolean,
    ): Typeface {
        val base = resolveCustom(context, customFont)
            ?: resolveBundled(context, family)
            ?: systemFamily(family)
        return if (bold) Typeface.create(base, Typeface.BOLD) else base
    }

    private fun resolveCustom(context: Context, customFont: String?): Typeface? {
        val name = customFont?.takeIf { it.isNotBlank() } ?: return null
        val file = File(importedDir(context), name)
        if (!file.isFile) return null
        val key = "file:${file.absolutePath}:${file.lastModified()}"
        cache[key]?.let { return it }
        val tf = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
        cache[key] = tf
        return tf
    }

    private fun resolveBundled(context: Context, family: NovelFontFamily): Typeface? {
        if (family != NovelFontFamily.BUNDLED_MISANS) return null
        val file = misansFile(context)
        if (!file.isFile) return null
        val key = "file:${file.absolutePath}:${file.lastModified()}"
        cache[key]?.let { return it }
        val tf = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
        cache[key] = tf
        return tf
    }

    private fun systemFamily(family: NovelFontFamily): Typeface = when (family) {
        NovelFontFamily.SYSTEM_SERIF -> Typeface.SERIF
        NovelFontFamily.SYSTEM_MONOSPACE -> Typeface.MONOSPACE
        else -> Typeface.SANS_SERIF
    }
}
