package dev.auvia

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class NetworkPolicyTest {
    private val request = Request.Builder().url("https://example.invalid/").build()
    private fun synthetic(request: Request): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body("test".toResponseBody()).build()

    @Test fun offlineBlocksBeforeTransportAndExistingClientCanResume() {
        val policy = NetworkPolicy()
        val transport = AtomicInteger()
        val client = policy.builder().addInterceptor { chain ->
            transport.incrementAndGet()
            synthetic(chain.request())
        }.build()
        assertTrue(runCatching { client.newCall(request).execute() }.exceptionOrNull() is IOException)
        assertEquals(0, transport.get())
        policy.setOffline(false)
        client.newCall(request).execute().use { assertEquals("test", it.body!!.string()) }
        assertEquals(1, transport.get())
        policy.setOffline(true)
        assertTrue(runCatching { client.newCall(request).execute() }.exceptionOrNull() is IOException)
        assertEquals(1, transport.get())
    }

    @Test fun switchingOfflineCancelsCallsInProgress() {
        val policy = NetworkPolicy(false)
        val began = CountDownLatch(1)
        val release = CountDownLatch(1)
        val client = policy.builder().addInterceptor { chain ->
            began.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            if (chain.call().isCanceled()) throw IOException("Canceled")
            synthetic(chain.request())
        }.build()
        val call = client.newCall(request)
        val worker = Thread { runCatching { call.execute().close() } }
        worker.start()
        try {
            assertTrue(began.await(5, TimeUnit.SECONDS))
            policy.setOffline(true)
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
            worker.join(5000)
        }
        assertFalse(worker.isAlive)
    }
}
