package com.example.hyperreader.ui.cover

import kotlin.math.roundToInt

/** 封面/插图解码的最长边上限，避免原图过大时 OOM。 */
internal const val COVER_MAX_DECODE_EDGE_PX = 2048

/**
 * 布局宽度（dp）→ 解码目标宽度（px）。
 *
 * [CoverImage.targetWidth] 传的是**布局实际宽度**，这里才乘 density；
 * 调用方不要再把 3x 像素值当 dp 传进来。
 */
internal fun coverTargetWidthPx(targetWidthDp: Float?, density: Float): Int {
    if (targetWidthDp == null || targetWidthDp <= 0f || density <= 0f) return 0
    return (targetWidthDp * density).roundToInt().coerceAtLeast(1)
}

/**
 * 计算 BitmapFactory 的 inSampleSize：
 * - [targetWidthPx] > 0 时保证解码宽度不小于目标宽度；
 * - 同时把最长边压到 [maxEdgePx] 以内，防止大图 OOM。
 */
internal fun coverSampleSize(
    outWidth: Int,
    outHeight: Int,
    targetWidthPx: Int,
    maxEdgePx: Int = COVER_MAX_DECODE_EDGE_PX,
): Int {
    if (outWidth <= 0 || outHeight <= 0) return 1
    var sample = 1
    if (targetWidthPx > 0) {
        while (outWidth / (sample * 2) >= targetWidthPx) sample *= 2
    }
    val maxEdge = maxEdgePx.coerceAtLeast(1)
    val longSide = maxOf(outWidth, outHeight)
    while (longSide / sample > maxEdge) sample *= 2
    return sample
}
