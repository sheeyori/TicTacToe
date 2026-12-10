package com.example.ohae

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.GameDatabase
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchStats
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomStorageTest {
    private fun match(id: String, board: String, outcome: String) = MatchEntity(
        id, 100, 200, "MEDIUM", outcome, board, board.count { it != '_' }
    )

    @Test fun recordsSurviveReopenAreDeduplicatedAndResetTogether() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "room-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, GameDatabase::class.java, name).build()
        fun withDatabase(block: (GameDatabase) -> Unit) {
            val database = open()
            try { block(database) } finally { database.close() }
        }
        try {
            withDatabase { db ->
                assertEquals(MatchStats(), db.matches().statistics())
                val win = match("win", "XXXOO____", "WIN")
                db.matches().insert(win)
                assertEquals(-1L, db.matches().insert(win))
                db.matches().insert(match("loss", "XX_OOOX__", "LOSS"))
                db.matches().insert(match("draw", "XOXXOOOXX", "DRAW"))
                assertEquals(MatchStats(1, 1, 1), db.matches().statistics())
            }
            withDatabase { db ->
                assertEquals(MatchStats(1, 1, 1), db.matches().statistics())
                assertEquals(3, db.matches().history().size)
                db.matches().deleteAll()
                assertTrue(db.matches().history().isEmpty())
                assertEquals(MatchStats(), db.matches().statistics())
            }
            withDatabase { assertEquals(MatchStats(), it.matches().statistics()) }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun unfinishedMatchCannotBeRecorded() {
        match("unfinished", "X________", "IN_PROGRESS")
    }

    @Test fun historyIsNewestFirstAndDeletingOneMatchOnlyUpdatesItsCounter() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GameDatabase::class.java).build()
        try {
            db.matches().insert(match("win", "XXXOO____", "WIN").copy(finishedAt = 300))
            db.matches().insert(match("loss", "XX_OOOX__", "LOSS").copy(finishedAt = 400))
            db.matches().insert(match("draw", "XOXXOOOXX", "DRAW").copy(finishedAt = 250))
            assertEquals(listOf("loss", "win", "draw"), db.matches().history().map { it.id })
            assertEquals(1, db.matches().delete("win"))
            assertEquals(0, db.matches().delete("win"))
            assertEquals(MatchStats(0, 1, 1), db.matches().statistics())
            assertEquals(listOf("loss", "draw"), db.matches().history().map { it.id })
        } finally { db.close() }
    }

    @Test fun localResultsAreStoredAndCountedSeparatelyFromComputerGames() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GameDatabase::class.java).build()
        try {
            db.matches().insert(match("bot-win", "XXXOO____", "WIN"))
            val localWin = match("local-x", "XXXOO____", "WIN").copy(mode = "LOCAL")
            db.matches().insert(localWin)
            db.matches().insert(localWin) // Repeated completion must not count twice.
            db.matches().insert(match("local-o", "XX_OOOX__", "LOSS").copy(mode = "LOCAL"))
            db.matches().insert(match("local-draw", "XOXXOOOXX", "DRAW").copy(mode = "LOCAL"))
            assertEquals(MatchStats(1, 0, 0, 1, 1, 1), db.matches().statistics())
            assertEquals(3, db.matches().history().count { it.mode == "LOCAL" })
            db.matches().delete("local-x")
            assertEquals(MatchStats(1, 0, 0, 0, 1, 1), db.matches().statistics())
            db.matches().deleteAll()
            assertEquals(MatchStats(), db.matches().statistics())
        } finally { db.close() }
    }
}
