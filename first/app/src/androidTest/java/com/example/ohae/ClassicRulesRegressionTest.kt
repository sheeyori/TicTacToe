package com.example.ohae

import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.Outcome
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ClassicRulesRegressionTest {
    @Test fun emptyBoardHasNoWinnerAndHumanStarts() {
        assertEquals(Outcome.IN_PROGRESS, GameEngine.outcome(GameEngine.EMPTY_BOARD))
        assertTrue(GameEngine.isHumanTurn(GameEngine.EMPTY_BOARD))
        assertTrue(GameEngine.winningCells(GameEngine.EMPTY_BOARD).isEmpty())
    }

    @Test fun allEightWinningLinesAreRecognizedForBothPlayers() {
        val lines = listOf(listOf(0,1,2), listOf(3,4,5), listOf(6,7,8),
            listOf(0,3,6), listOf(1,4,7), listOf(2,5,8), listOf(0,4,8), listOf(2,4,6))
        for (line in lines) for (mark in listOf('X', 'O')) {
            val board = CharArray(9) { if (it in line) mark else '_' }.concatToString()
            assertEquals(if (mark == 'X') Outcome.WIN else Outcome.LOSS, GameEngine.outcome(board))
            assertEquals(line, GameEngine.winningCells(board))
        }
    }

    @Test fun fullBoardWithoutLineIsDraw() {
        assertEquals(Outcome.DRAW, GameEngine.outcome("XOXXOOOXX"))
    }

    @Test fun winOnLastCellTakesPriorityOverDraw() {
        assertEquals(Outcome.WIN, GameEngine.outcome("XOXOXOOXX"))
    }

    @Test fun legalMovesAlternateAndDoNotChangeInput() {
        val first = GameEngine.play(GameEngine.EMPTY_BOARD, 4, 'X')
        assertEquals("____X____", first)
        assertFalse(GameEngine.isHumanTurn(first))
        val second = GameEngine.play(first, 0, 'O')
        assertEquals("O___X____", second)
        assertEquals("____X____", first)
        assertTrue(GameEngine.isHumanTurn(second))
    }

    @Test fun invalidMovesAreRejected() {
        fun rejected(block: () -> Unit) {
            try { block(); fail("Illegal move accepted") } catch (_: IllegalArgumentException) { }
        }
        rejected { GameEngine.play(GameEngine.EMPTY_BOARD, -1, 'X') }
        rejected { GameEngine.play(GameEngine.EMPTY_BOARD, 9, 'X') }
        rejected { GameEngine.play(GameEngine.EMPTY_BOARD, 0, 'O') }
        rejected { GameEngine.play("X________", 0, 'O') }
        rejected { GameEngine.play("XXXOO____", 5, 'O') }
    }

    @Test fun mediumTakesWinBeforeBlocking() {
        val board = "OO_XX_X__"
        assertEquals(2, GameEngine.chooseMove(board, Difficulty.MEDIUM, Random(1)))
    }

    @Test fun mediumBlocksImmediateHumanWin() {
        assertEquals(2, GameEngine.chooseMove("XX__O____", Difficulty.MEDIUM, Random(1)))
    }

    @Test fun easyOnlyChoosesFreeCellsAndCanChooseDifferentCells() {
        val board = "XO__X____"
        val choices = (0..100).map { GameEngine.chooseMove(board, Difficulty.EASY, Random(it)) }
        assertTrue(choices.all { it != null && board[it] == '_' })
        assertTrue(choices.toSet().size > 1)
    }

    @Test fun computerDoesNotMoveOutsideItsTurnOrAfterGame() {
        for (difficulty in Difficulty.entries) {
            assertNull(GameEngine.chooseMove(GameEngine.EMPTY_BOARD, difficulty))
            assertNull(GameEngine.chooseMove("XXXOO____", difficulty))
            assertNull(GameEngine.chooseMove("XOXXOOOXX", difficulty))
        }
    }

    @Test fun hardNeverLosesAgainstAnySequenceOfHumanMoves() {
        var completedGames = 0
        fun explore(board: String) {
            val result = GameEngine.outcome(board)
            assertNotEquals("Hard bot lost on board $board", Outcome.WIN, result)
            if (result != Outcome.IN_PROGRESS) { completedGames++; return }
            if (GameEngine.isHumanTurn(board)) {
                board.indices.filter { board[it] == '_' }.forEach { explore(GameEngine.play(board, it, 'X')) }
            } else {
                val move = GameEngine.chooseMove(board, Difficulty.HARD)!!
                explore(GameEngine.play(board, move, 'O'))
            }
        }
        explore(GameEngine.EMPTY_BOARD)
        assertTrue("The entire game tree should have been explored", completedGames > 100)
    }
}
