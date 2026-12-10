package com.example.ohae.ui

import android.app.Dialog
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.ohae.R
import com.example.ohae.databinding.FragmentHistoryBinding
import com.example.ohae.databinding.FragmentMatchDetailBinding
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.MatchReplay
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

private const val MATCH_ID = "matchId"
private const val DELETE_REQUEST = "deleteMatch"
private const val DELETE_DIALOG = "deleteMatchDialog"

class DeleteMatchDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = MaterialAlertDialogBuilder(requireContext())
        .setTitle(R.string.delete_match_title).setMessage(R.string.delete_match_message)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.delete) { _, _ ->
            parentFragmentManager.setFragmentResult(DELETE_REQUEST, bundleOf(MATCH_ID to requireArguments().getString(MATCH_ID)))
        }.create()
}

private fun Fragment.confirmDelete(id: String) {
    if (childFragmentManager.findFragmentByTag(DELETE_DIALOG) == null) {
        DeleteMatchDialog().apply { arguments = bundleOf(MATCH_ID to id) }.show(childFragmentManager, DELETE_DIALOG)
    }
}

private fun Fragment.listenForDeletion(model: HistoryViewModel) {
    childFragmentManager.setFragmentResultListener(DELETE_REQUEST, viewLifecycleOwner) { _, result ->
        result.getString(MATCH_ID)?.let(model::delete)
    }
    model.deleteError.observe(viewLifecycleOwner) { failed ->
        if (failed) {
            model.acknowledgeDeleteError()
            Snackbar.make(requireView(), R.string.delete_match_error, Snackbar.LENGTH_LONG).show()
        }
    }
}

class HistoryFragment : Fragment(R.layout.fragment_history) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentHistoryBinding.bind(view)
        val model = ViewModelProvider(this)[HistoryViewModel::class.java]
        val rows = HistoryAdapter(
            open = { findNavController().navigate(R.id.match_detail, bundleOf(MATCH_ID to it.id)) },
            delete = { confirmDelete(it.id) }
        )
        val header = HistoryHeaderAdapter(model::filter, model::mode, model::refresh)
        binding.historyList.layoutManager = LinearLayoutManager(requireContext())
        binding.historyList.adapter = ConcatAdapter(header, rows)
        // Do not animate the entire header when the selected filter or loading state changes.
        binding.historyList.itemAnimator = null
        model.state.observe(viewLifecycleOwner) { state ->
            header.state = state
            rows.deleting = state.deletingId != null
            rows.submitList(state.visibleMatches)
        }
        listenForDeletion(model)
    }
}

class MatchDetailFragment : Fragment(R.layout.fragment_match_detail) {
    private var replayStep = -1

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("replayStep", replayStep)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentMatchDetailBinding.bind(view)
        replayStep = savedInstanceState?.getInt("replayStep", -1) ?: -1
        var frames: List<String>? = null
        var finalBoard = com.example.ohae.domain.GameEngine.EMPTY_BOARD
        fun renderReplay() {
            val replay = frames
            val active = replay != null && replayStep >= 0
            binding.replayStart.isVisible = replay != null && !active
            binding.replayUnavailable.isVisible = replay == null
            binding.replayControls.isVisible = active
            if (active) {
                replayStep = replayStep.coerceIn(0, replay!!.lastIndex)
                binding.detailBoard.board = replay[replayStep]
                binding.replayStep.text = getString(R.string.replay_step, replayStep, replay.lastIndex)
                binding.replayPrevious.isEnabled = replayStep > 0
                binding.replayNext.isEnabled = replayStep < replay.lastIndex
            } else binding.detailBoard.board = finalBoard
        }
        binding.replayStart.setOnClickListener { replayStep = 0; renderReplay() }
        binding.replayPrevious.setOnClickListener { replayStep--; renderReplay() }
        binding.replayNext.setOnClickListener { replayStep++; renderReplay() }
        binding.replayFinish.setOnClickListener { replayStep = -1; renderReplay() }
        val model = ViewModelProvider(this)[HistoryViewModel::class.java]
        val id = requireArguments().getString(MATCH_ID)!!
        binding.detailRetry.setOnClickListener { model.refresh() }
        binding.detailDelete.setOnClickListener { confirmDelete(id) }
        model.state.observe(viewLifecycleOwner) { state ->
            if (state.deletedId == id && findNavController().currentDestination?.id == R.id.match_detail) {
                findNavController().popBackStack()
                return@observe
            }
            val match = state.matches.find { it.id == id }
            binding.detailContent.isVisible = match != null
            binding.detailStatus.isVisible = match == null || state.loadError
            binding.detailRetry.isVisible = state.loadError
            binding.detailStatus.setText(when {
                state.loadError -> R.string.history_error
                state.loading -> R.string.history_loading
                else -> R.string.history_not_found
            })
            if (match != null) {
                binding.detailOutcome.setText(outcomeLabel(match))
                binding.detailDifficulty.text = matchModeDescription(requireContext(), match)
                binding.detailPlayers.text = if (match.mode == GameMode.ONLINE.name)
                    getString(R.string.online_history_players, match.playerMark, if (match.playerMark == "X") "O" else "X")
                else getString(if (match.mode == GameMode.LOCAL.name) R.string.local_history_players else R.string.history_players)
                binding.detailDate.text = matchDate(requireContext(), match)
                binding.detailMoves.text = getString(R.string.moves_format, match.moveCount)
                binding.detailBoard.winLength = match.winLength
                finalBoard = match.board
                frames = match.moves?.let { MatchReplay.boards(it, match.boardSize, match.winLength) }
                renderReplay()
                binding.detailDelete.isEnabled = state.deletingId == null
            }
        }
        listenForDeletion(model)
    }
}
