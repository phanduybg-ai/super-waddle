package com.vn2000.survey.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.vn2000.survey.MainActivity
import com.vn2000.survey.R
import com.vn2000.survey.geo.Vn2000Projection
import com.vn2000.survey.model.SurveyStorage
import com.vn2000.survey.model.TrackPoint
import com.vn2000.survey.model.TrackingConfig
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object TrackingState {
    @Volatile
    var isRecording: Boolean = false
    @Volatile
    var isPaused: Boolean = false
    @Volatile
    var totalDistanceMeters: Double = 0.0
    @Volatile
    var lastLocation: Location? = null

    val points = CopyOnWriteArrayList<TrackPoint>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    fun notifyListeners() {
        for (l in listeners) {
            try {
                l()
            } catch (_: Exception) {
            }
        }
    }

    fun clear() {
        points.clear()
        totalDistanceMeters = 0.0
        isRecording = false
        isPaused = false
        notifyListeners()
    }
}

class TrackingService : Service() {
    companion object {
        const val ACTION_START = "com.vn2000.survey.ACTION_START"
        const val ACTION_PAUSE = "com.vn2000.survey.ACTION_PAUSE"
        const val ACTION_RESUME = "com.vn2000.survey.ACTION_RESUME"
        const val ACTION_STOP = "com.vn2000.survey.ACTION_STOP"
        private const val CHANNEL_ID = "vn2000_tracking_channel"
        private const val NOTIF_ID = 1001
    }

    private lateinit var fusedClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var config: TrackingConfig = TrackingConfig()

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                config = SurveyStorage.loadTrackingConfig(this)
                if (!TrackingState.isRecording) {
                    TrackingState.points.clear()
                    TrackingState.totalDistanceMeters = 0.0
                }
                TrackingState.isRecording = true
                TrackingState.isPaused = false
                startAsForeground()
                acquireWakeLock()
                startLocationUpdates()
                TrackingState.notifyListeners()
            }
            ACTION_PAUSE -> {
                TrackingState.isPaused = true
                updateNotification()
                TrackingState.notifyListeners()
            }
            ACTION_RESUME -> {
                TrackingState.isPaused = false
                updateNotification()
                TrackingState.notifyListeners()
            }
            ACTION_STOP -> {
                stopLocationUpdates()
                releaseWakeLock()
                TrackingState.isRecording = false
                TrackingState.isPaused = false
                TrackingState.notifyListeners()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        stopLocationUpdates()
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, config.minTimeMs)
            .setMinUpdateIntervalMillis(maxOf(1000L, config.minTimeMs / 2))
            .setWaitForAccurateLocation(false)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                TrackingState.lastLocation = loc
                if (!TrackingState.isRecording || TrackingState.isPaused) {
                    TrackingState.notifyListeners()
                    return
                }
                if (loc.hasAccuracy() && loc.accuracy > config.maxAccuracyMeters && TrackingState.points.isNotEmpty()) {
                    return
                }
                val lastPt = TrackingState.points.lastOrNull()
                if (lastPt == null) {
                    TrackingState.points.add(
                        TrackPoint(loc.latitude, loc.longitude, loc.altitude, loc.accuracy, System.currentTimeMillis())
                    )
                    updateNotification()
                    TrackingState.notifyListeners()
                } else {
                    val dist = Vn2000Projection.distanceMeters(lastPt.lat, lastPt.lon, loc.latitude, loc.longitude)
                    if (dist >= config.minDistanceMeters) {
                        TrackingState.totalDistanceMeters += dist
                        TrackingState.points.add(
                            TrackPoint(loc.latitude, loc.longitude, loc.altitude, loc.accuracy, System.currentTimeMillis())
                        )
                        updateNotification()
                        TrackingState.notifyListeners()
                    }
                }
            }
        }
        try {
            fusedClient.requestLocationUpdates(req, locationCallback!!, Looper.getMainLooper())
        } catch (_: SecurityException) {
        }
    }

    private fun stopLocationUpdates() {
        locationCallback?.let {
            fusedClient.removeLocationUpdates(it)
            locationCallback = null
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VN2000Survey::TrackingWakeLock")
            wakeLock?.setReferenceCounted(false)
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Tracking tuyến khảo sát VN-2000",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val statusText = if (TrackingState.isPaused) "Đang tạm dừng" else "Đang ghi tuyến ngầm"
        val distStr = if (TrackingState.totalDistanceMeters >= 1000.0) {
            String.format(Locale.US, "%.3f km", TrackingState.totalDistanceMeters / 1000.0)
        } else {
            String.format(Locale.US, "%.1f m", TrackingState.totalDistanceMeters)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_track)
            .setContentTitle("VN2000 Survey - $statusText")
            .setContentText("Chiều dài: $distStr • ${TrackingState.points.size} đỉnh")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification())
    }

    override fun onDestroy() {
        stopLocationUpdates()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
