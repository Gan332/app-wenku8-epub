package com.example.hyperreader.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 全局尺寸与字号令牌（0.18.0 起）。
 *
 * 之前这些值散在各处硬编码：行高 `48.dp` 在五个文件各写一遍，字号出现 11–25sp 共 15 种，
 * 间距从 2dp 到 24dp 混用 12 种。控件大小因此无法统一调整，动效时长也难以对齐。
 *
 * 使用约定（AGENTS §4.4）：
 * - 控件最小高度、页面边距、字号一律用这里的令牌，不再写裸 `dp` / `sp`；
 * - 装饰性小值（进度圈直径 22.dp、圆角 8.dp 等）与令牌无关的数值允许直接写。
 */
object UiDimens {
    // —— 触控与行高 ——
    /** 最小触摸目标（AGENTS §4.4：按钮不小于 48dp）。 */
    val touchMin: Dp = 48.dp

    /** 紧凑信息行的最小高度（详情页字段卡、设置摘要行）。 */
    val rowMin: Dp = 48.dp

    /** 浮层描边厚度。 */
    val hairline: Dp = 1.dp

    // —— 间距六档（只允许用这六档表达元素间距）——
    // 0.18.1 起整体放宽一档：原先 4/8/12 在高密度屏上偏紧，控件之间挤在一起。
    val spaceXXS: Dp = 2.dp
    val spaceXS: Dp = 6.dp
    val spaceS: Dp = 10.dp
    val spaceM: Dp = 14.dp
    val spaceL: Dp = 18.dp
    val spaceXL: Dp = 26.dp

    // —— 页面结构 ——
    /** 页面左右内边距（KernelSU 参考实现为 12dp）。 */
    val pagePadding: Dp = 12.dp

    /** 宽屏内容最大宽度：平板/横屏下避免正文被拉成整行。 */
    val contentMaxWidth: Dp = 840.dp

    /** 设置页宽屏分栏断点；达到后分类侧栏常驻（AGENTS §4.12）。 */
    val wideBreakpoint: Dp = 600.dp

    /** 设置页宽屏左侧分类 rail 宽度。 */
    val railWidth: Dp = 112.dp

    /** 悬浮胶囊底栏高度（KernelSU 风格，对齐参考实现 56dp）。 */
    val navHeight: Dp = 56.dp

    /** 悬浮胶囊最大宽度；四项目在手机上约占屏宽 80%。 */
    val floatingNavMaxWidth: Dp = 320.dp

    /** 悬浮胶囊底栏与屏幕底边（含系统导航条）的最小间距。 */
    val floatingNavBottomGap: Dp = 12.dp

    /** 强调色取色器高度（Miuix ColorPicker 需要显式高度）。 */
    val colorPickerHeight: Dp = 180.dp

    /** 主题设置页预览卡尺寸（KernelSU 参考实现约屏幕宽 40%）。 */
    val themePreviewWidth: Dp = 240.dp
    val themePreviewHeight: Dp = 220.dp

    /** 导出警告列表最大高度（OverlayDialog 内必须限高）。 */
    val warningListMaxHeight: Dp = 260.dp

    /** 搜索结果卡封面缩略图（3:4）。 */
    val searchCoverWidth: Dp = 56.dp
    val searchCoverHeight: Dp = 76.dp

    /** Card 内边距（MiuiX `insideMargin`）。 */
    val cardInset: Dp = 14.dp

    /** 列表项之间的间距。 */
    val listGap: Dp = spaceS

    /** 详情页封面宽度。 */
    val coverWidth: Dp = 160.dp

    /** 阅读首页「继续阅读」主视觉封面宽度。 */
    val heroCoverWidth: Dp = 88.dp

    /** 书架列表封面宽度。 */
    val shelfCoverWidth: Dp = 74.dp

    /** 书架列表封面高度。 */
    val shelfCoverHeight: Dp = 104.dp

    /** 书架卡片最小高度。 */
    val shelfCardMinHeight: Dp = 128.dp

    /** 探索页横排书卡总宽。 */
    val exploreCardWidth: Dp = 108.dp

    /** 探索页横排封面宽度。 */
    val exploreCoverWidth: Dp = 104.dp

    /** 探索页横排封面高度。 */
    val exploreCoverHeight: Dp = 144.dp

    /** 阅读首页「最近阅读」横向卡片宽度。 */
    val recentCardWidth: Dp = 104.dp

    // —— 跨页复用的装饰值 ——
    // 封面圆角此前在书架、探索列表、探索大图三处各写一遍 8dp；
    // 加载指示器此前有 16 / 22 / 24dp 三种尺寸，同一屏里粗细不一。
    val cardCorner: Dp = 10.dp

    /** 主视觉 / 空态面板圆角（与普通浮层一致，对齐 KernelSU 的单层卡片观感）。 */
    val heroCorner: Dp = 16.dp

    /** 一般浮层面板圆角（对齐 Miuix Card 默认 16dp 的 squircle 观感）。 */
    val panelCorner: Dp = 16.dp

    val indicator: Dp = 24.dp

    /** 线性进度条厚度（阅读统计按书籍时长共用）。 */
    val progressThickness: Dp = 8.dp

    /** 取色圆点（强调色、背景色板）。 */
    val swatch: Dp = 36.dp

    // —— 字号七档 ——
    /** 页面大标题。 */
    val display = 25.sp

    /** 页面/弹层标题。 */
    val title = 20.sp

    /** 区块标题。 */
    val section = 16.sp

    /** 正文强调（数值、书名）。 */
    val bodyStrong = 15.sp

    /** 正文。 */
    val body = 14.sp

    /** 次要说明。 */
    val caption = 13.sp

    /** 弱化说明。 */
    val captionSmall = 12.sp

    /** 徽标（角标、置顶标签）——七档之外的极小字号，仅角标使用。 */
    val badge = 10.sp

    // —— 动效时长（毫秒，参考系统 150/200/300ms 节奏）——
    const val MOTION_FAST = 150
    const val MOTION_MEDIUM = 220
    const val MOTION_SLOW = 320

    /** 列表交错入场的单项延迟步长（毫秒），乘以索引得到该项延迟。 */
    const val STAGGER_STEP = 28
}
/**
 * LNR 主界面排版规格（0.19.0 起对齐 LightNovelReader）。
 *
 * 这些值来自 LNR 上游源码的**字面数字**，不是目测近似：
 * - 书架卡 146dp / 94×144dp 封面 / 12dp 卡圆角 / 4dp 卡内边距 → `BookCardContent`
 * - 文字栏左内边距 12dp、作者与元信息间距 8dp / 6dp → `BookCardContent`
 * - 设置分组 16dp 圆角、16dp 外边距、16dp 下间距、2dp 项间距、24dp 分组标题边距
 *   → `SettingsScreen.SettingsCategory`
 * - 探索横排书卡 98×138dp 封面 / 封面左右各 4dp / 卡间距 4dp / 行下留白 12dp
 *   → `ExploreHomeScreen.ExploreBookCard` 与 `ExploreRowSection`
 * - 顶栏标题 `typography.displayLarge` → 本项目 [display]，页内标题区 64dp
 *
 * 单一来源：屏幕上的尺寸一律从这里取（AGENTS §4.4）。改这里等于改全应用排版。
 *
 * 只放**当前真的在用**的规格：上游有而本工程无法复刻的形状不要留在这里
 * （例如 LNR 的标签下划线指示器，MiuiX `TabRow` 没有对应插槽），
 * 留着会让人误以为界面已经对齐。
 */
object LnrDimens {
    // —— 书籍卡片（`BookCardContent`）——

    /** 卡片总高。 */
    val cardHeight = 146.dp

    /** 卡片内边距（四边）。 */
    val cardPadding = 4.dp

    /** 卡片圆角。 */
    val cardCorner = 12.dp

    /** 封面圆角。 */
    val coverCorner = 8.dp

    /** 封面宽。 */
    val coverWidth = 94.dp

    /** 封面高。 */
    val coverHeight = 144.dp

    /** 文字栏左内边距（封面与正文之间）。 */
    val textGutter = 12.dp

    /** 作者行元素间距。 */
    val authorGap = 8.dp

    /** 元信息行（图标 + 文字）间距。 */
    val metaGap = 6.dp

    /** 元信息图标底板圆角（`TagChip`）。 */
    val metaChipCorner = 4.dp

    /** 元信息图标底板内边距。 */
    val metaChipPadding = 4.dp

    /** 元信息图标尺寸。 */
    val metaChipIcon = 15.dp

    /** 元信息图标底板图标缩放后视觉尺寸（`TagChip` 内 Icon 无固定尺寸时的占位）。 */
    val metaChipIconBox = 22.dp

    // —— 顶栏（`MediumTopAppBar` / `TopAppBar`）——

    /**
     * 顶栏标题栏高度。
     *
     * LNR 用 Material 的 `MediumTopAppBar`（默认 112dp：64dp 内容区 + 标题下留白）。
     * 本项目用 MiuiX `TopAppBar`，高度由组件内部决定，不便逐像素对齐；
     * 这里声明的是**页面自己画的标题区**（书架 / 探索的页内大标题）应占的高度。
     */
    val topBarContentHeight = 64.dp

    /** 顶栏导航图标 / 操作图标按钮的占位方块边长（LNR `Box(Modifier.size(48.dp))`）。 */
    val topBarIconSlot = 48.dp

    // —— 设置页（`SettingsScreen.SettingsCategory`）——

    /** 设置分组卡的圆角。 */
    val settingsGroupCorner = 16.dp

    /** 设置分组卡左右外边距。 */
    val settingsGroupMargin = 16.dp

    /** 设置分组卡下外边距。 */
    val settingsGroupBottom = 16.dp

    /** 设置分组内条目间距。 */
    val settingsItemGap = 2.dp

    /** 设置分组标题（`SectionHeader`）左右外边距。 */
    val settingsHeaderMarginH = 24.dp

    /** 设置分组标题上下外边距。 */
    val settingsHeaderMarginV = 10.dp

    // —— 探索页（`ExploreHomeScreen.ExploreRowSection` / `ExploreBookCard`）——
    // 注意：上游的标签下划线指示器（`TabRowDefaults.SecondaryIndicator`，4dp 高、
    // 顶角 3dp）**不在**这里——MiuiX 0.9.4 的 `TabRow` 只有「选中项胶囊高亮」，
    // 没有指示器插槽（见其参数表），本工程界面统一 MiuiX，不复刻那个形状。

    /**
     * 书卡标题预留高度的换算基数。
     *
     * LNR 写 `with(density) { (16.sp * 2.2f).toDp() }`：标题固定占两行，同一行里
     * 各卡片的作者行才会对齐。这里只保留系数，由调用方乘以基准字号（16sp）。
     */
    const val exploreTitleHeightFactor = 2.2f

    /** 横排书卡封面宽（LNR `Cover(width = 98.dp, …)`）。 */
    val exploreCoverWidth = 98.dp

    /** 横排书卡封面高。 */
    val exploreCoverHeight = 138.dp

    /** 封面在卡片内的左右留白（LNR 4dp；卡片因此比封面宽，可点区域更大）。 */
    val exploreCoverInset = 4.dp

    /** 横排书卡之间的间距（LNR `spacedBy(4.dp)`）。 */
    val exploreCardGap = 4.dp

    /** 书行与下方分割线之间的距离（LNR `padding(bottom = 12.dp)`）。 */
    val exploreRowBottomPadding = 12.dp

    // —— 书籍详情（LNR BookDetailScreen / BookCardBlock / QuickOperationsBlock）——

    /** 详情页主视觉封面宽（LNR Cover 122x178）。 */
    val detailCoverWidth = 122.dp

    /** 详情页主视觉封面高。 */
    val detailCoverHeight = 178.dp

    /** 主视觉封面与文字栏之间的间距（LNR BookCardBlock 的 16dp）。 */
    val detailHeroGap = 16.dp

    /** 主视觉块上下内边距（LNR BookCardBlock 纵向 20dp）。 */
    val detailHeroVerticalPadding = 20.dp

    /** 快速操作按钮高度（LNR QuickOperationsBlock 每个按钮 72dp）。 */
    val detailQuickActionHeight = 72.dp

    /** 快速操作按钮图标尺寸。 */
    val detailQuickActionIcon = 18.dp

    /** 卷头展开/收起箭头尺寸。 */
    val detailChevron = 16.dp

    /** 右下角「开始阅读 / 继续阅读」悬浮按钮离边距离。 */
    val detailFabInset = 28.dp

    // —— 纵版封面（阅读首页小卡）——

    /** 纵版封面圆角（LNR `Cover(rounded = 6.dp)`）。 */
    val posterCardCorner = 6.dp

    /** 阅读首页「继续阅读」大卡封面宽度（比小卡宽，突出主入口）。 */
    val continueCoverWidth = 72.dp

    /** 阅读首页「最近在读」小卡宽度。 */
    val recentCardWidth = 104.dp

    /** 纵版封面比例（宽 : 高）——阅读首页 3:4（横排书卡用 98:138）。 */
    const val POSTER_ASPECT = 3f / 4f
}

