package com.example.hyperreader.ui.cover

import com.example.hyperreader.ui.UiDimens
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.example.hyperreader.Wenku8Application
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun rememberCoverRepository(): CoverRepository {
    val context = LocalContext.current
    return remember { (context.applicationContext as Wenku8Application).coverRepository }
}

/**
 * 网络封面。加载中与失败都显示主题色占位，不阻塞页面。
 * @param targetWidth 布局实际宽度（dp）；内部乘屏幕密度得到像素，null 表示按原图加载。
 */
@Composable
fun CoverImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    targetWidth: Dp? = null,
) {
    val repository = rememberCoverRepository()
    val density = LocalDensity.current.density
    val targetPx = coverTargetWidthPx(targetWidth?.value, density)
    val key = remember(url) { url?.trim()?.takeIf { it.isNotEmpty() }?.let(repository::normalize) }

    var bitmap by remember(key, targetPx) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(key, targetPx) { mutableStateOf(false) }

    LaunchedEffect(key, targetPx) {
        if (key == null) return@LaunchedEffect
        // 不在组合期同步解码（大图首帧会卡主线程）；load 在 IO 线程先查内存再查磁盘。
        val loaded = repository.load(key, targetPx)
        bitmap = loaded
        failed = loaded == null
    }

    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(MiuixTheme.colorScheme.background).padding(UiDimens.spaceXXS),
            contentAlignment = Alignment.Center,
        ) {
            // 加载中只画占位底色：封面轨道快速滑动时避免每张卡都排版一段文字。
            if (key == null || failed) {
                Text(
                    text = if (key == null) "无封面" else "加载失败",
                    fontSize = UiDimens.captionSmall,
                    textAlign = TextAlign.Center,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                )
            }
        }
    }
}
