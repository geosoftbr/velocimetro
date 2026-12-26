package com.geosoftbr.velocimetro

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TripCountdownTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun advance(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun service() = shadowOf(app).nextStartedService

    @After fun tearDown() {
        TripCountdown.cancel()
        if (Tracker.state.value.running) Tracker.onStopped()
    }

    @Test fun iniciaSoAoFimDaContagem() {
        TripCountdown.toggle(app)
        advance(2900)
        assertNull(service())
        advance(200)
        assertNotNull(service())
        assertNull(TripCountdown.since.value)
    }

    @Test fun tocarDeNovoCancela() {
        TripCountdown.toggle(app)
        advance(1500)
        TripCountdown.toggle(app)
        advance(5000)
        assertNull(service())
    }

    @Test fun cancelarAParadaMantemAViagem() {
        Tracker.onStarted()
        TripCountdown.toggle(app)
        advance(1500)
        TripCountdown.toggle(app)
        advance(5000)
        assertNull(service())
    }

    @Test fun paraAoFimDaContagem() {
        Tracker.onStarted()
        TripCountdown.toggle(app)
        advance(3100)
        assertEquals("stop", service().action)
    }

    @Test fun sairDoAppIniciaNaHoraUmaVezSo() {
        TripCountdown.toggle(app)
        advance(1000)
        TripCountdown.onLeavingApp(app)
        assertNotNull(service())
        advance(5000)
        assertNull(service())
    }

    @Test fun sairDoAppDuranteAParadaNaoAntecipa() {
        Tracker.onStarted()
        TripCountdown.toggle(app)
        TripCountdown.onLeavingApp(app)
        assertNull(service())
    }

    @Test fun pararPorForaDescartaAContagem() {
        Tracker.onStarted()
        TripCountdown.toggle(app)
        advance(1000)
        Tracker.onStopped()
        advance(5000)
        assertNull(service())
        assertNull(TripCountdown.since.value)
    }
}
