package com.example.ohae.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.SavedStateHandle
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchRepository
import com.example.ohae.domain.Outcome
import com.example.ohae.domain.GameMode

data class HistoryState(
    val matches: List<MatchEntity> = emptyList(),
    val filter: Outcome? = null,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val deletingId: String? = null,
    val deletedId: String? = null,
    val mode: GameMode = GameMode.COMPUTER
) {
    val modeMatches get() = matches.filter { it.mode == mode.name }
    val visibleMatches get() = modeMatches.filter { filter == null || it.displayOutcome.name == filter.name }
}

class HistoryViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = MatchRepository.get(application)
    private val mutableState = MutableLiveData(HistoryState(
        filter = saved.get<String>("historyFilter")?.let(Outcome::valueOf),
        deletedId = saved["deletedMatchId"],
        mode = GameMode.valueOf(saved["historyMode"] ?: GameMode.COMPUTER.name)
    ))
    val state: LiveData<HistoryState> = mutableState
    private val mutableDeleteError = MutableLiveData(false)
    val deleteError: LiveData<Boolean> = mutableDeleteError
    private val observer = Observer<List<MatchEntity>> { matches ->
        mutableState.value = current.copy(matches = matches, loading = false, loadError = false)
    }
    private val current get() = mutableState.value!!

    init {
        repository.history.observeForever(observer)
        refresh()
    }

    fun refresh() {
        mutableState.value = current.copy(loading = true, loadError = false)
        repository.refresh { result ->
            if (result.isFailure) mutableState.value = current.copy(loading = false, loadError = true)
        }
    }

    fun filter(outcome: Outcome?) {
        require(outcome != Outcome.IN_PROGRESS)
        saved["historyFilter"] = outcome?.name
        mutableState.value = current.copy(filter = outcome)
    }

    fun mode(mode: GameMode) {
        saved["historyMode"] = mode.name
        mutableState.value = current.copy(mode = mode)
    }

    fun delete(id: String) {
        if (current.deletingId != null) return
        mutableState.value = current.copy(deletingId = id)
        repository.delete(id) { result ->
            if (result.isSuccess) {
                saved["deletedMatchId"] = id
                mutableState.value = current.copy(deletingId = null, deletedId = id)
            } else {
                mutableState.value = current.copy(deletingId = null)
                mutableDeleteError.value = true
            }
        }
    }

    fun acknowledgeDeleteError() { mutableDeleteError.value = false }

    override fun onCleared() {
        repository.history.removeObserver(observer)
        super.onCleared()
    }
}
