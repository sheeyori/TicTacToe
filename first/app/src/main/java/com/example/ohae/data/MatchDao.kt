package com.example.ohae.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MatchDao {
    // A restored game keeps its UUID, so repeating a save cannot count it twice.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(match: MatchEntity): Long

    @Query("""SELECT
        COALESCE(SUM(CASE WHEN mode = 'COMPUTER' AND outcome = 'WIN' THEN 1 ELSE 0 END), 0) AS wins,
        COALESCE(SUM(CASE WHEN mode = 'COMPUTER' AND outcome = 'LOSS' THEN 1 ELSE 0 END), 0) AS losses,
        COALESCE(SUM(CASE WHEN mode = 'COMPUTER' AND outcome = 'DRAW' THEN 1 ELSE 0 END), 0) AS draws,
        COALESCE(SUM(CASE WHEN mode = 'LOCAL' AND outcome = 'WIN' THEN 1 ELSE 0 END), 0) AS localXWins,
        COALESCE(SUM(CASE WHEN mode = 'LOCAL' AND outcome = 'LOSS' THEN 1 ELSE 0 END), 0) AS localOWins,
        COALESCE(SUM(CASE WHEN mode = 'LOCAL' AND outcome = 'DRAW' THEN 1 ELSE 0 END), 0) AS localDraws,
        COALESCE(SUM(CASE WHEN mode = 'ONLINE' AND ((outcome = 'WIN' AND playerMark = 'X') OR (outcome = 'LOSS' AND playerMark = 'O')) THEN 1 ELSE 0 END), 0) AS onlineWins,
        COALESCE(SUM(CASE WHEN mode = 'ONLINE' AND ((outcome = 'LOSS' AND playerMark = 'X') OR (outcome = 'WIN' AND playerMark = 'O')) THEN 1 ELSE 0 END), 0) AS onlineLosses,
        COALESCE(SUM(CASE WHEN mode = 'ONLINE' AND outcome = 'DRAW' THEN 1 ELSE 0 END), 0) AS onlineDraws
        FROM matches""")
    fun statistics(): MatchStats

    @Query("SELECT * FROM matches ORDER BY finishedAt DESC, id DESC")
    fun history(): List<MatchEntity>

    @Query("DELETE FROM matches WHERE id = :id")
    fun delete(id: String): Int

    @Query("DELETE FROM matches")
    fun deleteAll()
}
