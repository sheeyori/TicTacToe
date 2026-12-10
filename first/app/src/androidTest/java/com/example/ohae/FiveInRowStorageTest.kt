package com.example.ohae

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ohae.data.*
import com.example.ohae.domain.*
import com.example.ohae.online.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FiveInRowStorageTest {
    @Test fun versionFourHistoryKeepsOldFourCellWinAndStoresNewFiveCellWin() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "five-rule-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        val oldMoves = "0516273"
        val oldBoard = MatchReplay.boards(oldMoves,5,4).last()
        SQLiteDatabase.openOrCreateDatabase(file,null).use { db ->
            db.execSQL("CREATE TABLE matches (id TEXT NOT NULL PRIMARY KEY, startedAt INTEGER NOT NULL, finishedAt INTEGER NOT NULL, difficulty TEXT NOT NULL, outcome TEXT NOT NULL, board TEXT NOT NULL, moveCount INTEGER NOT NULL, mode TEXT NOT NULL, moves TEXT, boardSize INTEGER NOT NULL DEFAULT 3, playerMark TEXT, endReason TEXT)")
            db.execSQL("INSERT INTO matches VALUES('legacy',1,2,'MEDIUM','WIN',?,7,'LOCAL',?,5,NULL,NULL)",arrayOf(oldBoard,oldMoves))
            db.version = 4
        }
        fun open() = Room.databaseBuilder(context,GameDatabase::class.java,name)
            .addMigrations(GameDatabase.MIGRATION_4_5).build()
        try {
            val db = open()
            try {
                val old = db.matches().history().single()
                assertEquals(4,old.winLength)
                assertEquals(oldBoard,MatchReplay.boards(old.moves!!,5,old.winLength).last())
                val moves = "051627384"
                db.matches().insert(MatchEntity("new",3,4,"MEDIUM","WIN",MatchReplay.boards(moves,5).last(),9,"LOCAL",moves,5))
                assertEquals(2,db.matches().statistics().localXWins)
            } finally { db.close() }
            val reopened = open()
            try {
                assertEquals(mapOf("legacy" to 4,"new" to 5),reopened.matches().history().associate { it.id to it.winLength })
            } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun onlineSnapshotAndPendingResultKeepTheRoomRule() {
        val fourMoves="0516273"
        val fourBoard=MatchReplay.boards(fourMoves,5).last()
        assertFalse(OnlineRoom.parse(OnlineFixtures.snapshot(size=5,board=fourBoard,moves=fourMoves)).terminal)
        val old = OnlineRoom.parse(OnlineFixtures.snapshot(size=5,board=fourBoard,moves=fourMoves,
            state="FINISHED",winner="X",reason="LINE",length=4)).record(1)!!
        assertEquals(4,OnlineViewModel.decodeRecord(OnlineViewModel.encodeRecord(old)).winLength)
        val legacyPending=OnlineViewModel.encodeRecord(old).apply { remove("winLength") }
        assertEquals(4,OnlineViewModel.decodeRecord(legacyPending).winLength)
        assertThrows(IllegalArgumentException::class.java) {
            OnlineRoom.parse(OnlineFixtures.snapshot(size=5,board=fourBoard,moves=fourMoves,state="FINISHED",winner="X",reason="LINE"))
        }
        val moves="051627384"
        val record=OnlineRoom.parse(OnlineFixtures.snapshot(size=5,board=MatchReplay.boards(moves,5).last(),
            moves=moves,state="FINISHED",winner="X",reason="LINE")).record(1)!!
        assertEquals(5,record.winLength)
        assertEquals(record,OnlineViewModel.decodeRecord(OnlineViewModel.encodeRecord(record)))
    }
}
