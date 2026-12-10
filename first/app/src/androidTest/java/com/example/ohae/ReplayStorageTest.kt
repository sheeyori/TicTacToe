package com.example.ohae

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.GameDatabase
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchStats
import com.example.ohae.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReplayStorageTest {
    @Test fun versionOneMigrationPreservesLegacyResultsAndAcceptsReplayAfterReopen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-replay-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE matches (id TEXT NOT NULL PRIMARY KEY, startedAt INTEGER NOT NULL, finishedAt INTEGER NOT NULL, difficulty TEXT NOT NULL, outcome TEXT NOT NULL, board TEXT NOT NULL, moveCount INTEGER NOT NULL, mode TEXT NOT NULL)")
            old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            old.execSQL("INSERT INTO room_master_table VALUES(42, '38a31a8e24270b7ac2aa4bdaf2077849')")
            old.execSQL("INSERT INTO matches VALUES('old',100,200,'MEDIUM','WIN','XXXOO____',5,'COMPUTER')")
            old.version = 1
        }
        fun open() = Room.databaseBuilder(context, GameDatabase::class.java, name)
            .addMigrations(GameDatabase.MIGRATION_1_2, GameDatabase.MIGRATION_2_3, GameDatabase.MIGRATION_3_4, GameDatabase.MIGRATION_4_5).build()
        fun withDatabase(block: (GameDatabase) -> Unit) {
            val database = open()
            try { block(database) } finally { database.close() }
        }
        try {
            withDatabase { db ->
                assertEquals(MatchStats(1,0,0), db.matches().statistics())
                assertNull(db.matches().history().single().moves)
                db.matches().insert(MatchEntity("new", 300, 400, "MEDIUM", "WIN", "XXXOO____", 5, "LOCAL", "03142"))
            }
            withDatabase { db ->
                assertEquals("03142", db.matches().history().first().moves)
                assertEquals(MatchStats(1,0,0,1,0,0), db.matches().statistics())
                assertEquals("XXXOO____", db.matches().history().last().board)
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun replayFollowsActualOrderAndRejectsMovesAfterWinOrDuplicateCells() {
        val frames = MatchReplay.boards("03142")
        assertEquals(listOf("_________", "X________", "X__O_____", "XX_O_____", "XX_OO____", "XXXOO____"), frames)
        for (bad in listOf("00", "9", "031425", "abc")) {
            assertThrows(IllegalArgumentException::class.java) { MatchReplay.boards(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MatchEntity("bad",1,2,"EASY","WIN","XXXOO____",5,"COMPUTER","30412")
        }
    }

    @Test fun feedbackOnlyFollowsNewMovesAndUsesLocalWinForEitherPlayer() {
        assertNull(GameFeedback.sound(null,"X________",GameMode.COMPUTER))
        assertNull(GameFeedback.sound("X________","X________",GameMode.COMPUTER))
        assertNull(GameFeedback.sound("X________","_________",GameMode.COMPUTER))
        assertEquals(GameSound.MOVE_X, GameFeedback.sound("_________","X________",GameMode.COMPUTER))
        assertEquals(GameSound.MOVE_O, GameFeedback.sound("X________","X__O_____",GameMode.COMPUTER))
        assertEquals(GameSound.VICTORY, GameFeedback.sound("XX_OO____","XXXOO____",GameMode.COMPUTER))
        assertEquals(GameSound.DEFEAT, GameFeedback.sound("XX_OO___X","XX_OOO__X",GameMode.COMPUTER))
        assertEquals(GameSound.VICTORY, GameFeedback.sound("XX_OO___X","XX_OOO__X",GameMode.LOCAL))
        assertEquals(GameSound.DRAW, GameFeedback.sound("XOXXOOOX_","XOXXOOOXX",GameMode.LOCAL))
    }
}
