package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CounterDao {

    @Query("SELECT * FROM counter_snapshots ORDER BY checkedAtMillis DESC LIMIT 200")
    fun observeAllSnapshots(): Flow<List<CounterSnapshot>>

    @Query("SELECT * FROM counter_snapshots WHERE isChangeEvent = 1 ORDER BY checkedAtMillis DESC LIMIT 200")
    fun observeChangeEvents(): Flow<List<CounterSnapshot>>

    @Query("SELECT * FROM counter_snapshots ORDER BY checkedAtMillis DESC LIMIT 1")
    fun observeLatestSnapshot(): Flow<CounterSnapshot?>

    @Query("SELECT * FROM counter_snapshots ORDER BY checkedAtMillis DESC LIMIT 1")
    suspend fun getLatestSnapshotOnce(): CounterSnapshot?

    @Query("SELECT * FROM counter_snapshots ORDER BY checkedAtMillis ASC LIMIT 50")
    fun observeChartPoints(): Flow<List<CounterSnapshot>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: CounterSnapshot): Long

    @Query("DELETE FROM counter_snapshots")
    suspend fun clearAll()
}
