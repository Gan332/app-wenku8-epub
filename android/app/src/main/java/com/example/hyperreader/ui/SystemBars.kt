package com.example.hyperreader.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 系统栏外观跟随应用主题（0.19.0）。
 *
 * `enableEdgeToEdge()` 只按**系统**深色模式决定状态栏/导航栏图标与底部手势小白条的明暗，
 * 而本应用主题可以独立于系统（浅色 / 深色 / Monet）。不同步时，深色主题配浅色系统会出现
 * 深色图标压在深色底上、浅色主题配深色系统则相反，手势条在页面底色上等于"消失"。
 *
 * 这里按实际渲染底色 [MiuixTheme.colorScheme.surface] 重新设置图标明暗，并去掉系统为
 * 3 键导航自动加的对比度底衬——底栏区域应该露出页面自己的 surface，而不是一条灰白带。
 */
@Composable
fun SyncSystemBars() {
    val view = LocalView.current
    val background = MiuixTheme.colorScheme.surface
    val lightIcons = systemBarIconsAreLight(background)
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !lightIcons
            isAppearanceLightNavigationBars = !lightIcons
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.transparentNavigationBar()
        } else {
            window.legacySystemBarColors(background)
        }
    }
}

/** 底色偏暗时系统栏必须用浅色图标；阈值与阅读器 `bgColor.luminance()` 口径一致。 */
internal fun systemBarIconsAreLight(background: Color): Boolean = background.luminance() < 0.5f

/** API 29+ 的底栏要透出页面 surface；默认的浅/深色 scrim 会留下一条色带。 */
@Suppress("DEPRECATION")
private fun Window.transparentNavigationBar() {
    navigationBarColor = android.graphics.Color.TRANSPARENT
}

/** API 26–28 不能透出页面内容：系统栏直接染成页面底色，避免深色主题下出现浅色条。 */
@Suppress("DEPRECATION")
private fun Window.legacySystemBarColors(color: Color) {
    statusBarColor = color.toArgb()
    navigationBarColor = color.toArgb()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        navigationBarDividerColor = android.graphics.Color.TRANSPARENT
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
