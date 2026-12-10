package com.example.ohae.domain

enum class GameSound { MOVE_X, MOVE_O, VICTORY, DEFEAT, DRAW }

object GameFeedback {
    fun sound(previous: String?, board: String, mode: GameMode, length: Int = GameEngine.winLength(GameEngine.boardSize(board))): GameSound? {
        if (previous == null || previous == board ||
            board.count { it != '_' } != previous.count { it != '_' } + 1) return null
        return when (GameEngine.outcome(board, length)) {
            Outcome.WIN -> GameSound.VICTORY
            Outcome.LOSS -> if (mode == GameMode.LOCAL) GameSound.VICTORY else GameSound.DEFEAT
            Outcome.DRAW -> GameSound.DRAW
            Outcome.IN_PROGRESS -> if (GameEngine.isHumanTurn(board)) GameSound.MOVE_O else GameSound.MOVE_X
        }
    }
}
