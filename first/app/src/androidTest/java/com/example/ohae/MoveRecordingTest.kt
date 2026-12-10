package com.example.ohae

import android.app.Application
import androidx.lifecycle.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ohae.data.GameDatabase
import com.example.ohae.domain.*
import com.example.ohae.ui.GameViewModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MoveRecordingTest {
    @Test fun computerMovesAndRestoredStateKeepExactOrderWithoutDuplicateResults() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = GameDatabase.get(app).matches()
        val main = InstrumentationRegistry.getInstrumentation()
        var handle = SavedStateHandle()
        var store = ViewModelStore()
        var id: String? = null
        var expectedMoves = ""
        var expectedBoard = ""
        fun model(): GameViewModel = ViewModelProvider(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = GameViewModel(app, handle) as T
        })[GameViewModel::class.java]
        fun restore() {
            val state = handle.keys().associateWith { handle.get<Any?>(it) }
            store.clear()
            store = ViewModelStore()
            handle = SavedStateHandle(state)
        }
        try {
            main.runOnMainSync {
                var game = model()
                game.start(Difficulty.HARD)
                id = handle["matchId"]
                game.playHuman(0)
                expectedMoves += "0"
                val before = game.current.board
                game.playComputer()
                expectedMoves += game.current.board.indices.single { before[it] != game.current.board[it] }.toString()
                restore()
                game = model()
                assertEquals(expectedMoves, handle.get<String>("moves"))
                while (game.current.outcome == Outcome.IN_PROGRESS) {
                    val old = game.current.board
                    if (game.current.humanTurn) assertTrue(game.playHuman(old.indexOf('_')))
                    else game.playComputer()
                    expectedMoves += old.indices.single { old[it] != game.current.board[it] }.toString()
                }
                expectedBoard = game.current.board
                restore() // Re-submit the pending result with the same UUID, if still pending.
                game = model()
                assertEquals(expectedBoard, game.current.board)
                game.startLocal()
                assertEquals("", handle.get<String>("moves"))
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (dao.history().none { it.id == id } && System.nanoTime() < deadline) Thread.sleep(30)
            val records = dao.history().filter { it.id == id }
            assertEquals(1, records.size)
            assertEquals(expectedMoves, records.single().moves)
            assertEquals(expectedBoard, MatchReplay.boards(records.single().moves!!).last())
        } finally {
            main.runOnMainSync { store.clear() }
            id?.let(dao::delete)
        }
    }
}
