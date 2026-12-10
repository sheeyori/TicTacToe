package com.example.ohae

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ohae.online.OnlineApi
import com.example.ohae.online.OnlineViewModel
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
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class OnlineSessionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }
    private fun waitFor(condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime()+8000
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return
            SystemClock.sleep(20)
        }
        assertTrue("Condition not reached in eight seconds", condition())
    }
    private fun owner() = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    private fun model(owner: ViewModelStoreOwner, api: OnlineApi, cache: String, beforeReset: (() -> Unit)? = null): OnlineViewModel = main {
        ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = OnlineViewModel(app, api, cache).also {
                if (beforeReset != null) it.beforeStatisticsReset(beforeReset)
            } as T
        })[OnlineViewModel::class.java]
    }

    @Test fun roomSurvivesModelRecreationAndIgnoresOlderSnapshotAfterMove() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        fun client() = OkHttpClient.Builder().sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager)
            .callTimeout(5, TimeUnit.SECONDS).build()
        val cacheName = "online-test-${UUID.randomUUID()}.json"
        val file = File(app.noBackupFilesDir, cacheName)
        val firstOwner = owner(); val secondOwner = owner()
        val id = UUID.randomUUID().toString()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false); server.start()
            val url = server.url("/").toString().trimEnd('/')
            val peer = AtomicReference<WebSocket>()
            fun upgrade(snapshot: String) = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { peer.set(webSocket); webSocket.send(snapshot) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
            })
            server.enqueue(MockResponse().setResponseCode(201).setBody(OnlineFixtures.snapshot(id = id, size = 5, state = "WAITING", version = 1)))
            server.enqueue(upgrade(OnlineFixtures.snapshot(id = id, size = 5, state = "WAITING", version = 2)))
            try {
                val first = model(firstOwner, OnlineApi(url, client()), cacheName)
                main { first.attach() }
                waitFor { main { first.current.loaded } }
                main { first.create(5) }
                waitFor { main { first.current.connected && first.current.room?.version == 2L } }
                peer.get()!!.send(OnlineFixtures.snapshot(id = id, size = 5, version = 3))
                waitFor { main { first.current.acceptsInput } }
                val board = "_".repeat(24)+"X"
                server.enqueue(MockResponse().setBody(OnlineFixtures.snapshot(id = id, size = 5, board = board, moves = "o", version = 4)))
                main { first.play(24) }
                waitFor { main { first.current.room?.moves == "o" } }
                peer.get()!!.send(OnlineFixtures.snapshot(id = id, size = 5, state = "WAITING", version = 2))
                SystemClock.sleep(100)
                assertEquals(4L, main { first.current.room!!.version })
                waitFor { runCatching { JSONObject(file.readText()).getJSONObject("session").getString("snapshot").contains("\"moves\":\"o\"") }.getOrDefault(false) }
                val originalToken = JSONObject(file.readText()).getJSONObject("session").getString("token")
                assertTrue(originalToken.matches(Regex("[A-Za-z0-9_-]{43}")))
                val create = server.takeRequest(3, TimeUnit.SECONDS)!!
                val events = server.takeRequest(3, TimeUnit.SECONDS)!!
                val move = server.takeRequest(3, TimeUnit.SECONDS)!!
                assertEquals("/v1/rooms", create.path); assertEquals("/v1/rooms/ABCDEF/events", events.path)
                val command = JSONObject(move.body.readUtf8())
                assertEquals(24, command.getInt("cell")); assertEquals(3L, command.getLong("expected_version"))
                UUID.fromString(command.getString("request_id"))
                main { firstOwner.viewModelStore.clear() }
                server.enqueue(upgrade(OnlineFixtures.snapshot(id = id, size = 5, board = board, moves = "o", version = 5)))
                val resetReady = java.util.concurrent.CountDownLatch(1)
                val second = model(secondOwner, OnlineApi(url, client()), cacheName) { resetReady.countDown() }
                assertTrue(resetReady.await(5, TimeUnit.SECONDS))
                // Reset requested before cache loading must preserve the room's credentials.
                assertEquals(originalToken, JSONObject(file.readText()).getJSONObject("session").getString("token"))
                main { second.attach() }
                waitFor { main { second.current.connected && second.current.room?.version == 5L } }
                assertEquals("o", main { second.current.room!!.moves })
                val resumed = server.takeRequest(3, TimeUnit.SECONDS)!!
                assertEquals("/v1/rooms/ABCDEF/events", resumed.path)
                assertEquals("Bearer $originalToken", resumed.getHeader("Authorization"))
            } finally {
                main { firstOwner.viewModelStore.clear(); secondOwner.viewModelStore.clear() }
                // Only the test's uniquely named no-backup file is removed.
                file.delete(); File(file.path+".bak").delete(); File(file.path+".new").delete()
            }
        }
    }
}
