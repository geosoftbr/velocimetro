package com.geosoftbr.velocimetro.car

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.geosoftbr.velocimetro.Tracker
import com.geosoftbr.velocimetro.TripService
import com.geosoftbr.velocimetro.data.Prefs
import com.geosoftbr.velocimetro.infoSlots
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.text.SpannableString
import android.text.Spanned

/**
 * Android Auto: velocidade, limite, rua e as duas informações escolhidas nos Ajustes numa tela de painel.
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

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                job = lifecycleScope.launch {
                    // no máximo 1 atualização por segundo, e só quando algo muda
                    var shown: Any? = null
                    while (isActive) {
                        val s = Tracker.state.value
                        val unit = Prefs.unit.value
                        val key = listOf(unit.speed(s.speed), unit, Tracker.limit(s), s.road, s.running, s.roadSearched, infoSlots(s))
                        if (key != shown) { shown = key; invalidate() }
                        delay(1000)
                    }
                }
            }
            override fun onStop(owner: LifecycleOwner) { job?.cancel() }
        })
    }

    /**
     * Os títulos das linhas são fixos e o que muda vai no texto: se um título ou o número de linhas muda,
     * o Android Auto conta uma tela nova, e só permite algumas por tarefa. E só o texto aceita cor.
     */
    override fun onGetTemplate(): Template {
        val s = Tracker.state.value
        val unit = Prefs.unit.value
        val v = unit.speed(s.speed)
        val lim = Tracker.limit(s)
        val over = lim != null && v > lim

        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle("Velocidade")
                .addText(colored("$v ${unit.label}", if (over) CarColor.RED else CarColor.GREEN))
                .addText(when {
                    lim == null -> "sem limite definido"
                    over -> "${v - lim} acima do limite $lim"
                    else -> "limite $lim${if (Tracker.limitEstimated(s)) " (estimado)" else ""} · faltam ${lim - v}"
                }).build())
            .addRow(Row.Builder().setTitle("Rua")
                .addText(s.road.name.ifEmpty {
                    if (!s.running) "Viagem parada" else if (s.roadSearched) "Rua não identificada" else "Procurando a rua…"
                })
                .apply { if (s.road.area.isNotEmpty()) addText(s.road.area) }.build())
        for (slot in infoSlots(s)) {
            val text = slot.text ?: "—"
            pane.addRow(Row.Builder().setTitle(slot.kind.label).addText(when (slot.level) {
                0 -> text
                1 -> colored(text, CarColor.YELLOW)
                else -> colored(text, CarColor.RED)
            }).build())
        }

        pane.addAction(
            Action.Builder()
                .setTitle(if (s.running) "Parar viagem" else "Iniciar viagem")
                .setBackgroundColor(if (s.running) CarColor.RED else CarColor.GREEN)
                .setOnClickListener { toggleTrip() }.build()
        )
        return PaneTemplate.Builder(pane.build())
            .setTitle("Velocímetro")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }

    /** No carro a ação é imediata, sem a contagem regressiva do celular. */
    private fun toggleTrip() {
        if (Tracker.state.value.running) TripService.stop(carContext)
        else if (carContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            TripService.start(carContext)
        else CarToast.makeText(carContext, "Abra o app no celular e permita a localização", CarToast.LENGTH_LONG).show()
    }

    private fun colored(text: String, color: CarColor): CharSequence = SpannableString(text).apply {
        setSpan(ForegroundCarColorSpan.create(color), 0, text.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
    }
}
