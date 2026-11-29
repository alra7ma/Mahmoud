package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object MonitorDefaults {
    const val VODAFONE_RED_NUMBERS_URL =
        "https://eshop.vodafone.com.eg/en/lines/red/numbers?channelId=REDPlanAR&c_id=DACS0335&c_medium=PPC&c_name=REDPlanAR&c_source=Search&c_term=REDPlanAR&c_type=Anonymous"

    const val DEFAULT_INTERVAL_SECONDS = 60
}

@Entity(tableName = "counter_snapshots")
data class CounterSnapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val count: Int,
    val previousCount: Int?,
    val delta: Int,
    val rawCounterText: String,
    val sourceMethod: String,
    val checkedAtMillis: Long = System.currentTimeMillis(),
    val url: String,
    val isChangeEvent: Boolean
)

data class MonitorConfig(
    val targetUrl: String = MonitorDefaults.VODAFONE_RED_NUMBERS_URL,
    val intervalSeconds: Int = MonitorDefaults.DEFAULT_INTERVAL_SECONDS,
    val isMonitoring: Boolean = false,
    val alertOnIncrease: Boolean = true,
    val alertOnDecrease: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val pinnedSelector: String = "",
    val pinnedSampleText: String = ""
)

enum class ExtractionMethod(val labelAr: String) {
    PINNED_SELECTOR("عنصر محدد يدوياً"),
    BOTTOM_COUNTER("العداد أسفل الأرقام"),
    XHR_TOTAL("بيانات الشبكة (API)"),
    MANUAL_WEBVIEW("قراءة من الصفحة المباشرة")
}

sealed interface FetchResult {
    data class Success(
        val count: Int,
        val rawText: String,
        val method: ExtractionMethod,
        val pageTitle: String,
        val candidates: List<String> = emptyList()
    ) : FetchResult

    data class CounterNotFound(
        val pageTitle: String,
        val diagnosticText: String,
        val candidates: List<String> = emptyList()
    ) : FetchResult

    data class Error(
        val message: String
    ) : FetchResult
}

data class MonitorRuntimeStatus(
    val isServiceRunning: Boolean = false,
    val isCheckingNow: Boolean = false,
    val lastCheckMillis: Long? = null,
    val nextCheckMillis: Long? = null,
    val lastError: String? = null,
    val lastDiagnostic: String? = null,
    val lastSourceMethod: ExtractionMethod? = null,
    val checkCountSession: Int = 0
)
