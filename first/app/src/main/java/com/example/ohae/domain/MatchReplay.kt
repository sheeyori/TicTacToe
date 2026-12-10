package com.example.ohae.domain

/** One base-36 digit per cell (0..24); existing 3x3 recordings remain compatible. */
object MatchReplay {
    fun encodeCell(cell: Int): String { require(cell in 0..24); return cell.toString(36) }
    fun boards(moves: String): List<String> = boards(moves,3)
    fun boards(moves: String, size: Int, length: Int = GameEngine.winLength(size)): List<String> {
        GameEngine.requireRule(size, length)
        val empty=GameEngine.emptyBoard(size)
        require(moves.length <= empty.length)
        val frames=mutableListOf(empty)
        moves.forEachIndexed { index, code ->
            val cell=code.digitToIntOrNull(36) ?: throw IllegalArgumentException("Invalid replay cell")
            frames += GameEngine.play(frames.last(),cell,if (index%2==0) 'X' else 'O', length)
        }
        return frames
    }
}
