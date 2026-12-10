package com.example.ohae.ui

import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import com.example.ohae.domain.MatchReplay
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.SavedStateHandle
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchRepository
import com.example.ohae.data.MatchStats
import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import java.util.UUID

data class GameState(
    val board: String, val difficulty: Difficulty,
    val wins: Int, val losses: Int, val draws: Int,
    val statsLoaded: Boolean = false, val resettingStats: Boolean = false,
    val mode: GameMode = GameMode.COMPUTER,
    val localXWins: Int = 0, val localOWins: Int = 0, val localDraws: Int = 0,
    val onlineWins: Int = 0, val onlineLosses: Int = 0, val onlineDraws: Int = 0,
    val winLength: Int = GameEngine.winLength(GameEngine.boardSize(board))
) {
    val size get() = GameEngine.boardSize(board)
    val outcome get() = GameEngine.outcome(board, winLength)
    val humanTurn get() = GameEngine.isHumanTurn(board)
    val total get() = wins + losses + draws
    val localTotal get() = localXWins + localOWins + localDraws
    val onlineTotal get() = onlineWins + onlineLosses + onlineDraws
    val overallTotal get() = total + localTotal + onlineTotal
    val currentMark get() = if (humanTurn) 'X' else 'O'
    val acceptsInput get() = outcome == Outcome.IN_PROGRESS && (mode == GameMode.LOCAL || humanTurn)
}

class GameViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val botExecutor = Executors.newSingleThreadExecutor()
    private val botHandler = Handler(Looper.getMainLooper())
    private var botRequest: Pair<String, String>? = null
    private var cleared = false
    val selectedSize: Int get() = saved["selectedSize"] ?: 3
    fun selectSize(size: Int) { require(size in 3..5); saved["selectedSize"] = size }
    private val repository = MatchRepository.get(application)
    private var stats = MatchStats()
    private var statsLoaded = false
    private var resettingStats = false
    private var resetFailed = false
    private val inFlight = mutableSetOf<String>()
    private val mutableStorageError = MutableLiveData(false)
    val storageError: LiveData<Boolean> = mutableStorageError
    private val mutableState = MutableLiveData(readState())
    val state: LiveData<GameState> = mutableState
    val current get() = mutableState.value!!
    private val statsObserver = Observer<MatchStats> {
        stats = it
        statsLoaded = true
        mutableState.value = readState()
    }

    init {
        repository.statistics.observeForever(statsObserver)
        // IDs and pending records survive Activity/process recreation via SavedStateHandle.
        if (saved.get<String>("matchId") == null) saved["matchId"] = UUID.randomUUID().toString()
        if (saved.get<Long>("startedAt") == null) saved["startedAt"] = System.currentTimeMillis()
        if (saved.get<String>("board").let { it == null || GameEngine.isEmpty(it) }) {
            saved["moves"] = ""
        }
        publish()
        retryStorage()
    }

    private fun readState() = GameState(
        saved["board"] ?: GameEngine.EMPTY_BOARD,
        Difficulty.valueOf(saved["difficulty"] ?: Difficulty.MEDIUM.name),
        stats.wins, stats.losses, stats.draws, statsLoaded, resettingStats,
        GameMode.valueOf(saved["mode"] ?: GameMode.COMPUTER.name),
        stats.localXWins, stats.localOWins, stats.localDraws, stats.onlineWins, stats.onlineLosses, stats.onlineDraws,
        saved["winLength"] ?: saved.get<String>("board")?.let { GameEngine.legacyWinLength(GameEngine.boardSize(it)) } ?: 3
    )

    fun start(difficulty: Difficulty, mode: GameMode = GameMode.COMPUTER, boardSize: Int = selectedSize) {
        require(mode != GameMode.ONLINE)
        saved["board"] = GameEngine.emptyBoard(boardSize)
        saved["winLength"] = GameEngine.winLength(boardSize)
        selectSize(boardSize)
        saved["moves"] = ""
        saved["difficulty"] = difficulty.name
        saved["mode"] = mode.name
        saved["recorded"] = false
        saved["matchId"] = UUID.randomUUID().toString()
        saved["startedAt"] = System.currentTimeMillis()
        publish()
    }

    fun startLocal() = start(Difficulty.MEDIUM, GameMode.LOCAL)
    fun restart() = start(current.difficulty, current.mode, current.size)

    fun playHuman(cell: Int): Boolean {
        val game = current
        if (!game.acceptsInput || cell !in game.board.indices || game.board[cell] != '_') return false
        saved["board"] = GameEngine.play(game.board, cell, game.currentMark, game.winLength)
        saved["moves"] = saved.get<String>("moves")?.plus(MatchReplay.encodeCell(cell))
        publish()
        return true
    }

    fun playComputer() {
        val game = current
        if (game.mode != GameMode.COMPUTER || game.humanTurn || game.outcome != Outcome.IN_PROGRESS) return
        fun commit(move: Int) {
            saved["board"] = GameEngine.play(game.board,move,'O',game.winLength)
            saved["moves"] = saved.get<String>("moves")?.plus(MatchReplay.encodeCell(move))
            publish()
        }
        if (game.size == 3) {
            GameEngine.chooseMove(game.board,game.difficulty,length=game.winLength)?.let(::commit)
            return
        }
        val key = saved.get<String>("matchId")!! to game.board
        if (botRequest == key) return
        botRequest = key
        botExecutor.execute {
            val move = GameEngine.chooseMove(game.board,game.difficulty,length=game.winLength)
            botHandler.post {
                if (botRequest == key) botRequest = null
                if (!cleared && saved.get<String>("matchId") == key.first && current.board == key.second &&
                    current.mode == GameMode.COMPUTER && move != null) commit(move)
            }
        }
    }

    fun resetStats() {
        if (resettingStats) return
        resetFailed = false
        resettingStats = true
        // Enqueue outstanding saves before deletion, including a retry after a failed save.
        savePending()
        val clearedIds = pending().map { it.getString("id") }.toSet()
        mutableState.value = readState()
        repository.reset { result ->
            resettingStats = false
            result.onSuccess {
                saved["pendingMatches"] = ArrayList(pending().filter { it.getString("id") !in clearedIds })
            }.onFailure {
                resetFailed = true
                mutableStorageError.value = true
            }
            mutableState.value = readState()
        }
    }

    private fun publish() {
        val result = readState().outcome
        if (result != Outcome.IN_PROGRESS && saved.get<Boolean>("recorded") != true) {
            val board = saved.get<String>("board")!!
            val startedAt = saved.get<Long>("startedAt")!!
            val record = Bundle().apply {
                putString("id", saved["matchId"])
                putLong("startedAt", startedAt)
                putLong("finishedAt", maxOf(startedAt, System.currentTimeMillis()))
                putString("difficulty", saved["difficulty"] ?: Difficulty.MEDIUM.name)
                putString("mode", saved["mode"] ?: GameMode.COMPUTER.name)
                putString("outcome", result.name)
                putString("board", board)
                putString("moves", saved["moves"])
                putInt("boardSize", GameEngine.boardSize(board))
                putInt("winLength", readState().winLength)
            }
            saved["pendingMatches"] = ArrayList(pending() + record)
            saved["recorded"] = true
            savePending()
        }
        mutableState.value = readState()
    }

    private fun pending(): ArrayList<Bundle> = saved["pendingMatches"] ?: arrayListOf()

    private fun savePending() {
        pending().forEach { record ->
            val id = record.getString("id")!!
            if (!inFlight.add(id)) return@forEach
            val board = record.getString("board")!!
            repository.save(MatchEntity(id, record.getLong("startedAt"), record.getLong("finishedAt"),
                record.getString("difficulty")!!, record.getString("outcome")!!, board,
                board.count { it != '_' }, record.getString("mode") ?: GameMode.COMPUTER.name,
                record.getString("moves"), record.getInt("boardSize", 3),
                winLength = record.getInt("winLength", GameEngine.legacyWinLength(record.getInt("boardSize", 3))))) { result ->
                inFlight.remove(id)
                result.onSuccess {
                    saved["pendingMatches"] = ArrayList(pending().filter { it.getString("id") != id })
                }.onFailure { mutableStorageError.value = true }
            }
        }
    }

    fun retryStorage() {
        if (resetFailed) {
            resetStats()
            return
        }
        savePending()
        repository.refresh { if (it.isFailure) mutableStorageError.value = true }
    }

    fun acknowledgeStorageError() { mutableStorageError.value = false }

    override fun onCleared() {
        cleared = true
        botHandler.removeCallbacksAndMessages(null)
        botExecutor.shutdownNow()
        repository.statistics.removeObserver(statsObserver)
        super.onCleared()
    }
}
