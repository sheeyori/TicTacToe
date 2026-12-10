package com.example.ohae

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class LargeBoardEngineTest {
    private fun board(size: Int, cells: List<Int>, mark: Char = 'X') =
        CharArray(size*size) { if (it in cells) mark else '_' }.concatToString()

    @Test fun everyFullLineInBothSizesAndDirectionsWinsForBothPlayers() {
        for (size in 4..5) for (row in 0 until size) for (col in 0 until size) {
            for ((dr,dc) in listOf(0 to 1,1 to 0,1 to 1,1 to -1)) {
                if (row+(size-1)*dr !in 0 until size || col+(size-1)*dc !in 0 until size) continue
                val cells=(0 until size).map { (row+it*dr)*size+col+it*dc }
                for (mark in listOf('X','O')) {
                    assertEquals(cells,GameEngine.winningCells(board(size,cells,mark)))
                    assertEquals(if(mark=='X') Outcome.WIN else Outcome.LOSS,GameEngine.outcome(board(size,cells,mark)))
                }
            }
        }
    }

    @Test fun threeAreNotEnoughAndLinesCannotWrapOrSkipCells() {
        for (size in 4..5) assertEquals(Outcome.IN_PROGRESS,GameEngine.outcome(board(size,listOf(0,1,2))))
        for (cells in listOf(listOf(3,4,5,6),listOf(0,2,3,4),listOf(0,6,12,19))) {
            assertTrue(GameEngine.winningCells(board(5,cells)).isEmpty())
        }
        assertThrows(IllegalArgumentException::class.java) { GameEngine.play(GameEngine.emptyBoard(5),25,'X') }
        assertThrows(IllegalArgumentException::class.java) { GameEngine.emptyBoard(6) }
    }

    @Test fun drawRequiresTheWholeBoardAndLastCellWinTakesPriority() {
        // Find genuine full non-winning boards deterministically.
        for (size in 4..5) {
            val random=Random(size)
            val full=generateSequence { List(size*size) { if(random.nextBoolean()) 'X' else 'O' }.joinToString("") }
                .first { GameEngine.winningCells(it).isEmpty() }
            assertEquals(Outcome.DRAW,GameEngine.outcome(full))
            assertEquals(Outcome.IN_PROGRESS,GameEngine.outcome(full.dropLast(1)+"_"))
        }
        assertEquals(Outcome.WIN, GameEngine.outcome("XXXX"+"OOXX"+"XOXO"+"OXOO"))
    }

    @Test fun botsTakeImmediateWinBlockThreatsAndOnlyPlayLegalCells() {
        for (size in 4..5) {
            val win=CharArray(size*size) { '_' }.also {
                for(i in 0 until size-1) it[i]='O'
                for(i in size until size*2-1) it[i]='X'
                it[size*2]='X'
            }.concatToString()
            val threat=CharArray(size*size) { '_' }.also {
                for(i in 0 until size-1) it[i]='X'
                for(i in size until size*2-2) it[i]='O'
            }.concatToString()
            for (difficulty in listOf(Difficulty.MEDIUM,Difficulty.HARD)) {
                assertEquals(size-1,GameEngine.chooseMove(win,difficulty))
                assertEquals(size-1,GameEngine.chooseMove(threat,difficulty))
            }
            for (difficulty in Difficulty.entries) {
                var position=GameEngine.emptyBoard(size)
                position=GameEngine.play(position,position.lastIndex,'X')
                val start=System.nanoTime()
                val cell=GameEngine.chooseMove(position,difficulty,Random(1))!!
                assertTrue(cell in position.indices && position[cell]=='_')
                assertTrue("A larger-board choice must stay bounded",System.nanoTime()-start < 2_000_000_000L)
                assertNull(GameEngine.chooseMove(GameEngine.emptyBoard(size),difficulty))
            }
        }
    }

    @Test fun replayEncodesCellsAboveNineWithoutChangingOldRecordings() {
        assertEquals("XXXOO____",MatchReplay.boards("03142").last())
        val cells=listOf(0,1,6,2,12,3,18,5,24)
        val moves=cells.joinToString("") { MatchReplay.encodeCell(it) }
        assertEquals("0162c3i5o",moves)
        val frames=MatchReplay.boards(moves,5)
        assertEquals(10,frames.size)
        assertEquals(listOf(0,6,12,18,24),GameEngine.winningCells(frames.last()))
        assertThrows(IllegalArgumentException::class.java) { MatchReplay.boards(moves,4) }
        assertThrows(IllegalArgumentException::class.java) { MatchReplay.boards("001",5) }
    }
}
