package com.example.hyperreader.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hyperreader.Wenku8Application
import com.example.hyperreader.settings.AppThemeMode
import com.example.hyperreader.settings.AppThemeSettings
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.xyreader.core.NovelFonts

/** 未下载 MiSans 时保持原样式，避免把 null 写回字体族。 */
private fun TextStyle.withMiSans(family: FontFamily?): TextStyle =
    if (family == null) this else copy(fontFamily = family)

@Composable
fun AppMiuixTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Wenku8Application
    val settings by app.settingsRepository.appTheme.collectAsStateWithLifecycle(
        initialValue = AppThemeSettings(),
        lifecycle = LocalLifecycleOwner.current.lifecycle,
    )
    val miSans by app.miSansFontRepository.state.collectAsStateWithLifecycle(
        initialValue = app.miSansFontRepository.state.value,
        lifecycle = LocalLifecycleOwner.current.lifecycle,
    )
    val miSansFamily = remember(miSans.downloaded) {
        if (miSans.downloaded) FontFamily(Font(NovelFonts.misansFile(context))) else null
    }
    val baseTextStyles = MiuixTheme.textStyles
    val textStyles = baseTextStyles.copy(
        main = baseTextStyles.main.withMiSans(miSansFamily),
        paragraph = baseTextStyles.paragraph.withMiSans(miSansFamily),
        body1 = baseTextStyles.body1.withMiSans(miSansFamily),
        body2 = baseTextStyles.body2.withMiSans(miSansFamily),
        button = baseTextStyles.button.withMiSans(miSansFamily),
        footnote1 = baseTextStyles.footnote1.withMiSans(miSansFamily),
        footnote2 = baseTextStyles.footnote2.withMiSans(miSansFamily),
        headline2 = baseTextStyles.headline2.withMiSans(miSansFamily),
        subtitle = baseTextStyles.subtitle.withMiSans(miSansFamily),
        title1 = baseTextStyles.title1.withMiSans(miSansFamily).copy(fontWeight = FontWeight.SemiBold),
        title2 = baseTextStyles.title2.withMiSans(miSansFamily).copy(fontWeight = FontWeight.SemiBold),
        title3 = baseTextStyles.title3.withMiSans(miSansFamily).copy(fontWeight = FontWeight.SemiBold),
        title4 = baseTextStyles.title4.withMiSans(miSansFamily),
        headline1 = baseTextStyles.headline1.withMiSans(miSansFamily).copy(fontWeight = FontWeight.SemiBold),
    )
    MiuixTheme(
        controller = remember(settings.mode, settings.useDynamicColor, settings.accentColor) {
            ThemeController(
                colorSchemeMode = if (settings.useDynamicColor) {
                    when (settings.mode) {
                        AppThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
                        AppThemeMode.LIGHT -> ColorSchemeMode.MonetLight
                        AppThemeMode.DARK -> ColorSchemeMode.MonetDark
                        AppThemeMode.MONET -> ColorSchemeMode.MonetSystem
                    }
                } else {
                    when (settings.mode) {
                        AppThemeMode.SYSTEM -> ColorSchemeMode.System
                        AppThemeMode.LIGHT -> ColorSchemeMode.Light
                        AppThemeMode.DARK -> ColorSchemeMode.Dark
                        AppThemeMode.MONET -> ColorSchemeMode.System
                    }
                },
                keyColor = Color(settings.accentColor),
                colorSpec = ThemeColorSpec.Spec2025,
            )
        },
        textStyles = textStyles,
        content = content,
    )
}
