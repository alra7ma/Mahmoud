package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CounterRepository(
    private val dao: CounterDao,
    val preferences: MonitorPreferences
) {
    val allSnapshots: Flow<List<CounterSnapshot>> = dao.observeAllSnapshots()
    val changeEvents: Flow<List<CounterSnapshot>> = dao.observeChangeEvents()
    val latestSnapshot: Flow<CounterSnapshot?> = dao.observeLatestSnapshot()
    val chartPoints: Flow<List<CounterSnapshot>> = dao.observeChartPoints()
    val config: Flow<MonitorConfig> = preferences.configFlow

    private val _runtimeStatus = MutableStateFlow(MonitorRuntimeStatus())
    val runtimeStatus: StateFlow<MonitorRuntimeStatus> = _runtimeStatus.asStateFlow()

    fun updateRuntimeStatus(transform: (MonitorRuntimeStatus) -> MonitorRuntimeStatus) {
        _runtimeStatus.update(transform)
    }

    suspend fun recordReading(
        count: Int,
        rawText: String,
        method: ExtractionMethod,
        url: String
    ): CounterSnapshot {
        val previous = dao.getLatestSnapshotOnce()
        val prevCount = previous?.count
        val delta = if (prevCount != null) count - prevCount else 0
        val isChange = prevCount == null || delta != 0

        val snapshot = CounterSnapshot(
            count = count,
            previousCount = prevCount,
            delta = delta,
            rawCounterText = rawText,
            sourceMethod = method.name,
            checkedAtMillis = System.currentTimeMillis(),
            url = url,
            isChangeEvent = isChange
        )
        val id = dao.insertSnapshot(snapshot)
        return snapshot.copy(id = id)
    }

    suspend fun getLatestSnapshotOnce(): CounterSnapshot? = dao.getLatestSnapshotOnce()

    suspend fun clearHistory() {
        dao.clearAll()
    }
}
