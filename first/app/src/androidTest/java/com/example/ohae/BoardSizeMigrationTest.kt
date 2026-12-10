package com.example.ohae

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.*
import com.example.ohae.domain.MatchReplay
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BoardSizeMigrationTest {
    @Test fun versionTwoMigrationPreservesReplayAndStoresBothNewSizesAfterReopening() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="board-size-${UUID.randomUUID()}.db"
        val file=context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file,null).use { db ->
            db.execSQL("CREATE TABLE matches (id TEXT NOT NULL PRIMARY KEY, startedAt INTEGER NOT NULL, finishedAt INTEGER NOT NULL, difficulty TEXT NOT NULL, outcome TEXT NOT NULL, board TEXT NOT NULL, moveCount INTEGER NOT NULL, mode TEXT NOT NULL, moves TEXT)")
            db.execSQL("INSERT INTO matches VALUES('old',100,200,'MEDIUM','WIN','XXXOO____',5,'LOCAL','03142')")
            db.version=2
        }
        fun open()=Room.databaseBuilder(context,GameDatabase::class.java,name).addMigrations(GameDatabase.MIGRATION_2_3, GameDatabase.MIGRATION_3_4, GameDatabase.MIGRATION_4_5).build()
        val db=open()
        try {
            val old=db.matches().history().single()
            assertEquals(3,old.boardSize)
            assertEquals("03142",old.moves)
            for(size in 4..5) {
                val cells=if(size==4) listOf(0,4,1,5,2,6,3) else listOf(0,5,1,6,2,7,3,8,4)
                val moves=cells.joinToString("") { MatchReplay.encodeCell(it) }
                val board=MatchReplay.boards(moves,size).last()
                db.matches().insert(MatchEntity("size-$size",300,400,"EASY","WIN",board,moves.length,"LOCAL",moves,size))
            }
            assertEquals(3,db.matches().statistics().localXWins)
        } finally { db.close() }
        val reopened=open()
        try {
            assertEquals(setOf(3,4,5),reopened.matches().history().map { it.boardSize }.toSet())
            reopened.matches().history().forEach { assertEquals(it.board,MatchReplay.boards(it.moves!!,it.boardSize).last()) }
        } finally { reopened.close(); context.deleteDatabase(name) }
    }
}
