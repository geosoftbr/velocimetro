package com.geosoftbr.velocimetro.car

import androidx.car.app.model.PaneTemplate
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import com.geosoftbr.velocimetro.Tracker
import com.geosoftbr.velocimetro.WidgetInfo
import com.geosoftbr.velocimetro.data.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A biblioteca do Android Auto valida cores e número de linhas ao montar a tela e lança exceção se algo não vale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeedScreenTest {
    private fun titles(): List<String> {
        val ctx = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        val t = SpeedScreen(ctx).onGetTemplate() as PaneTemplate
        return t.pane.rows.map { it.title.toString() }
    }

    @After fun tearDown() { if (Tracker.state.value.running) Tracker.onStopped() }

    @Test fun titulosNaoMudamQuandoAViagemComeca() {
        val parada = titles()
        Tracker.onStarted()
        assertEquals(parada, titles())
        assertEquals(listOf("Velocidade", "Rua", "Tempo de viagem", "Distância"), parada)
    }

    @Test fun montaATelaComTodasAsInformacoes() {
        Tracker.onStarted()
        for (info in WidgetInfo.entries) {
            Prefs.setWidgetInfo(0, info)
            Prefs.setWidgetInfo(1, WidgetInfo.NONE)
            assertEquals(if (info == WidgetInfo.NONE) 2 else 3, titles().size)
        }
    }
}
