package com.example.ohae.online

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchRepository
import okhttp3.Call
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.Executors

data class OnlineState(
    val loaded: Boolean = false, val room: OnlineRoom? = null, val hasSession: Boolean = false,
    val busy: Boolean = false, val connected: Boolean = false, val error: String? = null,
    val storageError: Boolean = false, val saving: Boolean = false,
    val now: Long = System.currentTimeMillis()
) {
    val acceptsInput get() = connected && !busy && room?.let { it.state == "ACTIVE" && it.bothConnected && it.turn == it.you } == true
}

/** Activity-scoped connection. A private no-backup file restores room credentials and pending results. */
class OnlineViewModel @JvmOverloads constructor(application: Application,
    private val api: OnlineApi = OnlineApi(), cacheName: String = "online-session.json") : AndroidViewModel(application) {
    private val main = Handler(Looper.getMainLooper())
    private val disk = Executors.newSingleThreadExecutor()
    private val cache = AtomicFile(File(application.noBackupFilesDir, cacheName))
    private val repository = MatchRepository.get(application)
    private val mutable = MutableLiveData(OnlineState())
    val state: LiveData<OnlineState> = mutable
    val current get() = mutable.value!!
    private var session: JSONObject? = null
    private val pending = linkedMapOf<String, MatchEntity>()
    private val saving = mutableSetOf<String>()
    private var socket: WebSocket? = null
    private var call: Call? = null
    private var epoch = 0
    private var screens = 0
    private var stopped = false
    private var reconnectDelay = 2000L
    private var lastMessage = 0L
    private var serverOffset = 0L
    private val reconnect = Runnable { connect() }
    private val detach = Runnable { if (screens == 0) suspendConnection() }
    private val heartbeat = object : Runnable {
        override fun run() {
            if (stopped || screens == 0) return
            val ws = socket
            if (ws != null && SystemClock.elapsedRealtime()-lastMessage > 25_000) connectionLost()
            else ws?.send("{\"type\":\"ping\"}")
            publish()
            main.postDelayed(this, 10_000)
        }
    }
    private val countdown = object : Runnable {
        override fun run() { if (!stopped && screens > 0) { publish(); main.postDelayed(this, 1000) } }
    }

    init {
        disk.execute {
            val restored = runCatching {
                try { JSONObject(cache.readFully().toString(Charsets.UTF_8)) }
                catch (_: java.io.FileNotFoundException) { JSONObject() }
            }
            main.post {
                if (stopped) return@post
                restored.onSuccess { value ->
                    session = value.optJSONObject("session")?.takeIf { it.optString("code").isNotEmpty() }
                    val records = value.optJSONArray("pending") ?: JSONArray()
                    repeat(records.length()) { i -> runCatching { decodeRecord(records.getJSONObject(i)) }.getOrNull()?.let { pending[it.id] = it } }
                    val room = session?.optString("snapshot")?.takeIf { it.isNotEmpty() }?.let { runCatching { OnlineRoom.parse(it) }.getOrNull() }
                    mutable.value = current.copy(loaded = true, room = room, hasSession = session != null)
                }.onFailure { mutable.value = current.copy(loaded = true, storageError = true) }
                flushResults()
                if (screens > 0) resume()
            }
        }
    }

    private fun publish() {
        mutable.value = current.copy(hasSession = session != null, saving = pending.isNotEmpty(), now = System.currentTimeMillis()+serverOffset)
    }

    fun attach() { screens++; main.removeCallbacks(detach); if (current.loaded) resume() }
    fun detach() { screens = maxOf(0, screens-1); main.postDelayed(detach, 500) }
    private fun resume() {
        main.removeCallbacks(heartbeat); main.postDelayed(heartbeat, 10_000)
        main.removeCallbacks(countdown); main.post(countdown)
        if (session?.optString("code").isNullOrEmpty()) return
        if (session?.optBoolean("joining") == true) retry() else connect()
    }
    private fun suspendConnection() {
        main.removeCallbacks(heartbeat); main.removeCallbacks(countdown); main.removeCallbacks(reconnect)
        val old = socket; socket = null; old?.close(1000, "background")
        mutable.value = current.copy(connected = false)
    }

    private fun persist(done: (Boolean) -> Unit = {}) {
        val data = JSONObject().put("session", session ?: JSONObject.NULL)
            .put("pending", JSONArray().also { array -> pending.values.forEach { array.put(encodeRecord(it)) } }).toString().toByteArray()
        disk.execute {
            var stream: java.io.FileOutputStream? = null
            val success = runCatching {
                stream = cache.startWrite(); stream!!.write(data); cache.finishWrite(stream)
            }.onFailure { cache.failWrite(stream) }.isSuccess
            main.post { if (!stopped) { if (!success) mutable.value = current.copy(storageError = true); done(success) } }
        }
    }

    fun create(size: Int) {
        if (!current.loaded || current.busy || session != null) return
        require(size in 3..5)
        startSession("", false)
        val key = epoch; val token = session!!.getString("token")
        persist { ok ->
            if (key != epoch) return@persist
            if (!ok) { session = null; mutable.value = current.copy(busy = false); publish(); return@persist }
            request("/v1/rooms", token, JSONObject().put("board_size", size).put("token", token), key) { result ->
                result.onSuccess { room ->
                    if (room.winLength != size) {
                        api.command("/v1/rooms/${room.code}/leave", token, JSONObject()) { }
                        session = null; persist(); fail(OnlineError("RULES_UPDATE_REQUIRED"))
                    } else { session!!.put("code", room.code); accept(room); connect() }
                }
                    .onFailure { session = null; persist(); fail(it) }
            }
        }
    }

    fun join(rawCode: String) {
        if (!current.loaded || current.busy || session != null) return
        val code = rawCode.trim().uppercase(java.util.Locale.ROOT)
        if (!code.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{6}"))) {
            mutable.value = current.copy(error = "INVALID_CODE"); return
        }
        startSession(code, true)
        val key = epoch
        persist { ok -> if (key == epoch) { if (ok) performJoin() else { session = null; mutable.value = current.copy(busy = false); publish() } } }
    }

    private fun startSession(code: String, joining: Boolean) {
        epoch++; main.removeCallbacks(reconnect)
        val token = Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        session = JSONObject().put("code", code).put("token", token).put("joining", joining)
            .put("startedAt", System.currentTimeMillis()).put("queued", false)
        mutable.value = current.copy(room = null, busy = true, error = null, connected = false)
        publish()
    }

    private fun performJoin() {
        val s = session ?: return
        mutable.value = current.copy(busy = true, error = null)
        request("/v1/rooms/${s.getString("code")}/join", s.getString("token"), JSONObject().put("token", s.getString("token")), epoch) { result ->
            result.onSuccess { s.put("joining", false); accept(it); connect() }.onFailure {
                if (it is OnlineError && it.status in listOf(401, 404, 409, 422)) { session = null; persist() }
                fail(it)
            }
        }
    }

    private fun request(path: String, token: String, body: JSONObject?, key: Int, done: (Result<OnlineRoom>) -> Unit) {
        call = api.command(path, token, body) { result -> main.post { if (!stopped && key == epoch) { call = null; done(result) } } }
    }

    private fun fail(error: Throwable) {
        mutable.value = current.copy(busy = false, error = (error as? OnlineError)?.code ?: "NETWORK")
        publish()
    }

    private fun accept(room: OnlineRoom) {
        val old = current.room
        val s = session ?: return
        if (s.optString("code").isNotEmpty() && room.code != s.getString("code")) return
        if (old != null && (old.id != room.id || room.version < old.version)) return
        serverOffset = room.serverTime-System.currentTimeMillis()
        s.put("code", room.code).put("snapshot", room.json)
        mutable.value = current.copy(room = room, busy = false, error = null)
        if (room.state == "FINISHED" && !s.optBoolean("queued")) {
            room.record(s.getLong("startedAt"))?.let { pending[it.id] = it }
            s.put("queued", true)
        }
        persist { if (it) flushResults() }
        publish()
    }

    private fun flushResults() {
        pending.values.toList().forEach { record ->
            if (!saving.add(record.id)) return@forEach
            repository.save(record) { result ->
                if (stopped) return@save
                saving.remove(record.id)
                result.onSuccess { pending.remove(record.id); persist() }
                    .onFailure { mutable.value = current.copy(storageError = true) }
                publish()
            }
        }
    }

    fun beforeStatisticsReset(done: () -> Unit) {
        if (!current.loaded) {
            main.postDelayed({ if (!stopped) beforeStatisticsReset(done) }, 25)
            return
        }
        // Persist the cleared queue before the repository enqueues its deletion.
        // Already submitted saves precede that deletion on its single worker.
        pending.clear()
        if (current.room?.state == "FINISHED") session?.put("queued", true)
        persist { ok -> if (ok) done() }
        publish()
    }

    fun retry() {
        mutable.value = current.copy(error = null, storageError = false)
        persist { if (it) flushResults() }
        if (current.busy) return
        if (session?.optBoolean("joining") == true) performJoin() else {
            main.removeCallbacks(reconnect)
            if (socket != null) { val old = socket; socket = null; old?.cancel() }
            connect()
        }
    }

    private fun connect() {
        val s = session ?: return
        if (socket != null || screens == 0 || s.optString("code").isEmpty() || current.room?.terminal == true) return
        val key = epoch
        lastMessage = SystemClock.elapsedRealtime()
        socket = api.events(s.getString("code"), s.getString("token"), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                main.post {
                    if (stopped || epoch != key || socket !== webSocket) return@post
                    lastMessage = SystemClock.elapsedRealtime()
                    runCatching {
                        val event = JSONObject(text)
                        when (event.getString("type")) {
                            "state" -> {
                                val room = OnlineRoom.parse(text)
                                mutable.value = current.copy(connected = !room.terminal)
                                reconnectDelay = 2000
                                accept(room)
                            }
                            "error" -> { fail(OnlineError(event.getString("error"))); connectionLost() }
                            "pong" -> Unit
                            else -> throw IllegalArgumentException("Unknown event")
                        }
                    }.onFailure { mutable.value = current.copy(error = "PROTOCOL"); connectionLost() }
                }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)
            private fun lost(webSocket: WebSocket) { main.post { if (!stopped && epoch == key && socket === webSocket) connectionLost() } }
        })
    }

    private fun connectionLost() {
        val old = socket; socket = null; old?.cancel()
        mutable.value = current.copy(connected = false)
        if (screens > 0 && session != null && current.room?.terminal != true) {
            main.removeCallbacks(reconnect); main.postDelayed(reconnect, reconnectDelay)
            reconnectDelay = minOf(15_000, reconnectDelay*2)
        }
        publish()
    }

    fun play(cell: Int) {
        val room = current.room ?: return
        val s = session ?: return
        if (!current.acceptsInput || cell !in room.board.indices || room.board[cell] != '_') return
        mutable.value = current.copy(busy = true, error = null)
        request("/v1/rooms/${room.code}/moves", s.getString("token"), JSONObject()
            .put("cell", cell).put("request_id", UUID.randomUUID().toString()).put("expected_version", room.version), epoch) { result ->
            result.onSuccess(::accept).onFailure { error ->
                fail(error)
                // A lost response may still have committed the move. Read the
                // authoritative board before enabling another attempt.
                refresh()
            }
        }
    }

    private fun refresh() {
        val s = session ?: return
        mutable.value = current.copy(busy = true)
        request("/v1/rooms/${s.getString("code")}", s.getString("token"), null, epoch) { result ->
            result.onSuccess(::accept).onFailure { fail(it); connectionLost() }
        }
    }

    fun leave(done: () -> Unit) {
        val room = current.room
        if (room?.terminal == true) { clearCompleted(done); return }
        val s = session ?: return done()
        if (current.busy) return
        mutable.value = current.copy(busy = true, error = null)
        request("/v1/rooms/${s.getString("code")}/leave", s.getString("token"), JSONObject(), epoch) { result ->
            result.onSuccess { accept(it); clearCompleted(done) }.onFailure(::fail)
        }
    }

    fun clearCompleted(done: () -> Unit = {}) {
        if (current.room?.terminal != true) return
        epoch++; call?.cancel(); call = null; suspendConnection(); session = null
        mutable.value = current.copy(room = null, hasSession = false, busy = false, error = null)
        persist { ok -> if (ok) done() }
    }

    override fun onCleared() {
        stopped = true; main.removeCallbacksAndMessages(null); socket?.cancel(); call?.cancel()
        // Closing an idle TLS socket can write close_notify. Keep cleanup off
        // the main thread just like requests and persistence.
        disk.execute { api.close() }
        disk.shutdown(); super.onCleared()
    }

    companion object {
        fun encodeRecord(r: MatchEntity) = JSONObject().put("id", r.id).put("start", r.startedAt).put("end", r.finishedAt)
            .put("outcome", r.outcome).put("board", r.board).put("moves", r.moves).put("size", r.boardSize)
            .put("mark", r.playerMark).put("reason", r.endReason).put("winLength", r.winLength)
        fun decodeRecord(j: JSONObject) = MatchEntity(j.getString("id"), j.getLong("start"), j.getLong("end"),
            "MEDIUM", j.getString("outcome"), j.getString("board"), j.getString("moves").length,
            "ONLINE", j.getString("moves"), j.getInt("size"), j.getString("mark"), j.getString("reason"),
            j.optInt("winLength", com.example.ohae.domain.GameEngine.legacyWinLength(j.getInt("size"))))
    }
}
