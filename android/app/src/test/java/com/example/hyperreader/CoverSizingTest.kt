package com.example.hyperreader

import com.example.hyperreader.ui.cover.coverSampleSize
import com.example.hyperreader.ui.cover.coverTargetWidthPx
import org.junit.Assert.assertEquals
import org.junit.Test

/** 封面解码尺寸：布局 dp → 像素，以及 2048px 长边上限（AGENTS §4.7）。 */
class CoverSizingTest {

    @Test
    fun layoutWidthIsScaledByDensity() {
        assertEquals(264, coverTargetWidthPx(88f, 3f))
        assertEquals(88, coverTargetWidthPx(88f, 1f))
    }

    @Test
    fun invalidInputsLoadOriginal() {
        assertEquals(0, coverTargetWidthPx(null, 3f))
        assertEquals(0, coverTargetWidthPx(0f, 3f))
        assertEquals(0, coverTargetWidthPx(-1f, 3f))
        assertEquals(0, coverTargetWidthPx(88f, 0f))
        assertEquals(0, coverTargetWidthPx(88f, -1f))
    }

    @Test
    fun longEdgeIsCappedAt2048() {
        assertEquals(8, coverSampleSize(4000, 10000, 0))
        assertEquals(2, coverSampleSize(3000, 3000, 0))
    }

    @Test
    fun targetWidthAndLongEdgeUseTheLargerSample() {
        // 目标宽度 264 需要 16 倍采样；长边 6000 在 16 倍后已低于上限。
        assertEquals(16, coverSampleSize(4000, 6000, 264))
        // 目标宽度只要 4 倍，但 10000px 长边强制 8 倍，取更大的采样。
        assertEquals(8, coverSampleSize(4000, 10000, 1000))
    }

    @Test
    fun invalidDimensionsDoNotSample() {
        assertEquals(1, coverSampleSize(0, 0, 264))
        assertEquals(1, coverSampleSize(-1, 100, 264))
    }
}
