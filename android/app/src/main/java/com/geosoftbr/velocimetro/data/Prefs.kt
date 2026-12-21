package com.geosoftbr.velocimetro.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

enum class SpeedUnit(val factor: Double, val label: String, val distLabel: String, val distMeters: Double, val scaleMax: Int) {
    KMH(3.6, "km/h", "km", 1000.0, 200),
    MPH(2.236936, "mph", "mi", 1609.344, 120);

    fun speed(ms: Double) = (ms * factor).roundToInt()
    fun distance(m: Double) = String.format("%.1f %s", m / distMeters, distLabel).replace('.', ',')
}

/** Ajustes guardados no aparelho (entram no backup da conta Google). */
object Prefs {
    private lateinit var sp: SharedPreferences

    private val _unit = MutableStateFlow(SpeedUnit.KMH)
    val unit: StateFlow<SpeedUnit> = _unit
    /** -1 = automático (OSM), 0 = desligado, >0 = limite fixo na unidade atual */
    private val _limitMode = MutableStateFlow(-1)
    val limitMode: StateFlow<Int> = _limitMode
    private val _telemetry = MutableStateFlow(false)
    val telemetry: StateFlow<Boolean> = _telemetry

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("vel", Context.MODE_PRIVATE)
        _unit.value = runCatching { SpeedUnit.valueOf(sp.getString("unit", "KMH")!!) }.getOrDefault(SpeedUnit.KMH)
        _limitMode.value = sp.getInt("limitMode", -1)
        _telemetry.value = sp.getBoolean("telemetry", false)
    }

    fun setUnit(u: SpeedUnit) { _unit.value = u; sp.edit().putString("unit", u.name).apply() }
    fun setLimitMode(m: Int) { _limitMode.value = m; sp.edit().putInt("limitMode", m).apply() }
    fun setTelemetry(on: Boolean) { _telemetry.value = on; sp.edit().putBoolean("telemetry", on).apply() }

    var tripJson: String?
        get() = sp.getString("trip", null)
        set(v) { sp.edit().putString("trip", v).apply() }
}
