package com.geosoftbr.velocimetro

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.geosoftbr.velocimetro.data.Prefs
import com.geosoftbr.velocimetro.data.TripStore

class VelocimetroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        TripStore.init(this)
        Telemetry.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(TripService.CHANNEL, "Viagem em andamento", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Velocidade, limite e rua enquanto a viagem está iniciada"
                setShowBadge(false)
            }
        )
    }
}
