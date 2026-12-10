package com.example.ohae

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.online.OnlineApi
import com.example.ohae.online.OnlineError
import com.example.ohae.online.OnlineRoom
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class OnlineApiTest {
    private fun fixture(test: (MockWebServer, OkHttpClient) -> Unit) {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false); server.start()
            val client = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
                .callTimeout(5, TimeUnit.SECONDS).build()
            try { test(server, client) } finally { client.dispatcher.cancelAll(); client.connectionPool.evictAll() }
        }
    }

    @Test fun httpsCommandsSendTokenInHeaderAndBodyWithoutPuttingItInUrl() = fixture { server, client ->
        server.enqueue(MockResponse().setResponseCode(201).setBody(OnlineFixtures.snapshot(state = "WAITING")))
        val api = OnlineApi(server.url("/").toString().trimEnd('/'), client)
        val latch = CountDownLatch(1); var result: Result<OnlineRoom>? = null
        val token = "x".repeat(43)
        api.command("/v1/rooms", token, JSONObject().put("board_size", 3).put("token", token)) { result = it; latch.countDown() }
        assertTrue(latch.await(8, TimeUnit.SECONDS)); assertTrue(result!!.isSuccess)
        val request = server.takeRequest(3, TimeUnit.SECONDS)!!
        assertEquals("/v1/rooms", request.path); assertEquals("Bearer $token", request.getHeader("Authorization"))
        assertEquals(token, JSONObject(request.body.readUtf8()).getString("token"))
        api.close()
    }

    @Test fun serverConflictPreservesMachineReadableReason() = fixture { server, client ->
        server.enqueue(MockResponse().setResponseCode(409).setBody("{\"error\":\"STALE_VERSION\"}"))
        val api = OnlineApi(server.url("/").toString().trimEnd('/'), client)
        val latch = CountDownLatch(1); var failure: Throwable? = null
        api.command("/v1/rooms/ABCDEF/moves", "x".repeat(43), JSONObject().put("cell", 0)) { failure = it.exceptionOrNull(); latch.countDown() }
        assertTrue(latch.await(8, TimeUnit.SECONDS))
        assertEquals("STALE_VERSION", (failure as OnlineError).code); assertEquals(409, (failure as OnlineError).status)
        api.close()
    }

    @Test fun authenticatedWebSocketReceivesSnapshotAndSendsHeartbeat() = fixture { server, client ->
        val ping = CountDownLatch(1)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(OnlineFixtures.snapshot()) }
            override fun onMessage(webSocket: WebSocket, text: String) { if (text == "{\"type\":\"ping\"}") ping.countDown() }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        }))
        val state = CountDownLatch(1)
        val api = OnlineApi(server.url("/").toString().trimEnd('/'), client)
        val token = "x".repeat(43)
        val ws = api.events("ABCDEF", token, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                assertEquals("ABCDEF", OnlineRoom.parse(text).code); state.countDown(); webSocket.send("{\"type\":\"ping\"}")
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        })
        assertTrue(state.await(8, TimeUnit.SECONDS)); assertTrue(ping.await(3, TimeUnit.SECONDS))
        val request = server.takeRequest(3, TimeUnit.SECONDS)!!
        assertEquals("/v1/rooms/ABCDEF/events", request.path); assertEquals("Bearer $token", request.getHeader("Authorization"))
        ws.close(1000, "test complete"); api.close()
    }

    @Test fun productionClientRejectsUntrustedCertificate() = fixture { server, _ ->
        server.enqueue(MockResponse().setBody(OnlineFixtures.snapshot()))
        val api = OnlineApi(server.url("/").toString().trimEnd('/'))
        val latch = CountDownLatch(1); var failed = false
        api.command("/v1/rooms/ABCDEF", "x".repeat(43), null) { failed = it.isFailure; latch.countDown() }
        assertTrue(latch.await(18, TimeUnit.SECONDS)); assertTrue(failed)
        api.close()
    }
}
