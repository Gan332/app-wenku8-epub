package com.example.hyperreader

import androidx.compose.ui.unit.dp
import com.example.hyperreader.ui.LnrDimens
import com.example.hyperreader.ui.StudioTab
import com.example.hyperreader.ui.StudioUiState
import com.example.hyperreader.ui.UiDimens
import com.xyreader.core.ReaderDimens
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 尺寸令牌的回归守卫。
 *
 * 阅读器保留上游包名 `com.xyreader`，不能反向依赖宿主（AGENTS §4.8 第 1 条），
 * 因此它有一份自己的 `ReaderDimens`。代价是两份数值可能各自漂移——一旦漂移，
 * 阅读器弹层（目录 / 设置面板 / 复制文字）就会与 App 其它页面看起来不是同一套规格，
 * 也就是 0.18.0 引入令牌本来要解决的问题。
 */
class DesignTokenTest {

    @Test
    fun readerTokensMatchAppTokens() {
        // 间距六档 + 页面内边距 + 最小触摸目标 + 取色圆点必须逐项相等。
        assertEquals("spaceXXS 漂移", UiDimens.spaceXXS, ReaderDimens.spaceXXS)
        assertEquals("spaceXS 漂移", UiDimens.spaceXS, ReaderDimens.spaceXS)
        assertEquals("spaceS 漂移", UiDimens.spaceS, ReaderDimens.spaceS)
        assertEquals("spaceM 漂移", UiDimens.spaceM, ReaderDimens.spaceM)
        assertEquals("spaceL 漂移", UiDimens.spaceL, ReaderDimens.spaceL)
        assertEquals("spaceXL 漂移", UiDimens.spaceXL, ReaderDimens.spaceXL)
        assertEquals("pagePadding 漂移", UiDimens.pagePadding, ReaderDimens.pagePadding)
        assertEquals("touchMin 漂移", UiDimens.touchMin, ReaderDimens.touchMin)
        assertEquals("swatch 漂移", UiDimens.swatch, ReaderDimens.swatch)
        assertEquals("panelCorner 漂移", UiDimens.panelCorner, ReaderDimens.panelCorner)
    }

    @Test
    fun heroAndPanelCornersStayInSync() {
        // KernelSU 参考实现只有一层卡片圆角：主视觉 / 空态 / 继续阅读与普通浮层
        // 必须共用 16dp，避免详情页又出现一个大圆角特例。
        assertEquals("主视觉与普通面板圆角必须一致", UiDimens.panelCorner, UiDimens.heroCorner)
    }

    @Test
    fun readerUiHasNoHardcodedSizes() {
        // 阅读器界面只允许通过 ReaderDimens 表达尺寸；裸 `12.dp` 一律视为回归。
        // 唯一豁免是 `0.dp`（页与页零间距，表达「不要间距」而非某个设计值）。
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java（user.dir=${requireNotNull(System.getProperty("user.dir"))}）" }

        val readerRoot = File(sourceRoot, "com/xyreader")
        assertTrue("未找到 com/xyreader 源码目录", readerRoot.isDirectory)

        val pattern = Regex("(?<![A-Za-z0-9_.])(\\d+\\.(dp|sp))")
        val offenders = mutableListOf<String>()
        readerRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "ReaderDimens.kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    pattern.findAll(line)
                        .map { it.groupValues[1] }
                        .filter { it != "0.dp" }
                        .forEach { offenders += "${file.name}:${index + 1}: $it（${line.trim()}）" }
                }
            }

        assertTrue(
            "阅读器界面出现硬编码尺寸，请改用 ReaderDimens：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /**
     * 页名只能有一个来源：顶栏（`PageChrome.chromeTitle`，0.19.0-alpha05）。
     *
     * 0.19.0 之前书架、阅读首页、探索、设置四个一级页，以及搜索页与设置二级页，
     * 都在顶栏下方又画了一遍同名大标题（`fontSize = UiDimens.display` + Bold），
     * 同一屏出现两个标题：一个在 52dp 的顶栏里，一个在内容区首行。滚动时页面
     * 还少了一行可用高度。
     *
     * 这里用「文件 + 页面名」的精确组合锁定，而不是禁止所有 `UiDimens.display`：
     * 探索详情里的书名、阅读器设置里的示例正文等仍然需要大字号的正文。
     */
    @Test
    fun pageTitlesAreOnlyRenderedByTheTopBar() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java（user.dir=${System.getProperty("user.dir")}）" }

        // 页面名 → 不该再出现在页内的那个字面量
        val forbidden = mapOf(
            "BookshelfScreen.kt" to "\"书架\"",
            "ReadingHomeScreen.kt" to "\"阅读\"",
            "ExploreScreen.kt" to "\"探索\"",
            "SearchScreen.kt" to "\"搜索轻小说\"",
        )
        val offenders = mutableListOf<String>()
        forbidden.forEach { (fileName, literal) ->
            val file = File(sourceRoot, "com/example/hyperreader/ui/$fileName")
            assertTrue("未找到 $fileName", file.isFile)
            file.readLines().forEachIndexed { index, line ->
                // 只看「画标题」的写法：display 字号与字面量同行
                if (line.contains(literal) && line.contains("UiDimens.display")) {
                    offenders += "$fileName:${index + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "页内重复了大标题（页名只由顶栏给，见 PageChrome）：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /**
     * 设置二级页不再自带返回按钮：返回走顶栏图标与系统返回键。
     *
     * `SettingsScaffold` 曾经把「‹ 返回设置」文字按钮和页名一起画在页内，
     * 与顶栏形成两套返回。这条断言把该写法钉死。
     */
    @Test
    fun settingsSubPagesHaveNoInlineBackButton() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }

        val settings = File(sourceRoot, "com/example/hyperreader/ui/SettingsScreen.kt")
        assertTrue("未找到 SettingsScreen.kt", settings.isFile)
        val source = settings.readText()
        assertTrue(
            "设置页又出现了页内返回文字按钮（应由顶栏 + BackHandler 承担）",
            !source.contains("‹ 返回设置"),
        )
    }

    /**
     * 带 `weight(1f)` 的页面根容器必须有高度预算。
     *
     * Column 只有在**有界高度**下才会给 weight 子项分配空间；根 Column 只写
     * `fillMaxWidth()` 时，列表/操作区在横屏与小屏上可能被裁掉。用文件级断言锁定
     * 搜索、书签中心与导出向导这几条长列表路径。
     */
    @Test
    fun weightedScrollAreasHaveBoundedParentHeight() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        val files = listOf("SearchScreen.kt", "BookmarkCenterScreen.kt", "StudioApp.kt")
        val offenders = mutableListOf<String>()
        files.forEach { name ->
            val source = File(sourceRoot, "com/example/hyperreader/ui/$name").readText()
            assertTrue("$name 缺少 fillMaxSize 根布局", source.contains("fillMaxSize()"))
            assertTrue("$name 的滚动区缺少 weight", source.contains("weight(1f)"))
        }
        assertTrue("长列表页面缺少有界高度：${offenders.joinToString()}", offenders.isEmpty())
    }

    /**
     * LNR 排版规格的回归守卫（0.19.0）。
     *
     * `LnrDimens` 里的数字全部来自 LNR 上游源码的字面值（`BookCardContent` /
     * `SettingsScreen.SettingsCategory` / `TagChip` / `MediumTopAppBar`），
     * 目的是让主界面排版与上游一致。它们很容易在「顺手改成 8dp」时被无声改掉，
     * 因此在这里逐项钉死。
     */
    @Test
    fun lnrLayoutSpecsAreLocked() {
        assertEquals("卡片高度", 146.dp, LnrDimens.cardHeight)
        assertEquals("卡片内边距", 4.dp, LnrDimens.cardPadding)
        assertEquals("卡片圆角", 12.dp, LnrDimens.cardCorner)
        assertEquals("封面圆角", 8.dp, LnrDimens.coverCorner)
        assertEquals("封面宽", 94.dp, LnrDimens.coverWidth)
        assertEquals("封面高", 144.dp, LnrDimens.coverHeight)
        assertEquals("文字栏左内边距", 12.dp, LnrDimens.textGutter)
        assertEquals("作者行间距", 8.dp, LnrDimens.authorGap)
        assertEquals("元信息行间距", 6.dp, LnrDimens.metaGap)
        assertEquals("元信息底板圆角", 4.dp, LnrDimens.metaChipCorner)
        assertEquals("元信息图标尺寸", 15.dp, LnrDimens.metaChipIcon)
        assertEquals("设置组卡圆角", 16.dp, LnrDimens.settingsGroupCorner)
        assertEquals("设置组卡外边距", 16.dp, LnrDimens.settingsGroupMargin)
        assertEquals("设置组卡下外边距", 16.dp, LnrDimens.settingsGroupBottom)
        assertEquals("设置组内条目间距", 2.dp, LnrDimens.settingsItemGap)
        assertEquals("设置分组标题左右外边距", 24.dp, LnrDimens.settingsHeaderMarginH)
        assertEquals("设置分组标题上下外边距", 10.dp, LnrDimens.settingsHeaderMarginV)
        assertEquals("顶栏内容区高度", 64.dp, LnrDimens.topBarContentHeight)
        assertEquals("顶栏图标槽位", 48.dp, LnrDimens.topBarIconSlot)
        // —— 探索页（`ExploreHomeScreen.ExploreRowSection` / `ExploreBookCard`）——
        assertEquals("探索书卡封面宽", 98.dp, LnrDimens.exploreCoverWidth)
        assertEquals("探索书卡封面高", 138.dp, LnrDimens.exploreCoverHeight)
        assertEquals("探索书卡封面内缩", 4.dp, LnrDimens.exploreCoverInset)
        assertEquals("探索书卡间距", 4.dp, LnrDimens.exploreCardGap)
        assertEquals("探索书行下留白", 12.dp, LnrDimens.exploreRowBottomPadding)
        // —— 书籍详情（LNR BookDetailScreen / BookCardBlock / QuickOperationsBlock）——
        assertEquals("详情封面宽", 122.dp, LnrDimens.detailCoverWidth)
        assertEquals("详情封面高", 178.dp, LnrDimens.detailCoverHeight)
        assertEquals("详情主视觉间距", 16.dp, LnrDimens.detailHeroGap)
        assertEquals("详情主视觉纵向内边距", 20.dp, LnrDimens.detailHeroVerticalPadding)
        assertEquals("详情快速操作高度", 72.dp, LnrDimens.detailQuickActionHeight)
        assertEquals("详情快速操作图标", 18.dp, LnrDimens.detailQuickActionIcon)
        assertEquals("详情卷头箭头", 16.dp, LnrDimens.detailChevron)
        assertEquals("详情悬浮按钮边距", 28.dp, LnrDimens.detailFabInset)
    }

    /**
     * 封面比例与书卡标题预留高度必须来自令牌，不允许各处自己写一个数。
     *
     * 3:4 用于阅读首页小卡；探索**横排书卡**改用 LNR 自己的 98:138
     * （见 [LnrDimens.exploreCoverWidth] / [LnrDimens.exploreCoverHeight]）。
     * 标题预留系数 2.2 来自 LNR 的 `(16.sp * 2.2f).toDp()`，横排书卡使用。
     */
    @Test
    fun posterAspectIsShared() {
        assertEquals("封面比例", 3f / 4f, LnrDimens.POSTER_ASPECT, 0f)
        assertEquals("探索页标题预留系数", 2.2f, LnrDimens.exploreTitleHeightFactor, 0f)
    }

    /**
     * 阅读页与书架页共享同一套竖向节奏（0.19.0 UI 细节优化）。
     *
     * 两页顶部留白此前一个是 6dp、一个是 18dp，底部与区块间距也各不相同，
     * 切 tab 时内容起始位置会上下跳动；区块标题与书卡书名也各用一套字号。
     * 这里锁住两页的顶部 / 底部留白与共享的 section 区块字号。
     */
    @Test
    fun readingAndShelfSharePageRhythm() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }

        val paddingLine = "contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current)"
        listOf("ReadingHomeScreen.kt", "BookshelfScreen.kt").forEach { name ->
            val source = File(sourceRoot, "com/example/hyperreader/ui/$name").readText()
            assertTrue("$name 的页面上下留白未对齐", source.contains(paddingLine))
        }
        val sectionHeader = File(sourceRoot, "com/example/hyperreader/ui/SectionHeader.kt").readText()
        assertTrue("区块标题必须使用 section 字号令牌", sectionHeader.contains("fontSize = UiDimens.section"))
    }

    /**
     * 探索 / 详情 / 搜索与阅读页、书架页共享同一套页面节奏（0.19.0 UI 细节优化）。
     *
     * 三页此前各有一套上下留白与列表间距：探索列表是 spaceS、详情页顶部 6dp 且区块 18dp、
     * 搜索列表底部 26dp；区块标题也混用 Bold / SemiBold。现在统一为顶部 / 底部 spaceL、
     * 页面项间距 spaceM、区块标题 section SemiBold；详情页悬浮按钮安全距离仍保留在底部留白里。
     */
    @Test
    fun exploreDetailAndSearchSharePageRhythm() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        fun source(name: String) = File(sourceRoot, "com/example/hyperreader/ui/$name").readText()

        val explore = source("ExploreScreen.kt")
        assertTrue(
            "探索页上下留白未对齐",
            explore.contains("top = UiDimens.spaceL") &&
                explore.contains("bottom = UiDimens.spaceL + LocalFloatingBarInset.current"),
        )
        assertTrue(
            "探索页列表项间距必须使用 spaceM",
            explore.contains("verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)"),
        )

        val detail = source("ExploreDetailScreen.kt")
        assertTrue("详情页顶部留白必须使用 spaceL", detail.contains("top = UiDimens.spaceL"))
        assertTrue(
            "详情页底部留白必须保留悬浮按钮高度并以 spaceL 收尾",
            detail.contains("bottom = LnrDimens.detailFabInset + UiDimens.touchMin + UiDimens.spaceL"),
        )
        assertTrue(
            "详情页区块间距必须使用 spaceM",
            detail.contains("verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)"),
        )
        assertTrue(
            "详情页区块标题必须使用 section SemiBold",
            detail.contains("Text(title, fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)"),
        )

        val search = source("SearchScreen.kt")
        assertTrue("搜索页顶部留白必须使用 spaceL", search.contains(".padding(top = UiDimens.spaceL)"))
        assertTrue(
            "搜索结果列表底部留白必须使用 spaceL",
            search.contains("contentPadding = PaddingValues(bottom = UiDimens.spaceL)"),
        )
        assertTrue("搜索结果书名必须使用 bodyStrong 字号令牌", search.contains("fontSize = UiDimens.bodyStrong"))

        listOf("ExploreSections.kt", "ExploreDetailScreen.kt", "SearchScreen.kt").forEach { name ->
            val text = source(name)
            assertTrue("$name 的区块标题必须使用 section 字号", text.contains("fontSize = UiDimens.section"))
            assertTrue("$name 的区块标题必须使用 SemiBold 字重", text.contains("FontWeight.SemiBold"))
        }
    }

    /**
     * 设置 / 书签中心 / 作者页与其它主页面共享同一套页面节奏（0.19.0 UI 细节优化）。
     *
     * 设置索引页顶部 14dp、二级页顶部 10dp 且列表底部 26dp、项间距 10dp；
     * 书签中心列表项间距 10dp + 底部 26dp；作者页上下各 10dp。现在统一为顶部 / 底部 spaceL
     * （主导航内再叠底栏安全距离）、页面项间距 spaceM、区块标题 section SemiBold、
     * 卡片书名 bodyStrong Bold；设置分类标签用 body。
     */
    @Test
    fun settingsBookmarkAndAuthorSharePageRhythm() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        fun source(name: String) = File(sourceRoot, "com/example/hyperreader/ui/$name").readText()

        val settings = source("SettingsScreen.kt")
        assertTrue(
            "设置索引页上下留白必须使用 spaceL 并叠底栏安全距离",
            settings.contains(
                "contentPadding = PaddingValues(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current)",
            ),
        )
        assertTrue(
            "设置二级页顶部留白与项间距必须使用 spaceL / spaceM",
            settings.contains(
                "Column(Modifier.fillMaxSize().padding(top = UiDimens.spaceL), verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM))",
            ),
        )
        assertTrue(
            "设置二级页列表底部留白必须使用 spaceL 并叠底栏安全距离",
            settings.contains("contentPadding = PaddingValues(bottom = UiDimens.spaceL + LocalFloatingBarInset.current)"),
        )
        val settingsLines = settings.lines().map { it.trim() }
        assertTrue(
            "设置分类标签必须使用 body 字号令牌",
            settingsLines.zipWithNext().any { (a, b) -> a == "category.title," && b == "fontSize = UiDimens.body," },
        )

        val bookmark = source("BookmarkCenterScreen.kt")
        assertTrue("书签中心顶部留白必须使用 spaceL", bookmark.contains(".padding(top = UiDimens.spaceL)"))
        assertTrue(
            "书签中心列表底部留白必须使用 spaceL",
            bookmark.contains("contentPadding = PaddingValues(bottom = UiDimens.spaceL)"),
        )
        assertTrue(
            "书签中心列表项间距必须使用 spaceM",
            bookmark.contains("verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)"),
        )
        val bookmarkLines = bookmark.lines().map { it.trim() }
        assertTrue(
            "书签组书名必须使用 bodyStrong Bold",
            bookmarkLines.windowed(3).any { (a, b, c) ->
                a == "group.displayTitle," && b == "fontWeight = FontWeight.Bold," && c == "fontSize = UiDimens.bodyStrong,"
            },
        )

        val author = source("AuthorWorksScreen.kt")
        assertTrue("作者页顶部留白必须使用 spaceL", author.contains("modifier.fillMaxSize().padding(top = UiDimens.spaceL)"))
        assertTrue(
            "作者页列表底部留白必须使用 spaceL",
            author.contains("contentPadding = PaddingValues(bottom = UiDimens.spaceL)"),
        )
        assertTrue(
            "作者页列表项间距必须使用 spaceM",
            author.contains("verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)"),
        )

        val stats = source("ReadingStatsScreen.kt")
        assertTrue(
            "阅读统计页底部留白必须使用 spaceL 并叠底栏安全距离",
            stats.contains(".padding(top = UiDimens.spaceL, bottom = UiDimens.spaceL + LocalFloatingBarInset.current)"),
        )
        assertTrue(
            "阅读统计页项间距必须使用 spaceM",
            stats.contains("verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM)"),
        )
        assertTrue(
            "阅读统计区块标题必须使用 section SemiBold",
            stats.contains("Text(\"按书籍统计\", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)"),
        )
        assertTrue(
            "阅读统计书目卡片书名必须使用 bodyStrong Bold",
            stats.contains("Text(title, fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold, maxLines = 1)"),
        )

        val config = source("ConfigSection.kt")
        assertTrue(
            "配置导入页区块标题必须使用 section SemiBold",
            config.contains("Text(\"导出内容\", fontWeight = FontWeight.SemiBold, fontSize = UiDimens.section)"),
        )
        listOf("ReadingStatsScreen.kt", "ConfigSection.kt").forEach { name ->
            val text = source(name)
            assertTrue("$name 的区块标题必须使用 section 字号", text.contains("fontSize = UiDimens.section"))
            assertTrue("$name 的区块标题必须使用 SemiBold 字重", text.contains("FontWeight.SemiBold"))
        }
    }

    /**
     * 导出 / 下载记录与离线缓存页与其它页面共享同一套节奏与字号（0.19.0 UI 细节优化）。
     *
     * 章节选择与导出记录列表底部此前是 26dp，导出链路卡片内边距借用 cardInset，
     * 导出摘要与目录失败标题缺字号；书架顶部的「正在导出 / 离线缓存」仍是 caption。
     * 现在统一为列表底部 spaceL、项间距 spaceM、卡片内边距 spaceM、区块标题 section SemiBold、
     * 书名 bodyStrong Bold，进行中卡片的取消按钮补足 48dp 触摸区。
     */
    @Test
    fun exportHistoryAndCacheSharePageRhythm() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        fun source(name: String) = File(sourceRoot, "com/example/hyperreader/ui/$name").readText()

        val studio = source("StudioApp.kt")
        val studioLines = studio.lines().map { it.trim() }
        assertTrue("导出链路卡片内边距必须使用 spaceM 令牌", !studio.contains("UiDimens.cardInset"))
        assertEquals(
            "章节选择与导出记录列表底部留白必须使用 spaceL",
            2,
            studioLines.zipWithNext().count { (a, b) ->
                a == "contentPadding = PaddingValues(bottom = UiDimens.spaceL)," &&
                    b == "verticalArrangement = Arrangement.spacedBy(UiDimens.spaceM),"
            },
        )
        assertTrue(
            "导出摘要标题必须使用 section SemiBold",
            studioLines.contains("""Text("导出摘要", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)"""),
        )
        assertTrue(
            "目录读取失败标题必须使用 section SemiBold",
            studioLines.contains("""Text("目录读取失败", fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)"""),
        )
        assertTrue(
            "导出记录书名必须使用 bodyStrong Bold",
            studioLines.contains("""Text(job.book.title, fontSize = UiDimens.bodyStrong, fontWeight = FontWeight.Bold, maxLines = 2)"""),
        )

        val exportRow = source("ExportProgressRow.kt")
        assertTrue(
            "书架「正在导出」标题必须使用 section SemiBold",
            exportRow.lines().map { it.trim() }.windowed(3).any { (a, b, c) ->
                a == "fontSize = UiDimens.section," && b == "fontWeight = FontWeight.SemiBold," &&
                    c == "color = MiuixTheme.colorScheme.primary,"
            },
        )
        assertTrue(
            "进行中导出卡片的取消按钮必须有最小触摸高度",
            exportRow.contains("modifier = Modifier.heightIn(min = UiDimens.touchMin),"),
        )

        val cacheRow = source("OnlineCacheProgressRow.kt")
        assertTrue(
            "书架「离线缓存」标题必须使用 section SemiBold",
            cacheRow.lines().map { it.trim() }.windowed(3).any { (a, b, c) ->
                a == "fontSize = UiDimens.section," && b == "fontWeight = FontWeight.SemiBold," &&
                    c == "color = MiuixTheme.colorScheme.primary,"
            },
        )

        val settings = source("SettingsScreen.kt")
        val settingsLines = settings.lines().map { it.trim() }
        val sectionSizeLines = settingsLines.indices.filter { settingsLines[it] == "fontSize = UiDimens.section," }
        assertTrue(
            "书目缓存页缓存占用标题必须使用 section SemiBold",
            sectionSizeLines.isNotEmpty() &&
                sectionSizeLines.all { settingsLines[it - 1] == "fontWeight = FontWeight.SemiBold," },
        )
        assertTrue(
            "本地索引标题必须使用 section SemiBold",
            settings.contains("fontSize = UiDimens.section, fontWeight = FontWeight.SemiBold)"),
        )

        val stats = source("ReadingStatsScreen.kt")
        assertTrue(
            "最近阅读书名必须使用 bodyStrong Bold",
            stats.lines().map { it.trim() }.windowed(4).any { (a, b, c, d) ->
                a == """session.title.ifBlank { "未命名书籍" },""" && b == "fontSize = UiDimens.bodyStrong," &&
                    c == "fontWeight = FontWeight.Bold," && d == "maxLines = 1,"
            },
        )
    }

    /**
     * 宿主应用的字号只能来自 `UiDimens` 七档令牌，不再混用 Miuix `textStyles` 字号体系。
     *
     * 空态、主视觉、分组面板与信息抽屉此前还在用 `footnote1/2`、`body2`、`title2`、
     * `headline2`，与其它页面的 `UiDimens.*` 字号并存导致同层级标题大小不一。
     * `AppMiuixTheme.kt` 例外：读取 `textStyles` 只为把下载的 MiSans 字体族注入全部样式。
     *
     * 扫描范围是 `com/example/hyperreader` 整棵树（含 `reader/`、`auth/`、`settings/`），
     * 在线阅读错误页最后残留的 `textStyles.body1` 也已改为 `UiDimens.body`。
     * `com/xyreader` 保留上游样式体系，不在本守卫内。
     */
    @Test
    fun appUiTypeScaleComesFromUiDimens() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        val appRoot = File(sourceRoot, "com/example/hyperreader")
        val offenders = appRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AppMiuixTheme.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (line.contains("MiuixTheme.textStyles.")) {
                        "${file.relativeTo(appRoot).path}:${index + 1}: ${line.trim()}"
                    } else {
                        null
                    }
                }
            }
            .toList()
        assertTrue(
            "宿主应用混入了 Miuix textStyles 字号，请改用 UiDimens 字号令牌：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )

        val onlineReader = File(appRoot, "reader/OnlineReaderActivity.kt").readText()
        assertTrue(
            "在线阅读错误页正文必须使用 body 字号令牌",
            onlineReader.contains("fontSize = UiDimens.body,"),
        )

        val uiRoot = File(appRoot, "ui")
        val stateBlocks = File(uiRoot, "StateBlocks.kt").readText()
        assertTrue("空态标题必须使用 title 字号令牌", stateBlocks.contains("fontSize = UiDimens.title"))
        val visuals = File(uiRoot, "StudioVisuals.kt").readText()
        assertTrue("主视觉标题必须使用 title 字号令牌", visuals.contains("fontSize = UiDimens.title"))
        assertTrue("主视觉与信息行正文必须使用 body 字号令牌", visuals.contains("fontSize = UiDimens.body"))
    }

    /**
     * 阅读热力图不在绘制阶段排版文字，淡入也不驱动整页重组（0.19.0 滑动流畅度）。
     *
     * 此前月份与星期标签在 `DrawScope` 里每帧调用 `measurer.measure`，横向拖动与淡入时
     * 每帧要重排 16 段文字（超过 `TextMeasurer` 默认 8 条缓存）；`appear` 又以 `by`
     * 在组合期读取，淡入期间整页每帧重组。现在标签在组合期 `remember` 一次，`appear`
     * 只在 Canvas 的绘制回调里读取。
     */
    @Test
    fun heatmapPremeasuresLabelsAndAnimatesInDrawPhase() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }
        val source = File(sourceRoot, "com/example/hyperreader/ui/ReadingHeatmap.kt").readText()

        assertTrue("未找到 drawHeatmap", source.contains("private fun DrawScope.drawHeatmap("))
        val drawFn = source.substringAfter("private fun DrawScope.drawHeatmap(")
        assertTrue(
            "热力图标签应在组合期测量，drawHeatmap 内不得再调用 measurer.measure",
            !drawFn.contains("measurer.measure("),
        )
        assertTrue("星期标签必须在组合期测量一次", source.contains("val weekdayLabels = remember("))
        assertTrue("月份标签必须在组合期测量一次", source.contains("val monthLabels = remember("))
        assertTrue(
            "淡入进度只能在绘制阶段读取，避免整页逐帧重组",
            source.contains("val appearState = animateFloatAsState(") &&
                source.contains("appear = appearState.value,"),
        )
    }

    /**
     * 主导航必须保持四项且顺序与 LNR `MainDestination` 一致（AGENTS §4.6.1）。
     *
     * 0.19.0 之前是三项（书架/探索/设置），对齐上游后加入「阅读」并置为默认首屏。
     * 这里用名字比对而不是只比 `size`，避免顺序被无意调换。
     */
    @Test
    fun mainNavigationMatchesLnrOrder() {
        val expected = listOf("READING", "BOOKSHELF", "EXPLORE", "SETTINGS")
        assertEquals(
            "一级导航必须是阅读/书架/探索/设置四项且顺序固定（AGENTS §4.6.1）",
            expected,
            StudioTab.entries.map { it.name },
        )
        assertEquals("默认首屏必须是「阅读」（LNR MainDestination.Reading 是 entries[0]）", StudioTab.READING, StudioUiState().tab)
    }

    /**
     * 系统栏（含底部手势小白条）必须跟随应用主题，而不是系统深色模式（0.19.0）。
     *
     * `enableEdgeToEdge()` 默认按系统夜间模式决定图标明暗，与可独立设置的应用主题会分叉：
     * 深色主题配浅色系统时，白色手势条会消失在深色页面里。主界面与验证窗口统一走
     * `SyncSystemBars()`；阅读器按阅读背景同步手势条，并在阅读窗口关闭 3 键导航的
     * 对比度底衬。根 Scaffold 还必须铺主题 surface，否则底栏槽位会露出窗口背景色。
     */
    @Test
    fun systemBarsFollowAppTheme() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }

        val studio = File(sourceRoot, "com/example/hyperreader/ui/StudioApp.kt").readText()
        assertTrue("主界面必须在 AppMiuixTheme 内同步系统栏", studio.contains("SyncSystemBars()"))
        assertTrue(
            "根 Scaffold 必须铺主题 surface，避免系统栏区域露出窗口背景",
            studio.contains("containerColor = MiuixTheme.colorScheme.surface"),
        )

        val challenge = File(sourceRoot, "com/example/hyperreader/auth/CfChallengeActivity.kt").readText()
        assertTrue("验证窗口必须同步系统栏", challenge.contains("SyncSystemBars()"))

        val reader = File(sourceRoot, "com/xyreader/reader/ReaderScreen.kt").readText()
        assertTrue(
            "阅读器手势条必须按阅读背景同步明暗",
            reader.contains("isAppearanceLightNavigationBars = bgColor.luminance() > 0.5f"),
        )
        val readerWindow = File(sourceRoot, "com/example/hyperreader/reader/ReaderWindow.kt").readText()
        assertTrue(
            "阅读窗口必须关闭 3 键导航对比度底衬",
            readerWindow.contains("isNavigationBarContrastEnforced = false"),
        )
    }

    /**
     * 页面说明要精简，阅读器翻页要跟手。
     *
     * 用户反馈「小字说明太多」：首页/统计/配置/设置/导出摘要里的复述型说明已删除，
     * 这里锁住它们不会被悄悄加回来。阅读器侧锁两件事：横向翻页预组合相邻页
     * （beyondViewportPageCount），以及目录远跳改为从目标章重开页轴，
     * 不再串行抓取中间章节。
     */
    @Test
    fun captionsStayLeanAndReaderJumpsEfficiently() {
        val sourceRoot = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "src/main/java"), File(dir, "app/src/main/java")) }
            .firstOrNull { it.isDirectory }
        requireNotNull(sourceRoot) { "未找到 src/main/java" }

        val removed = mapOf(
            "com/example/hyperreader/ui/ReadingStatsScreen.kt" to
                listOf("这里记录累计时长", "只显示最近 8 条", "设置一个每日目标"),
            "com/example/hyperreader/ui/ReadingHomeScreen.kt" to
                listOf("书架里的书会自动保存阅读位置"),
            "com/example/hyperreader/ui/ConfigSection.kt" to
                listOf("导出包含什么", "绝不包含", "导入规则"),
            "com/example/hyperreader/ui/SettingsScreen.kt" to
                listOf("搜索与探索均基于本地索引", "仅访问 wenku8 对匿名访客公开的页面"),
            "com/example/hyperreader/ui/StudioApp.kt" to
                listOf("封面下载失败不会阻止正文导出"),
        )
        removed.forEach { (path, literals) ->
            val text = File(sourceRoot, path).readText()
            literals.forEach { literal ->
                assertTrue("$path 不应再包含冗余小字：$literal", !text.contains(literal))
            }
        }

        val reader = File(sourceRoot, "com/xyreader/reader/ReaderScreen.kt").readText()
        assertTrue("横向翻页应预组合相邻页", reader.contains("beyondViewportPageCount = 1,"))
        assertTrue("目录远跳应从目标章重开页轴", reader.contains("MAX_SEQUENTIAL_CHAPTER_JUMP"))
    }
}

