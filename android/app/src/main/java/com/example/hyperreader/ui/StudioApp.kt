package com.example.hyperreader

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.yukonga.miuix.kmp.anim.DecelerateEasing
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.BreadcrumbBar
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.example.hyperreader.R
import com.example.hyperreader.auth.LoginActivity
import com.example.hyperreader.reader.XyReaderActivity
import com.example.hyperreader.reader.onlineReaderIntent
import com.example.hyperreader.ui.AppMiuixTheme
import com.example.hyperreader.settings.AppThemeSettings
import com.example.hyperreader.ui.rememberFloatingBarInset
import com.example.hyperreader.ui.LocalFloatingBarInset
import com.example.hyperreader.ui.rememberChromeBackdrop
import com.example.hyperreader.ui.BlurredBar
import com.example.hyperreader.ui.BookmarkCenterScreen
import com.example.hyperreader.ui.BookshelfScreen
import com.example.hyperreader.ui.EmptyState
import com.example.hyperreader.ui.ExploreDetailScreen
import com.example.hyperreader.ui.ExploreExpandedScreen
import com.example.hyperreader.ui.ExploreScreen
import com.example.hyperreader.ui.LoadingBlock
import com.example.hyperreader.ui.ReadingHomeScreen
import com.example.hyperreader.ui.isOngoing
import com.example.hyperreader.ui.SearchScreen
import com.example.hyperreader.ui.secondaryTextColor
import com.example.hyperreader.ui.tertiaryTextColor
import com.example.hyperreader.ui.SettingsSection
import com.example.hyperreader.ui.SettingsScreen
import com.example.hyperreader.ui.formatEta
import com.example.hyperreader.ui.phaseLabel
import com.example.hyperreader.model.Chapter
import com.example.hyperreader.model.ExportJob
import com.example.hyperreader.model.JobStatus
import com.example.hyperreader.ui.ExportStep
import com.example.hyperreader.ui.AuthorWorksScreen
import com.example.hyperreader.ui.Motion
import com.example.hyperreader.ui.ShellPage
import com.example.hyperreader.ui.UpTarget
import com.example.hyperreader.ui.chromeTitle
import com.example.hyperreader.ui.chromeSubtitle
import com.example.hyperreader.ui.shellPage
import com.example.hyperreader.ui.upTarget
import com.example.hyperreader.ui.UiDimens
import com.example.hyperreader.ui.StudioBackdrop
import com.example.hyperreader.ui.SyncSystemBars
import com.example.hyperreader.ui.StudioTab
import com.example.hyperreader.ui.StudioUiState
import com.example.hyperreader.ui.StudioViewModel

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val epubPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            studioViewModel.addLocalEpub(uri.toString(), uri.lastPathSegment?.substringAfterLast('/') ?: "本地 EPUB")
            startActivity(XyReaderActivity.intent(this, uri.toString(), "local:${uri.toString().hashCode()}", uri.lastPathSegment?.substringAfterLast('/') ?: "本地 EPUB"))
        }
    }
    private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val path = com.example.hyperreader.file.FontStore(this).import(uri)
        if (path != null) studioViewModel.applyImportedFont(path)
    }
    private val loginLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { studioViewModel.refreshSession() }

    /**
     * Cloudflare 验证窗口（0.18.0）：用户在 WebView 里亲手完成官方交互。
     *
     * 通过（RESULT_OK）后重试失败的抓取；直接关闭则清掉待验证标记。
     */
    private val challengeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // 通过（RESULT_OK）→ 重试失败请求；取消 → 只刷新验证状态读数
        if (result.resultCode == android.app.Activity.RESULT_OK) studioViewModel.onChallengeVerified()
        else studioViewModel.refreshClearanceState()
    }
    private val exportConfigLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) studioViewModel.exportConfigTo(uri)
    }
    private val importConfigLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) studioViewModel.importConfigFrom(uri)
    }
    private val exportBackupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) studioViewModel.exportBackupTo(uri)
    }
    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) studioViewModel.importBackupFrom(uri)
    }
    private val studioViewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        // 系统栏图标与 3 键导航底衬交给 SyncSystemBars 按应用主题同步（见 ui/SystemBars.kt）。
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleRoute(intent)
        setContent {
            AppMiuixTheme {
                SyncSystemBars()
                StudioApp(
                    viewModel = studioViewModel,
                    onLogin = { loginLauncher.launch(android.content.Intent(this, LoginActivity::class.java)) },
                    onImportEpub = { epubPicker.launch(arrayOf("application/epub+zip", "application/octet-stream", "application/zip", "*/*")) },
                    onImportFont = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream")) },
                    onExportConfig = { exportConfigLauncher.launch(com.example.hyperreader.ui.ConfigTransferFile.suggestedName()) },
                    onImportConfig = { importConfigLauncher.launch(com.example.hyperreader.ui.ConfigTransferFile.mimeTypes) },
                    onExportBackup = { exportBackupLauncher.launch(com.example.hyperreader.settings.backupExportFileName(System.currentTimeMillis())) },
                    onImportBackup = { importBackupLauncher.launch(com.example.hyperreader.ui.ConfigTransferFile.mimeTypes) },
                    onOpenChallenge = { url -> challengeLauncher.launch(com.example.hyperreader.auth.CfChallengeActivity.intent(this, url)) },
                )
            }
        }
    }

    /**
     * 通知的 PendingIntent 带 `SINGLE_TOP | CLEAR_TOP`，应用已在前台（包括停留在阅读器里）时
     * 走 onNewIntent 而不会再走 onCreate。缺少这行会导致热启动时点了通知没反应。
     */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRoute(intent)
    }

    /**
     * 消费 Intent 里的路由后立即清除 extras，
     * 避免旋转屏幕触发 onCreate 时重复跳转。
     */
    private fun handleRoute(source: android.content.Intent?) {
        val route = source?.getStringExtra(StudioViewModel.EXTRA_ROUTE) ?: return
        val jobId = source.getStringExtra(StudioViewModel.EXTRA_JOB_ID)
        source.removeExtra(StudioViewModel.EXTRA_ROUTE)
        source.removeExtra(StudioViewModel.EXTRA_JOB_ID)
        studioViewModel.route(route, jobId)
    }
}

@Composable
private fun StudioApp(
    viewModel: StudioViewModel,
    onLogin: () -> Unit,
    onImportEpub: () -> Unit,
    onImportFont: () -> Unit,
    onExportConfig: () -> Unit,
    onImportConfig: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    /** 打开 Cloudflare 验证窗口（由 Activity 侧的 launcher 实现）；仅设置里手动触发。 */
    onOpenChallenge: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 阅读首页的「继续阅读 / 最近在读」需要断点数据；与书架卡片取同一份 ViewModel 状态，不另存一份真相。
    val readingProgress by viewModel.readingProgress.collectAsStateWithLifecycle(initialValue = emptyMap())
    // 书签中心按书聚合的分组；随两个阅读器 Bridge 的写入实时更新。
    val bookmarkGroups by viewModel.bookmarkGroups.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    // 刷新率策略：自适应 / 60 / 90 / 120，实时应用到主窗口（阅读器 Activity 在各自 onCreate 应用）。
    val refreshRate by viewModel.refreshRate.collectAsStateWithLifecycle(
        initialValue = com.example.hyperreader.settings.RefreshRate.ADAPTIVE,
    )
    LaunchedEffect(refreshRate) {
        com.example.hyperreader.settings.RefreshRateController.apply(context, refreshRate)
    }
    // 外观层：悬浮底栏与毛玻璃都是用户可关的偏好，
    // 关闭时回退到原来的整条 NavigationBar / 不透明表面。
    val appTheme by viewModel.appTheme.collectAsStateWithLifecycle(initialValue = AppThemeSettings())
    val floatingBar = appTheme.floatingBottomBar && Build.VERSION.SDK_INT >= 33
    val chromeBackdrop = rememberChromeBackdrop(appTheme.glassBlur)
    val floatingInset = rememberFloatingBarInset()
    // 标题与返回动作都从 PageChrome 的两个纯函数读（0.19.0-alpha05）：
    // 顶栏标题、顶栏返回按钮、系统返回键三处共用同一份决策，不会各写一遍 `when`。
    val chromeTitle = state.chromeTitle()
    val chromeSubtitle = state.chromeSubtitle()
    val upTarget = state.upTarget()
    val scrollBehavior = MiuixScrollBehavior()
    // 根消息走 Snackbar（可滑走、自动消失），替代源站页的内联错误卡
    val snackbarHostState = remember { SnackbarHostState() }
    // 一级导航各页的滚动位置。状态必须挂在页面上层：`AnimatedContent` 切 tab 时
    // 旧页会离开组合，页内 `remember` 的 LazyListState 随之下线，回到该页就跳回顶部。
    // 键是 tab，页面自身只负责渲染、不持有位置。
    //
    // 注意 `LazyListState()` 与页内的 `rememberLazyListState()` 之间只差
    // `rememberSaveable`：这里不需要进程重建后的恢复（数据本身要先从 DataStore
    // 冷读回来），而要的是跨 tab 的同一实例，故直接构造。
    val tabListStates = remember { mutableMapOf<StudioTab, LazyListState>() }
    fun tabListState(tab: StudioTab): LazyListState =
        tabListStates.getOrPut(tab) { LazyListState() }
    // 探索页有三个子标签，行数差异很大；各自保留滚动位置，切换时不会把 A 标签的
    // 偏移带到 B 标签（旧实现共用一个 state，切 tab 后必须强制回顶）。
    val exploreListStates = remember { mutableMapOf<String, LazyListState>() }
    fun exploreListState(tabId: String): LazyListState =
        exploreListStates.getOrPut(tabId) { LazyListState() }

    // Cloudflare 拦截时自动弹验证窗口（用户亲手完成交互，通过后自动关闭并重试）
    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }
    // 系统返回键：任何覆盖页或设置二级页在栈上时先关它，而不是直接退出 App。
    // 之前只有设置二级页接了 BackHandler，全屏页按返回键会退出应用，而同一屏
    // 底部导航是隐藏的，用户没有其它退路（0.19.0-alpha05 修）。
    val onUp: () -> Unit = { viewModel.navigateUp(upTarget) }
    BackHandler(enabled = upTarget != UpTarget.NONE, onBack = onUp)
    LaunchedEffect(chromeTitle) {
        scrollBehavior.state.heightOffset = 0f
    }
    val showTabs = state.shellPage() == ShellPage.TABS
    CompositionLocalProvider(
        LocalFloatingBarInset provides (if (floatingBar && showTabs) floatingInset else 0.dp),
    ) {
    Scaffold(
        // 底栏槽位与系统导航区没有页面内容覆盖，必须铺主题底色；
        // 透明会露出窗口背景，深色主题下底部多出一条与页面不同的色带。
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            // 宽屏：顶栏文字与正文同宽居中，背景仍铺满整屏（避免两侧露底）。
            // 毛玻璃开启时顶栏本身透明，由 BlurredBar 在下面采样内容区 backdrop。
            BlurredBar(chromeBackdrop) {
                Box(
                    Modifier.fillMaxWidth().background(
                        if (chromeBackdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface,
                    ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    TopAppBar(
                        title = chromeTitle,
                        modifier = Modifier.widthIn(max = UiDimens.contentMaxWidth).fillMaxWidth(),
                        largeTitle = chromeTitle,
                        subtitle = chromeSubtitle,
                        scrollBehavior = scrollBehavior,
                        color = if (chromeBackdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface,
                        titlePadding = UiDimens.pagePadding,
                        navigationIconPadding = UiDimens.spaceXS,
                        actionIconPadding = UiDimens.spaceXS,
                        // 返回图标按钮取代页内「‹ 返回」文字按钮：位置固定在左槽、措辞统一，
                        // 与 LNR 和系统返回键指向同一个动作。
                        navigationIcon = {
                            if (upTarget != UpTarget.NONE) {
                                IconButton(onClick = onUp, modifier = Modifier.size(UiDimens.touchMin)) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                        contentDescription = "返回",
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                        // 阅读首页的「书签中心」从页内按钮移到顶栏右槽（0.19.0 UI 优化）：
                        // 页内那一行只有这一个按钮，却独占一整行高度；放进顶栏后与返回/搜索
                        // 等页面级动作位置一致，也不再随列表滚走。
                        actions = {
                            if (state.shellPage() == ShellPage.TABS && state.tab == StudioTab.READING) {
                                IconButton(onClick = viewModel::openBookmarkCenter, modifier = Modifier.size(UiDimens.touchMin)) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.lnr_outline_bookmark_24px),
                                        contentDescription = "书签中心",
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            // 探索页的站内搜索入口放在顶栏：页内不再画大标题与搜索按钮，
                            // 与「阅读」的书签入口同一位置，也不随榜单滚走。
                            if (state.shellPage() == ShellPage.TABS && state.tab == StudioTab.EXPLORE) {
                                IconButton(onClick = viewModel::openSearchPage, modifier = Modifier.size(UiDimens.touchMin)) {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(R.drawable.search_24px),
                                        contentDescription = "搜索",
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                    )
                }
            }
        },
        bottomBar = {
            // 全屏覆盖页（详情 / 导出记录 / 搜索 / 书签中心 / 导出向导）不显示底部导航。
            // 判据与页面层级共用 `shellPage()`，避免又多一处手写条件而漂移。
            // 悬浮胶囊开启时不再占用 Scaffold 底栏槽位，改由内容区上方的玻璃胶囊承担。
            if (!floatingBar && state.shellPage() == ShellPage.TABS) {
                // 关闭悬浮底栏时回退到 KernelSU 参考实现的整条 NavigationBar：
                // 全宽、贴底、默认分隔线，不再套一层圆角阴影 Surface。
                BlurredBar(chromeBackdrop) {
                    NavigationBar(
                        color = if (chromeBackdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface,
                        showDivider = true,
                    ) {
                        // 0.19.0 起四项，对齐 LNR `MainDestination`（阅读/书架/探索/设置，顺序一致）。
                        // 图标取 LNR 同款 Material 图标；MiuiX 图标集没有 Book/Bookshelf/Explore，
                        // 硬套 Recent/Search 会让四个 tab 语义混淆。
                        // AGENTS §4.6.1 第 1 条仍成立：导出继续留在书籍菜单，不占一级导航。
                        val navColors = NavigationBarDefaults.navigationBarItemColors(
                            unselectedContentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                            selectedContentColor = MiuixTheme.colorScheme.primary,
                        )
                        NavigationBarItem(selected = state.tab == StudioTab.READING, onClick = { viewModel.setTab(StudioTab.READING) }, icon = ImageVector.vectorResource(R.drawable.outline_book_24px), label = "阅读", colors = navColors)
                        NavigationBarItem(selected = state.tab == StudioTab.BOOKSHELF, onClick = { viewModel.setTab(StudioTab.BOOKSHELF) }, icon = ImageVector.vectorResource(R.drawable.lnr_menu_book_24px), label = "书架", colors = navColors)
                        NavigationBarItem(selected = state.tab == StudioTab.EXPLORE, onClick = { viewModel.setTab(StudioTab.EXPLORE) }, icon = ImageVector.vectorResource(R.drawable.outline_explore_24px), label = "探索", colors = navColors)
                        NavigationBarItem(selected = state.tab == StudioTab.SETTINGS, onClick = { viewModel.setTab(StudioTab.SETTINGS) }, icon = ImageVector.vectorResource(R.drawable.outline_settings_24px), label = "设置", colors = navColors)
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                state = snackbarHostState,
                modifier = Modifier.padding(bottom = if (floatingBar && showTabs) floatingInset else 0.dp),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
        StudioBackdrop(
            modifier = if (chromeBackdrop != null) Modifier.layerBackdrop(chromeBackdrop) else Modifier,
        ) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = UiDimens.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = UiDimens.pagePadding),
            ) {
                // 全屏覆盖页统一转场（0.18.0）：探索详情 / 导出记录 / 搜索 / 导出向导 / tab 内容
                // 五类全屏页互斥，用同一个 AnimatedContent 承载；时长由 Motion 按系统「移除动画」缩放。
                // 只做淡入淡出：位移与 backdrop 采样内容同时动画会让整页在转场中反复重绘，实测掉帧。
                val motionFast = Motion.duration(UiDimens.MOTION_FAST)
                val motionBase = Motion.duration(UiDimens.MOTION_MEDIUM)
                val overlayKey = when (state.shellPage()) {
                    ShellPage.AUTHOR -> "author"
                    ShellPage.DETAIL -> "detail"
                    ShellPage.EXPANDED -> "expanded"
                    ShellPage.HISTORY -> "history"
                    ShellPage.SEARCH -> "search"
                    ShellPage.BOOKMARKS -> "bookmarks"
                    ShellPage.EXPORT -> "export"
                    ShellPage.TABS -> "tabs"
                }
                AnimatedContent(
                    targetState = overlayKey,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        fadeIn(tween(motionBase, easing = DecelerateEasing()))
                            .togetherWith(fadeOut(tween(motionFast, easing = DecelerateEasing())))
                    },
                    label = "overlayTransition",
                ) { overlay ->
                    when (overlay) {
                        "author" -> AuthorWorksScreen(state = state, viewModel = viewModel)
                        "detail" -> ExploreDetailScreen(
                    seed = state.exploreDetailSeed,
                    detail = state.exploreDetail,
                    loading = state.exploreDetailLoading,
                    error = state.exploreDetailError,
                    // 加入/阅读态由宿主实时算：加书架成功后按钮立即变「已在书架」，
                    // 有进度时悬浮按钮显示「继续阅读」。
                    onShelf = state.bookshelf.any { it.bookId == (state.exploreDetailId ?: state.exploreDetailSeed?.id.orEmpty()) },
                    hasReadingProgress = readingProgress.containsKey(state.exploreDetailId ?: state.exploreDetailSeed?.id.orEmpty()),
                    // 返回由顶栏图标 + 系统返回键给（PageChrome），页面不再自带返回按钮；
                    // 这个回调保留只为让详情页仍可独立复用。
                    onBack = viewModel::closeExploreDetail,
                    onRetry = viewModel::retryExploreDetail,
                    onAddToShelf = viewModel::addExploreDetailToShelf,
                    onExport = viewModel::exportExploreDetail,
                    onReadOnline = {
                        // 用 ?.let 而非 `?: return@ExploreDetailScreen`：后者依赖非内联 lambda
                        // 的函数名标签推断，在部分编译器/增量场景下会解析失败。
                        state.exploreDetail?.book?.let { book ->
                            context.startActivity(
                                onlineReaderIntent(
                                    context = context,
                                    bookId = book.id.orEmpty(),
                                    title = book.title,
                                    author = book.author,
                                )
                            )
                        }
                    },
                    // 目录里点某一章：直接以该章为起始章在线读（0.18.0）
                    onReadChapter = { chapter ->
                        val book = state.exploreDetail?.book
                        context.startActivity(
                            onlineReaderIntent(
                                context = context,
                                bookId = book?.id?.orEmpty().orEmpty().ifBlank { chapter.id.filter(Char::isDigit) },
                                title = book?.title.orEmpty(),
                                author = book?.author.orEmpty(),
                                startChapterId = chapter.id,
                            )
                        )
                    },
                    // 详情接口失败时 exploreDetail 为 null，但 seed 里仍有书籍 ID
                    onSameAuthor = {
                        (state.exploreDetail?.book?.id ?: state.exploreDetailId ?: state.exploreDetailSeed?.id)
                            ?.let(viewModel::expandAuthor)
                    },
                    supportsWenku8Extras = !com.example.hyperreader.core.BilinovelIds.isBilinovel(
                        state.exploreDetail?.book?.id ?: state.exploreDetailSeed?.id.orEmpty(),
                    ),
                    onTagClick = viewModel::openExploreTag,
                )
                    "expanded" -> ExploreExpandedScreen(state = state, viewModel = viewModel)
                    "history" -> JobHistoryScreen(state, viewModel)
                    "search" -> SearchScreen(state = state, viewModel = viewModel, onClose = null)
                    "bookmarks" -> BookmarkCenterScreen(
                        groups = bookmarkGroups,
                        bookshelf = state.bookshelf,
                        onOpenBookmark = { group, bookmark ->
                            // 本地 EPUB：URI 只存在书架条目上，书不在架上就跳不了（界面已禁用）。
                            // 在线书：页进度与页轴配对（AGENTS §4.8），因此只交给在线阅读器续读，
                            // 不在这里伪造「跳到第 N 页」。
                            if (group.isLocal) {
                                val entry = state.bookshelf.firstOrNull { it.bookId == group.hostBookId }
                                val uri = entry?.localUri
                                if (uri != null) {
                                    context.startActivity(
                                        XyReaderActivity.intent(context, uri, group.hostBookId, group.displayTitle)
                                    )
                                }
                            } else if (group.hostBookId.isNotBlank()) {
                                context.startActivity(
                                    onlineReaderIntent(
                                        context = context,
                                        bookId = group.hostBookId,
                                        title = group.displayTitle,
                                        author = state.bookshelf
                                            .firstOrNull { it.bookId == group.hostBookId }?.author.orEmpty(),
                                        bookshelfId = state.bookshelf
                                            .firstOrNull { it.bookId == group.hostBookId }?.id
                                            ?: if (com.example.hyperreader.core.BilinovelIds.isBilinovel(group.hostBookId)) {
                                                "bilinovel:${group.hostBookId}"
                                            } else {
                                                "wenku8:${group.hostBookId}"
                                            },
                                    ),
                                )
                            }
                        },
                        onRemoveBookmark = viewModel::removeBookmark,
                        onEditNote = viewModel::setBookmarkNote,
                        onClearBook = viewModel::clearBookBookmarks,
                        onBack = viewModel::closeBookmarkCenter,
                    )
                    "export" -> ExportWizardScreen(state, viewModel)
                    else -> {
                        val pageKey = state.tab.name.lowercase()
                        AnimatedContent(
                            targetState = pageKey,
                            transitionSpec = {
                                fadeIn(tween(motionBase, easing = DecelerateEasing()))
                                    .togetherWith(fadeOut(tween(motionFast, easing = DecelerateEasing())))
                            },
                            label = "pageTransition",
                        ) { tabKey ->
                            when {
                tabKey == "reading" -> ReadingHomeScreen(
                    bookshelf = state.bookshelf,
                    progress = readingProgress,
                    bookshelfLoaded = state.bookshelfLoaded,
                    listState = tabListState(StudioTab.READING),
                    onOpenLocal = { entry ->
                        entry.localUri?.let { uri ->
                            context.startActivity(XyReaderActivity.intent(context, uri, entry.bookId, entry.title))
                        }
                    },
                    // 与书架卡片「点书即读」同一通路（AGENTS §4.6.1 第 2 条）
                    onOpenRemote = { entry ->
                        viewModel.markShelfRead(entry.id)
                        context.startActivity(
                            onlineReaderIntent(
                                context = context,
                                bookId = entry.bookId,
                                title = entry.title,
                                author = entry.author,
                                bookshelfId = entry.id,
                            ),
                        )
                    },
                    onOpenBookshelf = { viewModel.setTab(StudioTab.BOOKSHELF) },
                    onOpenExplore = { viewModel.setTab(StudioTab.EXPLORE) },
                )
                tabKey == "bookshelf" -> BookshelfScreen(
                    state = state,
                    viewModel = viewModel,
                    onImportEpub = onImportEpub,
                    listState = tabListState(StudioTab.BOOKSHELF),
                    onOpenExplore = { viewModel.setTab(StudioTab.EXPLORE) },
                    onOpenLocal = { entry ->
                        entry.localUri?.let { uri ->
                            context.startActivity(XyReaderActivity.intent(context, uri, entry.bookId, entry.title))
                        }
                    },
                    // 0.17.0：远程书点一下直接进阅读器，详情/导出改走卡片菜单
                    onOpenRemote = { entry ->
                        viewModel.markShelfRead(entry.id)
                        context.startActivity(
                            onlineReaderIntent(
                                context = context,
                                bookId = entry.bookId,
                                title = entry.title,
                                author = entry.author,
                                bookshelfId = entry.id,
                            ),
                        )
                    },
                    onOpenDetail = { entry -> viewModel.openShelfBookDetail(entry) },
                )
                tabKey == "explore" -> ExploreScreen(
                    state = state,
                    viewModel = viewModel,
                    listState = exploreListState(state.selectedExploreTabId),
                )
                tabKey == "settings" -> SettingsScreen(
                    viewModel = viewModel,
                    onLogin = onLogin,
                    onImportEpub = onImportEpub,
                    onImportFont = onImportFont,
                    onExportConfig = onExportConfig,
                    onImportConfig = onImportConfig,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onOpenChallenge = onOpenChallenge,
                )
                    }
                }
            }
            }
            }
            }
        }
            if (floatingBar) {
                GlassNavigationBar(
                    items = listOf(
                        GlassNavigationItem(icon = ImageVector.vectorResource(R.drawable.outline_book_24px), label = "阅读"),
                        GlassNavigationItem(icon = ImageVector.vectorResource(R.drawable.lnr_menu_book_24px), label = "书架"),
                        GlassNavigationItem(icon = ImageVector.vectorResource(R.drawable.outline_explore_24px), label = "探索"),
                        GlassNavigationItem(icon = ImageVector.vectorResource(R.drawable.outline_settings_24px), label = "设置"),
                    ),
                    selectedIndex = state.tab.ordinal,
                    onSelect = { viewModel.setTab(StudioTab.entries[it]) },
                    backdrop = if (appTheme.glassBlur) chromeBackdrop else null,
                    visible = showTabs,
                    height = UiDimens.navHeight,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = UiDimens.pagePadding)
                        .widthIn(max = UiDimens.floatingNavMaxWidth)
                        .fillMaxWidth(),
                )
            }
        }
    }
}
}

/**
 * 导出向导（0.17.0 起为二级页覆盖层，从书架卡片菜单或探索详情发起）。
 *
 * 四步：解析目录（[ExportStep.RESOLVING]）→ 选章节 → 打包设置 → 进度。
 * 章节/打包/进度三屏沿用既有实现，这里只新增解析态并在关闭时回退到发起页面。
 */
@Composable
private fun ExportWizardScreen(state: StudioUiState, viewModel: StudioViewModel) {
    Column(Modifier.fillMaxSize()) {
        // 面包屑属于向导自身：放在 ExportWizardScreen 内，切步骤时不会随宿主转场重挂载。
        val steps = listOf(
            ExportStep.RESOLVING to "目录",
            ExportStep.CHAPTERS to "章节",
            ExportStep.PACKAGING to "打包",
            ExportStep.PROGRESS to "进度",
        )
        BreadcrumbBar(
            items = steps.map { BreadcrumbItem(path = it.first.name, text = it.second) },
            onItemClick = { },
            highlightIndex = steps.indexOfFirst { it.first == state.exportStep }.coerceAtLeast(0),
            enabled = false,
            modifier = Modifier.fillMaxWidth().padding(vertical = UiDimens.spaceXS),
        )
        Box(Modifier.weight(1f)) {
            when (state.exportStep) {
                ExportStep.RESOLVING -> ResolvingScreen(state, viewModel)
                ExportStep.CHAPTERS -> ChaptersScreen(state, viewModel)
                ExportStep.PACKAGING -> ExportScreen(state, viewModel)
                ExportStep.PROGRESS -> ProgressScreen(state, viewModel)
                null -> Unit
            }
        }
    }
}

/** 解析目录：带加载指示、失败原因与重试；任何时刻都能关闭向导回到书架。 */
@Composable
private fun ResolvingScreen(state: StudioUiState, viewModel: StudioViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        // 关闭由顶栏返回图标 + 系统返回键给（PageChrome → CLOSE_EXPORT）。
        // 页名由顶栏给，这里只留加载/错误状态，不画大标题。
        state.detailError?.let { error ->
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(UiDimens.spaceM)) {
                Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                    Text("目录读取失败", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)
                    Text(error, fontSize = UiDimens.body, color = secondaryTextColor())
                    Button(
                        onClick = viewModel::retryResolve,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (state.busy) "正在重试…" else "重试") }
                }
            }
        }
        if (state.detailError == null) {
            LoadingBlock("正在获取章节列表，请稍候。")
        }
    }
}

/**
 * 导出记录（0.17.0 起独立成页，入口在设置 → 概览与通知栏路由）。
 *
 * 内容直接复用既有的 [HistoryScreen]（进度 / 取消 / 警告 / 保存 / 分享），这里只补返回按钮。
 */
@Composable
private fun JobHistoryScreen(state: StudioUiState, viewModel: StudioViewModel) {
    Column(
        Modifier.fillMaxSize().padding(top = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        // 返回由顶栏图标 + 系统返回键给（PageChrome → CLOSE_HISTORY，0.19.0-alpha05）。
        HistoryScreen(state.jobs, viewModel)
    }
}

@Composable
private fun ChaptersScreen(state: StudioUiState, viewModel: StudioViewModel) {
    val book = state.book ?: return
    val index = state.index ?: return
    val visible = remember(state.search, index) {
        index.chapters.filter { state.search.isBlank() || it.title.contains(state.search, true) || it.volume.contains(state.search, true) }
    }
    val filtering = state.search.isNotBlank()
    // 筛选时「全选/清空」只作用于筛出来的章节：先按卷过滤再全选，是这个入口的主要用法。
    val visibleIds = remember(visible) { visible.map { it.id } }
    Column(Modifier.fillMaxSize()) {
        BookHeader(book.title, book.author, book.category, index.chapters.size, state.selectedIds.size)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = UiDimens.spaceS),
            horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = state.search,
                onValueChange = viewModel::setSearch,
                label = "搜索章节标题或卷名",
                useLabelAsPlaceholder = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "全选",
                onClick = { if (filtering) viewModel.selectChapters(visibleIds) else viewModel.selectAll() },
            )
            TextButton(
                text = "清空",
                onClick = { if (filtering) viewModel.deselectChapters(visibleIds) else viewModel.clearSelection() },
            )
        }
        Text(
            "已选择 ${state.selectedIds.size} / ${index.chapters.size} 章" +
                if (filtering) " · 筛选出 ${visible.size} 章" else "",
            modifier = Modifier.padding(bottom = UiDimens.spaceS),
            color = MiuixTheme.colorScheme.primary,
            fontSize = UiDimens.caption,
        )
        if (filtering && visible.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = "没有匹配的章节",
                    description = "试试卷名或章节名的其他关键词，或清空搜索框。",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = UiDimens.spaceL),
                verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
            ) {
                items(visible, key = { it.id }) { chapter -> ChapterRow(chapter, chapter.id in state.selectedIds) { viewModel.toggleChapter(chapter.id) } }
            }
        }
        Button(onClick = viewModel::toExport, enabled = state.selectedIds.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("继续导出设置") }
    }
}

@Composable
private fun ExportScreen(state: StudioUiState, viewModel: StudioViewModel) {
    val book = state.book ?: return
    val selected = state.index?.chapters?.count { it.id in state.selectedIds } ?: 0
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        BookHeader(book.title, book.author, book.category, selected, selected)
        Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(UiDimens.spaceM)) {
            Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                Text("导出摘要", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)
                Text("章节：$selected", fontSize = UiDimens.bodyStrong)
                Text("格式：EPUB 3 + NCX", fontSize = UiDimens.bodyStrong)
                Text("保存位置：Download/EPUB", fontSize = UiDimens.bodyStrong)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("包含书籍封面", fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold)
                        Text("封面下载失败不会阻止正文导出", fontSize = UiDimens.captionSmall, color = secondaryTextColor())
                    }
                    Switch(checked = state.includeCover, onCheckedChange = viewModel::setCover)
                }
            }
        }
        Button(onClick = viewModel::startExport, enabled = !state.busy && selected > 0, modifier = Modifier.fillMaxWidth()) { Text(if (state.busy) "正在准备…" else "开始生成 EPUB") }
    }
}

@Composable
private fun ProgressScreen(state: StudioUiState, viewModel: StudioViewModel) {
    val job = state.jobs.firstOrNull { it.id == state.activeJobId } ?: state.jobs.firstOrNull { it.status == JobStatus.running }
    if (job == null) {
        Column(
            Modifier.fillMaxSize().padding(top = UiDimens.spaceL),
            verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
        ) {
            Text("任务状态已更新。", color = secondaryTextColor())
            TextButton(text = "查看导出记录", onClick = { viewModel.closeExport(); viewModel.setShowJobHistory(true) })
        }
        return
    }
    ProgressContent(job, viewModel)
}

@Composable
private fun ProgressContent(job: ExportJob, viewModel: StudioViewModel) {
    var showWarnings by remember { mutableStateOf(false) }
    val progress = job.progress.percent / 100f
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(UiDimens.spaceM)) {
            Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                Text(job.book.title, fontSize = UiDimens.title, fontWeight = FontWeight.Bold)
                Text(job.progress.message, color = secondaryTextColor())
                LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                    Text(phaseLabel(job.progress.phase), fontSize = UiDimens.caption, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
                    if (job.progress.etaSeconds >= 0) {
                        Text("剩余约 ${formatEta(job.progress.etaSeconds)}", fontSize = UiDimens.caption, color = tertiaryTextColor())
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${job.progress.percent}%", fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
                    Text("章节 ${job.progress.completed}/${job.progress.total}", fontSize = UiDimens.caption)
                }
                Text(
                    if (job.progress.imageTotal > 0) "插图 ${job.progress.imageCompleted}/${job.progress.imageTotal} 张" else "插图 ${job.progress.imageCompleted} 张",
                    fontSize = UiDimens.caption,
                )
                if (job.progress.cacheHits > 0) {
                    Text("缓存命中 ${job.progress.cacheHits} 项（0 请求）", fontSize = UiDimens.caption, color = MiuixTheme.colorScheme.primary)
                }
                if (job.progress.currentTitle.isNotBlank()) Text("当前：${job.progress.currentTitle}", fontSize = UiDimens.caption, maxLines = 2)
            }
        }
        if (job.warnings.isNotEmpty()) TextButton(text = "查看 ${job.warnings.size} 条警告", onClick = { showWarnings = true }, modifier = Modifier.fillMaxWidth())
        when (job.status) {
            JobStatus.queued, JobStatus.running -> Button(onClick = { viewModel.cancel(job.id) }, modifier = Modifier.fillMaxWidth()) { Text("取消任务") }
            JobStatus.completed -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceM)) {
                    Button(onClick = { viewModel.save(job.id) }, modifier = Modifier.weight(1f)) { Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Download), contentDescription = "保存") }
                    Button(onClick = { viewModel.share(job.id) }, modifier = Modifier.weight(1f)) { Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Share), contentDescription = "分享") }
                }
                Text("已保存到 Download/EPUB，可随时再次保存。", color = secondaryTextColor(), fontSize = UiDimens.caption)
            }
            JobStatus.failed -> MessageCard(job.error?.message ?: "任务失败")
            JobStatus.canceled -> MessageCard("任务已取消。")
        }
    }
    OverlayDialog(show = showWarnings, title = "导出警告", summary = "以下项目被跳过，但 EPUB 仍会继续生成。", onDismissRequest = { showWarnings = false }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
            LazyColumn(Modifier.height(UiDimens.warningListMaxHeight), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                items(job.warnings) { warning -> Text("• $warning", fontSize = UiDimens.body) }
            }
            Button(onClick = { showWarnings = false }, modifier = Modifier.fillMaxWidth()) { Text("知道了") }
        }
    }
}

@Composable
private fun HistoryScreen(jobs: List<ExportJob>, viewModel: StudioViewModel) {
    val context = LocalContext.current
    if (jobs.isEmpty()) {
        EmptyState(
            title = "还没有导出任务",
            description = "从书架卡片菜单「导出 EPUB」发起，任务进度会同步到这里。",
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = UiDimens.spaceL),
        verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),
    ) {
        items(jobs, key = { it.id }) { job ->
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(UiDimens.spaceM)) {
                Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
                    Text(job.book.title, fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(statusText(job), color = MiuixTheme.colorScheme.primary, fontSize = UiDimens.caption)
                    Text("${job.chapterCount} 章 · ${job.progress.percent}% · ${job.createdAt.take(10)}", fontSize = UiDimens.captionSmall, color = secondaryTextColor())
                    if (job.status == JobStatus.completed) {
                        Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                            TextButton(text = "保存", onClick = { viewModel.save(job.id) })
                            TextButton(text = "分享", onClick = { viewModel.share(job.id) })
                            job.output?.let { output ->
                                TextButton(text = "阅读", onClick = { context.startActivity(XyReaderActivity.intent(context, output.uri, job.id, job.book.title)) })
                            }
                        }
                    }
                    if (job.warnings.isNotEmpty()) {
                        job.warnings.take(3).forEach { warning ->
                            Text(warning, fontSize = UiDimens.captionSmall, color = MiuixTheme.colorScheme.error)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(UiDimens.spaceS)) {
                        if (job.status.isOngoing()) {
                            TextButton(text = "取消", onClick = { viewModel.cancelJob(job.id) })
                        } else {
                            TextButton(text = "删除", onClick = { viewModel.deleteJob(job.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookHeader(title: String, author: String, category: String, total: Int, selected: Int) {
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(UiDimens.spaceM)) {
        Column(verticalArrangement = Arrangement.spacedBy(UiDimens.spaceXS)) {
            Text(category, color = MiuixTheme.colorScheme.primary, fontSize = UiDimens.captionSmall, fontWeight = FontWeight.Bold)
            Text(title, fontSize = UiDimens.title, fontWeight = FontWeight.Bold, maxLines = 2)
            Text("$author · $total 章 · 已选 $selected", color = secondaryTextColor(), fontSize = UiDimens.caption)
        }
    }
}

@Composable
private fun ChapterRow(chapter: Chapter, selected: Boolean, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(horizontal = UiDimens.spaceS, vertical = UiDimens.spaceXXS), onClick = onToggle) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // MiuiX 0.9.4 起 Checkbox 改用 Material 风格的 ToggleableState + onClick
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = onToggle,
            )
            Column(Modifier.weight(1f).padding(vertical = UiDimens.spaceXS)) {
                Text(chapter.title, maxLines = 2, fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold)
                Text(chapter.volume + if (chapter.isIllustration) " · 插图章节" else "", color = secondaryTextColor(), fontSize = UiDimens.captionSmall)
            }
        }
    }
}

@Composable
internal fun MessageCard(message: String) {
    // 对齐 KernelSU 的警告卡：用错误色淡底承载整块提示，而不是只在白底上把文字染红。
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = UiDimens.panelCorner,
        insideMargin = PaddingValues(UiDimens.spaceM),
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.error.copy(alpha = 0.12f),
            contentColor = MiuixTheme.colorScheme.error,
        ),
    ) {
        Text(message, fontSize = UiDimens.body)
    }
}

private fun statusText(job: ExportJob): String = when (job.status) {
    JobStatus.queued -> "排队中"
    JobStatus.running -> job.progress.message
    JobStatus.completed -> "已完成"
    JobStatus.failed -> job.error?.message ?: "失败"
    JobStatus.canceled -> "已取消"
}

