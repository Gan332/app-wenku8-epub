package com.example.hyperreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hyperreader.core.Wenku8Endpoint
import com.example.hyperreader.BuildConfig
import com.example.hyperreader.MessageCard
import com.example.hyperreader.R
import com.example.hyperreader.settings.AppThemeMode
import com.example.hyperreader.settings.AppThemeSettings
import com.example.hyperreader.settings.BookSource
import com.example.hyperreader.settings.DirectEntry
import com.example.hyperreader.settings.OnlineSource
import com.example.hyperreader.settings.ReaderBackground
import com.example.hyperreader.settings.ReaderPageTurnMode
import com.example.hyperreader.settings.UpdateChannel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.OverlaySpinnerPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme


/**
 * 设置分类（0.18.0 对齐 Kazumi 的 `_SettingsCategory` / `_SettingsGroup` 信息架构）。
 *
 * 每个分类对应一个二级页；分组只是索引页上的标题分组。
 */
private enum class SettingsCategory(val title: String, val summary: String, val section: SettingsSection) {
    ACCOUNT("账号", "登录状态、会话与退出", SettingsSection.ACCOUNT),
    READING("阅读", "背景、字体、字号、行距与翻页", SettingsSection.READER),
    APPEARANCE("外观", "配色模式、动态色与强调色", SettingsSection.APPEARANCE),
    NETWORK("网络", "第三方中继与公开端点连通性", SettingsSection.NETWORK),
    DATA("数据", "书目缓存、阅读统计与配置备份", SettingsSection.CATALOG),
    ABOUT("关于", "版本、数据来源与使用边界", SettingsSection.ABOUT),
}

/** 分类行与宽屏侧栏共用同一枚 24dp 单色图标（与 KernelSU 参考实现一致）。 */
private val SettingsCategory.iconRes: Int
    get() = when (this) {
        SettingsCategory.ACCOUNT -> R.drawable.account_circle_24px
        SettingsCategory.READING -> R.drawable.auto_stories_24px
        SettingsCategory.APPEARANCE -> R.drawable.palette_24px
        SettingsCategory.NETWORK -> R.drawable.alt_route_24px
        SettingsCategory.DATA -> R.drawable.save_24px
        SettingsCategory.ABOUT -> R.drawable.info_24px
    }

/** 索引页的分组（Kazumi `_SettingsGroup`）。 */
private val SETTINGS_GROUPS: List<Pair<String, List<SettingsCategory>>> = listOf(
    "账号与网络" to listOf(SettingsCategory.ACCOUNT, SettingsCategory.NETWORK),
    "内容" to listOf(SettingsCategory.READING, SettingsCategory.APPEARANCE),
    "数据" to listOf(SettingsCategory.DATA),
    "应用" to listOf(SettingsCategory.ABOUT),
)

/**
 * 设置根页面只列分类入口，具体控件放在二级页面。
 * 阅读统计从底部导航迁入此处。
 */
@Composable
fun SettingsScreen(
    viewModel: StudioViewModel,
    onLogin: () -> Unit,
    onImportEpub: () -> Unit,
    onImportFont: () -> Unit,
    onExportConfig: () -> Unit,
    onImportConfig: () -> Unit,
    /** 书架与阅读数据备份（与配置导入导出分开的 launcher）。 */
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    /** 手动打开 Cloudflare 验证窗口（由Activity 侧 launcher 实现）。 */
    onOpenChallenge: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val configState by viewModel.configUi.collectAsStateWithLifecycle()
    val backupState by viewModel.backupUi.collectAsStateWithLifecycle()

    // 系统返回键不再在这里接：`StudioApp` 的根 `BackHandler` 统一处理
    // （`PageChrome.upTarget()` → CLOSE_SETTINGS）。两处都接会互相抢先，
    // 首层按下就弹两层。

    when (state.settingsSection) {
        SettingsSection.OVERVIEW -> SettingsOverview(state, viewModel)
        else -> SettingsDetailFrame(
            section = state.settingsSection,
            onSelect = viewModel::openSettingsSection,
        ) {
            when (state.settingsSection) {
                SettingsSection.ACCOUNT -> AccountSection(state = state, viewModel = viewModel, onLogin = onLogin)
                SettingsSection.APPEARANCE -> AppearanceSection(viewModel)
                SettingsSection.READER -> ReaderSection(state, viewModel, onImportFont)
                SettingsSection.NETWORK -> NetworkSection(state = state, viewModel = viewModel, onOpenChallenge = onOpenChallenge)
                SettingsSection.STATISTICS -> ReadingStatsScreen(
                    stats = state.readingStats,
                    goalMinutes = state.readingGoalMinutes,
                    onGoalChange = viewModel::setReadingGoalMinutes,
                    onClear = viewModel::clearReadingStats,
                )
                SettingsSection.CATALOG -> CatalogSection(state, viewModel, onImportEpub)
                SettingsSection.CONFIG -> ConfigSection(
                    state = configState,
                    backupState = backupState,
                    onBack = viewModel::backSettings,
                    onExportRequest = onExportConfig,
                    onImportRequest = onImportConfig,
                    onExportBackupRequest = onExportBackup,
                    onImportBackupRequest = onImportBackup,
                )
                SettingsSection.ABOUT -> AboutSection(state = state, viewModel = viewModel)
                SettingsSection.OVERVIEW -> Unit
            }
        }
    }
}

/** 二级页在宽屏下保持左侧分类 rail 常驻（AGENTS §4.12），窄屏仍由顶栏返回。 */
@Composable
private fun SettingsDetailFrame(
    section: SettingsSection,
    onSelect: (SettingsSection) -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= UiDimens.wideBreakpoint
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                SettingsRail(
                    current = section.toSettingsCategory(),
                    onSelect = { onSelect(it.section) },
                )
            }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}

private fun SettingsSection.toSettingsCategory(): SettingsCategory? = when (this) {
    SettingsSection.ACCOUNT -> SettingsCategory.ACCOUNT
    SettingsSection.APPEARANCE -> SettingsCategory.APPEARANCE
    SettingsSection.READER -> SettingsCategory.READING
    SettingsSection.NETWORK -> SettingsCategory.NETWORK
    SettingsSection.STATISTICS, SettingsSection.CATALOG, SettingsSection.CONFIG -> SettingsCategory.DATA
    SettingsSection.ABOUT -> SettingsCategory.ABOUT
    SettingsSection.OVERVIEW -> null
}

/**
 * 设置索引页（0.18.0 对齐 Kazumi `_SettingsIndexPage`）：分组标题 + 分类卡片。
 *
 * 分类侧栏：宽屏直接渲染左侧 rail（[SettingsRail]），窄屏用「分类」按钮拉出
 * `OverlayBottomSheet`（Kazumi 窄屏抽屉的等价物，MiuiX 组件）。
 */
@Composable
private fun SettingsOverview(state: StudioUiState, viewModel: StudioViewModel) {
    var railOpen by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= UiDimens.wideBreakpoint
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                SettingsRail(
                    current = null,
                    onSelect = { category ->
                        viewModel.openSettingsSection(category.section)
                        railOpen = false
                    },
                )
            }
            val overviewListState = rememberLazyListState()
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    state = overviewListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current),
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
                ) {
                    if (!wide) {
                        // 页名由顶栏给（PageChrome，0.19.0-alpha05）：页内不再重复画「设置」大标题
                        // 与同义图标槽；窄屏只保留「分类」抽屉入口。
                        item(key = "categories") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = UiDimens.touchMin),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "选择一个分类快速跳转",
                                    fontSize = UiDimens.captionSmall,
                                    color = tertiaryTextColor(),
                                )
                                TextButton(text = "分类", onClick = { railOpen = true }, modifier = Modifier.heightIn(min = UiDimens.touchMin))
                            }
                        }
                    }
                    SETTINGS_GROUPS.forEach { (groupTitle, categories) ->
                        // 分组标题：LNR `SectionHeader` 用 24dp 左右外边距、10dp 上下外边距。
                        item(key = "group-$groupTitle") {
                            SmallTitle(
                                text = groupTitle,
                                textColor = secondaryTextColor(),
                                insideMargin = PaddingValues(
                                    horizontal = UiDimens.pagePadding,
                                    vertical = UiDimens.spaceXXS,
                                ),
                            )
                        }
                        // 一个分组 = **一张**圆角组卡，组内多行（不是每分类一张卡）：
                        // LNR `SettingsCategory` 就是这个形状 —— 16dp 圆角容器 + 2dp 行距。
                        item(key = "groupcard-$groupTitle") {
                            Card(
                                Modifier.fillMaxWidth(),
                                cornerRadius = LnrDimens.settingsGroupCorner,
                                insideMargin = PaddingValues(UiDimens.spaceXS),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS)) {
                                    categories.forEach { category ->
                                        SettingsEntryRow(
                                            title = category.title,
                                            summary = category.summary,
                                            iconRes = category.iconRes,
                                            onClick = { viewModel.openSettingsSection(category.section) },
                                        )
                                    }
                                    // 组内追加的直达成项（LNR 把这类编辑项放在 `DisplaySettingsList` 等列表里，同属组内一行）：
                                    // 用「是否包含某分类」判断而非分组名字符串比较——改 SETTINGS_GROUPS 的分组名时不会静默失效。
                                    if (categories.any { it == SettingsCategory.ABOUT }) {
                                        SettingsEntryRow(
                                            title = "配置备份",
                                            summary = "主题与阅读器设置的备份与迁移。",
                                            iconRes = R.drawable.save_24px,
                                            onClick = { viewModel.openSettingsSection(SettingsSection.CONFIG) },
                                        )
                                        SettingsEntryRow(
                                            title = "阅读统计",
                                            summary = "阅读时长、连续天数与每本书排行。",
                                            iconRes = R.drawable.timer_24px,
                                            onClick = { viewModel.openSettingsSection(SettingsSection.STATISTICS) },
                                        )
                                    }
                                    if (categories.any { it == SettingsCategory.DATA }) {
                                        HorizontalDivider(Modifier.fillMaxWidth())
                                        val engine by viewModel.exportEngine.collectAsStateWithLifecycle(
                                            initialValue = com.example.hyperreader.settings.EpubEngine.CLASSIC,
                                        )
                                        val engines = com.example.hyperreader.settings.EpubEngine.entries
                                        OverlaySpinnerPreference(
                                            title = "EPUB 导出引擎",
                                            summary = engine.summary,
                                            items = engines.map { DropdownItem(text = it.label, summary = it.summary) },
                                            selectedIndex = engines.indexOf(engine).coerceAtLeast(0),
                                            onSelectedIndexChange = { viewModel.setExportEngine(engines[it]) },
                                            insideMargin = PreferenceRowMargin,
                                            bottomAction = {
                                                Text(
                                                    "只影响之后创建的导出任务；已导出的文件不受影响。",
                                                    fontSize = UiDimens.captionSmall,
                                                    color = secondaryTextColor(),
                                                )
                                            },
                                        )
                                        SettingsEntryRow(
                                            title = "导出记录",
                                            summary = "历史导出任务，可保存或分享已生成的 EPUB。",
                                            iconRes = R.drawable.output_24px,
                                            onClick = { viewModel.setShowJobHistory(true) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AppScrollBar(overviewListState)
            }
        }
        OverlayBottomSheet(show = !wide && railOpen, onDismissRequest = { railOpen = false }) {
            SettingsRail(
                current = null,
                onSelect = { category ->
                    viewModel.openSettingsSection(category.section)
                    railOpen = false
                },
                modifier = Modifier.padding(UiDimens.spaceL),
            )
        }
    }
}

/**
 * 设置组内的一行：使用 MiuiX [ArrowPreference] 承载标题、摘要与右侧箭头。
 *
 * 分组仍是「一张 16dp 圆角组卡 + 组内扁平行」（对齐 LNR `SettingsClickableEntry`），
 * 但行的交互、按压反馈、箭头与最小高度（56dp）交给 MiuiX，避免自绘一套。
 * 行内边距与组卡内边距相加后回到标准的 16dp。
 */
@Composable
private fun SettingsEntryRow(title: String, summary: String, iconRes: Int, onClick: () -> Unit) {
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = onClick,
        insideMargin = PreferenceRowMargin,
        startAction = {
            Icon(
                imageVector = ImageVector.vectorResource(iconRes),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(end = UiDimens.spaceXS)
                    .size(UiDimens.indicator),
            )
        },
    )
}
/** 分类侧栏（Kazumi `_RailDestination`）：宽屏常驻左侧，窄屏在 Sheet 里。 */
@Composable
private fun SettingsRail(current: SettingsCategory?, onSelect: (SettingsCategory) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.width(UiDimens.railWidth).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
    ) {
        SETTINGS_GROUPS.forEach { (_, categories) ->
            categories.forEach { category ->
                val selected = category == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = UiDimens.touchMin)
                        .clip(RoundedCornerShape(UiDimens.panelCorner))
                        .background(
                            if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else Color.Transparent,
                        )
                        .clickable { onSelect(category) }
                        .padding(horizontal = UiDimens.spaceS, vertical = UiDimens.spaceS),
                    horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(category.iconRes),
                        contentDescription = null,
                        tint = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(UiDimens.indicator),
                    )
                    Text(
                        category.title,
                        fontSize = UiDimens.body,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/**
 * 账号分区（0.18.0）：登录状态、登录与退出。
 *
 * 不保存账号密码——登录走 WebView 的 wenku8 官方登录页，会话 Cookie 由 Keystore 加密存放（AGENTS §4.2）。
 */
@Composable
private fun AccountSection(state: StudioUiState, viewModel: StudioViewModel, onLogin: () -> Unit) {
    var confirmLogout by remember { mutableStateOf(false) }
    SettingsScaffold("账号", viewModel::backSettings, listOf(
        {
            StudioPanel("wenku8 账号") {
                    StudioFactRow(
                        label = "状态",
                        value = if (state.loggedIn) "已登录（使用你自己的会话）" else "未登录",
                    )
                    if (!state.loggedIn) {
                        TextButton(
                            text = "登录 wenku8",
                            onClick = onLogin,
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                        )
                    } else {
                        TextButton(
                            text = "退出登录",
                            onClick = { confirmLogout = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                        )
                    }
                    Text(
                        "登录只在官方登录页进行，应用不保存你的账号密码；会话失效时搜索与标签会自动退回本地内容。",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
            }
        },
    ))
    OverlayDialog(
        show = confirmLogout,
        title = "退出登录",
        summary = "将清除本机保存的会话 Cookie（不影响服务器账号）。",
        onDismissRequest = { confirmLogout = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            Button(
                onClick = { confirmLogout = false; viewModel.logout() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("确认退出") }
            TextButton(text = "取消", onClick = { confirmLogout = false }, modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin))
        }
    }
}

/** 网络分区（0.18.0）：第三方中继设置 + 公开端点连通性测试。 */
@Composable
private fun NetworkSection(state: StudioUiState, viewModel: StudioViewModel, onOpenChallenge: (String) -> Unit) {
    SettingsScaffold("网络", viewModel::backSettings, listOf(
        { RelaySettings(viewModel) },
        {
            // 直连入口：首次打哪个镜像由用户选（0.19.0），被拦时仍自动轮换
            StudioPanel("直连入口") {
                val preferred by viewModel.directEntry.collectAsStateWithLifecycle(initialValue = DirectEntry.NET)
                var shownBase by remember { mutableStateOf(Wenku8Endpoint.activeDirectBase()) }
                StudioFactRow(label = "当前入口", value = shownBase)
                Text(
                    "首次请求打哪个镜像；被 Cloudflare 拦截或证书异常时仍按 .net → .cc 轮换一次" +
                        "（两个都试过则不再换，避免全部镜像被打进风控）。" +
                        "书目、书架与 EPUB 内链始终是 www.wenku8.net，切换只影响之后的请求。",
                    fontSize = UiDimens.captionSmall,
                    color = secondaryTextColor(),
                )
                Column {
                    DirectEntry.entries.forEach { entry ->
                        RadioButtonPreference(
                            title = entry.label,
                            summary = entry.base,
                            selected = preferred == entry,
                            onClick = {
                                viewModel.setDirectEntry(entry)
                                shownBase = entry.base
                            },
                            insideMargin = PaddingValues(vertical = UiDimens.spaceXXS),
                        )
                    }
                }
                Text(
                    "当前首选：${preferred.label}（源自社区实现实测：不同网络下被拦的镜像并不相同）",
                    fontSize = UiDimens.captionSmall,
                    color = MiuixTheme.colorScheme.primary,
                )
                TextButton(
                    text = "刷新入口状态",
                    onClick = { shownBase = Wenku8Endpoint.activeDirectBase() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                TextButton(
                    text = if (state.endpointProbing) "测速中…" else "自动测速并选择最快入口",
                    onClick = viewModel::autoSelectDirectEntry,
                    enabled = !state.endpointProbing,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                Text(
                    "测速会对 .net / .cc 各请求一次匿名书籍详情页（走全局限流），选响应更快的入口写回设置。",
                    fontSize = UiDimens.captionSmall,
                    color = secondaryTextColor(),
                )
            }
        },
        {
            // Cloudflare 验证状态：有没有浏览器验证凭证（cf_clearance）
            StudioPanel("浏览器验证") {
                    StudioFactRow(
                        label = "验证状态",
                        value = if (state.clearancePresent) "已有兜底凭证" else "未使用（公开页直连）",
                    )
                    Text(
                        "公开页现在按浏览器的压缩口径直连，通常不需要这一步。" +
                            "若仍被 Cloudflare 挑战，可在当前直连入口上验证一次：凭证按入口域名分别保存，换入口后需要重新验证。" +
                            "验证窗口走的是浏览器链路，能打开不代表 App 的请求一定放行；两条都失败时请配置中继。",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
                    TextButton(
                        text = "打开验证页（浏览器）",
                        onClick = { onOpenChallenge(com.example.hyperreader.core.Wenku8Endpoint.directRewire(com.example.hyperreader.core.Wenku8Urls.sugoi(java.time.Year.now().value))) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "刷新验证状态",
                        onClick = viewModel::refreshClearanceState,
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "清除验证凭证（403 时先试这个）",
                        onClick = viewModel::clearClearance,
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    Text(
                        "验证凭证会过期，也会因换网络 / UA 失效；失效后带着旧 token 反而被直接 403，" +
                            "而不带 token 的请求可能是 200。所以「验证过仍被拦」时先清凭证重试；" +
                            "验证页只在下发新凭证时有用（页面正常加载时不会再发）。",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
            }
        },
        {
            StudioPanel("连通性测试") {
                    Text(
                        "用一个匿名公开页（articleinfo.php）测试当前公开端点；测试请求不携带会话 Cookie。",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
                    Text(
                        "若公开页被 Cloudflare 拦截（提示“要求浏览器验证”），可在这里打开验证窗口，由你亲手完成官方验证；通过后窗口自动关闭，公开页即可恢复。",
                        fontSize = UiDimens.captionSmall,
                        color = secondaryTextColor(),
                    )
                    TextButton(
                        text = "打开验证页（浏览器）",
                        onClick = { onOpenChallenge(com.example.hyperreader.core.Wenku8Endpoint.directRewire(com.example.hyperreader.core.Wenku8Urls.sugoi(java.time.Year.now().value))) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "测试公开端点",
                        onClick = viewModel::testRelay,
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    TextButton(
                        text = "深度诊断公开端点（5 端点 × 2 客户端）",
                        onClick = viewModel::diagnosePublicEndpoints,
                        modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                    )
                    if (state.endpointProbes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                            state.endpointProbes.forEach { probe ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.rowMin),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${probe.label}·${probe.clientKind}",
                                        modifier = Modifier.weight(1f),
                                        fontSize = UiDimens.caption,
                                    )
                                    Text(
                                        probe.status,
                                        modifier = Modifier.weight(1.2f),
                                        fontSize = UiDimens.captionSmall,
                                        color = if (probe.status.startsWith("OK")) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
            }
        },
    ))
}

/**
 * 第三方中继设置（AGENTS §4.11）。
 *
 * 端点必须由用户自己填写：上游从未公开其中继地址，本项目不内置任何猜测值。
 * 开关默认关闭；端点为空或非法时，点开关会被 [StudioViewModel.setRelayEnabled] 拒绝并提示。
 */
@Composable
private fun RelaySettings(viewModel: StudioViewModel) {
    val enabled by viewModel.relayEnabled.collectAsStateWithLifecycle(initialValue = false)
    val storedBase by viewModel.relayBase.collectAsStateWithLifecycle(initialValue = "")
    var editing by remember { mutableStateOf(storedBase) }
    LaunchedEffect(storedBase) { editing = storedBase }
    val normalized = Wenku8Endpoint.normalizeRelayBase(editing)
    val status = when {
        normalized == null -> "端点未配置或无效：公开页当前直连 ${Wenku8Endpoint.activeDirectBase()}"
        enabled -> "公开页将走 $normalized；会话链路（搜索/榜单/标签/正文）仍直连"
        else -> "端点已保存，开关关闭中；开启后公开页走中继"
    }
    StudioPanel {
            SwitchPreference(
                title = "第三方中继（仅公开页）",
                summary = "书目索引、公开榜单与封面改走中继；登录与搜索始终直连，不发送任何 Cookie。",
                checked = enabled,
                onCheckedChange = viewModel::setRelayEnabled,
                insideMargin = PaddingValues(vertical = UiDimens.spaceXXS),
            )
            TextField(
                value = editing,
                onValueChange = { editing = it },
                label = "中继端点",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                TextButton(text = "保存端点", onClick = { viewModel.setRelayBase(editing) })
                if (editing.isNotBlank()) TextButton(text = "清除", onClick = { editing = ""; viewModel.setRelayBase("") })
            }
            Text(status, fontSize = UiDimens.captionSmall, color = MiuixTheme.colorScheme.primary)
            Text(
                "上游声明：该中继服务由mewx.org 提供，与 wenku8 无关；仅供海外用户使用，" +
                    "可能滞后网站 24 小时以上；请勿在中国大陆使用。本项目与 MewX 无隶属关系，非官方支持。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
    }
}

@Composable
private fun AppearanceSection(viewModel: StudioViewModel) {
    val theme by viewModel.appTheme.collectAsStateWithLifecycle(initialValue = AppThemeSettings())
    val modes = listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK)
    val selectedMode = modes.indexOf(theme.mode).coerceAtLeast(0)
    SettingsScaffold("主题与外观", viewModel::backSettings, buildList<@Composable () -> Unit> {
        add { ThemePreviewCard() }
        add {
            TabRow(
                tabs = modes.map { it.label() },
                selectedTabIndex = selectedMode,
                onTabSelected = { viewModel.setThemeMode(modes[it]) },
            )
        }
        add {
            PreferencePanel {
                SwitchPreference(
                    title = "使用系统动态色",
                    summary = "关闭后使用固定 MiuiX 配色",
                    checked = theme.useDynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                    insideMargin = PreferenceRowMargin,
                )
            }
        }
        add { SectionTitle("界面") }
        add {
            PreferencePanel {
                SwitchPreference(
                    title = "悬浮胶囊底栏",
                    summary = "底部导航收成悬浮胶囊，关闭后回退整条导航栏",
                    checked = theme.floatingBottomBar,
                    onCheckedChange = viewModel::setFloatingBottomBar,
                    insideMargin = PreferenceRowMargin,
                )
                SwitchPreference(
                    title = "毛玻璃模糊",
                    summary = "顶栏与底栏采样背后内容做模糊；系统不支持时自动回退不透明",
                    checked = theme.glassBlur,
                    onCheckedChange = viewModel::setGlassBlur,
                    insideMargin = PreferenceRowMargin,
                )
            }
        }
        add { SectionTitle("强调色") }
        add {
            Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                listOf(0xFFA34B2F.toInt(), 0xFF2D6A4F.toInt(), 0xFF2563EB.toInt(), 0xFF7C3AED.toInt(), 0xFF111827.toInt()).forEach { color ->
                    ColorSwatch(
                        color = color,
                        selected = theme.accentColor == color,
                        onClick = { viewModel.setAccentColor(color) },
                    )
                }
            }
        }
        add {
            Card(
                Modifier.fillMaxWidth(),
                cornerRadius = UiDimens.panelCorner,
                insideMargin = PaddingValues(UiDimens.spaceS),
            ) {
                ColorPicker(
                    color = Color(theme.accentColor),
                    onColorChanged = { viewModel.setAccentColor(it.toArgb()) },
                    modifier = Modifier.fillMaxWidth().height(UiDimens.colorPickerHeight),
                )
            }
        }
    })
}

/**
 * 主题预览卡：对齐 KernelSU 主题设置页顶部的迷你界面。
 * 用当前 MiuixTheme 颜色实时绘制，切换模式/强调色后立即反馈。
 */
@Composable
private fun ThemePreviewCard() {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Card(
            Modifier.width(UiDimens.themePreviewWidth).height(UiDimens.themePreviewHeight),
            cornerRadius = UiDimens.heroCorner,
            insideMargin = PaddingValues(UiDimens.spaceS),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS),
            ) {
                Text(
                    "文库 EPUB 工坊",
                    fontSize = UiDimens.captionSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                )
                PreviewBlock(colors.primary.copy(alpha = 0.18f), 40.dp)
                PreviewBlock(colors.surfaceContainer, 48.dp)
                PreviewBlock(colors.surfaceContainerHigh, 28.dp)
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PreviewDot(colors.primary)
                    Spacer(Modifier.width(UiDimens.spaceS))
                    PreviewDot(colors.onSurface.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun PreviewBlock(color: Color, height: Dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(UiDimens.cardCorner))
            .background(color),
    )
}

@Composable
private fun PreviewDot(color: Color) {
    Box(
        Modifier
            .size(12.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color),
    )
}

@Composable
private fun ReaderSection(state: StudioUiState, viewModel: StudioViewModel, onImportFont: () -> Unit) {
    val settings = state.readerSettings
    val miSans by viewModel.miSansFont.collectAsStateWithLifecycle(initialValue = viewModel.miSansFont.value)
    val stripGaps by viewModel.stripCjkGaps.collectAsStateWithLifecycle(initialValue = true)
    val backgrounds = ReaderBackground.entries
    SettingsScaffold("阅读器设置", viewModel::backSettings, listOf(
        { SectionTitle("背景") },
        {
            PreferencePanel {
                OverlayDropdownPreference(
                    title = "阅读背景",
                    summary = "选择阅读器正文的背景色",
                    items = backgrounds.map { it.label() },
                    selectedIndex = backgrounds.indexOf(settings.background).coerceAtLeast(0),
                    onSelectedIndexChange = { viewModel.setReaderBackground(backgrounds[it]) },
                    insideMargin = PreferenceRowMargin,
                )
            }
        },
        { SectionTitle("自定义背景色") },
        { ColorSwatchRow(selectedColor = if (settings.background == ReaderBackground.CUSTOM) settings.customBackgroundColor else null) { viewModel.setReaderBackgroundColor(it) } },
        { SectionTitle("文字颜色") },
        { ColorSwatchRow(selectedColor = settings.textColor) { viewModel.setReaderTextColor(it) } },
        { SectionTitle("排版") },
        {
            PreferencePanel {
                SliderPreference(
                    title = "字号",
                    valueText = "${settings.fontSizeSp.toInt()} sp",
                    value = settings.fontSizeSp,
                    onValueChange = viewModel::setReaderFontSize,
                    valueRange = 12f..32f,
                    steps = 19,
                    insideMargin = PreferenceRowMargin,
                )
                SliderPreference(
                    title = "字重",
                    valueText = "${settings.fontWeight}",
                    value = settings.fontWeight.toFloat(),
                    onValueChange = { viewModel.setReaderFontWeight(it.toInt()) },
                    valueRange = 100f..900f,
                    steps = 7,
                    insideMargin = PreferenceRowMargin,
                )
                SliderPreference(
                    title = "行高",
                    valueText = "%.1f".format(settings.lineHeight),
                    value = settings.lineHeight,
                    onValueChange = viewModel::setReaderLineHeight,
                    valueRange = 1.2f..2.6f,
                    steps = 13,
                    insideMargin = PreferenceRowMargin,
                )
                SliderPreference(
                    title = "段距",
                    valueText = "${settings.paragraphSpacingDp} dp",
                    value = settings.paragraphSpacingDp.toFloat(),
                    onValueChange = { viewModel.setReaderSpacing(it.toInt()) },
                    valueRange = 0f..48f,
                    steps = 47,
                    insideMargin = PreferenceRowMargin,
                )
                SliderPreference(
                    title = "左右边距",
                    valueText = "${settings.horizontalPaddingDp} dp",
                    value = settings.horizontalPaddingDp.toFloat(),
                    onValueChange = { viewModel.setReaderPadding(it.toInt()) },
                    valueRange = 0f..48f,
                    steps = 47,
                    insideMargin = PreferenceRowMargin,
                )
            }
        },
        { SectionTitle("翻页方式") },
        {
            PreferencePanel {
                ReaderPageTurnMode.entries.forEach { mode ->
                    RadioButtonPreference(
                        title = if (mode == ReaderPageTurnMode.HORIZONTAL) "左右章节" else "上下滚动",
                        selected = settings.pageTurnMode == mode,
                        onClick = { viewModel.setReaderPageMode(mode) },
                        insideMargin = PreferenceRowMargin,
                    )
                }
            }
        },
        { SectionTitle("阅读显示") },
        {
            PreferencePanel {
                SwitchPreference(
                    title = "保持屏幕常亮",
                    summary = "阅读时不让屏幕自动熄灭",
                    checked = settings.keepScreenOn,
                    onCheckedChange = viewModel::setReaderKeepScreenOn,
                    insideMargin = PreferenceRowMargin,
                )
                SwitchPreference(
                    title = "沉浸模式",
                    summary = "隐藏系统栏，只留下正文",
                    checked = settings.immersiveMode,
                    onCheckedChange = viewModel::setReaderImmersive,
                    insideMargin = PreferenceRowMargin,
                )
            }
        },
        { SectionTitle("显示性能") },
        {
            val refreshRate by viewModel.refreshRate.collectAsStateWithLifecycle(
                initialValue = com.example.hyperreader.settings.RefreshRate.ADAPTIVE,
            )
            PreferencePanel {
                com.example.hyperreader.settings.RefreshRate.entries.forEach { rate ->
                    RadioButtonPreference(
                        title = rate.label,
                        summary = rate.summary,
                        selected = refreshRate == rate,
                        onClick = { viewModel.setRefreshRate(rate) },
                        insideMargin = PreferenceRowMargin,
                    )
                }
            }
        },
        { SectionTitle("书源") },
        {
            PreferencePanel {
                BookSource.entries.forEach { source ->
                    RadioButtonPreference(
                        title = source.label,
                        summary = source.summary,
                        selected = state.bookSource == source,
                        onClick = { viewModel.setBookSource(source) },
                        insideMargin = PreferenceRowMargin,
                    )
                }
            }
        },
        { SectionTitle("在线阅读") },
        {
            val onlineSource by viewModel.onlineSource.collectAsStateWithLifecycle(initialValue = OnlineSource.LNR)
            PreferencePanel {
                OnlineSource.entries.forEach { source ->
                    RadioButtonPreference(
                        title = source.label,
                        summary = source.summary,
                        selected = onlineSource == source,
                        onClick = { viewModel.setOnlineSource(source) },
                        insideMargin = PreferenceRowMargin,
                    )
                }
            }
        },
        { SectionTitle("正文清洗") },
        {
            PreferencePanel {
                SwitchPreference(
                    title = "移除汉字间多余空格",
                    summary = "清理序列化产生的伪空格",
                    checked = stripGaps,
                    onCheckedChange = viewModel::setStripCjkGaps,
                    insideMargin = PreferenceRowMargin,
                    bottomAction = {
                        Text(
                            "EPUB 里因序列化缩进与行内标签边界产生的汉字间空格会被抹掉。若你的书（诗歌、手稿）本就要靠汉字间距排版，关掉即可保留。",
                            fontSize = UiDimens.captionSmall,
                            color = secondaryTextColor(),
                        )
                    },
                )
            }
        },
        {
            StudioPanel("MiSans 字体") {
                Text(
                    text = when {
                        miSans.downloading -> "正在下载 ${miSans.progress}%"
                        miSans.downloaded -> "已下载 · 应用界面与阅读器可用"
                        else -> "未下载 · 约 19 MB"
                    },
                    fontSize = UiDimens.caption,
                    color = secondaryTextColor(),
                )
                miSans.error?.let { message ->
                    Text(message, fontSize = UiDimens.captionSmall, color = MiuixTheme.colorScheme.error)
                }
                if (!miSans.downloading) {
                    TextButton(
                        text = if (miSans.downloaded) "删除 MiSans" else "下载 MiSans（约 19 MB）",
                        onClick = if (miSans.downloaded) viewModel::deleteMiSansFont else viewModel::downloadMiSansFont,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "下载后应用界面与阅读器自动启用；删除后回退系统字体。字体经 gh-proxy.org 下载，不携带登录信息。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
            }
        },
        {
            StudioPanel("阅读字体") {
                Text(
                    text = settings.fontUri?.let { "当前：${it.substringAfterLast('/')}" } ?: "当前：跟随阅读器字体设置",
                    fontSize = UiDimens.caption,
                    color = secondaryTextColor(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                    TextButton(text = "导入字体", onClick = onImportFont, modifier = Modifier.weight(1f))
                    TextButton(text = "恢复默认", onClick = viewModel::resetReaderFont, modifier = Modifier.weight(1f))
                }
            }
        },
    ))
}

@Composable
private fun CatalogSection(state: StudioUiState, viewModel: StudioViewModel, onImportEpub: () -> Unit) {
    LaunchedEffect(state.settingsSection) {
        viewModel.refreshCoverCacheSize()
        viewModel.refreshOnlineCacheSize()
    }
    val updated = state.catalogUpdatedAt.takeIf { it > 0 }
        ?.let { "上次更新 ${java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}" }
        ?: "尚未更新"
    SettingsScaffold("书目缓存", viewModel::backSettings, listOf(
        {
            StudioPanel("本地索引") {
                Text("已缓存 ${state.catalogSize} 本", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)
                Text(updated, fontSize = UiDimens.caption, color = secondaryTextColor())
                Text("搜索与探索均基于本地索引，断网可用。", fontSize = UiDimens.captionSmall, color = tertiaryTextColor())
            }
        },
        { SectionTitle("维护") },
        {
            val progress = state.catalogProgress
            if (state.catalogLoading) {
                Text("正在抓取 ${progress?.first ?: 0} / ${progress?.second ?: 0}", color = MiuixTheme.colorScheme.primary, fontSize = UiDimens.body)
            } else {
                TextButton(text = "更新书目缓存", onClick = viewModel::updateCatalog, modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin))
            }
        },
        {
            TextButton(text = "清空本地书目", onClick = viewModel::clearCatalog, modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin))
        },
        { state.catalogMessage?.let { message -> MessageCard(message) } },
        { SectionTitle("缓存") },
        {
            StudioPanel("封面与插图") {
                Text(
                    "占用 ${formatCacheSize(state.coverCacheBytes)}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = UiDimens.section,
                )
                Text(
                    "封面与在线阅读插图共用这份磁盘缓存；超过 128 MB 时按最后访问时间自动清理最旧的。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
                TextButton(
                    text = "清理封面缓存",
                    onClick = viewModel::clearCoverCache,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
            }
        },
        {
            StudioPanel("在线阅读") {
                Text(
                    "占用 ${formatCacheSize(state.onlineCacheBytes)}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = UiDimens.section,
                )
                Text(
                    "书架菜单「缓存全书」下载的正文与目录快照；断网时可继续阅读已缓存章节，缓存的书不会被自动淘汰。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
                TextButton(
                    text = "清理在线阅读缓存",
                    onClick = viewModel::clearOnlineCache,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
                SwitchPreference(
                    title = "仅 WiFi 缓存全书",
                    summary = "移动数据下不下载正文；已缓存的章节不受影响。",
                    checked = state.cacheWifiOnly,
                    onCheckedChange = viewModel::setCacheWifiOnly,
                    insideMargin = PreferenceRowMargin,
                )
                SwitchPreference(
                    title = "离线模式",
                    summary = "阅读器只读已缓存的目录与正文，全程不发网络请求；未缓存的章节会提示先联网缓存。",
                    checked = state.offlineMode,
                    onCheckedChange = viewModel::setOfflineMode,
                    insideMargin = PreferenceRowMargin,
                )
            }
        },
        {
            StudioPanel("更新检查") {
                SwitchPreference(
                    title = "启动时自动检查",
                    summary = "最多每 12 小时一次；只抓公开目录，不携带登录 Cookie。",
                    checked = state.autoCheckUpdates,
                    onCheckedChange = viewModel::setAutoCheckUpdates,
                    insideMargin = PreferenceRowMargin,
                )
                Text(
                    "检查到的未读新章会以「更新中」分组和 +N 角标显示在书架，打开书后自动清除。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
                TextButton(
                    text = if (state.checkingUpdates) "检查中…" else "立即检查全部更新",
                    onClick = viewModel::checkAllUpdates,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                )
            }
        },
        { SectionTitle("数据来源") },
        {
            Text(
                "仅访问 wenku8 对匿名访客公开的页面：书籍详情、同作者作品、年度精选与月度新书榜。抓取不携带登录 Cookie，并遵守 1 秒/请求限流与 429 退避。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
        },
        { SectionTitle("文件") },
        { TextButton(text = "导入 EPUB 文件", onClick = onImportEpub, modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin)) },
    ))
}

/** 缓存占用的人话表示：低于 1 MB 用 KB，其余保留一位小数。 */
private fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "暂无"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb) else "${bytes / 1024} KB"
}

@Composable
private fun AboutSection(state: StudioUiState, viewModel: StudioViewModel) {
    val context = LocalContext.current
    // 进入关于页自动查一次；已有结果/提示时不重复打 GitHub。
    LaunchedEffect(Unit) {
        if (state.appUpdateAvailable == null && !state.appUpdateChecking && state.appUpdateMessage == null) {
            viewModel.checkAppUpdate()
        }
    }
    SettingsScaffold("关于", viewModel::backSettings, listOf(
        {
            StudioHero(
                kicker = "HYPERREADER",
                title = "文库 EPUB 工坊",
                description = "Kotlin + Jetpack Compose + MiuiX · v${BuildConfig.VERSION_NAME}",
            )
        },
        { SectionTitle("应用更新") },
        {
            StudioPanel("应用更新") {
                UpdateChannel.entries.forEach { channel ->
                    RadioButtonPreference(
                        title = channel.label,
                        summary = channel.summary,
                        selected = state.updateChannel == channel,
                        onClick = {
                            viewModel.setUpdateChannel(channel)
                            viewModel.checkAppUpdate(channel)
                        },
                        insideMargin = PreferenceRowMargin,
                    )
                }
                Text(
                    "当前版本 v${BuildConfig.VERSION_NAME}",
                    fontWeight = FontWeight.Bold,
                    fontSize = UiDimens.body,
                )
                val release = state.appUpdateAvailable
                val downloaded = state.appUpdateFile
                when {
                    state.appUpdateDownloading -> {
                        LinearProgressIndicator(
                            progress = state.appUpdateProgress / 100f,
                            modifier = Modifier.fillMaxWidth().height(UiDimens.progressThickness),
                        )
                        Text(
                            "正在下载 ${state.appUpdateProgress}%",
                            fontSize = UiDimens.captionSmall,
                            color = secondaryTextColor(),
                        )
                    }
                    downloaded != null -> {
                        Text("新版本已下载，点击安装。", fontSize = UiDimens.caption, color = secondaryTextColor())
                        TextButton(
                            text = "安装更新",
                            onClick = { viewModel.installAppUpdate(context) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                        )
                    }
                    release != null -> {
                        Text(
                            "发现新版本 v${release.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = UiDimens.body,
                        )
                        if (release.notes.isNotBlank()) {
                            Text(
                                release.notes.take(600),
                                fontSize = UiDimens.captionSmall,
                                color = secondaryTextColor(),
                            )
                        }
                        if (release.sizeBytes > 0) {
                            Text(
                                "安装包 ${formatCacheSize(release.sizeBytes)}",
                                fontSize = UiDimens.captionSmall,
                                color = tertiaryTextColor(),
                            )
                        }
                        TextButton(
                            text = "下载更新",
                            onClick = viewModel::downloadAppUpdate,
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                        )
                    }
                    else -> {
                        TextButton(
                            text = if (state.appUpdateChecking) "检查中…" else "检查应用更新",
                            onClick = { viewModel.checkAppUpdate() },
                            enabled = !state.appUpdateChecking,
                            modifier = Modifier.fillMaxWidth().heightIn(min = UiDimens.touchMin),
                        )
                    }
                }
                state.appUpdateMessage?.let { message ->
                    Text(message, fontSize = UiDimens.captionSmall, color = secondaryTextColor())
                }
                Text(
                    "正式版从项目 GitHub Release 获取，CI 通道从 ci-latest 的 Actions 产物获取；CI 包会与发布说明的 SHA-256 比对，下载后再校验一次；APK 经 gh-proxy.org 前缀下载，由系统安装器完成安装；不会携带 wenku8 会话。",
                    fontSize = UiDimens.captionSmall,
                    color = tertiaryTextColor(),
                )
            }
        },
        { SectionTitle("使用边界") },
        {
            Text(
                "search.php、articlelist.php、toplist.php、tags.php 由 wenku8 控制登录，应用不做任何规避。登录为可选补充手段，不是使用前提。\n\n仅支持标准无 DRM EPUB，不支持加密 EPUB。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
        },
        { SectionTitle("参考项目") },
        {
            Text(
                "数据源与书架思路参考 dmzz-yyhyy/LightNovelReader；Wenku8 页面组织参考 MewX/light-novel-library_Wenku8_Android。",
                fontSize = UiDimens.captionSmall,
                color = secondaryTextColor(),
            )
        },
    ))
}

/**
 * 设置二级页的容器。
 *
 * [title] 与 [onBack] 自 0.19.0-alpha05 起**不再参与渲染**：页名由顶栏
 * （`PageChrome.chromeTitle`）给，返回由顶栏图标与系统返回键承担。保留参数是为了让
 * 各调用点维持「这一页叫什么、怎么退」的自描述，同时避免调用方与视图层各存一份
 * 真理。
 */
@Composable
internal fun SettingsScaffold(@Suppress("UNUSED_PARAMETER") title: String, @Suppress("UNUSED_PARAMETER") onBack: () -> Unit, blocks: List<@Composable () -> Unit>) {
    // 必须 fillMaxSize + LazyColumn 用 weight(1f)：
    // 只写 fillMaxWidth 时 Column 会把剩余高度给最后一个子项但不做滚动预算，
    // 内容一旦超出就被裁掉（真机上「字重以下全部不可达」）。
    //
    // 页名由顶栏给（`PageChrome.chromeTitle`，0.19.0-alpha05）：这里不再画一遍同名标题，
    // 返回也改由顶栏图标 + 系统返回键承载（`PageChrome.upTarget` → `CLOSE_SETTINGS`）。
    Column(Modifier.fillMaxSize().padding(top = UiDimens.spaceL), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // 左右内边距由宿主给一次（StudioApp 的 Column 已 padding(pagePadding)）：
                // 这里再写一遍会让列表里的卡片比页内标题多缩进 16dp。
                contentPadding = PaddingValues(bottom = UiDimens.spaceL + LocalFloatingBarInset.current),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
            ) {
                items(blocks.size) { index -> blocks[index]() }
            }
            AppScrollBar(listState)
        }
        // 返回/页名已由顶栏接管；设置页自身的 BackHandler 也删了，统一走 StudioApp。
    }
}

/** 设置分组的行内边距：与组卡的 4dp 相加后回到 MiuiX 标准的 16dp。 */
private val PreferenceRowMargin = PaddingValues(
    horizontal = UiDimens.spaceS,
    vertical = UiDimens.spaceXS,
)

/** MiuiX preference 组：一张 4dp 内边距的卡，行内自带 12dp，合计标准 16dp。 */
@Composable
private fun PreferencePanel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceXXS),
    ) {
        Column(content = content)
    }
}

/** 设置分区标题：统一用 MiuiX [SmallTitle]，不再自绘强调条与另一套字号。 */
@Composable
internal fun SectionTitle(text: String) = SmallTitle(
    text = text,
    insideMargin = PaddingValues(
        horizontal = UiDimens.pagePadding,
        vertical = UiDimens.spaceXXS,
    ),
)

private fun AppThemeMode.label(): String = when (this) {
    AppThemeMode.SYSTEM -> "系统"
    AppThemeMode.LIGHT -> "浅色"
    AppThemeMode.DARK -> "深色"
    AppThemeMode.MONET -> "动态色"
}

private fun ReaderBackground.label(): String = when (this) {
    ReaderBackground.PAPER -> "米黄"
    ReaderBackground.LIGHT -> "白纸"
    ReaderBackground.GREEN -> "护眼"
    ReaderBackground.DARK -> "夜间"
    ReaderBackground.OLED -> "OLED"
    ReaderBackground.CUSTOM -> "自定义"
}

@Composable
private fun ColorSwatchRow(selectedColor: Int?, onPicked: (Int) -> Unit) {
    val colors = listOf(0xFFF4EFE6.toInt(), 0xFFFFFFFF.toInt(), 0xFFE7F0DF.toInt(), 0xFF17191C.toInt(), 0xFFB3261E.toInt(), 0xFF2D6A4F.toInt())
    Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceXXS), modifier = Modifier.fillMaxWidth()) {
        colors.forEach { color ->
            ColorSwatch(
                color = color,
                selected = color == selectedColor,
                onClick = { onPicked(color) },
            )
        }
    }
}
