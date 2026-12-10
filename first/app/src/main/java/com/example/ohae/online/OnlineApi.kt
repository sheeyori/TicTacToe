package com.example.ohae.online

import com.example.ohae.data.MatchEntity
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.MatchReplay
import com.example.ohae.domain.Outcome
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

data class OnlineRoom(
    val json: String, val id: String, val code: String, val size: Int,
    val you: String, val state: String, val board: String, val moves: String,
    val version: Long, val turn: String?, val winner: String?, val reason: String?,
    val xConnected: Boolean, val oConnected: Boolean,
    val xDeadline: Long?, val oDeadline: Long?, val serverTime: Long,
    val startedAt: Long?, val finishedAt: Long?, val winLength: Int
) {
    val terminal get() = state in setOf("FINISHED", "ABANDONED", "CANCELLED")
    val bothConnected get() = xConnected && oConnected
    val ownDeadline get() = if (you == "X") xDeadline else oDeadline
    val opponentDeadline get() = if (you == "X") oDeadline else xDeadline
    val result: Outcome get() = when {
        winner == null -> Outcome.DRAW
        winner == you -> Outcome.WIN
        else -> Outcome.LOSS
    }

    fun record(fallbackStartedAt: Long): MatchEntity? {
        if (state != "FINISHED") return null
        val rawOutcome = when (winner) { "X" -> Outcome.WIN; "O" -> Outcome.LOSS; else -> Outcome.DRAW }
        val start = startedAt ?: fallbackStartedAt
        return MatchEntity(id, start, maxOf(start, finishedAt ?: serverTime), "MEDIUM", rawOutcome.name,
            board, moves.length, "ONLINE", moves, size, you, reason, winLength)
    }

    companion object {
        fun parse(text: String): OnlineRoom {
            val value = JSONObject(text)
            require(value.getInt("protocol") == 1)
            val size = value.getInt("board_size")
            val length = value.getInt("win_length")
            GameEngine.requireRule(size, length)
            val board = value.getString("board")
            val moves = value.getString("moves")
            require(board.length == GameEngine.emptyBoard(size).length)
            require(MatchReplay.boards(moves, size, length).last() == board)
            val code = value.getString("code")
            require(code.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{6}")))
            val id = value.getString("room_id").also { UUID.fromString(it) }
            val you = value.getString("you").also { require(it in listOf("X", "O")) }
            val state = value.getString("state").also { require(it in listOf("WAITING", "ACTIVE", "FINISHED", "ABANDONED", "CANCELLED")) }
            fun optional(name: String) = if (value.isNull(name)) null else value.getString(name)
            fun time(text: String?) = text?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
            val winner = optional("winner").also { require(it == null || it in listOf("X", "O")) }
            val reason = optional("reason")
            val players = value.getJSONObject("players")
            val x = players.getJSONObject("X"); val o = players.getJSONObject("O")
            fun deadline(p: JSONObject) = if (p.isNull("reconnect_deadline")) null else time(p.getString("reconnect_deadline"))
            val room = OnlineRoom(text, id, code, size, you, state, board, moves,
                value.getLong("version").also { require(it > 0) }, optional("turn"), winner, reason,
                x.getBoolean("connected"), o.getBoolean("connected"), deadline(x), deadline(o),
                time(value.getString("server_time"))!!, time(optional("created_at")), time(optional("finished_at")), length)
            if (state == "ACTIVE") {
                require(room.turn == if (moves.length % 2 == 0) "X" else "O")
                require(GameEngine.outcome(board, length) == Outcome.IN_PROGRESS && winner == null && reason == null)
            }
            if (state == "WAITING") require(moves.isEmpty() && you == "X")
            if (state == "FINISHED") room.record(room.startedAt ?: room.serverTime)
            return room
        }
    }
}

class OnlineError(val code: String, val status: Int = 0) : IOException(code)

/** Credentials only in JSON/Authorization; standard system TLS trust and hostname validation. */
class OnlineApi(val baseUrl: String = "https://nikita-kan.ru", client: OkHttpClient? = null) {
    private val client = client ?: OkHttpClient.Builder()
        .dns(GameServerDns())
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    fun command(path: String, token: String, body: JSONObject?, done: (Result<OnlineRoom>) -> Unit): Call {
        val request = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $token")
        if (body != null) request.post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        val call = client.newCall(request.build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = done(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        val text = it.body?.string() ?: throw OnlineError("EMPTY_RESPONSE")
                        if (!it.isSuccessful) throw OnlineError(runCatching { JSONObject(text).optString("error", "SERVER_ERROR") }.getOrDefault("SERVER_ERROR"), it.code)
                        OnlineRoom.parse(text)
                    }
                }
                done(result)
            }
        })
        return call
    }

    fun events(code: String, token: String, listener: WebSocketListener): WebSocket = client.newWebSocket(
        Request.Builder().url(baseUrl + "/v1/rooms/$code/events").header("Authorization", "Bearer $token").build(), listener)

    fun close() { client.dispatcher.cancelAll(); client.connectionPool.evictAll() }
}
