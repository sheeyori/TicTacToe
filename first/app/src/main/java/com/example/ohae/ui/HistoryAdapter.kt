package com.example.ohae.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ohae.R
import com.example.ohae.data.MatchEntity
import com.example.ohae.databinding.HistoryHeaderBinding
import com.example.ohae.databinding.ItemMatchBinding
import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameEngine
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun outcomeLabel(match: MatchEntity) = when (match.displayOutcome) {
    Outcome.WIN -> if (match.mode == GameMode.LOCAL.name) R.string.local_win_x else R.string.history_win
    Outcome.LOSS -> if (match.mode == GameMode.LOCAL.name) R.string.local_win_o else R.string.history_loss
    else -> R.string.history_draw
}

internal fun matchModeDescription(context: Context, match: MatchEntity): String {
    val opponent = if (match.mode == GameMode.ONLINE.name) context.getString(R.string.online_history_mode, match.playerMark)
        else if (match.mode == GameMode.LOCAL.name) context.getString(R.string.local_game_description)
        else context.getString(R.string.difficulty_format, context.getString(difficultyLabel(Difficulty.valueOf(match.difficulty))))
    val reason = when (match.endReason) {
        "RESIGN" -> "\n" + context.getString(R.string.online_reason_resign)
        "DISCONNECT" -> "\n" + context.getString(R.string.online_reason_disconnect)
        else -> ""
    }
    return opponent + "\n" + context.getString(R.string.board_rules_format, match.boardSize, match.winLength) + reason
}

internal fun matchDate(context: Context, match: MatchEntity): String = DateTimeFormatter
    .ofPattern("d MMMM yyyy, HH:mm", Locale.forLanguageTag("ru"))
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(match.finishedAt))

internal class HistoryAdapter(
    private val open: (MatchEntity) -> Unit,
    private val delete: (MatchEntity) -> Unit
) : ListAdapter<MatchEntity, HistoryAdapter.Holder>(object : DiffUtil.ItemCallback<MatchEntity>() {
    override fun areItemsTheSame(old: MatchEntity, new: MatchEntity) = old.id == new.id
    override fun areContentsTheSame(old: MatchEntity, new: MatchEntity) = old == new
}) {
    var deleting = false
        set(value) {
            if (field != value) {
                field = value
                notifyItemRangeChanged(0, itemCount)
            }
        }
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    class Holder(val binding: ItemMatchBinding) : RecyclerView.ViewHolder(binding.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemMatchBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val match = getItem(position)
        val binding = holder.binding
        val context = binding.root.context
        binding.matchOutcome.setText(outcomeLabel(match))
        binding.matchDifficulty.text = matchModeDescription(context, match)
        binding.matchDate.text = matchDate(context, match)
        binding.matchMoves.text = context.getString(R.string.moves_format, match.moveCount)
        binding.root.setOnClickListener { open(match) }
        binding.historyDelete.contentDescription = context.getString(R.string.delete_match_description, matchDate(context, match))
        binding.historyDelete.setOnClickListener { delete(match) }
        binding.historyDelete.isEnabled = !deleting
    }
}

internal class HistoryHeaderAdapter(
    private val selectFilter: (Outcome?) -> Unit,
    private val selectMode: (GameMode) -> Unit,
    private val retry: () -> Unit
) : RecyclerView.Adapter<HistoryHeaderAdapter.Holder>() {
    var state = HistoryState()
        set(value) { field = value; notifyItemChanged(0) }

    class Holder(val binding: HistoryHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    override fun getItemCount() = 1
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        HistoryHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val binding = holder.binding
        binding.historyModes.setOnCheckedStateChangeListener(null)
        binding.historyModes.check(when (state.mode) { GameMode.LOCAL -> R.id.history_mode_local; GameMode.ONLINE -> R.id.history_mode_online; else -> R.id.history_mode_computer })
        binding.historyModes.setOnCheckedStateChangeListener { _, ids ->
            selectMode(when (ids.firstOrNull()) { R.id.history_mode_local -> GameMode.LOCAL; R.id.history_mode_online -> GameMode.ONLINE; else -> GameMode.COMPUTER })
        }
        binding.filterWin.setText(if (state.mode == GameMode.LOCAL) R.string.local_x_wins else R.string.wins)
        binding.filterLoss.setText(if (state.mode == GameMode.LOCAL) R.string.local_o_wins else R.string.losses)
        binding.historyFilters.setOnCheckedStateChangeListener(null)
        binding.historyFilters.check(when (state.filter) {
            Outcome.WIN -> R.id.filter_win
            Outcome.LOSS -> R.id.filter_loss
            Outcome.DRAW -> R.id.filter_draw
            else -> R.id.filter_all
        })
        binding.historyFilters.setOnCheckedStateChangeListener { _, ids ->
            selectFilter(when (ids.firstOrNull()) {
                R.id.filter_win -> Outcome.WIN
                R.id.filter_loss -> Outcome.LOSS
                R.id.filter_draw -> Outcome.DRAW
                else -> null
            })
        }
        val status = when {
            state.loadError -> R.string.history_error
            state.loading -> R.string.history_loading
            state.modeMatches.isEmpty() -> R.string.history_empty
            state.visibleMatches.isEmpty() -> R.string.history_empty_filter
            else -> null
        }
        binding.historyStatus.isVisible = status != null
        status?.let(binding.historyStatus::setText)
        binding.historyRetry.isVisible = state.loadError
        binding.historyRetry.setOnClickListener { retry() }
    }
}
