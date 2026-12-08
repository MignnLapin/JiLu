package com.mignnlapin.jilu.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mignnlapin.jilu.MainActivity
import com.mignnlapin.jilu.R
import com.mignnlapin.jilu.data.TrackRecord
import com.mignnlapin.jilu.data.TrackStore
import com.mignnlapin.jilu.util.Geo
import com.mignnlapin.jilu.util.GeoPoint

class TrackingService : Service(), LocationListener, SensorEventListener {

    companion object {
        const val ACTION_START = "com.mignnlapin.jilu.START"
        const val ACTION_PAUSE = "com.mignnlapin.jilu.PAUSE"
        const val ACTION_RESUME = "com.mignnlapin.jilu.RESUME"
        const val ACTION_STOP = "com.mignnlapin.jilu.STOP"

        private const val CHANNEL_ID = "tracking"
        private const val NOTIFICATION_ID = 1001

        fun send(context: Context, action: String) {
            val intent = Intent(context, TrackingService::class.java).setAction(action)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private lateinit var locationManager: LocationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    private var recording = false
    private var paused = false
    private var startTimeMs = 0L
    private var accumulatedMs = 0L
    private var segmentStartMs = 0L
    private var distanceMeters = 0.0
    private var smoothedSpeedKmh = 0.0
    private var lastAccepted: Location? = null
    private val points = ArrayList<GeoPoint>(2048)
    private var trackId = 0L

    private var stepSensor: Sensor? = null
    private var stepBase = -1
    private var steps = 0

    private val ticker = object : Runnable {
        override fun run() {
            publish()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_PAUSE -> pauseTracking()
            ACTION_RESUME -> resumeTracking()
            ACTION_STOP -> stopTracking()
            else -> if (!recording) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startTracking() {
        if (recording) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return
        }

        recording = true
        paused = false
        distanceMeters = 0.0
        smoothedSpeedKmh = 0.0
        lastAccepted = null
        points.clear()
        steps = 0
        stepBase = -1
        trackId = System.currentTimeMillis()
        startTimeMs = System.currentTimeMillis()
        segmentStartMs = System.currentTimeMillis()
        accumulatedMs = 0L

        startForegroundNotification()

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JiLu:tracking").apply {
            setReferenceCounted(false)
            acquire()
        }

        registerLocation()
        registerSteps()

        handler.removeCallbacks(ticker)
        handler.post(ticker)

        publish()
    }

    private fun pauseTracking() {
        if (!recording || paused) return
        paused = true
        accumulatedMs += System.currentTimeMillis() - segmentStartMs
        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
        }
        lastAccepted = null
        smoothedSpeedKmh = 0.0
        publish()
    }

    private fun resumeTracking() {
        if (!recording || !paused) return
        paused = false
        segmentStartMs = System.currentTimeMillis()
        lastAccepted = null
        registerLocation()
        publish()
    }

    private fun stopTracking() {
        if (!recording) {
            stopSelf()
            return
        }
        val endTime = System.currentTimeMillis()
        if (!paused) {
            accumulatedMs += endTime - segmentStartMs
        }
        val elapsed = accumulatedMs

        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
        }
        try {
            (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        } catch (_: Exception) {
        }

        if (points.size >= 2 || distanceMeters > 0) {
            val record = TrackRecord(
                id = trackId,
                startTimeMs = startTimeMs,
                endTimeMs = startTimeMs + elapsed,
                distanceMeters = distanceMeters,
                points = ArrayList(points)
            )
            TrackStore(applicationContext).save(record)
            TrackingRepository.refreshTracks(applicationContext)
        }

        recording = false
        paused = false
        releaseWakeLock()
        handler.removeCallbacks(ticker)
        TrackingRepository.reset()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerLocation() {
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()
            )
            if (locationManager.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, 2000L, 0f, this, Looper.getMainLooper()
                )
            }
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun registerSteps() {
        val sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor != null) {
            try {
                sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
            } catch (_: Exception) {
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        if (!recording || paused) return

        if (location.hasAccuracy() && location.accuracy > 35f) {
            return
        }

        val last = lastAccepted
        if (last == null) {
            accept(location, null, 0.0)
            return
        }

        val dt = location.time - last.time
        if (dt < 500) return

        val meters = Geo.distanceMeters(last.latitude, last.longitude, location.latitude, location.longitude)

        if (dt > 30_000 || meters > 800) {
            // GPS gap or an obvious jump: restart the segment without adding distance.
            lastAccepted = location
            return
        }

        if (meters < 1.2) {
            smoothedSpeedKmh *= 0.6
            if (smoothedSpeedKmh < 1.5) smoothedSpeedKmh = 0.0
            lastAccepted = location
            publish()
            return
        }

        val speedKmh = meters / 1000.0 / (dt / 3600000.0)
        smoothedSpeedKmh = if (smoothedSpeedKmh <= 0.0) speedKmh else smoothedSpeedKmh * 0.6 + speedKmh * 0.4

        val effectiveSpeed = if (smoothedSpeedKmh < 1.5) 0.0 else smoothedSpeedKmh
        if (effectiveSpeed > 0.0) {
            distanceMeters += meters
        }

        accept(location, last, if (effectiveSpeed > 0.0) meters else 0.0)
    }

    private fun accept(location: Location, last: Location?, meters: Double) {
        points.add(GeoPoint(location.latitude, location.longitude, location.time))
        lastAccepted = location
        publish()
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_STEP_COUNTER) {
            val total = event.values[0].toInt()
            if (stepBase < 0) stepBase = total
            steps = (total - stepBase).coerceAtLeast(0)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun publish() {
        if (!recording) return
        val elapsed = if (paused) accumulatedMs else accumulatedMs + (System.currentTimeMillis() - segmentStartMs)
        TrackingRepository.state.value = TrackingRepository.State(
            recording = true,
            paused = paused,
            distanceMeters = distanceMeters,
            elapsedMs = elapsed,
            speedKmh = if (paused) 0.0 else smoothedSpeedKmh,
            latitude = lastAccepted?.latitude,
            longitude = lastAccepted?.longitude,
            points = ArrayList(points),
            steps = steps,
            batteryPercent = TrackingRepository.state.value.batteryPercent
        )
        updateNotification(elapsed)
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "记录轨迹", NotificationManager.IMPORTANCE_LOW)
        channel.description = "后台记录 GPS 轨迹"
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification(elapsed: Long): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_track)
            .setContentTitle(if (paused) "已暂停" else "正在记录")
            .setContentText("${Geo.formatDistance(distanceMeters)} · ${Geo.formatDuration(elapsed)}")
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)

        if (paused) {
            builder.addAction(0, "继续", servicePendingIntent(ACTION_RESUME, 1))
        } else {
            builder.addAction(0, "暂停", servicePendingIntent(ACTION_PAUSE, 2))
        }
        builder.addAction(0, "结束", servicePendingIntent(ACTION_STOP, 3))
        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TrackingService::class.java).setAction(action)
        return PendingIntent.getService(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startForegroundNotification() {
        val notification = buildNotification(0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(elapsed: Long) {
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, buildNotification(elapsed))
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
        }
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
