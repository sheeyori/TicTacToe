package com.example.ohae

import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

internal object OnlineFixtures {
    fun snapshot(id: String = UUID.randomUUID().toString(), size: Int = 3, you: String = "X", state: String = "ACTIVE",
        board: String = "_".repeat(size*size), moves: String = "", version: Long = 3,
        winner: String? = null, reason: String? = null, length: Int = size): String = JSONObject().apply {
        put("type", "state"); put("protocol", 1); put("room_id", id); put("code", "ABCDEF")
        put("board_size", size); put("win_length", length); put("you", you)
        put("state", state); put("board", board); put("moves", moves); put("version", version)
        put("turn", if (state == "ACTIVE") { if (moves.length%2 == 0) "X" else "O" } else JSONObject.NULL)
        put("winner", winner ?: JSONObject.NULL); put("reason", reason ?: JSONObject.NULL)
        put("server_time", OffsetDateTime.now(ZoneOffset.UTC).toString())
        put("players", JSONObject().put("X", JSONObject().put("joined", true).put("connected", true).put("reconnect_deadline", JSONObject.NULL))
            .put("O", JSONObject().put("joined", state != "WAITING").put("connected", state != "WAITING").put("reconnect_deadline", JSONObject.NULL)))
    }.toString()
}
