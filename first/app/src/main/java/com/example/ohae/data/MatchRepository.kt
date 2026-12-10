package com.example.ohae.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import java.util.concurrent.Executors
import java.util.concurrent.Callable

/** One application-wide queue orders saves and reset, and never blocks the UI. */
class MatchRepository private constructor(context: Context) {
    private val database = GameDatabase.get(context)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val mutableStats = MutableLiveData<MatchStats>()
    val statistics: LiveData<MatchStats> = mutableStats
    private val mutableHistory = MutableLiveData<List<MatchEntity>>()
    val history: LiveData<List<MatchEntity>> = mutableHistory

    private data class Snapshot(val statistics: MatchStats, val matches: List<MatchEntity>)

    fun refresh(done: (Result<Unit>) -> Unit) = submit({}, done)
    fun save(match: MatchEntity, done: (Result<Unit>) -> Unit) = submit({ database.matches().insert(match) }, done)
    fun reset(done: (Result<Unit>) -> Unit) = submit({ database.matches().deleteAll() }, done)
    fun delete(id: String, done: (Result<Unit>) -> Unit) = submit({ database.matches().delete(id) }, done)

    private fun submit(operation: () -> Unit, done: (Result<Unit>) -> Unit) {
        worker.execute {
            val result = runCatching {
                database.runInTransaction(Callable {
                    operation()
                    Snapshot(database.matches().statistics(), database.matches().history())
                })
            }
            main.post {
                result.onSuccess {
                    mutableStats.value = it.statistics
                    mutableHistory.value = it.matches
                }
                done(result.map { })
            }
        }
    }

    companion object {
        @Volatile private var instance: MatchRepository? = null
        fun get(context: Context): MatchRepository = instance ?: synchronized(this) {
            instance ?: MatchRepository(context.applicationContext).also { instance = it }
        }
    }
}
