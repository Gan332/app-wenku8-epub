package com.example.hyperreader

import com.example.hyperreader.core.validateMiSansDownloadUrl
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MiSans 下载地址的信任边界。
 *
 * 下载器只应访问本仓库 `font-misans` 资产，且必须经 gh-proxy.org；
 * 其他仓库、其他标签、明文 HTTP 与直连 GitHub 都要在发起请求前拒绝。
 */
class MiSansFontRepositoryTest {

    @Test
    fun acceptsProxyAndV4ProxyForFontAsset() {
        val direct = "https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf"
        assertEquals("gh-proxy.org", validateMiSansDownloadUrl("https://gh-proxy.org/$direct").host)
        assertEquals("v4.gh-proxy.org", validateMiSansDownloadUrl("https://v4.gh-proxy.org/$direct").host)
    }

    @Test
    fun rejectsPlainHttpDirectAndForeignRepositories() {
        rejected("http://gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf")
        rejected("https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf")
        rejected("https://gh-proxy.org/https://github.com/evil/app-wenku8-epub/releases/download/font-misans/misansvf.ttf")
        rejected("https://gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/ci-latest/misansvf.ttf")
        rejected("https://gh-proxy.org/https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/other.ttf")
        rejected("https://example.com/https://github.com/Gan332/app-wenku8-epub/releases/download/font-misans/misansvf.ttf")
    }

    private fun rejected(raw: String) {
        val error = runCatching { validateMiSansDownloadUrl(raw) }.exceptionOrNull()
        assertTrue("$raw 应被拒绝", error is IOException)
    }
}
