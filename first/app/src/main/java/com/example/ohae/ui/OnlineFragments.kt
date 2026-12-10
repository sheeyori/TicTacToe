package com.example.ohae.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.HapticFeedbackConstants
import android.widget.GridLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.example.ohae.R
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.GameSound
import com.example.ohae.domain.Outcome
import com.example.ohae.data.ThemePreferences
import com.example.ohae.online.OnlineState
import com.example.ohae.online.OnlineViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.snackbar.Snackbar

internal fun Fragment.onlineModel() = ViewModelProvider(requireActivity())[OnlineViewModel::class.java]

internal fun onlineError(code: String?) = when (code) {
    "INVALID_CODE" -> R.string.online_error_code
    "ROOM_NOT_FOUND" -> R.string.online_error_not_found
    "ROOM_NOT_JOINABLE", "ALREADY_HOST" -> R.string.online_error_full
    "RATE_LIMITED", "SERVER_BUSY" -> R.string.online_error_limit
    "INVALID_TOKEN" -> R.string.online_error_access
    "STALE_VERSION", "NOT_YOUR_TURN", "INVALID_CELL", "PLAYER_DISCONNECTED", "GAME_NOT_ACTIVE" -> R.string.online_error_changed
    "RULES_UPDATE_REQUIRED" -> R.string.online_rules_update_required
    "PROTOCOL" -> R.string.online_error_protocol
    else -> R.string.online_error_network
}

class OnlineLobbyFragment : Fragment(R.layout.fragment_online_lobby) {
    private var opening = false
    private var confirmation: AlertDialog? = null
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("opening", opening); super.onSaveInstanceState(outState) }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        opening = savedInstanceState?.getBoolean("opening") ?: false
        val model = onlineModel()
        view.findViewById<TextView>(R.id.online_selected_size).text = getString(R.string.board_rules_format,
            gameModel().selectedSize, GameEngine.winLength(gameModel().selectedSize))
        view.findViewById<View>(R.id.online_create).setOnClickListener { opening = true; model.create(gameModel().selectedSize) }
        view.findViewById<View>(R.id.online_join).setOnClickListener {
            opening = true; model.join(view.findViewById<TextInputEditText>(R.id.online_code).text.toString())
        }
        view.findViewById<View>(R.id.online_continue).setOnClickListener {
            if (model.current.room == null) { opening = true; model.retry() }
            else findNavController().navigate(R.id.online_game)
        }
        view.findViewById<View>(R.id.online_close).setOnClickListener {
            if (model.current.room?.terminal == true) model.clearCompleted()
            else {
                val waiting = model.current.room?.state == "WAITING"
                confirmation = MaterialAlertDialogBuilder(requireContext())
                    .setTitle(if (waiting) R.string.online_cancel_room_title else R.string.online_leave_title)
                    .setMessage(if (waiting) R.string.online_cancel_room_description else R.string.online_leave_description)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(if (waiting) R.string.online_close else R.string.online_leave) { _, _ -> model.leave {} }.show()
            }
        }
        view.findViewById<View>(R.id.online_retry).setOnClickListener { model.retry() }
        model.state.observe(viewLifecycleOwner) { state ->
            val available = state.loaded && !state.busy && !state.hasSession
            view.findViewById<View>(R.id.online_create).isEnabled = available
            view.findViewById<View>(R.id.online_join).isEnabled = available
            view.findViewById<View>(R.id.online_code).isEnabled = available
            view.findViewById<View>(R.id.online_session).isVisible = state.hasSession
            view.findViewById<View>(R.id.online_progress).isVisible = !state.loaded || state.busy
            view.findViewById<TextView>(R.id.online_session_description).text = state.room?.let {
                getString(R.string.online_room_description, it.code, it.you)
            } ?: getString(R.string.online_pending_join)
            view.findViewById<MaterialButton>(R.id.online_close).apply {
                isEnabled = !state.busy; setText(if (state.room?.terminal == true) R.string.online_new_room else R.string.online_close)
            }
            view.findViewById<MaterialButton>(R.id.online_continue).apply {
                isEnabled = !state.busy; setText(if (state.room == null) R.string.retry else R.string.online_continue)
            }
            view.findViewById<TextView>(R.id.online_error).apply {
                isVisible = state.error != null || state.storageError
                setText(if (state.storageError) R.string.online_storage_error else onlineError(state.error))
            }
            view.findViewById<View>(R.id.online_retry).isVisible = state.storageError || state.error != null && state.hasSession
            if (opening && state.room != null && !state.busy && findNavController().currentDestination?.id == R.id.online_lobby) {
                opening = false
                (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
                findNavController().navigate(R.id.online_game)
            }
        }
    }
    override fun onStart() { super.onStart(); onlineModel().attach() }
    override fun onStop() { onlineModel().detach(); super.onStop() }
    override fun onDestroyView() { confirmation?.dismiss(); confirmation = null; super.onDestroyView() }
}

class OnlineGameFragment : Fragment(R.layout.fragment_online_game) {
    private val buttons = mutableListOf<GameCellButton>()
    private var confirmation: AlertDialog? = null
    private var audio: GameAudio? = null
    private var lastRoom: com.example.ohae.online.OnlineRoom? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        audio = GameAudio(requireContext()); lastRoom = null
        val model = onlineModel()
        view.findViewById<GameStatusView>(R.id.turn).statusLabels = listOf(R.string.your_turn, R.string.online_opponent_turn,
            R.string.online_waiting, R.string.online_paused, R.string.win_title, R.string.loss_title, R.string.draw_title, R.string.online_closed)
        view.findViewById<GameStatusView>(R.id.online_hint).statusLabels = listOf(R.string.online_connected_hint,
            R.string.online_connecting_hint, R.string.online_waiting_hint, R.string.online_opponent_missing,
            R.string.online_saving, R.string.online_saved, R.string.online_storage_error, R.string.online_resign_win, R.string.online_resign_loss,
            R.string.online_disconnect_win, R.string.online_disconnect_loss, R.string.online_abandoned, R.string.online_cancelled,
            R.string.online_error_network, R.string.online_error_changed, R.string.online_error_protocol)
        view.findViewById<View>(R.id.online_copy_code).setOnClickListener {
            model.current.room?.let { room ->
                (requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.online_room_code), room.code))
                Snackbar.make(view, R.string.online_copied, Snackbar.LENGTH_SHORT).show()
            }
        }
        view.findViewById<View>(R.id.online_retry).setOnClickListener { model.retry() }
        view.findViewById<View>(R.id.online_new_room).setOnClickListener { model.clearCompleted { if (isAdded && this.view != null) findNavController().popBackStack() } }
        view.findViewById<View>(R.id.restart).setOnClickListener { confirmLeave() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (model.current.room?.terminal == true || !model.current.hasSession) findNavController().popBackStack()
                else confirmLeave()
            }
        })
        model.state.observe(viewLifecycleOwner) { render(view, it) }
    }

    private fun confirmLeave() {
        if (confirmation?.isShowing == true) return
        val waiting = onlineModel().current.room?.state == "WAITING"
        confirmation = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (waiting) R.string.online_cancel_room_title else R.string.online_leave_title)
            .setMessage(if (waiting) R.string.online_cancel_room_description else R.string.online_leave_description).setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.online_hide) { _, _ -> findNavController().popBackStack(R.id.home, false) }
            .setPositiveButton(if (waiting) R.string.online_close else R.string.online_leave) { _, _ ->
                onlineModel().leave { if (isAdded && view != null) findNavController().popBackStack() }
            }.show()
    }

    private fun render(view: View, state: OnlineState) {
        val room = state.room ?: return
        if (buttons.size != room.board.length) {
            buttons.clear()
            val grid = view.findViewById<GridLayout>(R.id.board)
            grid.removeAllViews(); grid.rowCount = room.size; grid.columnCount = room.size
            val gap = (resources.displayMetrics.density * if (room.size == 5) 2 else 4).toInt()
            repeat(room.board.length) { index ->
                val tile = GameCellButton(requireContext()).apply {
                    layoutParams = GridLayout.LayoutParams(GridLayout.spec(index / room.size, 1f), GridLayout.spec(index % room.size, 1f)).apply {
                        width = 0; height = 0; setMargins(gap, gap, gap, gap)
                    }
                    insetTop = 0; insetBottom = 0; minimumWidth = 0; minimumHeight = 0
                    setPadding(0, 0, 0, 0); cornerRadius = gap*4
                    strokeWidth = maxOf(1, resources.displayMetrics.density.toInt())
                    strokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.outline))
                    setOnClickListener {
                        val model = onlineModel()
                        if (model.current.acceptsInput && model.current.room?.board?.getOrNull(index) == '_') {
                            model.play(index)
                            if (ThemePreferences(requireContext()).haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                    }
                }
                buttons += tile; grid.addView(tile)
            }
        }
        val old = lastRoom
        if (viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && old?.id == room.id) {
            if (old!!.state != "FINISHED" && room.state == "FINISHED") {
                audio?.play(when (room.result) { Outcome.WIN -> GameSound.VICTORY; Outcome.LOSS -> GameSound.DEFEAT; else -> GameSound.DRAW })
            } else if (room.moves.length == old.moves.length+1 && room.board != old.board) {
                audio?.play(if (room.board[room.moves.last().digitToInt(36)] == 'X') GameSound.MOVE_X else GameSound.MOVE_O)
            }
        }
        lastRoom = room
        view.findViewById<TextView>(R.id.difficulty).text = getString(R.string.online_game_description) + "\n" +
            getString(R.string.board_rules_format, room.size, room.winLength)
        view.findViewById<TextView>(R.id.player_x).text = getString(if (room.you == "X") R.string.online_you_mark else R.string.online_opponent_mark, "X")
        view.findViewById<TextView>(R.id.player_o).text = getString(if (room.you == "O") R.string.online_you_mark else R.string.online_opponent_mark, "O")
        view.findViewById<MaterialButton>(R.id.online_copy_code).text = getString(R.string.online_code_format, room.code)
        view.findViewById<TextView>(R.id.turn).setText(when {
            room.state == "FINISHED" -> when (room.result) { Outcome.WIN -> R.string.win_title; Outcome.LOSS -> R.string.loss_title; else -> R.string.draw_title }
            room.terminal -> R.string.online_closed
            room.state == "WAITING" -> R.string.online_waiting
            !state.connected || !room.bothConnected -> R.string.online_paused
            room.turn == room.you -> R.string.your_turn
            else -> R.string.online_opponent_turn
        })
        val win = GameEngine.winningCells(room.board, room.winLength)
        buttons.forEachIndexed { index, tile ->
            tile.mark = room.board[index]
            tile.isEnabled = state.acceptsInput && tile.mark == '_'
            tile.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), when {
                index !in win -> R.color.tile
                room.board[index] == 'X' -> R.color.primary_container
                else -> R.color.secondary_container
            }))
            tile.contentDescription = getString(when (tile.mark) { 'X' -> R.string.cell_x; 'O' -> R.string.cell_o; else -> R.string.cell_empty }, index+1)
        }
        val hint = when {
            state.storageError -> getString(R.string.online_storage_error)
            room.state == "ABANDONED" -> getString(R.string.online_abandoned)
            room.state == "CANCELLED" -> getString(R.string.online_cancelled)
            room.state == "FINISHED" && room.reason == "RESIGN" -> getString(if (room.result == Outcome.WIN) R.string.online_resign_win else R.string.online_resign_loss)
            room.state == "FINISHED" && room.reason == "DISCONNECT" -> getString(if (room.result == Outcome.WIN) R.string.online_disconnect_win else R.string.online_disconnect_loss)
            room.terminal && state.saving -> getString(R.string.online_saving)
            room.terminal -> getString(R.string.online_saved)
            state.error != null -> getString(onlineError(state.error))
            !state.connected -> getString(R.string.online_connecting_hint)
            room.state == "WAITING" -> getString(R.string.online_waiting_hint)
            room.opponentDeadline != null -> getString(R.string.online_opponent_missing, ((room.opponentDeadline!!-state.now+999)/1000).coerceAtLeast(0))
            else -> getString(R.string.online_connected_hint)
        }
        view.findViewById<TextView>(R.id.online_hint).text = hint
        view.findViewById<View>(R.id.online_retry).isVisible = state.storageError || !room.terminal && (!state.connected || state.error != null)
        view.findViewById<View>(R.id.online_new_room).isVisible = room.terminal
        view.findViewById<View>(R.id.restart).isVisible = !room.terminal
        view.findViewById<View>(R.id.restart).isEnabled = !state.busy
        view.findViewById<MaterialButton>(R.id.restart).setText(if (room.state == "WAITING") R.string.online_close else R.string.online_leave)
    }
    override fun onStart() { super.onStart(); onlineModel().attach() }
    override fun onStop() { onlineModel().detach(); audio?.stop(); lastRoom = null; super.onStop() }
    override fun onDestroyView() { confirmation?.dismiss(); confirmation = null; buttons.clear(); audio?.release(); audio = null; lastRoom = null; super.onDestroyView() }
}
