package com.example.ohae.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.navigation.fragment.findNavController
import com.example.ohae.R
import com.example.ohae.data.ThemePreferences
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import com.example.ohae.domain.GameFeedback
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class GameFragment : Fragment(R.layout.fragment_game) {
    private val handler = Handler(Looper.getMainLooper())
    private val buttons = mutableListOf<GameCellButton>()
    private var confirmation: AlertDialog? = null
    private var audio: GameAudio? = null
    private var lastBoard: String? = null
    private val botMove = Runnable {
        if (viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) gameModel().playComputer()
    }
    private val showResult = Runnable {
        if (viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && findNavController().currentDestination?.id == R.id.game) {
            navigateFromHome(R.id.result)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        audio = GameAudio(requireContext())
        lastBoard = null
        val model = gameModel()
        view.findViewById<GameStatusView>(R.id.turn).statusLabels = if (model.current.mode == GameMode.LOCAL) {
            listOf(R.string.local_turn_x, R.string.local_turn_o, R.string.game_finished)
        } else {
            listOf(R.string.your_turn, R.string.bot_turn, R.string.game_finished)
        }
        val grid = view.findViewById<GridLayout>(R.id.board)
        val size = model.current.size
        grid.rowCount = size
        grid.columnCount = size
        val gap = (resources.displayMetrics.density * if (size == 5) 2 else 4).toInt()
        repeat(model.current.board.length) { index ->
            val tile = GameCellButton(requireContext()).apply {
                layoutParams = GridLayout.LayoutParams(GridLayout.spec(index / size, 1f), GridLayout.spec(index % size, 1f)).apply {
                    width = 0; height = 0; setMargins(gap, gap, gap, gap)
                }
                insetTop = 0; insetBottom = 0
                minimumWidth = 0; minimumHeight = 0
                setPadding(0, 0, 0, 0)
                cornerRadius = gap * 4
                strokeWidth = maxOf(1, (resources.displayMetrics.density).toInt())
                strokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.outline))
                setOnClickListener {
                    if (model.playHuman(index) && ThemePreferences(requireContext()).haptics) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                }
            }
            buttons += tile
            grid.addView(tile)
        }
        model.state.observe(viewLifecycleOwner) { render(view, it) }
        view.findViewById<View>(R.id.restart).setOnClickListener {
            if (GameEngine.isEmpty(model.current.board)) return@setOnClickListener
            handler.removeCallbacksAndMessages(null)
            confirmation = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.restart_title).setMessage(R.string.restart_message)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.restart) { _, _ -> model.restart() }
                .create().also { dialog ->
                    dialog.setOnDismissListener {
                        confirmation = null
                        this.view?.let { render(it, model.current) }
                    }
                    dialog.show()
                }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                fun leave() { findNavController().popBackStack() }
                if (GameEngine.isEmpty(model.current.board) || model.current.outcome != Outcome.IN_PROGRESS) {
                    leave()
                } else {
                    handler.removeCallbacksAndMessages(null)
                    confirmation = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.quit_title).setMessage(R.string.quit_message)
                        .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.quit) { _, _ -> leave() }
                        .create().also { dialog ->
                            dialog.setOnDismissListener {
                                confirmation = null
                                this@GameFragment.view?.let { render(it, model.current) }
                            }
                            dialog.show()
                        }
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        view?.let { render(it, gameModel().current) }
    }

    private fun render(view: View, game: GameState) {
        if (viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            GameFeedback.sound(lastBoard, game.board, game.mode, game.winLength)?.let { audio?.play(it) }
        }
        lastBoard = game.board
        handler.removeCallbacksAndMessages(null)
        view.findViewById<View>(R.id.restart).isEnabled = game.outcome == Outcome.IN_PROGRESS && !GameEngine.isEmpty(game.board)
        val local = game.mode == GameMode.LOCAL
        val opponent = if (local) getString(R.string.local_game_description)
            else getString(R.string.difficulty_format, getString(difficultyLabel(game.difficulty)))
        view.findViewById<TextView>(R.id.difficulty).text = opponent + "\n" +
            getString(R.string.board_rules_format, game.size, game.winLength)
        view.findViewById<TextView>(R.id.player_x).setText(if (local) R.string.local_player_x else R.string.you)
        view.findViewById<TextView>(R.id.player_o).setText(if (local) R.string.local_player_o else R.string.bot)
        view.findViewById<TextView>(R.id.turn).setText(when {
            game.outcome != Outcome.IN_PROGRESS -> R.string.game_finished
            local -> if (game.currentMark == 'X') R.string.local_turn_x else R.string.local_turn_o
            game.humanTurn -> R.string.your_turn
            else -> R.string.bot_turn
        })
        val winning = GameEngine.winningCells(game.board, game.winLength)
        buttons.forEachIndexed { index, tile ->
            val mark = game.board[index]
            tile.mark = mark
            tile.isEnabled = mark == '_' && game.acceptsInput
            tile.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), when {
                index !in winning -> R.color.tile
                mark == 'X' -> R.color.primary_container
                else -> R.color.secondary_container
            }))
            tile.contentDescription = getString(when (mark) { 'X' -> R.string.cell_x; 'O' -> R.string.cell_o; else -> R.string.cell_empty }, index + 1)
        }
        if (confirmation?.isShowing == true) return
        when {
            game.outcome != Outcome.IN_PROGRESS -> handler.postDelayed(showResult, 1000)
            !local && !game.humanTurn -> handler.postDelayed(botMove, 350)
        }
    }

    override fun onPause() {
        audio?.stop()
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onDestroyView() {
        handler.removeCallbacksAndMessages(null)
        confirmation?.setOnDismissListener(null)
        confirmation?.dismiss()
        confirmation = null
        buttons.clear()
        audio?.release()
        audio = null
        lastBoard = null
        super.onDestroyView()
    }
}
