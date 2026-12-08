package com.mignnlapin.jilu.data

import com.mignnlapin.jilu.util.Geo
import com.mignnlapin.jilu.util.GeoPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class TrackRecord(
    val id: Long,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val distanceMeters: Double,
    val points: List<GeoPoint>
) {
    val durationMs: Long get() = (endTimeMs - startTimeMs).coerceAtLeast(0)

    val averageSpeedKmh: Double
        get() = if (durationMs <= 0) 0.0 else distanceMeters / 1000.0 / (durationMs / 3600000.0)

    val maxSpeedKmh: Double
        get() {
            var max = 0.0
            for (i in 1 until points.size) {
                val dt = points[i].timeMs - points[i - 1].timeMs
                if (dt in 200..60_000) {
                    val d = Geo.distanceMeters(points[i - 1].lat, points[i - 1].lng, points[i].lat, points[i].lng)
                    if (d <= 1000) {
                        max = maxOf(max, d / 1000.0 / (dt / 3600000.0))
                    }
                }
            }
            return max
        }
}

class TrackStore(private val context: android.content.Context) {

    private val file: File get() = File(context.filesDir, "tracks.json")

    @Synchronized
    fun all(): List<TrackRecord> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index -> parse(array.optJSONObject(index)) }
                .sortedByDescending { it.startTimeMs }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(record: TrackRecord) {
        val records = all().filter { it.id != record.id } + record
        val array = JSONArray()
        records.sortedBy { it.startTimeMs }.forEach { array.put(toJson(it)) }
        file.writeText(array.toString())
    }

    @Synchronized
    fun delete(id: Long) {
        val records = all().filter { it.id != id }
        val array = JSONArray()
        records.sortedBy { it.startTimeMs }.forEach { array.put(toJson(it)) }
        file.writeText(array.toString())
    }

    private fun toJson(record: TrackRecord): JSONObject {
        val json = JSONObject()
        json.put("id", record.id)
        json.put("start", record.startTimeMs)
        json.put("end", record.endTimeMs)
        json.put("distance", record.distanceMeters)
        val points = JSONArray()
        record.points.forEach { point ->
            points.put(JSONArray().put(point.lat).put(point.lng).put(point.timeMs))
        }
        json.put("points", points)
        return json
    }

    private fun parse(json: JSONObject?): TrackRecord? {
        if (json == null) return null
        return try {
            val pointsJson = json.optJSONArray("points") ?: JSONArray()
            val points = ArrayList<GeoPoint>(pointsJson.length())
            for (i in 0 until pointsJson.length()) {
                val item = pointsJson.optJSONArray(i) ?: continue
                points.add(GeoPoint(item.optDouble(0), item.optDouble(1), item.optLong(2)))
            }
            TrackRecord(
                id = json.optLong("id"),
                startTimeMs = json.optLong("start"),
                endTimeMs = json.optLong("end"),
                distanceMeters = json.optDouble("distance"),
                points = points
            )
        } catch (e: Exception) {
            null
        }
    }
}
