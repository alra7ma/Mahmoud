package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.RedMonitorApp
import com.example.data.CounterRepository
import com.example.data.FetchResult
import com.example.engine.AlertNotifier
import com.example.engine.VodafoneCounterFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MonitorForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_MONITOR"
        const val ACTION_STOP = "com.example.action.STOP_MONITOR"
        const val ACTION_CHECK_NOW = "com.example.action.CHECK_NOW"

        fun startMonitoring(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopMonitoring(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun checkNow(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java).apply {
                action = ACTION_CHECK_NOW
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorLoopJob: Job? = null

    private lateinit var repository: CounterRepository
    private lateinit var fetcher: VodafoneCounterFetcher
    private lateinit var notifier: AlertNotifier

    override fun onCreate() {
        super.onCreate()
        val app = application as RedMonitorApp
        repository = app.repository
        fetcher = app.fetcher
        notifier = app.notifier
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    repository.preferences.setMonitoring(false)
                    repository.updateRuntimeStatus {
                        it.copy(isServiceRunning = false, isCheckingNow = false, nextCheckMillis = null)
                    }
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_CHECK_NOW -> {
                ensureForegroundStarted()
                serviceScope.launch {
                    performSingleCheck()
                }
                return START_STICKY
            }

            else -> {
                ensureForegroundStarted()
                startMonitorLoop()
                return START_STICKY
            }
        }
    }

    private fun ensureForegroundStarted() {
        val notification = notifier.buildStatusNotification(
            currentCount = null,
            lastCheckMillis = repository.runtimeStatus.value.lastCheckMillis,
            isChecking = true
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AlertNotifier.STATUS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(AlertNotifier.STATUS_NOTIFICATION_ID, notification)
        }
    }

    private fun startMonitorLoop() {
        if (monitorLoopJob?.isActive == true) return
        monitorLoopJob = serviceScope.launch {
            repository.preferences.setMonitoring(true)
            repository.updateRuntimeStatus { it.copy(isServiceRunning = true) }

            while (isActive) {
                val config = repository.preferences.getConfigOnce()
                if (!config.isMonitoring) break

                performSingleCheck()

                val intervalMs = config.intervalSeconds.coerceAtLeast(15) * 1000L
                val nextAt = System.currentTimeMillis() + intervalMs
                repository.updateRuntimeStatus { it.copy(nextCheckMillis = nextAt) }
                delay(intervalMs)
            }
        }
    }

    private suspend fun performSingleCheck() {
        if (repository.runtimeStatus.value.isCheckingNow) return
        val config = repository.preferences.getConfigOnce()

        repository.updateRuntimeStatus {
            it.copy(isCheckingNow = true, lastError = null)
        }
        val latestBefore = repository.runtimeStatus.value.lastCheckMillis
        val currentSnapshot = repository.getLatestSnapshotOnce()?.count
        notifier.updateStatusNotification(currentSnapshot, latestBefore, isChecking = true)

        when (val result = fetcher.fetchCounter(config.targetUrl, config.pinnedSelector)) {
            is FetchResult.Success -> {
                val saved = repository.recordReading(
                    count = result.count,
                    rawText = result.rawText,
                    method = result.method,
                    url = config.targetUrl
                )
                val now = saved.checkedAtMillis
                repository.updateRuntimeStatus {
                    it.copy(
                        isCheckingNow = false,
                        lastCheckMillis = now,
                        lastError = null,
                        lastDiagnostic = null,
                        lastSourceMethod = result.method,
                        checkCountSession = it.checkCountSession + 1
                    )
                }
                notifier.updateStatusNotification(saved.count, now, isChecking = false)

                val prev = saved.previousCount
                if (prev != null && saved.delta != 0) {
                    val shouldAlert = (saved.delta > 0 && config.alertOnIncrease) ||
                        (saved.delta < 0 && config.alertOnDecrease)
                    if (shouldAlert) {
                        notifier.sendCounterChangeAlert(
                            previousCount = prev,
                            newCount = saved.count,
                            rawText = result.rawText,
                            playSound = config.soundEnabled,
                            vibrate = config.vibrationEnabled
                        )
                    }
                }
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
                notifier.updateStatusNotification(currentSnapshot, now, isChecking = false)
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
                notifier.updateStatusNotification(currentSnapshot, now, isChecking = false)
            }
        }
    }

    override fun onDestroy() {
        monitorLoopJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
