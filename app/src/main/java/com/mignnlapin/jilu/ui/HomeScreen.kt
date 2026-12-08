package com.mignnlapin.jilu.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mignnlapin.jilu.data.TrackRecord
import com.mignnlapin.jilu.recording.TrackingRepository
import com.mignnlapin.jilu.util.Geo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: TrackingRepository.State,
    tracks: List<TrackRecord>,
    amapKey: String,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onOpenTrack: (TrackRecord) -> Unit,
    onDeleteTrack: (TrackRecord) -> Unit,
    onEditKey: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("JiLu", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = onCheckUpdate) { Text("检查更新") }
                    TextButton(onClick = onEditKey) { Text("地图 Key") }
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
            StatsCard(state)

            Card(modifier = Modifier.fillMaxWidth()) {
                TrackMap(
                    points = state.points,
                    current = if (state.latitude != null && state.longitude != null) {
                        com.mignnlapin.jilu.util.GeoPoint(
                            state.latitude!!, state.longitude!!, System.currentTimeMillis()
                        )
                    } else null,
                    apiKey = amapKey,
                    onRequestKey = onEditKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )
            }

            if (!state.recording) {
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Text("开始记录", fontSize = 18.sp)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = if (state.paused) onResume else onPause,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                    ) {
                        Text(if (state.paused) "继续" else "暂停", fontSize = 17.sp)
                    }
                    Button(
                        onClick = onStop,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("结束", fontSize = 17.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("历史记录", style = MaterialTheme.typography.titleMedium)

            if (tracks.isEmpty()) {
                Text(
                    "还没有记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                tracks.forEach { track ->
                    TrackHistoryItem(
                        track = track,
                        onClick = { onOpenTrack(track) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsCard(state: TrackingRepository.State) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                StatCell(
                    label = "距离",
                    value = Geo.formatDistance(state.distanceMeters),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "时长",
                    value = Geo.formatDuration(state.elapsedMs),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "速度",
                    value = String.format(Locale.US, "%.1f", state.speedKmh),
                    suffix = "km/h",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                InfoCell(
                    label = "电池",
                    value = if (state.batteryPercent >= 0) "${state.batteryPercent}%" else "--",
                    modifier = Modifier.weight(1f)
                )
                InfoCell(
                    label = "步数",
                    value = if (state.recording) state.steps.toString() else "--",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    suffix: String? = null
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        if (suffix != null) {
            Text(
                text = suffix,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InfoCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TrackHistoryItem(
    track: TrackRecord,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val date = remember(track.id) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(track.startTimeMs))
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(date, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "${Geo.formatDistance(track.distanceMeters)} · ${Geo.formatDuration(track.durationMs)} · 均速 " +
                            String.format(Locale.US, "%.1f km/h", track.averageSpeedKmh),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onDelete) { Text("删除") }
        }
    }
}
