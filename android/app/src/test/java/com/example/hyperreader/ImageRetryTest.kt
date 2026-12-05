package com.example.hyperreader

import com.example.hyperreader.core.Wenku8Exception
import com.example.hyperreader.ui.cover.ImageDecodeFailure
import com.example.hyperreader.ui.cover.isTransientImageError
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 图片下载重试口径：瞬时错误重试一次，永久错误与取消不重试（AGENTS §4.7）。 */
class ImageRetryTest {

    @Test
    fun transientNetworkAndDecodeErrorsAreRetried() {
        listOf(
            "UPSTREAM_UNAVAILABLE",
            "UPSTREAM_RATE_LIMIT",
            "UPSTREAM_TLS",
            "DNS_ERROR",
            "EMPTY_RESPONSE",
            "BAD_REDIRECT",
        ).forEach { code ->
            assertTrue(code, isTransientImageError(Wenku8Exception("x", code)))
        }
        assertTrue(isTransientImageError(IOException("boom")))
        assertTrue(isTransientImageError(ImageDecodeFailure()))
    }

    @Test
    fun permanentErrorsAreNotRetried() {
        listOf(
            "UNSUPPORTED_IMAGE",
            "UNSUPPORTED_HOST",
            "UPSTREAM_HTTP_ERROR",
            "UPSTREAM_CHALLENGE",
            "RESOURCE_TOO_LARGE",
        ).forEach { code ->
            assertFalse(code, isTransientImageError(Wenku8Exception("x", code)))
        }
        assertFalse(isTransientImageError(IllegalArgumentException("bad")))
    }

    @Test
    fun cancellationIsNeverRetried() {
        assertFalse(isTransientImageError(CancellationException("cancelled")))
    }
}
