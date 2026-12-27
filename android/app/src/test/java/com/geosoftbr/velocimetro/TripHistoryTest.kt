package com.geosoftbr.velocimetro

import android.location.Location
import com.geosoftbr.velocimetro.data.TripRecord
import com.geosoftbr.velocimetro.data.TripStore
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TripHistoryTest {
    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L

    @After fun tearDown() {
        if (Tracker.state.value.running) Tracker.onStopped()
        Tracker.resetTotals()
    }

    @Test fun viagemInterrompidaParaNaUltimaGravacao() {
        val r = TripRecord(startedAt = now - 124 * hour, updatedAt = now - 123 * hour)
        assertTrue(r.interrupted)
        assertFalse(r.inProgress)
        assertEquals(hour, r.durationMs)
        assertEquals(r, TripRecord.from(r.toJson()))
    }

    @Test fun registroAntigoSemFimFicaSemDuracao() {
        val o = TripRecord(startedAt = now - 124 * hour).toJson().apply { remove("updatedAt") }
        val r = TripRecord.from(JSONObject(o.toString()))
        assertTrue(r.interrupted)
        assertNull(r.durationMs)
    }

    @Test fun viagemAtivaSegueEmAndamento() {
        val r = TripRecord(startedAt = now - hour, updatedAt = now - 40_000)
        assertTrue(r.inProgress)
        assertTrue(r.durationMs!! >= hour)
    }

    @Test fun zerarTotaisMantemADistanciaDaViagem() {
        Tracker.resetTotals()
        Tracker.onStarted()
        drive(0, 10)
        val before = Tracker.state.value.record!!.distance
        assertTrue(before > 100)
        Tracker.resetTotals()
        assertEquals(0.0, Tracker.state.value.totals.dist, 0.0)
        drive(11, 20)
        Tracker.onStopped()
        assertEquals(before * 2, TripStore.all().first().distance, before * 0.05)
    }

    /** Uma leitura por segundo a ~17 m/s. Precisão de 45 m: conta distância. */
    private fun drive(from: Int, to: Int) {
        for (i in from..to) Tracker.handle(Location("gps").apply {
            latitude = -23.56 - i * 0.000155; longitude = -46.65
            accuracy = 45f; speed = 17.2f; time = now + i * 1000L
        })
    }
}
