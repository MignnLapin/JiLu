package com.mignnlapin.jilu.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mignnlapin.jilu.data.Settings
import com.mignnlapin.jilu.data.TrackRecord
import com.mignnlapin.jilu.recording.TrackingRepository
import com.mignnlapin.jilu.recording.TrackingService
import com.mignnlapin.jilu.ui.theme.JiLuTheme
import com.mignnlapin.jilu.update.UpdateManager
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Home : Screen
    data class Detail(val track: TrackRecord) : Screen
}

@Composable
fun JiLuRoot(activity: android.app.Activity) {
    val context = LocalContext.current

    val state by TrackingRepository.state.collectAsStateWithLifecycle()
    val tracks by TrackingRepository.tracks.collectAsStateWithLifecycle()

    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var amapKey by remember { mutableStateOf(Settings.amapKey(context)) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<TrackRecord?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            startWhenReady(context)
        } else {
            Toast.makeText(context, "需要定位权限才能记录轨迹", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        TrackingRepository.refreshTracks(context)
        delay(1500)
        UpdateManager.check(activity, false)
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) {
                    TrackingRepository.setBattery(level * 100 / scale)
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    JiLuTheme {
        androidx.activity.compose.BackHandler(enabled = screen is Screen.Detail) {
            screen = Screen.Home
        }

        when (val current = screen) {
            Screen.Home -> HomeScreen(
                state = state,
                tracks = tracks,
                amapKey = amapKey,
                onStart = {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        startWhenReady(context)
                    } else {
                        val permissions = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            permissions.add(Manifest.permission.ACTIVITY_RECOGNITION)
                        }
                        permissionLauncher.launch(permissions.toTypedArray())
                    }
                },
                onPause = { TrackingService.send(context, TrackingService.ACTION_PAUSE) },
                onResume = { TrackingService.send(context, TrackingService.ACTION_RESUME) },
                onStop = { TrackingService.send(context, TrackingService.ACTION_STOP) },
                onOpenTrack = { screen = Screen.Detail(it) },
                onDeleteTrack = { pendingDelete = it },
                onEditKey = { showKeyDialog = true },
                onCheckUpdate = { UpdateManager.check(activity, true) }
            )

            is Screen.Detail -> TrackDetailScreen(
                track = current.track,
                amapKey = amapKey,
                onBack = { screen = Screen.Home },
                onEditKey = { showKeyDialog = true }
            )
        }

        if (showKeyDialog) {
            AmapKeyDialog(
                currentKey = amapKey,
                onDismiss = { showKeyDialog = false },
                onSaved = {
                    amapKey = it
                    showKeyDialog = false
                }
            )
        }

        pendingDelete?.let { track ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除记录") },
                text = { Text("确定删除这条轨迹吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        com.mignnlapin.jilu.data.TrackStore(context).delete(track.id)
                        TrackingRepository.refreshTracks(context)
                        pendingDelete = null
                    }) { Text("删除") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("取消") }
                }
            )
        }
    }
}

private fun startWhenReady(context: Context) {
    val enabled = try {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
    } catch (e: Exception) {
        false
    }
    if (!enabled) {
        Toast.makeText(context, "请先打开 GPS 定位", Toast.LENGTH_LONG).show()
        context.startActivity(Intent(AndroidSettings.ACTION_LOCATION_SOURCE_SETTINGS))
        return
    }
    TrackingService.send(context, TrackingService.ACTION_START)
}
