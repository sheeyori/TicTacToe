package com.example.ohae.domain

import kotlin.math.abs
import kotlin.random.Random

enum class Difficulty { EASY, MEDIUM, HARD }
enum class Outcome { IN_PROGRESS, WIN, LOSS, DRAW }

/** WIN is X's victory, LOSS is O's. New games need a full row; historic 5x5 games can retain four. */
object GameEngine {
    const val EMPTY_BOARD = "_________"
    fun emptyBoard(size: Int): String { require(size in 3..5); return "_".repeat(size * size) }
    fun boardSize(board: String): Int = when (board.length) {
        9 -> 3; 16 -> 4; 25 -> 5
        else -> throw IllegalArgumentException("Unsupported board size")
    }
    fun winLength(size: Int): Int { require(size in 3..5); return size }
    fun legacyWinLength(size: Int): Int = minOf(winLength(size), 4)
    fun requireRule(size: Int, length: Int) {
        require(size in 3..5 && (length == size || size == 5 && length == 4))
    }
    fun isEmpty(board: String) = board.all { it == '_' }

    // Every contiguous window, including diagonals starting away from the corners.
    private val lines = (3..5).flatMap { size ->
        (if (size == 5) listOf(4, 5) else listOf(size)).map { size to it }
    }.associateWith { (size, length) ->
        buildList {
            for (row in 0 until size) for (col in 0 until size) {
                for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
                    if (row + (length - 1) * dr in 0 until size && col + (length - 1) * dc in 0 until size) {
                        add(IntArray(length) { (row + it * dr) * size + col + it * dc })
                    }
                }
            }
        }
    }

    fun winningCells(board: String, length: Int = winLength(boardSize(board))): List<Int> {
        requireRule(boardSize(board), length)
        return lines.getValue(boardSize(board) to length).firstOrNull { line ->
            board[line[0]] != '_' && line.all { board[it] == board[line[0]] }
        }?.toList().orEmpty()
    }

    fun outcome(board: String, length: Int = winLength(boardSize(board))): Outcome {
        val win = winningCells(board, length)
        return when {
            win.isNotEmpty() -> if (board[win[0]] == 'X') Outcome.WIN else Outcome.LOSS
            '_' !in board -> Outcome.DRAW
            else -> Outcome.IN_PROGRESS
        }
    }
    fun isHumanTurn(board: String): Boolean = board.count { it == 'X' } == board.count { it == 'O' }
    private fun place(board: String, cell: Int, mark: Char) = board.toCharArray().also { it[cell] = mark }.concatToString()
    fun play(board: String, cell: Int, mark: Char, length: Int = winLength(boardSize(board))): String {
        boardSize(board)
        require(board.all { it in "XO_" })
        require(cell in board.indices && board[cell] == '_')
        require(outcome(board, length) == Outcome.IN_PROGRESS)
        require(mark == if (isHumanTurn(board)) 'X' else 'O')
        return place(board, cell, mark)
    }

    fun chooseMove(board: String, difficulty: Difficulty, random: Random = Random.Default, length: Int = winLength(boardSize(board))): Int? {
        if (outcome(board, length) != Outcome.IN_PROGRESS || isHumanTurn(board)) return null
        val available = board.indices.filter { board[it] == '_' }
        if (difficulty == Difficulty.EASY) return available.random(random)
        fun immediate(mark: Char) = available.firstOrNull { winningCells(place(board,it,mark), length).isNotEmpty() }
        if (difficulty == Difficulty.MEDIUM || boardSize(board) > 3) {
            immediate('O')?.let { return it }
            immediate('X')?.let { return it }
        }
        if (difficulty == Difficulty.MEDIUM) return available.random(random)
        if (boardSize(board) == 3) {
            return listOf(4,0,2,6,8,1,3,5,7).filter { it in available }
                .maxByOrNull { minimax(place(board,it,'O'),0) }
        }
        return largeBoardMove(board, length)
    }

    private fun minimax(board: String, depth: Int): Int {
        when (outcome(board)) {
            Outcome.LOSS -> return 10-depth
            Outcome.WIN -> return depth-10
            Outcome.DRAW -> return 0
            else -> Unit
        }
        val human = isHumanTurn(board)
        val scores = board.indices.filter { board[it] == '_' }.map { minimax(place(board,it,if (human) 'X' else 'O'),depth+1) }
        return if (human) scores.min() else scores.max()
    }

    private fun evaluate(board: String, length: Int): Int {
        var score = 0
        val weights = intArrayOf(0,2,20,250,3000,100000)
        lines.getValue(boardSize(board) to length).forEach { line ->
            val x = line.count { board[it] == 'X' }
            val o = line.count { board[it] == 'O' }
            if (x == 0) score += weights[o]
            if (o == 0) score -= weights[x]
        }
        return score
    }

    private fun orderedMoves(board: String, mark: Char, length: Int): List<Int> {
        val size = boardSize(board)
        val centre = (size-1)/2.0
        return board.indices.filter { board[it] == '_' }.sortedWith(
            compareByDescending<Int> { evaluate(place(board,it,mark), length) * if (mark == 'O') 1 else -1 }
                .thenBy { abs(it/size-centre)+abs(it%size-centre) }
        ).take(8)
    }

    // Bounded depth/branching/time; a full 25-cell game tree is impractical.
    private fun largeBoardMove(board: String, length: Int): Int {
        val deadline = System.nanoTime()+40_000_000L
        fun expired() = System.nanoTime() >= deadline || Thread.currentThread().isInterrupted
        fun search(position: String, depth: Int, maximizing: Boolean, low: Int, high: Int): Int {
            when (outcome(position, length)) {
                Outcome.LOSS -> return 100000+depth
                Outcome.WIN -> return -100000-depth
                Outcome.DRAW -> return 0
                else -> Unit
            }
            if (depth == 0 || expired()) return evaluate(position, length)
            var alpha = low
            var beta = high
            var value = if (maximizing) Int.MIN_VALUE else Int.MAX_VALUE
            for (cell in orderedMoves(position,if (maximizing) 'O' else 'X', length)) {
                val score = search(place(position,cell,if (maximizing) 'O' else 'X'),depth-1,!maximizing,alpha,beta)
                if (maximizing) { value=maxOf(value,score); alpha=maxOf(alpha,value) }
                else { value=minOf(value,score); beta=minOf(beta,value) }
                if (beta <= alpha || expired()) break
            }
            return value
        }
        val candidates = orderedMoves(board,'O', length)
        var best = candidates.first()
        var bestScore = Int.MIN_VALUE
        for (cell in candidates) {
            if (expired()) break
            val score=search(place(board,cell,'O'),2,false,Int.MIN_VALUE,Int.MAX_VALUE)
            if (score > bestScore) { bestScore=score; best=cell }
        }
        return best
    }
}
