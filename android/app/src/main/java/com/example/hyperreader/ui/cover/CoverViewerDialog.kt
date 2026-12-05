package com.example.hyperreader.ui.cover

import com.example.hyperreader.ui.UiDimens
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import kotlin.math.abs

/**
 * 封面全屏预览。缩放手势自行实现，不引入 panpf 等重依赖：
 * - 双指缩放 + 拖动
 * - 双击在 1x / 2.5x 之间切换
 * - 平移量按缩放比例夹紧，避免图片被拖出屏幕
 */
@Composable
fun CoverViewerDialog(
    url: String?,
    title: String,
    onDismiss: () -> Unit,
) {
    val repository = rememberCoverRepository()
    val key = remember(url) { url?.trim()?.takeIf { it.isNotEmpty() }?.let(repository::normalize) }
    var bitmap by remember(key) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(key) { mutableStateOf(false) }
    var retryToken by remember(key) { mutableIntStateOf(0) }

    LaunchedEffect(key, retryToken) {
        if (key == null) {
            bitmap = null
            failed = false
            return@LaunchedEffect
        }
        bitmap = null
        failed = false
        val loaded = repository.load(key)
        bitmap = loaded
        failed = loaded == null
    }

    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    fun clampOffset(candidate: Offset, currentScale: Float) = Offset(
        x = candidate.x.coerceIn(-MAX_PAN, MAX_PAN) * currentScale.coerceAtLeast(1f),
        y = candidate.y.coerceIn(-MAX_PAN, MAX_PAN) * currentScale.coerceAtLeast(1f),
    )

    BackHandler(onBack = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            when {
                image != null -> Image(
                    bitmap = image,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                        .pointerInput(url) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                                scale = next
                                offset = clampOffset(offset + pan, next)
                            }
                        }
                        .pointerInput(url) {
                            detectTapGestures(
                                onDoubleTap = { if (abs(scale - 1f) < 0.01f) scale = 2.5f else reset() },
                            )
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
                key == null -> Text("无封面", color = Color.White, fontSize = UiDimens.body)
                failed -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(UiDimens.spaceS),
                ) {
                    Text("封面加载失败", color = Color.White, fontSize = UiDimens.body)
                    TextButton(
                        text = "重试",
                        onClick = { retryToken += 1 },
                        modifier = Modifier.heightIn(min = UiDimens.touchMin),
                    )
                }
                else -> Text("正在加载封面…", color = Color.White, fontSize = UiDimens.body)
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(UiDimens.spaceXS).size(UiDimens.touchMin),
            ) {
                Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1), contentDescription = "关闭", tint = Color.White)
            }
        }
    }
}

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val MAX_PAN = 2000f
