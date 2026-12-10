package com.example.ohae.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import com.example.ohae.domain.MatchReplay

/** Only completed matches belong in this table. Enum names are stable storage values. */
@Entity(tableName = "matches")
data class MatchEntity(
    @PrimaryKey val id: String,
    val startedAt: Long,
    val finishedAt: Long,
    val difficulty: String,
    val outcome: String,
    val board: String,
    val moveCount: Int,
    val mode: String = "COMPUTER",
    val moves: String? = null,
    @ColumnInfo(defaultValue = "3") val boardSize: Int = 3,
    val playerMark: String? = null,
    val endReason: String? = null,
    @ColumnInfo(defaultValue = "3") val winLength: Int = GameEngine.winLength(boardSize)
) {
    init {
        require(id.isNotBlank())
        require(startedAt <= finishedAt)
        Difficulty.valueOf(difficulty)
        GameMode.valueOf(mode)
        GameEngine.requireRule(boardSize, winLength)
        require(board.length == GameEngine.emptyBoard(boardSize).length && board.all { it in "XO_" })
        require(moveCount == board.count { it != '_' })
        moves?.let { require(it.length == moveCount && MatchReplay.boards(it, boardSize, winLength).last() == board) }
        require(outcome in listOf("WIN", "LOSS", "DRAW"))
        if (mode == GameMode.ONLINE.name) {
            require(playerMark in listOf("X", "O") && moves != null)
            require(endReason in listOf("LINE", "DRAW", "RESIGN", "DISCONNECT"))
            if (endReason in listOf("RESIGN", "DISCONNECT")) {
                require(outcome != Outcome.DRAW.name && GameEngine.outcome(board, winLength) == Outcome.IN_PROGRESS)
            } else {
                require(GameEngine.outcome(board, winLength).name == outcome)
                require((endReason == "DRAW") == (outcome == Outcome.DRAW.name))
            }
        } else require(GameEngine.outcome(board, winLength).name == outcome)
    }
    val displayOutcome: Outcome get() {
        val result = Outcome.valueOf(outcome)
        return if (mode == GameMode.ONLINE.name && playerMark == "O") when (result) {
            Outcome.WIN -> Outcome.LOSS
            Outcome.LOSS -> Outcome.WIN
            else -> result
        } else result
    }
}

data class MatchStats(
    val wins: Int = 0, val losses: Int = 0, val draws: Int = 0,
    val localXWins: Int = 0, val localOWins: Int = 0, val localDraws: Int = 0,
    val onlineWins: Int = 0, val onlineLosses: Int = 0, val onlineDraws: Int = 0
)
