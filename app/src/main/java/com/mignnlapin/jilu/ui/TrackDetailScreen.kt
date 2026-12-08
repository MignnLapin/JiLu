package com.mignnlapin.jilu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mignnlapin.jilu.data.TrackRecord
import com.mignnlapin.jilu.util.Geo
import com.mignnlapin.jilu.util.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackDetailScreen(
    track: TrackRecord,
    amapKey: String,
    onBack: () -> Unit,
    onEditKey: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("轨迹详情") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("返回") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatCell("距离", Geo.formatDistance(track.distanceMeters), Modifier.weight(1f))
                        StatCell("时长", Geo.formatDuration(track.durationMs), Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatCell(
                            "平均速度",
                            String.format(Locale.US, "%.1f", track.averageSpeedKmh),
                            Modifier.weight(1f),
                            "km/h"
                        )
                        StatCell(
                            "最高速度",
                            String.format(Locale.US, "%.1f", track.maxSpeedKmh),
                            Modifier.weight(1f),
                            "km/h"
                        )
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                TrackMap(
                    points = track.points,
                    current = null,
                    apiKey = amapKey,
                    onRequestKey = onEditKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                )
            }

            SpeedRangeCard(track.points)
        }
    }
}

@Composable
private fun SpeedRangeCard(points: List<GeoPoint>) {
    var analysis by remember(points) { mutableStateOf<SpeedAnalysis?>(null) }

    LaunchedEffect(points) {
        analysis = withContext(Dispatchers.Default) { SpeedAnalysis.of(points) }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("速度里程", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "拖动滑条查看速度区间内的里程",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            val current = analysis
            if (current == null || current.totalMeters <= 0) {
                Text(
                    "定位数据不足",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            var low by remember(current) { mutableFloatStateOf(0f) }
            var high by remember(current) { mutableFloatStateOf(current.maxBucket.toFloat()) }

            val lowInt = low.roundToInt()
            val highInt = high.roundToInt()
            val meters = current.metersBetween(lowInt, highInt)
            val percent = if (current.totalMeters <= 0) 0 else
                (meters * 100.0 / current.totalMeters).roundToInt()

            Text(
                text = when {
                    lowInt == 0 && highInt >= current.maxBucket -> "全部速度"
                    highInt >= current.maxBucket -> "≥ $lowInt km/h"
                    else -> "$lowInt–$highInt km/h"
                },
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "${Geo.formatDistance(meters)}（$percent%）",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            RangeSlider(
                value = low..high,
                onValueChange = { range ->
                    low = range.start
                    high = range.endInclusive
                },
                valueRange = 0f..current.maxBucket.toFloat(),
                steps = if (current.maxBucket > 1) current.maxBucket - 1 else 0,
                modifier = Modifier.padding(top = 8.dp)
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "0 km/h",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "${current.maxBucket} km/h",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "总里程 ${Geo.formatDistance(current.totalMeters)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private class SpeedAnalysis(
    private val buckets: DoubleArray,
    val totalMeters: Double,
    val maxBucket: Int
) {
    fun metersBetween(low: Int, high: Int): Double {
        if (low > high) return 0.0
        var sum = 0.0
        val end = if (high >= maxBucket) buckets.size - 1 else high - 1
        for (bucket in low..end) {
            sum += buckets[bucket]
        }
        return sum
    }

    companion object {
        fun of(points: List<GeoPoint>): SpeedAnalysis {
            val buckets = DoubleArray(151)
            var total = 0.0
            var observed = 0

            for (index in 1 until points.size) {
                val previous = points[index - 1]
                val point = points[index]
                val dt = point.timeMs - previous.timeMs
                if (dt < 200 || dt > 60_000) continue

                val meters = Geo.distanceMeters(previous.lat, previous.lng, point.lat, point.lng)
                if (meters < 0 || meters > 1000) continue

                val kmh = meters / 1000.0 / (dt / 3600000.0)
                val bucket = floor(kmh).toInt().coerceIn(0, 150)
                buckets[bucket] += meters
                total += meters
                if (bucket > observed) observed = bucket
            }

            return SpeedAnalysis(buckets, total, maxOf(10, minOf(150, observed + 1)))
        }
    }
}
