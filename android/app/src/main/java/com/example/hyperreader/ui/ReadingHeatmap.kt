package com.example.hyperreader.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * 阅读热力图（参考 LNR `HeatMapCalendar` + `Levels.kt`）。
 *
 * 与上游的差异，以及原因：
 * - 上游是一套完整可滚动月历（`ScrollableState` + `LazyListState` + 月数据 store），面向跨多年份
 *   的滚动窗口设计。本页是设置里的二级页、容器是普通 `Column`，搬 `ScrollableState` 只会带来
 *   用不上的复杂度，所以改为**一次性绘制整张网格 + 点击命中测试**；网格形状与色阶口径与上游一致。
 * - 上游 [HeatLevel] 的颜色是写死的 `Color(0xFF329c32)` 一类常量。本项目界面统一 MiuiX 且必须
 *   跟随亮/暗主题（AGENTS §4.4），所以色阶由 `MiuixTheme.colorScheme` 现场派生，见 [heatColorsFor]。
 * - 上游给工作日绿、周末蓝两套色。本项目里周末与工作日的阅读量没有值得区分的语义，两套色在
 *   暗色主题下还要多调一遍，故只用一套跟随主题的色阶。
 *
 * 色阶阈值沿用上游口径：不写死分钟数，而是对区间内**非零**阅读时长取 25%/50%/75% 分位
 * （上游 `quickSelect`），轻度与重度读者都能得到分布均匀的五档。
 */

/** 单日着色档位（与 LNR `Levels.kt` 的 `Zero..Four` 一一对应）。 */
enum class HeatLevel { Zero, One, Two, Three, Four }

/**
 * 色阶阈值，单位为分钟。[top] 是最高档门槛，供图例标注「多」那一端。
 * 三者全为 0 表示区间内没有任何阅读记录（上游同款处理）。
 */
data class HeatThresholds(val low: Int, val mid: Int, val top: Int) {
    val isEmpty: Boolean get() = low == 0 && mid == 0 && top == 0
}

/** 一格：某一天及其当日阅读秒数。 */
data class HeatCell(val date: LocalDate, val seconds: Long)

/**
 * 热力图绘制数据：按周分列的格子 + 月份标签的列位置。
 *
 * 网格形状与上游一致：**列 = 周，行 = 周内七天**（周一行首）。区间两端用 null 补空格，
 * 保证格子在月与月之间不错位。
 */
data class HeatGrid(
    val weeks: List<List<HeatCell?>>,
    /** 月份 -> 首次出现的列号，画月份标签用。 */
    val monthColumns: Map<Int, YearMonth>,
    /** 网格第一列周一对应的日期，可能早于统计起点（补位空格之前）。 */
    val gridStart: LocalDate,
)

/**
 * 取分位数。下标公式 `(size * fraction).toInt()` 与上游 `quickSelect` 完全一致
 * （上游用 quickselect 求同一位置的值，结果等于排序后取该下标）。
 *
 * 入参须**已排序**且已剔除 0；空集合返回 0。
 */
fun quickSelectMinutes(sortedNonZeroMinutes: List<Int>, fraction: Double): Int {
    if (sortedNonZeroMinutes.isEmpty()) return 0
    val index = (sortedNonZeroMinutes.size * fraction).toInt()
        .coerceIn(sortedNonZeroMinutes.indices)
    return sortedNonZeroMinutes[index]
}

/**
 * 按 25%/50%/75% 分位算出色阶阈值（上游 `generateLevelMap` 的口径）。
 *
 * 只有非零日期参与分位：大量「没读的日子」会把阈值压到 0，整张图退化成全空档。
 */
fun heatThresholds(dailySeconds: Map<String, Long>): HeatThresholds {
    // 先换算成分钟再剔除 0：30 秒与 10 分钟混在一起时，30 秒不能变成 0 分钟参与分位，
    // 把 low 阈值拖到 0。但若**全部**记录都不足 1 分钟，nonZero 会为空——
    // 此时不能当作「没有记录」，否则读过 30 秒的日子在热力图上仍是空白。
    val nonZero = dailySeconds.values.map { (it / 60).toInt() }.filter { it > 0 }.sorted()
    if (nonZero.isEmpty()) {
        return if (dailySeconds.values.any { it > 0 }) HeatThresholds(1, 1, 1)
        else HeatThresholds(0, 0, 0)
    }
    return HeatThresholds(
        low = quickSelectMinutes(nonZero, 0.25),
        mid = quickSelectMinutes(nonZero, 0.50),
        top = quickSelectMinutes(nonZero, 0.75),
    )
}

/** 把某一天的秒数映射到色阶档位。 */
fun heatLevelFor(seconds: Long, thresholds: HeatThresholds): HeatLevel {
    if (thresholds.isEmpty || seconds <= 0) return HeatLevel.Zero
    val minutes = seconds / 60
    return when {
        minutes >= thresholds.top -> HeatLevel.Four
        minutes >= thresholds.mid -> HeatLevel.Three
        minutes >= thresholds.low -> HeatLevel.Two
        else -> HeatLevel.One
    }
}

/**
 * 把日期区间切成「列 = 周、行 = 周内七天」的网格。
 *
 * 周一为一周之首（上游 `firstDayOfWeek = DayOfWeek.MONDAY`）。区间起点之前与终点之后补空格，
 * 使每列的星期行对齐。
 */
fun buildHeatGrid(startDate: LocalDate, endDate: LocalDate, dailySeconds: Map<String, Long>): HeatGrid {
    if (endDate < startDate) return HeatGrid(emptyList(), emptyMap(), startDate)

    // 周一 = 一周之首：起点距当周周一的天数。
    val leadingBlanks = (startDate.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val gridStart = startDate.minusDays(leadingBlanks.toLong())
    val spanDays = ChronoUnit.DAYS.between(gridStart, endDate).toInt() + 1
    val totalCells = ((spanDays + 6) / 7) * 7

    val weeks = ArrayList<List<HeatCell?>>()
    val monthColumns = LinkedHashMap<Int, YearMonth>()
    var lastMonth: YearMonth? = null
    for (offset in 0 until totalCells) {
        if (offset % 7 == 0) weeks.add(arrayOfNulls<HeatCell>(7).toList())
        val date = gridStart.plusDays(offset.toLong())
        if (date < startDate || date > endDate) continue
        val yearMonth = YearMonth.from(date)
        // 月份标签只画在该月**首次出现**的列；跨列时月份推进一次记一次。
        if (yearMonth != lastMonth) {
            monthColumns[offset / 7] = yearMonth
            lastMonth = yearMonth
        }
        val row = offset % 7
        weeks[weeks.lastIndex] = weeks.last().toMutableList().also { it[row] = HeatCell(date, dailySeconds[date.toString()] ?: 0L) }
    }
    return HeatGrid(weeks, monthColumns, gridStart)
}

/**
 * 点击坐标命中的格子。落在补位空格、网格左侧标签区或右侧留白时返回 null。
 *
 * [offsetX]/[offsetY] 是网格内容区左上角在画布内的位置。
 */
fun hitTestHeatGrid(
    grid: HeatGrid,
    cellSize: Float,
    gap: Float,
    offsetX: Float,
    offsetY: Float,
    x: Float,
    y: Float,
): HeatCell? {
    if (x < offsetX || y < offsetY) return null
    val pitch = cellSize + gap
    val column = ((x - offsetX) / pitch).toInt()
    val row = ((y - offsetY) / pitch).toInt()
    // 命中格需要完全落在格内，避免点击相邻格的间隙时选中错日。
    if ((x - offsetX) % pitch > cellSize || (y - offsetY) % pitch > cellSize) return null
    if (row !in 0..6 || column !in grid.weeks.indices) return null
    return grid.weeks[column][row]
}

/**
 * 派生五档颜色：从主题强调色逐级加深；Zero 用 `onSurface` 的极低透明度表示「无记录」。
 *
 * 不使用上游的十六进制常量，跟随亮/暗主题（AGENTS §4.4）。
 */
@Composable
fun heatColorsFor(): Map<HeatLevel, Color> {
    val primary = MiuixTheme.colorScheme.primary
    return mapOf(
        HeatLevel.Zero to MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        HeatLevel.One to primary.copy(alpha = 0.35f),
        HeatLevel.Two to primary.copy(alpha = 0.55f),
        HeatLevel.Three to primary.copy(alpha = 0.78f),
        HeatLevel.Four to primary,
    )
}

// —— 布局尺寸 ——
// 格子边长、圆角、网格内间距是图形本身的装饰参数，与控件尺寸无关，故不走 UiDimens 令牌
// （AGENTS §4.4 明确允许装饰性小值直接写）。
private val CellSize: Dp = 13.dp
private val CellGap: Dp = 3.dp
private val CellCorner: Dp = 2.dp
/** 月份标签行高，与上游 `MonthHeader` 的字号量级一致；18dp 容得下中文月份不贴格。 */
private val MonthLabelHeight: Dp = 18.dp
/** 左侧周内标签宽度：中文短名是「周一/周三」两字，12dp 会裁掉半个字。 */
private val SideLabelWidth: Dp = 30.dp
/** 轴标签字号。 */
private val AxisLabelSize = UiDimens.badge

/**
 * 自动展示时的周数上界（约一年）。
 *
 * 超过这个量级，格子在窄屏上会小到难以点中；此时横向滚动也失去意义——
 * 用户要找的「最近」内容已经远在视野之外。
 */
const val MAX_HEAT_WEEKS = 52L

/**
 * 按实际记录算出要展示多少周：从**最早一次有阅读记录的日期**起铺到今天。
 *
 * 只看非零记录：0 秒的日子（打开过但没读）会把起点拉到很远，白白多出几十列空档。
 * 结果夹在 `1..[maxWeeks]`——没有任何记录时返回 1（网格仍是完整一周，只是全空）。
 *
 * 周数按**周一列**计算：先在日历上对齐到起点/今天所在周的周一，再算间隔。
 * 否则跨周边界时（尤其是周一当天）会少算一列，导致网格比画布宽、最右列被裁掉。
 */
fun heatWeekRange(
    dailySeconds: Map<String, Long>,
    today: LocalDate,
    maxWeeks: Long = MAX_HEAT_WEEKS,
): Long {
    val earliest = dailySeconds.entries
        .filter { it.value > 0 }
        .mapNotNull { runCatching { LocalDate.parse(it.key) }.getOrNull() }
        .minOrNull() ?: return 1L
    val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val earliestMonday = earliest.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeksApart = ChronoUnit.WEEKS.between(earliestMonday, thisMonday)
    return (weeksApart + 1).coerceIn(1L, maxWeeks.coerceAtLeast(1L))
}

/**
 * 指定周数时，网格第一列（周一）的日期。
 *
 * 与 [heatWeekRange] 共用「周一对齐」口径；`weeks = 1` 表示只画本周（周一到今天）。
 */
fun heatGridStart(today: LocalDate, weeks: Long): LocalDate {
    val safeWeeks = weeks.coerceAtLeast(1L)
    return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .minusWeeks(safeWeeks - 1)
}

/** 网格区整体高度：月份标签行 + 7 行格子，底部留一格间距给选中描边。 */
private val GridHeight: Dp = MonthLabelHeight + CellSize * 7f + CellGap * 7f

/** 网格内容宽度：[weeks] 列按固定格子宽排布。 */
private fun gridContentWidth(weeks: Int): Dp {
    val columns = weeks.coerceAtLeast(1)
    return CellSize * columns + CellGap * (columns - 1)
}

/**
 * 记住「今天」，跨过午夜后自动刷新。
 *
 * 设置页可能长时间停留；热力图与近 7/30 天汇总都依赖这个日期，
 * 不能在进入页面时把 `LocalDate.now()` 冻住。
 */
@Composable
internal fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            val now = LocalDate.now()
            if (now != today) today = now
        }
    }
    return today
}

/**
 * 阅读热力图。
 *
 * @param dailySeconds `日期字符串 -> 当日秒数`，直接传 `ReadingStats.dailySeconds`。
 * @param weeks 展示的周数；`0` 表示自动——按 [heatWeekRange] 从最早记录算起，
 *   上界 [MAX_HEAT_WEEKS]。传非 0 值可强制固定列数。
 * @param onSelectDate 用户点选某一天时回调；命中测试保证只对真实日期触发。
 */
@Composable
fun ReadingHeatmap(
    dailySeconds: Map<String, Long>,
    modifier: Modifier = Modifier,
    weeks: Long = 0L,
    onSelectDate: ((LocalDate) -> Unit)? = null,
) {
    val today = rememberToday()
    val resolvedWeeks = remember(dailySeconds, today, weeks) {
        if (weeks > 0) weeks else heatWeekRange(dailySeconds, today)
    }
    val startDate = remember(today, resolvedWeeks) { heatGridStart(today, resolvedWeeks) }
    val grid = remember(startDate, today, dailySeconds) { buildHeatGrid(startDate, today, dailySeconds) }
    // 色阶只看当前展示区间：更早的高强度记录不应该把最近一年的颜色压暗。
    val visibleDailySeconds = remember(startDate, today, dailySeconds) {
        dailySeconds.filterKeys { key ->
            val date = runCatching { LocalDate.parse(key) }.getOrNull()
            date != null && !date.isBefore(startDate) && !date.isAfter(today)
        }
    }
    val thresholds = remember(visibleDailySeconds) { heatThresholds(visibleDailySeconds) }
    val colors = heatColorsFor()
    val measurer = rememberTextMeasurer()
    // 轴标签颜色在组合期取一次：DrawScope 内不是 @Composable，读不到 MiuixTheme。
    val labelColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    // 月份与星期标签在组合期各测一次：此前放在 DrawScope 里每帧重测，横向拖动与淡入时
    // 每帧要排 16 段文字，超过 TextMeasurer 默认缓存，持续挤占绘制帧预算。
    val weekdayLabels = remember(measurer, labelColor) {
        val style = TextStyle(fontSize = AxisLabelSize, color = labelColor)
        listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY).map { day ->
            (day.value - 1) to measurer.measure(day.getDisplayName(JavaTextStyle.SHORT, Locale.getDefault()), style)
        }
    }
    val monthLabels = remember(grid, measurer, labelColor) {
        val style = TextStyle(fontSize = AxisLabelSize, color = labelColor)
        grid.monthColumns.mapNotNull { (column, yearMonth) ->
            if (column >= grid.weeks.size) return@mapNotNull null
            val text = if (yearMonth.month == Month.JANUARY) {
                "${yearMonth.year}年"
            } else {
                yearMonth.month.getDisplayName(JavaTextStyle.SHORT, Locale.getDefault())
            }
            column to measurer.measure(text, style)
        }
    }
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    val scrollState = rememberScrollState()

    // 网格一进来就定位到最新一列：统计是回看「最近」的习惯，默认停在半年前没有意义。
    // 以 `maxValue` 为 key：首帧横向滚动尚未测量时 maxValue=0，等布局完成后 effect 会重跑，
    // 否则 scrollTo 会被钳在 0，用户实际看到的是最旧的一周（热力图「不动」的根因）。
    LaunchedEffect(grid.weeks.size, scrollState.maxValue) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    // 入场淡入；系统「移除动画」时 duration 为 0，直接显示（AGENTS §4.4）。
    // 用 appearTarget 先 false 再 true，否则 animateFloatAsState 首帧即终值、动画不会播。
    var appearTarget by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appearTarget = true }
    // 保留 State 而不解构：appear 只在 Canvas 的绘制回调里读取，淡入期间只重绘网格，
    // 不会每帧重组整页（图例与色阶映射都在这层）。
    val appearState = animateFloatAsState(
        targetValue = if (appearTarget) 1f else 0f,
        animationSpec = tween(Motion.duration(UiDimens.MOTION_SLOW), easing = FastOutSlowInEasing),
        label = "heatmapAppear",
    )

    Column(modifier.fillMaxWidth()) {
        // 列数由范围决定（自动/13/26/52 周），格子宽度不压缩——压缩到窄屏上会小到点不中。
        // 因此左侧周内标签固定不动，网格横向滚动（同 GitHub 贡献图的做法）。
        Row(Modifier.fillMaxWidth().height(GridHeight)) {
            Canvas(Modifier.size(SideLabelWidth, GridHeight)) {
                val gapPx = CellGap.toPx()
                val pitch = CellSize.toPx() + gapPx
                weekdayLabels.forEach { (row, measured) ->
                    drawText(
                        measured,
                        topLeft = Offset(
                            x = (size.width - gapPx - measured.size.width).coerceAtLeast(0f),
                            y = MonthLabelHeight.toPx() + row * pitch,
                        ),
                    )
                }
            }
            // 绘制与点击共用一个 Canvas：命中测试的尺寸换算与绘制用的是同一组 dp，保证所见即所点。
            // horizontalScroll 必须在外层：Canvas 本身是 Spacer，它把内容宽度（maxWidth）当自己的
            // 宽度，若滚动在内层，它先被视口的有界宽度约束，再作为滚动容器又会以无限宽测量内层
            // Canvas，结果画布宽 0，整张网格只剩左侧星期标签。
            Canvas(
                Modifier
                    .horizontalScroll(scrollState)
                    .width(gridContentWidth(grid.weeks.size))
                    .height(GridHeight)
                    .pointerInput(grid) {
                        val cellPx = CellSize.toPx()
                        val gapPx = CellGap.toPx()
                        detectTapGestures { tap ->
                            hitTestHeatGrid(grid, cellPx, gapPx, 0f, MonthLabelHeight.toPx(), tap.x, tap.y)?.let { cell ->
                                selected = cell.date
                                onSelectDate?.invoke(cell.date)
                            }
                        }
                    },
            ) {
                drawHeatmap(
                    grid = grid,
                    cellSize = CellSize.toPx(),
                    gap = CellGap.toPx(),
                    offsetY = MonthLabelHeight.toPx(),
                    thresholds = thresholds,
                    colors = colors,
                    selected = selected,
                    appear = appearState.value,
                    monthLabels = monthLabels,
                )
            }
        }
        Spacer(Modifier.height(UiDimens.spaceS))
        HeatLegend(thresholds, colors)
    }
}

private fun DrawScope.drawHeatmap(
    grid: HeatGrid,
    cellSize: Float,
    gap: Float,
    offsetY: Float,
    thresholds: HeatThresholds,
    colors: Map<HeatLevel, Color>,
    selected: LocalDate?,
    appear: Float,
    monthLabels: List<Pair<Int, TextLayoutResult>>,
) {
    val pitch = cellSize + gap
    val corner = CornerRadius(CellCorner.toPx())

    // 月份标签（上游 `MonthHeader`：1 月带年份，其余只显示月份）已在组合期测好，
    // 这里只做定位与绘制，滚动与淡入期间不再触发文字排版。
    monthLabels.forEach { (column, measured) ->
        // 末列标签贴右缘时右对齐，避免月份在画布外被裁掉（此前直接跳过）。
        val x = (column * pitch).coerceAtMost(size.width - measured.size.width)
        drawText(measured, topLeft = Offset(x.coerceAtLeast(0f), 0f))
    }

    grid.weeks.forEachIndexed { column, week ->
        week.forEachIndexed { row, cell ->
            val topLeft = Offset(column * pitch, offsetY + row * pitch)
            val color = colors.getValue(heatLevelFor(cell?.seconds ?: 0L, thresholds))
            drawRoundRect(color = color.copy(alpha = color.alpha * appear), topLeft = topLeft, size = Size(cellSize, cellSize), cornerRadius = corner)
            // 选中态描边而非换填充色，这样深浅两档都看得清（上游用 border，这里同思路）。
            if (cell != null && cell.date == selected) {
                drawRoundRect(
                    color = colors.getValue(HeatLevel.Four).copy(alpha = appear),
                    topLeft = topLeft,
                    size = Size(cellSize, cellSize),
                    cornerRadius = corner,
                    style = Stroke(width = 1.5f),
                )
            }
        }
    }
}

/** 图例：「少 → 多」，右端标注最高档阈值（上游 `heatmap_indicator_more` 的口径）。 */
@Composable
private fun HeatLegend(thresholds: HeatThresholds, colors: Map<HeatLevel, Color>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("少", fontSize = UiDimens.captionSmall, color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f))
        Spacer(Modifier.size(UiDimens.spaceXS))
        HeatLevel.entries.forEach { level ->
            Canvas(Modifier.size(CellSize).padding(end = UiDimens.spaceXXS)) {
                drawRoundRect(
                    color = colors.getValue(level),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(CellCorner.toPx()),
                )
            }
        }
        Spacer(Modifier.size(UiDimens.spaceXS))
        Text(
            text = if (thresholds.isEmpty) "暂无记录" else "多（${thresholds.top} 分钟）",
            fontSize = UiDimens.captionSmall,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
        )
    }
}
