package com.geosoftbr.velocimetro

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Contagem regressiva para iniciar ou parar a viagem; tocar de novo cancela.
 * Fica fora da tela para continuar quando o usuário abre os Ajustes durante a contagem.
 */
object TripCountdown {
    const val DELAY_MS = 3000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val _since = MutableStateFlow<Long?>(null)
    /** Início da contagem (elapsedRealtime); nulo = nenhuma ação pendente. */
    val since: StateFlow<Long?> = _since
    private val _confirmed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emitido quando a contagem termina e a ação acontece. */
    val confirmed: SharedFlow<Unit> = _confirmed

    fun toggle(ctx: Context) {
        if (_since.value != null) { cancel(); return }
        val app = ctx.applicationContext
        val wasRunning = Tracker.state.value.running
        _since.value = SystemClock.elapsedRealtime()
        job = scope.launch {
            // Se a viagem mudar por fora (notificação, Android Auto), a contagem perde o sentido.
            val changed = withTimeoutOrNull(DELAY_MS) { Tracker.state.first { it.running != wasRunning } }
            _since.value = null
            if (changed == null) act(app, wasRunning)
        }
    }

    fun cancel() {
        job?.cancel()
        _since.value = null
    }

    /** Saiu do app ou bloqueou a tela durante a contagem: inicia já, porque o Android não deixa iniciar em segundo plano. */
    fun onLeavingApp(ctx: Context) {
        if (_since.value == null || Tracker.state.value.running) return
        cancel()
        act(ctx.applicationContext, wasRunning = false)
    }

    private fun act(ctx: Context, wasRunning: Boolean) {
        if (wasRunning) TripService.stop(ctx) else TripService.start(ctx)
        _confirmed.tryEmit(Unit)
    }
}
