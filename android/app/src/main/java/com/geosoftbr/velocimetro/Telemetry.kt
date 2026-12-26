package com.geosoftbr.velocimetro

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.PowerManager
import com.geosoftbr.velocimetro.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.sqrt

data class TelemetryState(
    val gTotal: Double = 0.0,
    val gHorizontal: Double = 0.0,
    val gVertical: Double = 0.0,
    val gPeak: Double = 0.0,
    val gX: Double = 0.0, val gY: Double = 0.0, val gZ: Double = 0.0,
    val pressureHpa: Double? = null,
    val baroAltitude: Double? = null,     // m, pela pressão padrão
    val baroStart: Double? = null,
    val ambientTemp: Double? = null,      // °C, raro em celulares
    val batteryTemp: Double? = null,      // °C
    val battery: Int? = null,             // %
    val charging: Boolean = false,
    val thermal: Int = 0,                 // PowerManager.THERMAL_STATUS_*
)

/** Sensores do aparelho para o painel para nerds, a faixa de telemetria, a notificação e o Android Auto. */
object Telemetry : SensorEventListener {
    private lateinit var app: Context
    private lateinit var sm: SensorManager
    private val _state = MutableStateFlow(TelemetryState())
    val state: StateFlow<TelemetryState> = _state
    private var running = false
    var visible = false
    private var gravity = FloatArray(3)

    val accel get() = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    val gravitySensor get() = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
    val gyro get() = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    val magnet get() = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val barometer get() = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)
    val thermometer get() = sm.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        sm = app.getSystemService(SensorManager::class.java)
    }

    fun start() {
        if (running) return
        running = true
        listOfNotNull(accel, gravitySensor).forEach { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        listOfNotNull(barometer, thermometer).forEach { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        readDevice()
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
    }

    /**
     * Sensores ligados com a telemetria ativada e o app na frente, ou durante a viagem quando a
     * telemetria está ativada ou uma das informações escolhidas nos Ajustes depende deles.
     */
    fun sync() {
        val on = Prefs.telemetry.value
        val trip = Tracker.state.value.running && (on || Prefs.widgetInfo.value.any { it.needsSensors })
        if ((on && visible) || trip) start() else stop()
    }

    fun resetPeak() { _state.value = _state.value.copy(gPeak = 0.0) }

    private var lastDeviceRead = 0L

    override fun onSensorChanged(e: SensorEvent) {
        val s = _state.value
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> gravity = e.values.clone()
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val g0 = SensorManager.GRAVITY_EARTH.toDouble()
                val ax = e.values[0] / g0; val ay = e.values[1] / g0; val az = e.values[2] / g0
                val total = sqrt(ax * ax + ay * ay + az * az)
                // vertical = componente na direção da gravidade; horizontal = o resto (freio, arrancada, curva)
                val gn = max(1e-6, sqrt((gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).toDouble()))
                val vert = (ax * gravity[0] + ay * gravity[1] + az * gravity[2]) / gn
                val horiz = sqrt(max(0.0, total * total - vert * vert))
                val gh = s.gHorizontal * 0.7 + horiz * 0.3
                _state.value = s.copy(
                    gTotal = s.gTotal * 0.7 + total * 0.3,
                    gVertical = s.gVertical * 0.7 + vert * 0.3,
                    gHorizontal = gh, gPeak = max(s.gPeak, gh),
                    gX = ax, gY = ay, gZ = az,
                )
            }
            Sensor.TYPE_PRESSURE -> {
                val p = e.values[0].toDouble()
                val alt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0]).toDouble()
                _state.value = s.copy(pressureHpa = p, baroAltitude = alt, baroStart = s.baroStart ?: alt)
            }
            // alguns aparelhos (e o emulador) mandam lixo, como -2147483648: só aceita faixa plausível
            Sensor.TYPE_AMBIENT_TEMPERATURE -> _state.value = s.copy(ambientTemp = e.values[0].toDouble().takeIf { it in -40.0..85.0 })
        }
        if (System.currentTimeMillis() - lastDeviceRead > 2000) readDevice()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun readDevice() {
        lastDeviceRead = System.currentTimeMillis()
        val b = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val status = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pm = app.getSystemService(PowerManager::class.java)
        _state.value = _state.value.copy(
            battery = if (level >= 0) level * 100 / scale else null,
            batteryTemp = (temp / 10.0).takeIf { temp != Int.MIN_VALUE && it in -40.0..100.0 },
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            thermal = if (android.os.Build.VERSION.SDK_INT >= 29) pm.currentThermalStatus else 0,
        )
    }

    fun thermalText(t: Int) = when (t) {
        0 -> "normal"; 1 -> "morno"; 2 -> "morno"; 3 -> "quente"; 4 -> "quente"; else -> "crítico"
    }
}
