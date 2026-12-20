package com.example.hyperreader.core

import android.content.Context
import android.graphics.Typeface
import com.example.hyperreader.BuildConfig
import com.xyreader.core.NovelFonts
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** MiSans 下载状态；[downloaded] 为 true 时应用界面与阅读器才启用该字体。 */
data class MiSansFontState(
    val downloaded: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val error: String? = null,
)

/**
 * 可选 MiSans 字体下载。
 *
 * MiSans 不再随 APK 打包（约 19 MB，占旧 APK 七成），改为用户按需下载：
 * 资产托管在本仓库的 `font-misans` Release，经 gh-proxy.org 下载。
 *
 * 与其他非 wenku8 链路一样使用**独立** OkHttp 客户端，不经过 [Wenku8HttpClient]，
 * 也不携带任何会话 Cookie。下载先写 `.part`，校验大小、SHA-256 与 Typeface
 * 可用性后才原子改名，避免半截文件被当成有效字体。
 */
class MiSansFontRepository(context: Context) {
    private val appContext = context.applicationContext
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .followRedirects(true)
        .build()
    private val lock = Any()
    private var inFlight = false

    private val _state = MutableStateFlow(MiSansFontState(downloaded = NovelFonts.hasMisans(appContext)))
    val state: StateFlow<MiSansFontState> = _state.asStateFlow()

    /** 重新读取磁盘状态（用户从系统文件管理器删除后调用）。 */
    fun refresh() {
        _state.value = _state.value.copy(downloaded = NovelFonts.hasMisans(appContext))
    }

    /** 下载并校验字体；已在下载时返回 false。成功与否见 [state]。 */
    suspend fun download(): Boolean {
        synchronized(lock) {
            if (inFlight) return false
            inFlight = true
        }
        _state.value = MiSansFontState(downloaded = NovelFonts.hasMisans(appContext), downloading = true)
        var success = false
        try {
            withContext(Dispatchers.IO) {
                var lastError: Throwable? = null
                for (url in MISANS_DOWNLOAD_URLS) {
                    try {
                        fetchTo(NovelFonts.misansFile(appContext), url)
                        lastError = null
                        break
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        lastError = error
                    }
                }
                lastError?.let { throw it }
            }
            success = true
            _state.value = MiSansFontState(downloaded = true)
        } catch (cancelled: CancellationException) {
            _state.value = MiSansFontState(downloaded = NovelFonts.hasMisans(appContext))
            throw cancelled
        } catch (error: Throwable) {
            _state.value = MiSansFontState(
                downloaded = NovelFonts.hasMisans(appContext),
                error = error.message ?: "字体下载失败。",
            )
        } finally {
            synchronized(lock) { inFlight = false }
        }
        return success
    }

    /** 删除已下载字体；下载进行中返回 false。 */
    fun delete(): Boolean {
        synchronized(lock) {
            if (inFlight) return false
        }
        val file = NovelFonts.misansFile(appContext)
        val deleted = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        _state.value = MiSansFontState(
            downloaded = NovelFonts.hasMisans(appContext),
            error = if (deleted) null else "删除字体失败，请稍后重试。",
        )
        return deleted
    }

    private fun fetchTo(target: File, rawUrl: String) {
        _state.value = _state.value.copy(progress = 0)
        val directory = target.parentFile ?: throw IOException("字体目录不可用。")
        if (!directory.exists() && !directory.mkdirs()) throw IOException("无法创建字体目录。")
        val temp = File(directory, target.name + ".part")
        temp.delete()
        try {
            val request = Request.Builder()
                .url(validateMiSansDownloadUrl(rawUrl))
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("字体下载失败：HTTP ${response.code}")
                val body = response.body ?: throw IOException("字体下载失败：响应为空。")
                val total = body.contentLength().takeIf { it > 0 } ?: MISANS_FONT_SIZE
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        var lastPercent = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            val percent = ((copied * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _state.value = _state.value.copy(progress = percent)
                            }
                        }
                    }
                }
            }
            if (temp.length() != MISANS_FONT_SIZE) throw IOException("字体下载失败：文件大小不正确。")
            if (!sha256Of(temp).equals(MISANS_FONT_SHA256, ignoreCase = true)) {
                throw IOException("字体下载失败：SHA-256 校验不通过。")
            }
            runCatching { Typeface.createFromFile(temp) }
                .getOrElse { throw IOException("字体下载失败：文件不是有效字体。") }
            if (target.exists() && !target.delete()) throw IOException("字体下载失败：无法替换旧文件。")
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
    }

    private companion object {
        val USER_AGENT = "HyperReader/${BuildConfig.VERSION_NAME}"
        const val MISANS_PROXY_URL =
            "https://gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf"
        const val MISANS_PROXY_URL_V4 =
            "https://v4.gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf"
        val MISANS_DOWNLOAD_URLS = listOf(MISANS_PROXY_URL, MISANS_PROXY_URL_V4)
    }
}

internal const val MISANS_FONT_SIZE = 20_093_424L
internal const val MISANS_FONT_SHA256 = "0ddef90648998900175cfdca9a6f087a2544c182f130b0ad4f7e94a03a115e79"

private val MISANS_ASSET_SEGMENTS =
    listOf("Gan332", "app-wenku8-epub", "releases", "download", "font-misans", "misansvf.ttf")

/**
 * 只接受经 gh-proxy.org / v4.gh-proxy.org 转发、且内嵌地址严格指向本仓库
 * `font-misans` 资产的 HTTPS 地址，避免下载器变成任意 URL 代理。
 */
internal fun validateMiSansDownloadUrl(raw: String): HttpUrl {
    val url = raw.toHttpUrlOrNull() ?: throw IOException("字体下载地址无效。")
    if (url.scheme != "https") throw IOException("字体下载地址必须使用 HTTPS。")
    if (url.host != "gh-proxy.org" && url.host != "v4.gh-proxy.org") {
        throw IOException("字体下载地址必须经 gh-proxy.org。")
    }
    val embedded = raw
        .removePrefix(APP_UPDATE_PROXY_PREFIX)
        .removePrefix(APP_UPDATE_PROXY_PREFIX_V4)
        .toHttpUrlOrNull()
        ?: throw IOException("字体下载地址无效。")
    if (embedded.scheme != "https" || embedded.host != "github.com") {
        throw IOException("字体下载地址不受信任。")
    }
    if (embedded.pathSegments != MISANS_ASSET_SEGMENTS) {
        throw IOException("字体下载地址不受信任。")
    }
    return url
}
