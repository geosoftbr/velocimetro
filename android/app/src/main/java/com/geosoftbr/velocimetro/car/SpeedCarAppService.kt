package com.geosoftbr.velocimetro.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarText
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.geosoftbr.velocimetro.Telemetry
import com.geosoftbr.velocimetro.Tracker
import com.geosoftbr.velocimetro.TripService
import com.geosoftbr.velocimetro.data.Prefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import android.text.SpannableString
import android.text.Spanned

/**
 * Android Auto: velocidade, limite, rua e telemetria numa tela de painel.
 * Categoria IOT (lista de categorias aceitas pelo Google); para testar sem a Play Store, ative
 * "Fontes desconhecidas" nas opções de desenvolvedor do Android Auto.
 */
class SpeedCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(this).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = SpeedScreen(carContext)
    }
}

class SpeedScreen(ctx: CarContext) : Screen(ctx) {
    private var job: Job? = null
    private var lastKey = ""
    private var lastInvalidate = 0L

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                job = lifecycleScope.launch {
                    combine(Tracker.state, Telemetry.state, Prefs.unit, Prefs.limitMode, Prefs.telemetry) { s, t, u, _, on ->
                        val v = u.speed(s.speed)
                        "$v|${Tracker.limit(s)}|${s.road.name}|${s.running}|" +
                            if (on) "${(t.gHorizontal * 20).roundToInt()}|${t.baroAltitude?.roundToInt()}|${t.thermal}" else ""
                    }.collect { key ->
                        // no máximo 1 atualização por segundo, e só quando algo muda
                        val now = System.currentTimeMillis()
                        if (key != lastKey && now - lastInvalidate >= 1000) {
                            lastKey = key; lastInvalidate = now; invalidate()
                        }
                    }
                }
            }
            override fun onStop(owner: LifecycleOwner) { job?.cancel() }
        })
    }

    override fun onGetTemplate(): Template {
        val s = Tracker.state.value
        val unit = Prefs.unit.value
        val v = unit.speed(s.speed)
        val lim = Tracker.limit(s)
        val over = lim != null && v > lim

        val speedText = SpannableString("$v ${unit.label}").apply {
            setSpan(ForegroundCarColorSpan.create(if (over) CarColor.RED else CarColor.GREEN), 0, "$v".length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }
        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle(CarText.create(speedText))
                .addText(when {
                    lim == null -> "sem limite definido"
                    over -> "${v - lim} acima do limite $lim"
                    else -> "limite $lim${if (Tracker.limitEstimated(s)) " (estimado)" else ""} · faltam ${lim - v}"
                }).build())
            .addRow(Row.Builder().setTitle(s.road.name.ifEmpty { if (s.running) "Procurando a rua…" else "Viagem parada" })
                .apply { if (s.road.area.isNotEmpty()) addText(s.road.area) }.build())

        if (Prefs.telemetry.value) {
            val t = Telemetry.state.value
            val alt = t.baroAltitude?.roundToInt() ?: s.fix?.takeIf { it.hasAltitude() }?.altitude?.roundToInt()
            val temp = t.ambientTemp ?: t.batteryTemp
            pane.addRow(Row.Builder().setTitle("Telemetria")
                .addText(buildString {
                    if (Telemetry.accel != null) append("G ${"%.2f".format(t.gHorizontal).replace('.', ',')}   ")
                    if (alt != null) append("ALT $alt m   ")
                    append("TEMP ${temp?.let { "${it.roundToInt()}°" } ?: Telemetry.thermalText(t.thermal)}")
                }).build())
        }
        val r = s.record
        if (r != null) {
            val min = (r.durationMs / 60000).toInt()
            pane.addRow(Row.Builder().setTitle("Viagem")
                .addText("${min / 60}:${"%02d".format(min % 60)} · ${unit.distance(r.distance)}").build())
        }

        pane.addAction(
            Action.Builder()
                .setTitle(if (s.running) "Parar viagem" else "Iniciar viagem")
                .setBackgroundColor(if (s.running) CarColor.RED else CarColor.GREEN)
                .setOnClickListener {
                    if (s.running) TripService.stop(carContext) else TripService.start(carContext)
                    invalidate()
                }.build()
        )
        return PaneTemplate.Builder(pane.build())
            .setTitle("Velocímetro")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}
