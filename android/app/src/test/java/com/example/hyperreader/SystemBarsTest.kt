package com.example.hyperreader

import androidx.compose.ui.graphics.Color
import com.example.hyperreader.ui.systemBarIconsAreLight
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 系统栏明暗判据的回归守卫（0.19.0）。
 *
 * 系统栏与底部手势条没有可注入的窗口，唯一能单测的是「底色 → 图标明暗」这条判据。
 * 判据必须与阅读器按阅读背景同步手势条的口径一致：底色偏暗 → 浅色图标。
 */
class SystemBarsTest {

    @Test
    fun lightBackgroundsUseDarkIcons() {
        assertFalse("纯白底必须用深色图标", systemBarIconsAreLight(Color.White))
        assertFalse("护眼黄底必须用深色图标", systemBarIconsAreLight(Color(0xFFF5EFDC)))
        assertFalse("浅灰底必须用深色图标", systemBarIconsAreLight(Color(0xFFF6F7F9)))
    }

    @Test
    fun darkBackgroundsUseLightIcons() {
        assertTrue("纯黑底必须用浅色图标", systemBarIconsAreLight(Color.Black))
        assertTrue("深灰底必须用浅色图标", systemBarIconsAreLight(Color(0xFF202124)))
    }
}
