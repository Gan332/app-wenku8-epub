package com.example.hyperreader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 悬浮胶囊底栏占用的内容高度；一级页列表据此留白，避免最后一项被压在胶囊下。 */
val LocalFloatingBarInset = compositionLocalOf { 0.dp }

/**
 * 悬浮底栏实际占用的高度：胶囊 [UiDimens.navHeight] + 它自带的底部安全区留白。
 * 与 [top.yukonga.miuix.kmp.glass.GlassNavigationBar] 的 `defaultWindowInsetsPadding`
 * 口径一致（见其 `bottomPaddingProvider`），避免列表最后一项被胶囊遮住。
 */
@Composable
fun rememberFloatingBarInset(): Dp {
    val density = LocalDensity.current
    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val captionBottom = with(density) { WindowInsets.captionBar.getBottom(this).toDp() }
    val systemBottom = maxOf(navBottom, captionBottom)
    val barBottom = when {
        systemBottom <= 16.dp -> 20.dp
        systemBottom >= 28.dp -> systemBottom
        else -> UiDimens.floatingNavBottomGap + systemBottom
    }
    return UiDimens.navHeight + barBottom
}

/**
 * 顶栏 / 悬浮底栏共用的 backdrop。关闭毛玻璃或系统不支持 RenderEffect 时返回 null，
 * 调用方据此回退到不透明表面（与 KernelSU 参考实现一致）。
 */
@Composable
fun rememberChromeBackdrop(enabled: Boolean): LayerBackdrop? {
    if (!enabled || !isRenderEffectSupported()) return null
    val surfaceColor = MiuixTheme.colorScheme.surface
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }
}

/**
 * 顶栏与悬浮底栏共用的毛玻璃条。
 *
 * [backdrop] 为 null（关闭毛玻璃 / 设备不支持）时直接返回 [content]，由调用方用不透明表面兜底；
 * 否则在内容下面铺一层采样 backdrop 的纹理模糊，并混入 87% 的 surface 色，保证文字对比度。
 * 参考 KernelSU 的 `BlurredBar`，只做静态模糊，不参与拖拽与高亮。
 */
@Composable
fun BlurredBar(
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable () -> Unit,
) {
    if (backdrop == null) {
        content()
        return
    }
    Box(
        modifier
            .fillMaxWidth()
            .textureBlur(
                backdrop = backdrop,
                shape = shape,
                blurRadius = 24f,
                colors = BlurColors(
                    blendColors = listOf(
                        BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(alpha = 0.87f)),
                    ),
                ),
            ),
    ) {
        content()
    }
}
