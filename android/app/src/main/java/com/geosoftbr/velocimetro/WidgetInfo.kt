package com.geosoftbr.velocimetro

import com.geosoftbr.velocimetro.data.Prefs
import kotlin.math.roundToInt

/** Informação que pode ocupar um dos dois espaços do Android Auto e da notificação. */
enum class WidgetInfo(val label: String, val needsSensors: Boolean = false) {
    NONE("Nada"),
    TIME("Tempo de viagem"),
    DISTANCE("Distância"),
    G_FORCE("Força G", true),
    ALTITUDE("Altitude", true),
    THERMAL("Temperatura do celular", true);

    companion object {
        val DEFAULTS = listOf(TIME, DISTANCE)
    }
}

/** Valor pronto para mostrar. level: 0 normal, 1 atenção, 2 alerta (cor). */
data class InfoSlot(val kind: WidgetInfo, val text: String?, val level: Int = 0)

/** As informações escolhidas nos Ajustes; texto nulo = ainda sem leitura. Arredonda para não atualizar por ruído. */
fun infoSlots(s: TrackState = Tracker.state.value, t: TelemetryState = Telemetry.state.value): List<InfoSlot> =
    Prefs.widgetInfo.value.filter { it != WidgetInfo.NONE }.map { kind ->
        when (kind) {
            WidgetInfo.NONE -> InfoSlot(kind, null)
            WidgetInfo.TIME -> InfoSlot(kind, s.record?.let {
                val min = ((System.currentTimeMillis() - it.startedAt) / 60000).toInt()
                if (min < 60) "$min min" else "${min / 60} h ${"%02d".format(min % 60)}"
            })
            WidgetInfo.DISTANCE -> InfoSlot(kind, s.record?.let { Prefs.unit.value.distance(it.distance) })
            WidgetInfo.G_FORCE -> {
                val g = (t.gHorizontal * 10).roundToInt()
                InfoSlot(kind, if (Telemetry.accel != null) "${g / 10},${g % 10} g" else null, if (g >= 4) 1 else 0)
            }
            WidgetInfo.ALTITUDE -> InfoSlot(kind,
                (t.baroAltitude ?: s.fix?.takeIf { it.hasAltitude() }?.altitude)?.let { "${(it / 5).roundToInt() * 5} m" })
            WidgetInfo.THERMAL -> InfoSlot(kind,
                t.batteryTemp?.let { "${it.roundToInt()}°" } ?: Telemetry.thermalText(t.thermal),
                when (t.thermal) { 0 -> 0; 1, 2 -> 1; else -> 2 })
        }
    }
