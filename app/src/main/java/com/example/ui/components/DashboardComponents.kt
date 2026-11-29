package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CounterSnapshot
import com.example.data.ExtractionMethod
import com.example.ui.theme.DecreaseCoral
import com.example.ui.theme.DecreaseCoralDark
import com.example.ui.theme.IncreaseEmerald
import com.example.ui.theme.IncreaseEmeraldDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SteadyAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DeltaBadge(
    delta: Int,
    previousCount: Int?,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val (containerColor, contentColor, icon, label) = when {
        previousCount == null -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.AutoMirrored.Filled.TrendingFlat,
            "أول قراءة"
        )
        delta > 0 -> Quad(
            if (isDark) Color(0xFF0E3B23) else Color(0xFFD7F9E4),
            if (isDark) IncreaseEmeraldDark else IncreaseEmerald,
            Icons.AutoMirrored.Filled.TrendingUp,
            "+$delta زيادة"
        )
        delta < 0 -> Quad(
            if (isDark) Color(0xFF471216) else Color(0xFFFFE1E1),
            if (isDark) DecreaseCoralDark else DecreaseCoral,
            Icons.AutoMirrored.Filled.TrendingDown,
            "$delta نقصان"
        )
        else -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            SteadyAmber,
            Icons.AutoMirrored.Filled.TrendingFlat,
            "ثابت (0)"
        )
    }

    val cd = when {
        delta > 0 -> stringResource(R.string.cd_trend_up)
        delta < 0 -> stringResource(R.string.cd_trend_down)
        else -> stringResource(R.string.cd_trend_steady)
    }

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = cd,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = contentColor
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun CounterTrendChart(
    points: List<CounterSnapshot>,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val lineColor = MaterialTheme.colorScheme.primary
    val increaseColor = if (isDark) IncreaseEmeraldDark else IncreaseEmerald
    val decreaseColor = if (isDark) DecreaseCoralDark else DecreaseCoral
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "مسار تغيّر العداد",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (points.isNotEmpty()) {
                    val minVal = points.minOf { it.count }
                    val maxVal = points.maxOf { it.count }
                    Text(
                        text = "$minVal – $maxVal",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (points.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "سيظهر الرسم البياني بعد تسجيل قراءتين فأكثر",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    val padX = 16.dp.toPx()
                    val padY = 16.dp.toPx()
                    val w = (size.width - padX * 2).coerceAtLeast(1f)
                    val h = (size.height - padY * 2).coerceAtLeast(1f)

                    // Subtle horizontal grid lines
                    for (i in 0..2) {
                        val y = padY + (h / 2f) * i
                        drawLine(
                            color = gridColor,
                            start = Offset(padX, y),
                            end = Offset(padX + w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val minCount = points.minOf { it.count }
                    val maxCount = points.maxOf { it.count }
                    val span = (maxCount - minCount).coerceAtLeast(1)

                    val coords = points.mapIndexed { idx, snap ->
                        val x = padX + (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * w
                        val normalizedY = (snap.count - minCount).toFloat() / span.toFloat()
                        val y = padY + h - (normalizedY * h)
                        Offset(x, y) to snap
                    }

                    val linePath = Path().apply {
                        coords.forEachIndexed { idx, (pt, _) ->
                            if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(coords.last().first.x, padY + h)
                        lineTo(coords.first().first.x, padY + h)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lineColor.copy(alpha = 0.28f),
                                lineColor.copy(alpha = 0.01f)
                            ),
                            startY = padY,
                            endY = padY + h
                        )
                    )

                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    coords.forEach { (pt, snap) ->
                        val dotColor = when {
                            snap.delta > 0 -> increaseColor
                            snap.delta < 0 -> decreaseColor
                            else -> lineColor
                        }
                        drawCircle(
                            color = dotColor,
                            radius = if (snap.delta != 0) 4.5.dp.toPx() else 3.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChangeEventCard(
    snapshot: CounterSnapshot,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val accentColor = when {
        snapshot.delta > 0 -> if (isDark) IncreaseEmeraldDark else IncreaseEmerald
        snapshot.delta < 0 -> if (isDark) DecreaseCoralDark else DecreaseCoral
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val timeFormatted = SimpleDateFormat("yyyy/MM/dd  HH:mm:ss", Locale.getDefault())
        .format(Date(snapshot.checkedAtMillis))

    val methodLabel = runCatching {
        ExtractionMethod.valueOf(snapshot.sourceMethod).labelAr
    }.getOrDefault("رصد العداد")

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = snapshot.count.toString(),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (snapshot.previousCount != null) {
                        Text(
                            text = "(كان ${snapshot.previousCount})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = snapshot.rawCounterText.ifBlank { methodLabel },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$timeFormatted • $methodLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            DeltaBadge(
                delta = snapshot.delta,
                previousCount = snapshot.previousCount
            )
        }
    }
}
