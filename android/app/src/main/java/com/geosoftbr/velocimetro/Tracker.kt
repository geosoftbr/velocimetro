package com.geosoftbr.velocimetro

import android.location.Location
import com.geosoftbr.velocimetro.data.Place
import com.geosoftbr.velocimetro.data.Prefs
import com.geosoftbr.velocimetro.data.RoadInfo
import com.geosoftbr.velocimetro.data.RoadLookup
import com.geosoftbr.velocimetro.data.SpeedUnit
import com.geosoftbr.velocimetro.data.TripRecord
import com.geosoftbr.velocimetro.data.TripStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

enum class GpsQuality { NONE, WEAK, OK }

/** Totais acumulados (zerados em Ajustes). */
data class TripTotals(val max: Double = 0.0, val dist: Double = 0.0, val moving: Double = 0.0)

data class TrackState(
    val running: Boolean = false,
    val speed: Double = 0.0,          // m/s, suavizada
    val quality: GpsQuality = GpsQuality.NONE,
    val status: String = "Aguardando GPS",
    val fix: Location? = null,
    val road: RoadInfo = RoadInfo(),
    val roadSearched: Boolean = false,
    val totals: TripTotals = TripTotals(),
    val record: TripRecord? = null,
    val recordError: String? = null,
)

/** Estado da viagem, compartilhado entre a tela, a notificação e o Android Auto. Mesma lógica do iOS. */
object Tracker {
    private val _state = MutableStateFlow(TrackState(totals = loadTotals()))
    val state: StateFlow<TrackState> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lookup = RoadLookup()
    private var last: Location? = null
    private var recordDistBase = 0.0
    private var lastRecordSave = 0L
    private var lastFinished: TripRecord? = null

    // Valores na unidade atual
    fun limit(s: TrackState = state.value, unit: SpeedUnit = Prefs.unit.value, mode: Int = Prefs.limitMode.value): Int? =
        when (mode) {
            -1 -> s.road.limitKmh?.let { if (unit == SpeedUnit.KMH) it else (it / 1.609344).roundToInt() }
            0 -> null
            else -> mode
        }

    fun limitEstimated(s: TrackState = state.value) = Prefs.limitMode.value == -1 && s.road.estimated && limit(s) != null
    fun isOver(s: TrackState = state.value): Boolean {
        val lim = limit(s) ?: return false
        return Prefs.unit.value.speed(s.speed) > lim
    }

    fun onStarted() {
        last = null
        recordDistBase = state.value.totals.dist
        val r = TripRecord()
        _state.update { it.copy(running = true, status = "Aguardando GPS", record = r) }
        persist(r)
    }

    fun onStopped() {
        val s = state.value
        s.record?.let { rec ->
            var r = rec.copy(endedAt = System.currentTimeMillis(), distance = (s.totals.dist - recordDistBase).coerceAtLeast(0.0))
            val loc = last
            if (loc != null && loc.hasAccuracy() && loc.accuracy <= 100) {
                r = r.copy(end = Place(loc))
                scope.launch { RoadLookup.address(loc.latitude, loc.longitude)?.let { setAddress(it, false, r.id) } }
            }
            persist(r)
            lastFinished = r
        }
        last = null
        _state.update { it.copy(running = false, speed = 0.0, quality = GpsQuality.NONE, status = "Viagem parada", record = null) }
    }

    fun onSignalLost() {
        _state.update { it.copy(quality = GpsQuality.NONE, status = "Sinal perdido", speed = 0.0) }
    }

    fun onError(msg: String) { _state.update { it.copy(quality = GpsQuality.NONE, status = msg) } }

    fun resetTotals() {
        _state.update { it.copy(totals = TripTotals()) }
        // os totais zeram, mas a viagem em andamento mantém a distância que já tinha
        recordDistBase = -(state.value.record?.distance ?: 0.0)
        saveTotals(TripTotals())
    }

    /** Cada leitura do GPS. */
    fun handle(loc: Location) {
        val s0 = state.value
        val a = if (loc.hasAccuracy()) loc.accuracy.toDouble() else 99.0
        var totals = s0.totals
        var v: Double? = if (loc.hasSpeed()) loc.speed.toDouble() else null
        val prev = last
        if (prev != null) {
            val dt = (loc.time - prev.time) / 1000.0
            val d = loc.distanceTo(prev).toDouble()
            // Descarta saltos de GPS impossíveis (> 250 km/h implícitos), que estragavam distância e máxima.
            if (dt > 0 && d / dt > 70) return
            if (v == null && dt > 0) v = d / dt
            if (dt > 0 && dt < 10 && a <= 50 && (v ?: 0.0) > 0.8) {
                totals = totals.copy(dist = totals.dist + d, moving = totals.moving + dt)
            }
        }
        var vv = v ?: 0.0
        if (vv < 0.6) vv = 0.0
        var sm = s0.speed * 0.35 + vv * 0.65
        if (sm < 0.5) sm = 0.0
        if (sm > totals.max && a <= 30 && sm < 70) totals = totals.copy(max = sm)
        last = loc
        saveTotals(totals)

        val quality = if (a <= 15) GpsQuality.OK else if (a <= 40) GpsQuality.WEAK else GpsQuality.NONE
        var rec = s0.record
        if (rec != null) {
            rec = rec.copy(
                distance = (totals.dist - recordDistBase).coerceAtLeast(0.0),
                maxSpeed = if (sm > rec.maxSpeed && a <= 30) sm else rec.maxSpeed,
            )
            if (rec.start == null && a <= 50) {
                rec = rec.copy(start = Place(loc))
                persist(rec)
                val id = rec.id
                scope.launch { RoadLookup.address(loc.latitude, loc.longitude)?.let { setAddress(it, true, id) } }
            } else if (System.currentTimeMillis() - lastRecordSave >= 30_000) {
                persist(rec)
            }
        }
        _state.value = s0.copy(speed = sm, quality = quality, status = "GPS ±${a.roundToInt()} m", fix = loc,
            totals = totals, record = rec)

        if (lookup.shouldLookup(loc)) {
            scope.launch {
                val info = lookup.lookup(loc)
                _state.update { it.copy(road = info ?: it.road, roadSearched = true) }
            }
        }
    }

    private fun setAddress(addr: String, start: Boolean, id: String) {
        val cur = state.value.record
        val r = when {
            cur?.id == id -> cur
            lastFinished?.id == id -> lastFinished!!
            else -> return
        }
        val nr = if (start) r.copy(start = r.start?.copy(address = addr)) else r.copy(end = r.end?.copy(address = addr))
        if (cur?.id == id) _state.update { it.copy(record = nr) } else lastFinished = nr
        persist(nr)
    }

    /** Marca a viagem como viva mesmo sem GPS (túnel, garagem), para não parecer interrompida. */
    fun heartbeat() {
        val r = state.value.record ?: return
        if (System.currentTimeMillis() - lastRecordSave >= 30_000) persist(r)
    }

    private fun persist(rec: TripRecord) {
        lastRecordSave = System.currentTimeMillis()
        val r = if (rec.endedAt == null) rec.copy(updatedAt = lastRecordSave) else rec
        val err = runCatching { TripStore.save(r) }.exceptionOrNull()
        _state.update { it.copy(record = if (it.record?.id == r.id) r else it.record, recordError = err?.message) }
    }

    private fun loadTotals(): TripTotals = runCatching {
        val o = JSONObject(Prefs.tripJson ?: return TripTotals())
        TripTotals(o.optDouble("max"), o.optDouble("dist"), o.optDouble("moving"))
    }.getOrDefault(TripTotals())

    private fun saveTotals(t: TripTotals) {
        Prefs.tripJson = JSONObject().put("max", t.max).put("dist", t.dist).put("moving", t.moving).toString()
    }
}
