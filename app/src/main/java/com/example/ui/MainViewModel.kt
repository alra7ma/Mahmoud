package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RedMonitorApp
import com.example.data.CounterSnapshot
import com.example.data.ExtractionMethod
import com.example.data.FetchResult
import com.example.data.MonitorConfig
import com.example.data.MonitorDefaults
import com.example.data.MonitorRuntimeStatus
import com.example.service.MonitorForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val route: String) {
    DASHBOARD("dashboard"),
    LIVE_PAGE("live_page"),
    HISTORY("history"),
    SETTINGS("settings")
}

enum class HistoryFilter(val labelAr: String) {
    ALL("الكل"),
    INCREASES("الزيادات"),
    DECREASES("النقصان")
}

data class MonitorUiState(
    val config: MonitorConfig = MonitorConfig(),
    val latestSnapshot: CounterSnapshot? = null,
    val changeEvents: List<CounterSnapshot> = emptyList(),
    val allSnapshots: List<CounterSnapshot> = emptyList(),
    val chartPoints: List<CounterSnapshot> = emptyList(),
    val runtime: MonitorRuntimeStatus = MonitorRuntimeStatus(),
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RedMonitorApp
    private val repository = app.repository
    private val fetcher = app.fetcher
    private val notifier = app.notifier

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    private val _toastMessage = MutableStateFlow<String?>(null)
    private val _selectedTab = MutableStateFlow(AppTab.DASHBOARD)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    val uiState: StateFlow<MonitorUiState> = combine(
        repository.config,
        repository.latestSnapshot,
        repository.changeEvents,
        repository.allSnapshots,
        repository.chartPoints,
        repository.runtimeStatus,
        _historyFilter,
        _toastMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        MonitorUiState(
            config = values[0] as MonitorConfig,
            latestSnapshot = values[1] as CounterSnapshot?,
            changeEvents = values[2] as List<CounterSnapshot>,
            allSnapshots = values[3] as List<CounterSnapshot>,
            chartPoints = values[4] as List<CounterSnapshot>,
            runtime = values[5] as MonitorRuntimeStatus,
            historyFilter = values[6] as HistoryFilter,
            toastMessage = values[7] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MonitorUiState()
    )

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun startMonitoring() {
        viewModelScope.launch {
            repository.preferences.setMonitoring(true)
            MonitorForegroundService.startMonitoring(app)
        }
    }

    fun stopMonitoring() {
        viewModelScope.launch {
            repository.preferences.setMonitoring(false)
            MonitorForegroundService.stopMonitoring(app)
        }
    }

    fun checkNow() {
        if (repository.runtimeStatus.value.isServiceRunning) {
            MonitorForegroundService.checkNow(app)
            return
        }
        if (repository.runtimeStatus.value.isCheckingNow) return

        viewModelScope.launch {
            val config = repository.preferences.getConfigOnce()
            repository.updateRuntimeStatus {
                it.copy(isCheckingNow = true, lastError = null)
            }

            when (val result = fetcher.fetchCounter(config.targetUrl, config.pinnedSelector)) {
                is FetchResult.Success -> {
                    handleExtractedCount(
                        count = result.count,
                        rawText = result.rawText,
                        method = result.method,
                        url = config.targetUrl,
                        config = config
                    )
                }

                is FetchResult.CounterNotFound -> {
                    val now = System.currentTimeMillis()
                    repository.updateRuntimeStatus {
                        it.copy(
                            isCheckingNow = false,
                            lastCheckMillis = now,
                            lastError = result.diagnosticText,
                            lastDiagnostic = result.candidates.take(4).joinToString(" | "),
                            checkCountSession = it.checkCountSession + 1
                        )
                    }
                }

                is FetchResult.Error -> {
                    val now = System.currentTimeMillis()
                    repository.updateRuntimeStatus {
                        it.copy(
                            isCheckingNow = false,
                            lastCheckMillis = now,
                            lastError = result.message,
                            checkCountSession = it.checkCountSession + 1
                        )
                    }
                }
            }
        }
    }

    fun onLivePageExtracted(count: Int, rawText: String, method: ExtractionMethod) {
        viewModelScope.launch {
            val config = repository.preferences.getConfigOnce()
            handleExtractedCount(
                count = count,
                rawText = rawText,
                method = method,
                url = config.targetUrl,
                config = config
            )
            _toastMessage.value = "تم تحديث العداد من الصفحة المباشرة: $count"
        }
    }

    fun onCounterPinned(selector: String, sampleText: String, extractedCount: Int?) {
        viewModelScope.launch {
            repository.preferences.setPinnedCounter(selector, sampleText)
            val config = repository.preferences.getConfigOnce()
            if (extractedCount != null) {
                handleExtractedCount(
                    count = extractedCount,
                    rawText = sampleText,
                    method = ExtractionMethod.PINNED_SELECTOR,
                    url = config.targetUrl,
                    config = config
                )
                _toastMessage.value = "تم تثبيت العداد بنجاح ($extractedCount)"
            } else {
                _toastMessage.value = "تم حفظ محدد العنصر بنجاح"
            }
        }
    }

    fun clearPinnedCounter() {
        viewModelScope.launch {
            repository.preferences.clearPinnedCounter()
            _toastMessage.value = "تمت العودة للكشف التلقائي عن العداد أسفل الأرقام"
        }
    }

    fun setIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            repository.preferences.setIntervalSeconds(seconds)
            _toastMessage.value = "تم ضبط الفاصل الزمني على ${formatIntervalAr(seconds)}"
        }
    }

    fun setTargetUrl(url: String) {
        viewModelScope.launch {
            repository.preferences.setTargetUrl(url)
            _toastMessage.value = "تم حفظ رابط المراقبة"
        }
    }

    fun resetDefaultUrl() {
        viewModelScope.launch {
            repository.preferences.setTargetUrl(MonitorDefaults.VODAFONE_RED_NUMBERS_URL)
            _toastMessage.value = "تمت استعادة رابط فودافون RED الافتراضي"
        }
    }

    fun setAlertOnIncrease(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setAlertOnIncrease(enabled) }
    }

    fun setAlertOnDecrease(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setAlertOnDecrease(enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setSoundEnabled(enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.preferences.setVibrationEnabled(enabled) }
    }

    fun sendTestAlert() {
        val cfg = uiState.value.config
        notifier.sendTestAlert(playSound = cfg.soundEnabled, vibrate = cfg.vibrationEnabled)
        _toastMessage.value = "تم إرسال تنبيه تجريبي"
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _toastMessage.value = "تم مسح سجل القراءات"
        }
    }

    private suspend fun handleExtractedCount(
        count: Int,
        rawText: String,
        method: ExtractionMethod,
        url: String,
        config: MonitorConfig
    ) {
        val saved = repository.recordReading(
            count = count,
            rawText = rawText,
            method = method,
            url = url
        )
        val now = saved.checkedAtMillis
        repository.updateRuntimeStatus {
            it.copy(
                isCheckingNow = false,
                lastCheckMillis = now,
                lastError = null,
                lastDiagnostic = null,
                lastSourceMethod = method,
                checkCountSession = it.checkCountSession + 1
            )
        }
        val prev = saved.previousCount
        if (prev != null && saved.delta != 0) {
            val shouldAlert = (saved.delta > 0 && config.alertOnIncrease) ||
                (saved.delta < 0 && config.alertOnDecrease)
            if (shouldAlert) {
                notifier.sendCounterChangeAlert(
                    previousCount = prev,
                    newCount = saved.count,
                    rawText = rawText,
                    playSound = config.soundEnabled,
                    vibrate = config.vibrationEnabled
                )
            }
        }
    }
}

fun formatIntervalAr(seconds: Int): String = when {
    seconds < 60 -> "$seconds ثانية"
    seconds == 60 -> "دقيقة واحدة"
    seconds % 60 == 0 -> "${seconds / 60} دقائق"
    else -> "$seconds ثانية"
}
