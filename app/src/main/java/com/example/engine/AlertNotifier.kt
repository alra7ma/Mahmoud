package com.example.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.service.MonitorForegroundService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlertNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_STATUS = "monitor_status_channel"
        const val CHANNEL_ALERTS = "counter_alerts_channel"
        const val STATUS_NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_BASE_ID = 2000
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val statusChannel = NotificationChannel(
                CHANNEL_STATUS,
                context.getString(R.string.channel_status_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_status_desc)
                setShowBadge(false)
            }

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .build()

            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.channel_alerts_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_alerts_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 280, 140, 320)
                setSound(soundUri, audioAttrs)
            }

            notificationManager.createNotificationChannel(statusChannel)
            notificationManager.createNotificationChannel(alertsChannel)
        }
    }

    fun buildStatusNotification(
        currentCount: Int?,
        lastCheckMillis: Long?,
        isChecking: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val checkNowIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, MonitorForegroundService::class.java).apply {
                action = MonitorForegroundService.ACTION_CHECK_NOW
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            context,
            2,
            Intent(context, MonitorForegroundService::class.java).apply {
                action = MonitorForegroundService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val timeText = lastCheckMillis?.let {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
        } ?: "--:--"

        val title = when {
            isChecking -> "جاري فحص عداد أرقام RED…"
            currentCount != null -> "العدد الإجمالي الحالي: $currentCount رقم"
            else -> "مراقبة عداد أرقام RED نشطة"
        }

        val subtitle = "آخر فحص: $timeText • مراقبة العداد أسفل الأرقام"

        return NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "فحص الآن", checkNowIntent)
            .addAction(0, "إيقاف", stopIntent)
            .build()
    }

    fun updateStatusNotification(currentCount: Int?, lastCheckMillis: Long?, isChecking: Boolean) {
        if (!hasNotificationPermission()) return
        NotificationManagerCompat.from(context).notify(
            STATUS_NOTIFICATION_ID,
            buildStatusNotification(currentCount, lastCheckMillis, isChecking)
        )
    }

    fun sendCounterChangeAlert(
        previousCount: Int,
        newCount: Int,
        rawText: String,
        playSound: Boolean,
        vibrate: Boolean
    ) {
        val delta = newCount - previousCount
        if (delta == 0) return

        val isIncrease = delta > 0
        val title = if (isIncrease) {
            "📈 ارتفع عداد الأرقام (+$delta)"
        } else {
            "📉 انخفض عداد الأرقام ($delta)"
        }

        val body = if (isIncrease) {
            "زاد العدد الإجمالي للأرقام المعروضة من $previousCount إلى $newCount"
        } else {
            "نقص العدد الإجمالي للأرقام المعروضة من $previousCount إلى $newCount"
        }

        val detail = if (rawText.isNotBlank()) "$body\nالنص المرصود: $rawText" else body

        if (vibrate) triggerVibration()
        if (playSound) triggerChime()

        if (!hasNotificationPermission()) return

        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)

        if (!playSound) builder.setSilent(true)

        val notifId = ALERT_NOTIFICATION_BASE_ID + ((System.currentTimeMillis() / 1000) % 500).toInt()
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun sendTestAlert(playSound: Boolean, vibrate: Boolean) {
        sendCounterChangeAlert(
            previousCount = 480,
            newCount = 483,
            rawText = "Showing 1 - 12 of 483 (تنبيه تجريبي)",
            playSound = playSound,
            vibrate = vibrate
        )
    }

    private fun triggerChime() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.play()
        }
    }

    @Suppress("DEPRECATION")
    private fun triggerVibration() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 280), -1)
                )
            } else {
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 280), -1)
                    )
                } else {
                    vibrator.vibrate(longArrayOf(0, 220, 120, 280), -1)
                }
            }
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
