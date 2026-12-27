package com.geosoftbr.velocimetro

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.geosoftbr.velocimetro.data.Prefs
import com.geosoftbr.velocimetro.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Viagem em andamento: GPS em primeiro plano (continua com a tela desligada) e uma notificação fixa
 * com a velocidade, o limite e a rua — o equivalente da Live Activity do iPhone.
 */
class TripService : LifecycleService(), LocationListener {
    companion object {
        const val CHANNEL = "trip"
        private const val ID = 1
        private const val ACTION_STOP = "stop"

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, TripService::class.java))
        fun stop(ctx: Context) = ctx.startService(Intent(ctx, TripService::class.java).setAction(ACTION_STOP))
    }

    private lateinit var lm: LocationManager
    private var lastFix = 0L
    private var watchdog: Job? = null
    private var lastNotified: String? = null
    private var lastNotifyTime = 0L

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(LocationManager::class.java)
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(this, ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        if (Tracker.state.value.running) return START_STICKY

        Tracker.onStarted()
        runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this, Looper.getMainLooper())
        }.onFailure { Tracker.onError("Sem acesso ao GPS") }
        Telemetry.sync()

        watchdog = lifecycleScope.launch {
            while (isActive) {
                delay(2000)
                Tracker.heartbeat()
                if (lastFix != 0L && System.currentTimeMillis() - lastFix > 6000) Tracker.onSignalLost()
            }
        }
        // Atualiza a notificação no máximo 1×/s e só quando algo muda.
        lifecycleScope.launch {
            combine(Tracker.state, Prefs.unit, Prefs.limitMode) { _, _, _ -> }.collect { maybeNotify() }
        }
        lifecycleScope.launch {
            while (isActive) { delay(1000); maybeNotify() }
        }
        return START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        lastFix = System.currentTimeMillis()
        Tracker.handle(location)
    }

    @Deprecated("API antiga") override fun onStatusChanged(p: String?, s: Int, b: android.os.Bundle?) {}
    override fun onProviderDisabled(provider: String) { Tracker.onError("GPS desligado") }

    private fun shutdown() {
        lm.removeUpdates(this)
        watchdog?.cancel()
        if (Tracker.state.value.running) Tracker.onStopped()
        Telemetry.sync()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        lm.removeUpdates(this)
        if (Tracker.state.value.running) Tracker.onStopped()
        super.onDestroy()
    }

    private fun maybeNotify() {
        val s = Tracker.state.value
        if (!s.running) return
        val unit = Prefs.unit.value
        val key = "${unit.speed(s.speed)}|${Tracker.limit(s)}|${s.road.name}|${s.status}|${infoSlots(s)}"
        val now = System.currentTimeMillis()
        if (key == lastNotified || now - lastNotifyTime < 1000) return
        lastNotified = key; lastNotifyTime = now
        getSystemService(NotificationManager::class.java).notify(ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val s = Tracker.state.value
        val unit = Prefs.unit.value
        val v = unit.speed(s.speed)
        val lim = Tracker.limit(s)
        val over = lim != null && v > lim
        val title = buildString {
            append("$v ${unit.label}")
            if (lim != null) append(if (over) "  ·  ${v - lim} acima do limite $lim" else "  ·  limite $lim")
        }
        val text = listOf(s.road.name, s.road.area).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { s.status }
        val info = infoSlots(s).mapNotNull { it.text }.joinToString(" · ")
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, TripService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_speed)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(info.ifEmpty { null })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(if (over) 0xFFFF4D4D.toInt() else 0xFF38E1A0.toInt())
            // sem setColorized: o Android 16 só promove a Live Update (chip na barra de status) notificações não colorizadas
            .setContentIntent(open)
            .addAction(0, "Parar viagem", stop)
            .setRequestPromotedOngoing(true)   // Android 16: aparece como "Live Update" na barra de status
            .setShortCriticalText("$v")
        // Barra até o limite, como no app
        if (lim != null && lim > 0) b.setProgress(lim, v.coerceAtMost(lim), false)
        return b.build()
    }
}
