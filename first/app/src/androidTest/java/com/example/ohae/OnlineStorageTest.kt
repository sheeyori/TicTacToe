package com.example.ohae

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.GameDatabase
import com.example.ohae.data.MatchEntity
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import com.example.ohae.online.OnlineRoom
import com.example.ohae.online.OnlineViewModel
import com.example.ohae.ui.HistoryState
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OnlineStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun migrationThreeToFourPreservesOldGamesAndCountsOnlineFromOwnersPerspective() {
        val name = "online-migration-${UUID.randomUUID()}.db"
        context.getDatabasePath(name).parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
            old.execSQL("CREATE TABLE IF NOT EXISTS matches (id TEXT NOT NULL PRIMARY KEY, startedAt INTEGER NOT NULL, finishedAt INTEGER NOT NULL, difficulty TEXT NOT NULL, outcome TEXT NOT NULL, board TEXT NOT NULL, moveCount INTEGER NOT NULL, mode TEXT NOT NULL, moves TEXT, boardSize INTEGER NOT NULL DEFAULT 3)")
            old.execSQL("INSERT INTO matches VALUES ('legacy',1,2,'MEDIUM','WIN','XXXOO____',5,'COMPUTER','03142',3)")
            old.version = 3
        }
        fun open() = Room.databaseBuilder(context, GameDatabase::class.java, name).addMigrations(GameDatabase.MIGRATION_3_4, GameDatabase.MIGRATION_4_5).build()
        fun withDatabase(block: (GameDatabase) -> Unit) {
            val db = open()
            try { block(db) } finally { db.close() }
        }
        try {
            withDatabase { db ->
                val legacy = db.matches().history().single()
                assertNull(legacy.playerMark); assertEquals("03142", legacy.moves)
                val oWin = MatchEntity("o-wins", 1, 3, "MEDIUM", "LOSS", "XX_OOO__X", 6, "ONLINE", "031485", 3, "O", "LINE")
                val oLoss = MatchEntity("o-loses", 1, 4, "MEDIUM", "WIN", "_________", 0, "ONLINE", "", 3, "O", "DISCONNECT")
                assertEquals(Outcome.WIN, oWin.displayOutcome)
                assertEquals(Outcome.LOSS, oLoss.displayOutcome)
                db.matches().insert(oWin); db.matches().insert(oLoss); db.matches().insert(oWin)
                val stats = db.matches().statistics()
                assertEquals(1, stats.wins); assertEquals(1, stats.onlineWins); assertEquals(1, stats.onlineLosses)
                assertEquals(0, stats.onlineDraws); assertEquals(3, db.matches().history().size)
            }
            withDatabase { db ->
                assertEquals(3, db.matches().history().size)
                db.matches().delete("o-loses")
                assertEquals(0, db.matches().statistics().onlineLosses)
                assertEquals(1, db.matches().statistics().onlineWins)
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun onlineHistoryFilterUsesYourResultWhenPlayingNoughts() {
        val match = MatchEntity("filter", 1, 2, "MEDIUM", "LOSS", "XX_OOO__X", 6, "ONLINE", "031485", 3, "O", "LINE")
        assertEquals(listOf(match), HistoryState(matches = listOf(match), mode = GameMode.ONLINE, filter = Outcome.WIN).visibleMatches)
        assertTrue(HistoryState(matches = listOf(match), mode = GameMode.ONLINE, filter = Outcome.LOSS).visibleMatches.isEmpty())
    }

    @Test fun parserSupportsAllSizesAndRejectsInventedBoardOrResult() {
        for (size in 3..5) {
            val cell = size*size-1
            val board = "_".repeat(cell)+"X"
            val parsed = OnlineRoom.parse(OnlineFixtures.snapshot(size = size, board = board, moves = cell.toString(36), version = 5))
            assertEquals(board, parsed.board); assertEquals(size, parsed.size)
        }
        val wrong = JSONObject(OnlineFixtures.snapshot()).put("board", "X________").toString()
        assertThrows(IllegalArgumentException::class.java) { OnlineRoom.parse(wrong) }
        val inventedWin = OnlineFixtures.snapshot(state = "FINISHED", winner = "X", reason = "LINE")
        assertThrows(IllegalArgumentException::class.java) { OnlineRoom.parse(inventedWin) }
    }

    @Test fun disconnectAndResignationKeepExactReplayAndPendingRecordRoundTrips() {
        for (reason in listOf("DISCONNECT", "RESIGN")) {
            val room = OnlineRoom.parse(OnlineFixtures.snapshot(you = "O", state = "FINISHED", winner = "O", reason = reason))
            val record = room.record(1)!!
            assertEquals(Outcome.WIN, record.displayOutcome)
            assertEquals("", record.moves); assertEquals("_________", record.board)
            assertEquals(record, OnlineViewModel.decodeRecord(OnlineViewModel.encodeRecord(record)))
        }
        assertNull(OnlineRoom.parse(OnlineFixtures.snapshot(state = "ABANDONED", reason = "BOTH_DISCONNECTED")).record(1))
        assertNull(OnlineRoom.parse(OnlineFixtures.snapshot(state = "CANCELLED", reason = "ROOM_EXPIRED")).record(1))
    }
}
