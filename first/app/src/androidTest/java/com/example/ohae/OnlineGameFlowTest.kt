package com.example.ohae

import android.app.Application
import android.os.SystemClock
import android.view.View
import android.widget.GridLayout
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.MatchRepository
import com.example.ohae.online.OnlineApi
import com.example.ohae.online.OnlineViewModel
import com.example.ohae.ui.GameCellButton
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.hamcrest.Matcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class OnlineGameFlowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime()+8000
        while (SystemClock.elapsedRealtime() < deadline) { if (condition()) return; SystemClock.sleep(20) }
        assertTrue("Condition not reached", condition())
    }
    private fun cell(index: Int) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(GridLayout::class.java)
        override fun getDescription() = "Press online cell $index"
        override fun perform(controller: UiController, view: View) { (view as GridLayout).getChildAt(index).performClick(); controller.loopMainThreadUntilIdle() }
    }

    @Test fun fiveByFiveOnlineBoardStaysInPlaceRestoresOnRotationAndSavesDisconnectResult() {
        val id = UUID.randomUUID().toString()
        val cacheName = "online-ui-test-${UUID.randomUUID()}.json"
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager).build()
        val peer = AtomicReference<WebSocket>()
        val repository = MatchRepository.get(app)
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false); server.start()
            val snapshot = AtomicReference(OnlineFixtures.snapshot(id = id, size = 5, state = "WAITING", version = 2))
            val afterX="_".repeat(24)+"X"
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.path == "/v1/rooms" -> MockResponse().setResponseCode(201).setBody(OnlineFixtures.snapshot(id = id, size = 5, state = "WAITING", version = 1))
                    request.path?.endsWith("/events") == true -> MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) { peer.set(webSocket); webSocket.send(snapshot.get()) }
                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
                    })
                    request.path?.endsWith("/moves") == true -> {
                        assertEquals(24,org.json.JSONObject(request.body.readUtf8()).getInt("cell"))
                        snapshot.set(OnlineFixtures.snapshot(id = id,size=5,board=afterX,moves="o",version=4))
                        MockResponse().setBody(snapshot.get())
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    lateinit var model: OnlineViewModel
                    scenario.onActivity { activity ->
                        model = ViewModelProvider(activity, object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T = OnlineViewModel(app,
                                OnlineApi(server.url("/").toString().trimEnd('/'), client), cacheName) as T
                        })[OnlineViewModel::class.java]
                    }
                    onView(withId(R.id.play)).perform(scrollTo(), click())
                    onView(withId(R.id.size_five)).perform(scrollTo(), click())
                    onView(withId(R.id.online)).perform(scrollTo(), click())
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.loaded }; ready }
                    onView(withId(R.id.online_create)).perform(scrollTo(), click())
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.connected && it.findViewById<View>(R.id.board)!=null }; ready }
                    onView(withId(R.id.turn)).check(matches(withText(R.string.online_waiting)))
                    snapshot.set(OnlineFixtures.snapshot(id = id, size = 5, version = 3)); peer.get()!!.send(snapshot.get())
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.acceptsInput }; ready }
                    onView(withId(R.id.board)).perform(scrollTo())
                    var top=0
                    scenario.onActivity { activity ->
                        val grid=activity.findViewById<GridLayout>(R.id.board)
                        assertEquals(25,grid.childCount)
                        val xy=IntArray(2); grid.getLocationOnScreen(xy); top=xy[1]
                    }
                    onView(withId(R.id.board)).perform(cell(24))
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.room?.moves=="o" }; ready }
                    scenario.onActivity { activity ->
                        val grid=activity.findViewById<GridLayout>(R.id.board)
                        assertEquals('X',(grid.getChildAt(24) as GameCellButton).mark)
                        val xy=IntArray(2); grid.getLocationOnScreen(xy); assertEquals(top,xy[1])
                    }
                    scenario.recreate()
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.connected }; ready }
                    onView(withId(R.id.board)).perform(scrollTo())
                    scenario.onActivity { activity ->
                        val grid=activity.findViewById<GridLayout>(R.id.board)
                        assertEquals(25,grid.childCount); assertEquals('X',(grid.getChildAt(24) as GameCellButton).mark)
                    }
                    val afterO="O"+"_".repeat(23)+"X"
                    snapshot.set(OnlineFixtures.snapshot(id=id,size=5,board=afterO,moves="o0",version=5)); peer.get()!!.send(snapshot.get())
                    waitFor { var ready=false; scenario.onActivity { ready=model.current.room?.moves=="o0" }; ready }
                    onView(withId(R.id.turn)).perform(scrollTo()).check(matches(withText(R.string.your_turn)))
                    snapshot.set(OnlineFixtures.snapshot(id=id,size=5,state="FINISHED",board=afterO,moves="o0",version=6,winner="X",reason="DISCONNECT")); peer.get()!!.send(snapshot.get())
                    waitFor { var ready=false; scenario.onActivity { ready=repository.history.value?.any { it.id==id }==true }; ready }
                    onView(withId(R.id.turn)).check(matches(withText(R.string.win_title)))
                    onView(withId(R.id.online_hint)).perform(scrollTo()).check(matches(withText(R.string.online_disconnect_win)))
                    scenario.onActivity {
                        val record=repository.history.value!!.first { it.id==id }
                        assertEquals("ONLINE",record.mode); assertEquals("X",record.playerMark)
                        assertEquals("DISCONNECT",record.endReason); assertEquals("o0",record.moves)
                    }
                    onView(withId(R.id.online_new_room)).perform(scrollTo(),click())
                    waitFor { var ready=false; scenario.onActivity { ready=!model.current.hasSession }; ready }
                    onView(withId(R.id.online_create)).perform(scrollTo()).check(matches(isEnabled()))
                }
            } finally {
                val deleted=CountDownLatch(1); repository.delete(id) { deleted.countDown() }
                assertTrue(deleted.await(5,TimeUnit.SECONDS))
                client.dispatcher.cancelAll(); client.connectionPool.evictAll()
                File(app.noBackupFilesDir,cacheName).delete()
            }
        }
    }
}
