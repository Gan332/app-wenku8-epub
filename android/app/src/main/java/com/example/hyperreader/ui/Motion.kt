package com.example.hyperreader.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import android.provider.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 动效基建（0.18.0）。
 *
 * 全部基于 Compose 原生动画 API（AGENTS §4.4：UI 唯一组件是 MiuiX，动画用标准 Compose）；
 * 不引入 `compose-animations` 等第三方依赖。设计约束：
 * - **尊重系统「移除动画」**：[scale] 读系统 `ANIMATOR_DURATION_SCALE`（0 = 关闭），时长随之归零；
 * - **列表入场**：书架卡片改用 `animateItem`，不再对每张卡启动 `Animatable`；
 *   [staggeredDelayFor] 仅保留为纯逻辑（单测覆盖），避免长列表滚动时反复播放入场；
 * - 交互动效只用 scale/alpha，不做位移，避免与页面转场叠加成眩晕。
 */
object Motion {
    /** 首屏之后的项不再累加延迟（只对约一屏半的内容做交错）。 */
    const val STAGGER_VISIBLE_LIMIT = 12

    /**
     * 系统动画缩放：0 = 关闭动画，1 = 正常，>1 = 加速（开发者选项）。
     *
     * 直接读 `Settings.Global.ANIMATOR_DURATION_SCALE`：不依赖 Compose 内部 API，
     * 系统「移除动画」与开发者选项的加速都能生效。
     */
    @Composable
    fun scale(): Float {
        val view = LocalView.current
        return remember(view) {
            runCatching {
                Settings.Global.getFloat(view.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f)
        }
    }

    /** 按系统缩放换算时长；关闭动画时返回 0。 */
    @Composable
    fun duration(base: Int = UiDimens.MOTION_MEDIUM): Int =
        if (scale() == 0f) 0 else (base * scale()).toInt()

    /** 交错延迟的纯逻辑（供单测）：系统缩放为0时无延迟；只有首屏附近的项累加步长。 */
    fun staggeredDelayFor(index: Int, scaleFactor: Float, step: Int = UiDimens.STAGGER_STEP): Int = when {
        scaleFactor == 0f -> 0
        index >= STAGGER_VISIBLE_LIMIT -> step
        else -> index * step
    }

    /** 交错延迟：只对前 [STAGGER_VISIBLE_LIMIT] 项累加步长。 */
    @Composable
    fun staggeredDelay(index: Int, step: Int = UiDimens.STAGGER_STEP): Int =
        staggeredDelayFor(index, scale(), step)
}

/**
 * 按压反馈：按下 0.97 倍缩放，抬起回弹。
 *
 * **由调用方提供** [interactionSource]：使用 `Modifier.clickable(interactionSource, indication = null)`
 * 触发（这样不拆掉点击事件），再叠加本修饰符只看按压态。只改 scale，不做位移。
 */
fun Modifier.pressableScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        // 经 Motion.duration 换算：系统「移除动画」时按压缩放也要归零，
        // 否则它是全应用唯一还会动的交互反馈。
        animationSpec = tween(Motion.duration(UiDimens.MOTION_FAST), easing = FastOutSlowInEasing),
        label = "pressScale",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Shimmer 骨架行：加载中的占位条，宽度由调用方决定，高度 [heightDp]。
 *
 * 用 `onSurface` 的低透明度而不是固定灰，得以跟随亮/暗主题。
 */
@Composable
fun ShimmerLine(modifier: Modifier = Modifier, heightDp: Int = 16) {
    ShimmerBlock(
        modifier
            .fillMaxWidth()
            .height(heightDp.dp),
    )
}

private val LocalShimmerAlpha = compositionLocalOf<State<Float>?> { null }

/**
 * 把一组 Shimmer 占位条共享到同一个无限动画。
 *
 * 骨架屏里每个 [ShimmerBlock] 各自 `rememberInfiniteTransition` 会产生 N 份计时器；
 * 用 CompositionLocal 提供一个共享 State，块在 draw 阶段读取，既不重复计时也不触发重组。
 */
@Composable
fun ShimmerGroup(content: @Composable () -> Unit) {
    if (Motion.scale() == 0f) {
        content()
    } else {
        val transition = rememberInfiniteTransition(label = "shimmerGroup")
        val alpha = transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.7f,
            animationSpec = infiniteRepeatable(
                animation = tween(UiDimens.MOTION_SLOW * 2, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "shimmerAlphaGroup",
        )
        CompositionLocalProvider(LocalShimmerAlpha provides alpha) { content() }
    }
}

/**
 * Shimmer 骨架块：尺寸完全由 [modifier] 决定。
 *
 * 骨架必须与真实内容同尺寸，否则数据到达时列表整体跳一屏——封面占位、
 * 方块这类非「整行」的骨架只能用这个。
 *
 * 放在 [ShimmerGroup] 里时共享同一份 alpha，并在 draw 阶段读取，避免每帧重组；
 * 单独使用时自己创建动画。
 */
@Composable
fun ShimmerBlock(modifier: Modifier = Modifier) {
    val sharedAlpha = LocalShimmerAlpha.current
    val standaloneAlpha = if (sharedAlpha == null) shimmerAlpha() else 0f
    val color = MiuixTheme.colorScheme.onSurface
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .drawBehind { drawRect(color.copy(alpha = sharedAlpha?.value ?: standaloneAlpha)) },
    )
}

/**
 * Shimmer 骨架：加载中占位块的微光扫过（alpha 0.35 ↔ 0.7 往返）。
 *
 * 系统关闭动画时固定 0.5，不循环。
 */
@Composable
fun shimmerAlpha(): Float {
    if (Motion.scale() == 0f) return 0.5f
    val transition = rememberInfiniteTransition(label = "shimmer")
    val value by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(UiDimens.MOTION_SLOW * 2, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "shimmerAlpha",
    )
    return value
}