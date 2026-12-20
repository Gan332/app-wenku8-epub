package com.example.hyperreader

import com.example.hyperreader.core.isTransientIoError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class NetworkResilienceTest {

    @Test
    fun transientConnectionFailuresAreRetried() {
        assertTrue(isTransientIoError(SocketTimeoutException("read timed out")))
        assertTrue(isTransientIoError(SocketException("connection reset")))
        assertTrue(isTransientIoError(ConnectException("connection refused")))
    }

    @Test
    fun permanentFailuresAreNotRetried() {
        assertFalse(isTransientIoError(UnknownHostException("no such host")))
        assertFalse(isTransientIoError(SSLHandshakeException("handshake failed")))
        assertFalse(isTransientIoError(IOException("Canceled")))
    }
}
