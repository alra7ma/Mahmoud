package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExtractionMethod
import com.example.ui.MonitorUiState
import com.example.ui.components.ChangeEventCard
import com.example.ui.components.CounterTrendChart
import com.example.ui.components.DeltaBadge
import com.example.ui.formatIntervalAr
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: MonitorUiState,
    onToggleMonitoring: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenLivePage: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(uiState.runtime.isServiceRunning, uiState.runtime.nextCheckMillis) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val latest = uiState.latestSnapshot
    val isActive = uiState.runtime.isServiceRunning || uiState.config.isMonitoring
    val isChecking = uiState.runtime.isCheckingNow

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                LiveStatusHeader(
                    isMonitoring = isActive,
                    isChecking = isChecking,
                    intervalSeconds = uiState.config.intervalSeconds,
                    nextCheckMillis = uiState.runtime.nextCheckMillis,
                    nowMillis = nowMillis
                )
            }

            item {
                HeroCounterCard(
                    count = latest?.count,
                    previousCount = latest?.previousCount,
                    delta = latest?.delta ?: 0,
                    rawCounterText = latest?.rawCounterText,
                    sourceMethod = latest?.sourceMethod,
                    lastCheckMillis = uiState.runtime.lastCheckMillis ?: latest?.checkedAtMillis,
                    isChecking = isChecking,
                    isMonitoring = isActive,
                    pinnedActive = uiState.config.pinnedSelector.isNotBlank(),
                    onToggleMonitoring = onToggleMonitoring,
                    onCheckNow = onCheckNow
                )
            }

            if (!uiState.runtime.lastError.isNullOrBlank()) {
                item {
                    DiagnosticErrorCard(
                        errorText = uiState.runtime.lastError,
                        diagnosticText = uiState.runtime.lastDiagnostic,
                        onOpenLivePage = onOpenLivePage
                    )
                }
            }

            item {
                QuickStatsRow(
                    allSnapshots = uiState.allSnapshots,
                    changeEvents = uiState.changeEvents
                )
            }

            item {
                CounterTrendChart(points = uiState.chartPoints)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "أحدث تغيّرات العداد",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${uiState.changeEvents.size} حدث",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiState.changeEvents.isEmpty()) {
                item {
                    EmptyEventsCard(onOpenLivePage = onOpenLivePage)
                }
            } else {
                items(
                    items = uiState.changeEvents.take(8),
                    key = { it.id }
                ) { event ->
                    ChangeEventCard(snapshot = event)
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun LiveStatusHeader(
    isMonitoring: Boolean,
    isChecking: Boolean,
    intervalSeconds: Int,
    nextCheckMillis: Long?,
    nowMillis: Long
) {
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val countdownText = if (isMonitoring && nextCheckMillis != null && nextCheckMillis > nowMillis) {
        val remSec = ((nextCheckMillis - nowMillis) / 1000L).toInt()
        "الفحص القادم: ${remSec}ث"
    } else if (isMonitoring) {
        "كل ${formatIntervalAr(intervalSeconds)}"
    } else {
        "جاهز للرصد"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isChecking -> MaterialTheme.colorScheme.tertiary
                                isMonitoring -> MaterialTheme.colorScheme.secondary.copy(alpha = pulseAlpha)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                )
                Text(
                    text = when {
                        isChecking -> stringResource(R.string.status_checking_now)
                        isMonitoring -> stringResource(R.string.status_monitoring_active)
                        else -> stringResource(R.string.status_monitoring_paused)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = countdownText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HeroCounterCard(
    count: Int?,
    previousCount: Int?,
    delta: Int,
    rawCounterText: String?,
    sourceMethod: String?,
    lastCheckMillis: Long?,
    isChecking: Boolean,
    isMonitoring: Boolean,
    pinnedActive: Boolean,
    onToggleMonitoring: () -> Unit,
    onCheckNow: () -> Unit
) {
    val glowColor = MaterialTheme.colorScheme.primary
    val methodTitle = when {
        pinnedActive -> "عنصر مثبّت يدوياً"
        sourceMethod != null -> runCatching {
            ExtractionMethod.valueOf(sourceMethod).labelAr
        }.getOrDefault("العداد أسفل الأرقام")
        else -> "العداد أسفل الأرقام"
    }

    val lastTimeText = lastCheckMillis?.let {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
    } ?: "لم يتم الفحص بعد"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.28f),
                            radius = size.width * 0.65f
                        )
                    )
                }
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Radar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = methodTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Text(
                    text = "آخر فحص: $lastTimeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "العدد الإجمالي للأرقام المعروضة",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(6.dp))

            AnimatedContent(
                targetState = count,
                transitionSpec = {
                    (slideInVertically { -it / 2 } + fadeIn(tween(260)))
                        .togetherWith(slideOutVertically { it / 2 } + fadeOut(tween(200)))
                },
                label = "counterDigits"
            ) { displayCount ->
                Text(
                    text = displayCount?.toString() ?: "---",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("hero_counter_value")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (count != null) {
                DeltaBadge(delta = delta, previousCount = previousCount)
            }

            if (!rawCounterText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "النص المرصود: $rawCounterText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onToggleMonitoring,
                    modifier = Modifier
                        .weight(1.35f)
                        .height(52.dp)
                        .testTag("toggle_monitoring_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isMonitoring) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isMonitoring) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(
                        imageVector = if (isMonitoring) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isMonitoring) {
                            stringResource(R.string.action_stop_monitoring)
                        } else {
                            stringResource(R.string.action_start_monitoring)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onCheckNow,
                    enabled = !isChecking,
                    modifier = Modifier
                        .weight(0.95f)
                        .height(52.dp)
                        .testTag("check_now_button"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh_now),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "فحص الآن",
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticErrorCard(
    errorText: String,
    diagnosticText: String?,
    onOpenLivePage: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (!diagnosticText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "نصوص قريبة في الصفحة: $diagnosticText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenLivePage,
                modifier = Modifier.testTag("open_live_page_fix_button")
            ) {
                Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("افتح الصفحة المباشرة لتحديد العداد يدوياً")
            }
        }
    }
}

@Composable
private fun QuickStatsRow(
    allSnapshots: List<com.example.data.CounterSnapshot>,
    changeEvents: List<com.example.data.CounterSnapshot>
) {
    val maxCount = allSnapshots.maxOfOrNull { it.count }?.toString() ?: "—"
    val minCount = allSnapshots.minOfOrNull { it.count }?.toString() ?: "—"
    val increases = changeEvents.count { it.delta > 0 }
    val decreases = changeEvents.count { it.delta < 0 }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatTile(label = "أعلى قيمة", value = maxCount, modifier = Modifier.weight(1f))
        StatTile(label = "أقل قيمة", value = minCount, modifier = Modifier.weight(1f))
        StatTile(label = "زيادة / نقص", value = "$increases / $decreases", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyEventsCard(onOpenLivePage: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "لا توجد قراءات مسجلة بعد",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "اضغط «فحص الآن» أو «بدء المراقبة التلقائية» لقراءة العداد أسفل أرقام فودافون RED، أو افتح الصفحة المباشرة للمعاينة.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            FilledTonalButton(onClick = onOpenLivePage) {
                Text("معاينة الصفحة المباشرة")
            }
        }
    }
}
