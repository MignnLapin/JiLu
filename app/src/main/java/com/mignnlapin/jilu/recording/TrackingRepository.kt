package com.mignnlapin.jilu.recording

import android.content.Context
import com.mignnlapin.jilu.data.TrackRecord
import com.mignnlapin.jilu.data.TrackStore
import com.mignnlapin.jilu.util.GeoPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

object TrackingRepository {

    data class State(
        val recording: Boolean = false,
        val paused: Boolean = false,
        val distanceMeters: Double = 0.0,
        val elapsedMs: Long = 0L,
        val speedKmh: Double = 0.0,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val points: List<GeoPoint> = emptyList(),
        val steps: Int = 0,
        val batteryPercent: Int = -1
    )

    val state = MutableStateFlow(State())
    val tracks = MutableStateFlow<List<TrackRecord>>(emptyList())

    fun refreshTracks(context: Context) {
        tracks.value = TrackStore(context.applicationContext).all()
    }

    fun setBattery(percent: Int) {
        state.update { it.copy(batteryPercent = percent) }
    }

    internal fun reset() {
        state.update {
            State(batteryPercent = it.batteryPercent)
        }
    }
}
