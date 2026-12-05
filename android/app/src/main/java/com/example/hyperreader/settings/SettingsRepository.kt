package com.example.hyperreader.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.hyperreader.data.appDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class SettingsRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val data = context.applicationContext.appDataStore

    val appTheme: Flow<AppThemeSettings> = data.safeData().map { prefs ->
        AppThemeSettings(
            mode = prefs[THEME_MODE]?.let { name -> runCatching { AppThemeMode.valueOf(name) }.getOrNull() } ?: AppThemeMode.MONET,
            useDynamicColor = prefs[USE_DYNAMIC_COLOR] ?: true,
            accentColor = prefs[ACCENT_COLOR] ?: 0xFFA34B2F.toInt(),
            floatingBottomBar = prefs[FLOATING_BOTTOM_BAR] ?: true,
            glassBlur = prefs[GLASS_BLUR] ?: true,
        )
    }

    /** EPUB 导出引擎；未设置或值非法时回退自研引擎。 */
    val exportEngine: Flow<EpubEngine> = data.safeData().map { prefs ->
        EpubEngine.fromName(prefs[EXPORT_ENGINE])
    }

    /** 书架排序方式；未设置或值非法时回退 [BookshelfSort.RecentRead]（与 0.19.0 之前一致）。 */
    val bookshelfSort: Flow<BookshelfSort> = data.safeData().map { prefs ->
        BookshelfSort.fromName(prefs[BOOKSHELF_SORT])
    }

    /**
     * 第三方中继开关（仅公开页链路，AGENTS §4.11）。
     *
     * 默认关闭；还需要 [relayBase] 填了合法 https 端点才实际生效。
     */
    val relayEnabled: Flow<Boolean> = data.safeData().map { it[RELAY_ENABLED] ?: false }

    /** 中继端点原文（未配置为空串）。 */
    val relayBase: Flow<String> = data.safeData().map { it[RELAY_BASE].orEmpty() }

    /**
     * 首选直连入口（0.19.0）：只影响**第一次**请求打哪个镜像边缘，默认 `.net`。
     *
     * 规范 URL、书架与 EPUB 内链仍统一用 `www.wenku8.net`，见 [DirectEntry]。
     */
    val directEntry: Flow<DirectEntry> = data.safeData().map { DirectEntry.fromName(it[DIRECT_ENTRY]) }

    /** 应用书源；默认 wenku8，非法值回退 wenku8。 */
    val bookSource: Flow<BookSource> = data.safeData().map { BookSource.fromName(it[BOOK_SOURCE]) }

    /** 应用更新通道；默认正式版。 */
    val updateChannel: Flow<UpdateChannel> = data.safeData().map { UpdateChannel.fromName(it[UPDATE_CHANNEL]) }

    /** 在线阅读数据源；默认内置解析，非法值同样回退内置。 */
    val onlineSource: Flow<OnlineSource> = data.safeData().map { OnlineSource.fromName(it[ONLINE_SOURCE]) }

    /** 屏幕刷新率策略；默认自适应（不向系统提要求）。 */
    val refreshRate: Flow<RefreshRate> = data.safeData().map { RefreshRate.fromName(it[REFRESH_RATE]) }

    /** 是否在启动时自动检查书架更新（默认开）。 */
    val autoCheckUpdates: Flow<Boolean> = data.safeData().map { it[AUTO_CHECK_UPDATES] ?: true }

    /** 每日阅读目标（分钟）；0 = 不设目标，默认 30。 */
    val readingGoalMinutes: Flow<Int> = data.safeData().map { (it[READING_GOAL_MINUTES] ?: DEFAULT_READING_GOAL).coerceIn(0, 600) }

    /** 上次「检查全部更新」的时间戳；自动检查用它做 12 小时节流。 */
    val lastUpdateCheckAt: Flow<Long> = data.safeData().map { it[LAST_UPDATE_CHECK_AT] ?: 0L }

    /** 「缓存全书」是否仅在非计费网络（WiFi/以太网）下进行，默认关。 */
    val cacheOnWifiOnly: Flow<Boolean> = data.safeData().map { it[CACHE_WIFI_ONLY] ?: false }

    /** 离线模式：阅读器只读本地缓存，不发任何网络请求。默认关。 */
    val offlineMode: Flow<Boolean> = data.safeData().map { it[OFFLINE_MODE] ?: false }

    val readerSettings: Flow<ReaderSettings> = data.safeData().map { prefs ->
        val default = ReaderSettings()
        ReaderSettings(
            fontSizeSp = prefs[READER_FONT_SIZE] ?: default.fontSizeSp,
            fontWeight = prefs[READER_FONT_WEIGHT] ?: default.fontWeight,
            lineHeight = prefs[READER_LINE_HEIGHT] ?: default.lineHeight,
            paragraphSpacingDp = prefs[READER_PARAGRAPH_SPACING] ?: default.paragraphSpacingDp,
            horizontalPaddingDp = prefs[READER_HORIZONTAL_PADDING] ?: default.horizontalPaddingDp,
            background = prefs[READER_BACKGROUND]?.let { name -> runCatching { ReaderBackground.valueOf(name) }.getOrNull() } ?: default.background,
            customBackgroundColor = prefs[READER_CUSTOM_BACKGROUND] ?: default.customBackgroundColor,
            textColor = prefs[READER_TEXT_COLOR] ?: default.textColor,
            pageTurnMode = prefs[READER_PAGE_TURN]?.let { name -> runCatching { ReaderPageTurnMode.valueOf(name) }.getOrNull() } ?: default.pageTurnMode,
            keepScreenOn = prefs[READER_KEEP_SCREEN_ON] ?: default.keepScreenOn,
            immersiveMode = prefs[READER_IMMERSIVE] ?: default.immersiveMode,
            fontUri = prefs[READER_FONT_URI],
        )
    }

    /**
     * 是否抹掉汉字之间的多余空格（0.19.0-alpha05）。
     *
     * 序列化缩进与行内标签边界会在 CJK 之间留下空格，默认清理；某些书（诗歌、手稿）
     * 的汉字间距是作者本意，关闭即可保留。
     */
    val stripCjkGaps: Flow<Boolean> = data.safeData().map { it[STRIP_CJK_GAPS] ?: true }

    suspend fun setStripCjkGaps(value: Boolean) = edit { it[STRIP_CJK_GAPS] = value }

    val searchHistory: Flow<List<String>> = data.safeData().map { prefs ->
        runCatching { json.decodeFromString(ListSerializer(String.serializer()), prefs[SEARCH_HISTORY].orEmpty()) }.getOrDefault(emptyList())
    }

    fun progress(bookId: String): Flow<ReadingProgress?> = data.safeData().map { prefs ->
        prefs[progressKey(bookId)]?.let { encoded -> runCatching { json.decodeFromString(ReadingProgress.serializer(), encoded) }.getOrNull() }
    }

    /**
     * 全部阅读断点（书架「上次读到哪」展示用）：扫描 `reader_progress_` 前缀键。
     * 解码走纯函数 [parseProgressMap]，坏数据跳过而不是拖垮整个书架。
     */
    fun allProgress(): Flow<Map<String, ReadingProgress>> = data.safeData().map { prefs ->
        val raw = prefs.asMap()
            .filterKeys { it.name.startsWith(PROGRESS_PREFIX) }
            .mapKeys { it.key.name.removePrefix(PROGRESS_PREFIX) }
            .mapValues { (_, value) -> value as? String }
        parseProgressMap(raw)
    }

    suspend fun setThemeMode(mode: AppThemeMode) = edit { it[THEME_MODE] = mode.name }

    /** 切换 EPUB 导出引擎；只影响之后创建的导出任务。 */
    suspend fun setExportEngine(engine: EpubEngine) = edit { it[EXPORT_ENGINE] = engine.name }

    /** 切换书架排序方式；只影响展示顺序，不改动书目数据本身。 */
    suspend fun setBookshelfSort(sort: BookshelfSort) = edit { it[BOOKSHELF_SORT] = sort.name }

    /** 开关关闭时自动把已保存的端点清空，避免下次打开时误用过期端点。 */
    suspend fun setRelayEnabled(enabled: Boolean) = edit {
        it[RELAY_ENABLED] = enabled
        if (!enabled) it.remove(RELAY_BASE)
    }

    suspend fun setRelayBase(value: String) = edit { it[RELAY_BASE] = value.trim() }

    /** 切换首选直连入口；只影响之后发出的请求，不影响已落库的 URL。 */
    suspend fun setDirectEntry(entry: DirectEntry) = edit { it[DIRECT_ENTRY] = entry.name }
    suspend fun setBookSource(source: BookSource) = edit { it[BOOK_SOURCE] = source.name }
    suspend fun setUpdateChannel(channel: UpdateChannel) = edit { it[UPDATE_CHANNEL] = channel.name }
    suspend fun setOnlineSource(source: OnlineSource) = edit { it[ONLINE_SOURCE] = source.name }
    suspend fun setRefreshRate(rate: RefreshRate) = edit { it[REFRESH_RATE] = rate.name }
    suspend fun setAutoCheckUpdates(value: Boolean) = edit { it[AUTO_CHECK_UPDATES] = value }
    suspend fun setReadingGoalMinutes(value: Int) = edit { it[READING_GOAL_MINUTES] = value.coerceIn(0, 600) }
    suspend fun setLastUpdateCheckAt(value: Long) = edit { it[LAST_UPDATE_CHECK_AT] = value }
    suspend fun setCacheOnWifiOnly(value: Boolean) = edit { it[CACHE_WIFI_ONLY] = value }

    suspend fun setOfflineMode(value: Boolean) = edit { it[OFFLINE_MODE] = value }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[USE_DYNAMIC_COLOR] = enabled }
    suspend fun setAccentColor(color: Int) = edit { it[ACCENT_COLOR] = color }
    suspend fun setFloatingBottomBar(enabled: Boolean) = edit { it[FLOATING_BOTTOM_BAR] = enabled }
    suspend fun setGlassBlur(enabled: Boolean) = edit { it[GLASS_BLUR] = enabled }

    suspend fun setReaderFontSize(value: Float) = edit { it[READER_FONT_SIZE] = value.coerceIn(ReaderSettings.MIN_FONT_SIZE, ReaderSettings.MAX_FONT_SIZE) }
    suspend fun setReaderFontWeight(value: Int) = edit { it[READER_FONT_WEIGHT] = value.coerceIn(100, 900) }
    suspend fun setReaderLineHeight(value: Float) = edit { it[READER_LINE_HEIGHT] = value.coerceIn(ReaderSettings.MIN_LINE_HEIGHT, ReaderSettings.MAX_LINE_HEIGHT) }
    suspend fun setReaderParagraphSpacing(value: Int) = edit { it[READER_PARAGRAPH_SPACING] = value.coerceIn(0, 48) }
    suspend fun setReaderHorizontalPadding(value: Int) = edit { it[READER_HORIZONTAL_PADDING] = value.coerceIn(0, 48) }
    suspend fun setReaderBackground(value: ReaderBackground) = edit { it[READER_BACKGROUND] = value.name }
    suspend fun setReaderCustomBackground(value: Int) = edit { it[READER_CUSTOM_BACKGROUND] = value }
    suspend fun setReaderTextColor(value: Int) = edit { it[READER_TEXT_COLOR] = value }
    suspend fun setReaderPageTurn(value: ReaderPageTurnMode) = edit { it[READER_PAGE_TURN] = value.name }
    suspend fun setReaderKeepScreenOn(value: Boolean) = edit { it[READER_KEEP_SCREEN_ON] = value }
    suspend fun setReaderImmersive(value: Boolean) = edit { it[READER_IMMERSIVE] = value }
    suspend fun setReaderFontUri(value: String?) = edit { prefs -> if (value == null) prefs.remove(READER_FONT_URI) else prefs[READER_FONT_URI] = value }

    suspend fun recordSearch(keyword: String) = edit { prefs ->
        val history = runCatching { json.decodeFromString(ListSerializer(String.serializer()), prefs[SEARCH_HISTORY].orEmpty()) }.getOrDefault(emptyList())
        val next = (listOf(keyword.trim()) + history.filterNot { it.equals(keyword.trim(), ignoreCase = true) }).filter(String::isNotBlank).take(20)
        prefs[SEARCH_HISTORY] = json.encodeToString(ListSerializer(String.serializer()), next)
    }

    suspend fun clearSearchHistory() = edit { it.remove(SEARCH_HISTORY) }

    suspend fun saveProgress(progress: ReadingProgress) = edit { it[progressKey(progress.bookId)] = json.encodeToString(ReadingProgress.serializer(), progress) }
    suspend fun clearProgress(bookId: String) = edit { it.remove(progressKey(bookId)) }

    /**
     * 备份用：白名单内的原始 DataStore 字符串值。
     *
     * 只导出 `reader_progress_*` 与 `xy_reader_*`（判据见 [BackupTransfer.isBackupPreferenceKey]）。
     * 登录 Cookie 不在这个 DataStore 里（见 `Wenku8SessionStore`），因此天然不会带出。
     */
    suspend fun backupPreferences(): Map<String, String> = data.safeData().first().asMap()
        .mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
        .filter { (key, _) -> BackupTransfer.isBackupPreferenceKey(key) }
        .toMap()

    /** 恢复备份：只写白名单内的键，其余静默忽略。 */
    suspend fun restorePreferences(values: Map<String, String>) = edit { prefs ->
        values.forEach { (key, value) ->
            if (BackupTransfer.isBackupPreferenceKey(key)) prefs[stringPreferencesKey(key)] = value
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        data.edit { block(it) }
    }

    private fun progressKey(bookId: String) = stringPreferencesKey(PROGRESS_PREFIX + bookId)

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        /** EPUB 导出引擎（`EpubEngine.name`）；缺失/非法回退 CLASSIC。 */
        val EXPORT_ENGINE = stringPreferencesKey("export_engine")
        /** 书架排序方式（`BookshelfSort.name`）；缺失/非法回退 RecentRead。 */
        val BOOKSHELF_SORT = stringPreferencesKey("bookshelf_sort")
        /** 第三方中继开关（仅公开页），默认 false。 */
        val RELAY_ENABLED = booleanPreferencesKey("relay_enabled")
        /** 第三方中继端点，如 `https://relay.example.com`；为空则中继不生效。 */
        val RELAY_BASE = stringPreferencesKey("relay_base")

        /** 首选直连入口（`DirectEntry.name`）；缺省或非法值视为 `.net`。 */
        val DIRECT_ENTRY = stringPreferencesKey("direct_entry")
        /** 应用书源（`BookSource.name`）；缺省或非法值视为 wenku8。 */
        val BOOK_SOURCE = stringPreferencesKey("book_source")
        /** 应用更新通道（`UpdateChannel.name`）；缺省或非法值视为正式版。 */
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        /** 在线阅读数据源（`OnlineSource.name`）；缺省或非法值视为 LNR 书源。 */
        val ONLINE_SOURCE = stringPreferencesKey("online_source")
        /** 屏幕刷新率策略（`RefreshRate.name`）；缺省或非法值视为自适应。 */
        val REFRESH_RATE = stringPreferencesKey("refresh_rate")
        /** 启动时自动检查书架更新，默认 true。 */
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        /** 每日阅读目标（分钟），0 = 关闭；默认 [DEFAULT_READING_GOAL]。 */
        val READING_GOAL_MINUTES = intPreferencesKey("reading_goal_minutes")
        /** 上次检查全部更新的时间戳，0 = 从未检查。 */
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        /** 「缓存全书」仅非计费网络，默认 false。 */
        val CACHE_WIFI_ONLY = booleanPreferencesKey("online_cache_wifi_only")

        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val ACCENT_COLOR = intPreferencesKey("accent_color")
        /** 悬浮胶囊底栏（默认开）。 */
        val FLOATING_BOTTOM_BAR = booleanPreferencesKey("floating_bottom_bar")
        /** 悬浮底栏毛玻璃（默认开）。 */
        val GLASS_BLUR = booleanPreferencesKey("glass_blur")
        val READER_FONT_SIZE = floatPreferencesKey("reader_font_size")
        val READER_FONT_WEIGHT = intPreferencesKey("reader_font_weight")
        val READER_LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val READER_PARAGRAPH_SPACING = intPreferencesKey("reader_paragraph_spacing")
        val READER_HORIZONTAL_PADDING = intPreferencesKey("reader_horizontal_padding")
        val READER_BACKGROUND = stringPreferencesKey("reader_background")
        val READER_CUSTOM_BACKGROUND = intPreferencesKey("reader_custom_background")
        val READER_TEXT_COLOR = intPreferencesKey("reader_text_color")
        val READER_PAGE_TURN = stringPreferencesKey("reader_page_turn")
        val READER_KEEP_SCREEN_ON = booleanPreferencesKey("reader_keep_screen_on")
        val READER_IMMERSIVE = booleanPreferencesKey("reader_immersive")
        /** 抹掉 CJK 之间的多余空格（见 [stripCjkGaps]），默认 true。 */
        val STRIP_CJK_GAPS = booleanPreferencesKey("strip_cjk_gaps")
        val READER_FONT_URI = stringPreferencesKey("reader_font_uri")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
    }
}

private fun DataStore<Preferences>.safeData(): Flow<Preferences> = data.catch { emit(emptyPreferences()) }

private const val PROGRESS_PREFIX = "reader_progress_"

/** 未设置时的每日阅读目标（分钟）。 */
const val DEFAULT_READING_GOAL = 30

private val PROGRESS_JSON = Json { ignoreUnknownKeys = true }

/**
 * 纯函数：`bookId → ReadingProgress JSON` 解码（可单测）。
 * 空键、坏 JSON 一律跳过，不让书架整体加载失败。
 */
internal fun parseProgressMap(raw: Map<String, String?>): Map<String, ReadingProgress> =
    raw.entries.mapNotNull { (bookId, encoded) ->
        if (bookId.isBlank() || encoded.isNullOrBlank()) null
        else runCatching { PROGRESS_JSON.decodeFromString(ReadingProgress.serializer(), encoded) }
            .getOrNull()
            ?.let { bookId to it }
    }.toMap()
