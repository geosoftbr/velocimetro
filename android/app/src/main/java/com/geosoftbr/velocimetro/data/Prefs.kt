package com.geosoftbr.velocimetro.data

import android.content.Context
import android.content.SharedPreferences
import com.geosoftbr.velocimetro.WidgetInfo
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
    /** As duas informações mostradas no Android Auto e na notificação. */
    private val _widgetInfo = MutableStateFlow(WidgetInfo.DEFAULTS)
    val widgetInfo: StateFlow<List<WidgetInfo>> = _widgetInfo

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("vel", Context.MODE_PRIVATE)
        _unit.value = runCatching { SpeedUnit.valueOf(sp.getString("unit", "KMH")!!) }.getOrDefault(SpeedUnit.KMH)
        _limitMode.value = sp.getInt("limitMode", -1)
        _telemetry.value = sp.getBoolean("telemetry", false)
        _widgetInfo.value = WidgetInfo.DEFAULTS.mapIndexed { i, def ->
            runCatching { WidgetInfo.valueOf(sp.getString("widgetInfo$i", def.name)!!) }.getOrDefault(def)
        }
    }

    fun setUnit(u: SpeedUnit) { _unit.value = u; sp.edit().putString("unit", u.name).apply() }
    fun setLimitMode(m: Int) { _limitMode.value = m; sp.edit().putInt("limitMode", m).apply() }
    fun setTelemetry(on: Boolean) { _telemetry.value = on; sp.edit().putBoolean("telemetry", on).apply() }
    fun setWidgetInfo(slot: Int, info: WidgetInfo) {
        _widgetInfo.value = _widgetInfo.value.toMutableList().also { it[slot] = info }
        sp.edit().putString("widgetInfo$slot", info.name).apply()
    }

    var tripJson: String?
        get() = sp.getString("trip", null)
        set(v) { sp.edit().putString("trip", v).apply() }
}
