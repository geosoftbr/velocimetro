package com.geosoftbr.velocimetro.ui

import android.hardware.Sensor
import android.location.Location
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geosoftbr.velocimetro.Telemetry
import com.geosoftbr.velocimetro.Tracker
import com.geosoftbr.velocimetro.WidgetInfo
import com.geosoftbr.velocimetro.data.Place
import com.geosoftbr.velocimetro.data.Prefs
import com.geosoftbr.velocimetro.data.SpeedUnit
import com.geosoftbr.velocimetro.data.TripRecord
import com.geosoftbr.velocimetro.data.TripStore
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val ptBR = Locale.forLanguageTag("pt-BR")

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

@Composable
private fun SectionTitle(t: String) =
    Text(t.uppercase(), color = Vel.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp))

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(Color(0xFF111619), RoundedCornerShape(14.dp))
        .padding(horizontal = 16.dp, vertical = 6.dp), content = content)

@Composable
private fun KV(label: String, value: String, color: Color = Vel.dim) =
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(label, Modifier.weight(1f)); Text(value, color = color)
    }

@Composable
private fun Footer(t: String) = Text(t, color = Vel.dim, fontSize = 12.sp, modifier = Modifier.padding(20.dp, 6.dp))

// MARK: Ajustes

@Composable
fun SettingsScreen(onBack: () -> Unit, onHistory: () -> Unit) {
    val unit by Prefs.unit.collectAsStateWithLifecycle()
    val mode by Prefs.limitMode.collectAsStateWithLifecycle()
    val telemetry by Prefs.telemetry.collectAsStateWithLifecycle()
    val widgetInfo by Prefs.widgetInfo.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    Page("Ajustes", onBack) {
        Column(Modifier.verticalScrollCompat()) {
            SectionTitle("Limite de velocidade")
            Card {
                FlowRowCompat {
                    listOf(-1 to "Auto", 0 to "Off", 40 to "40", 60 to "60", 80 to "80", 100 to "100", 110 to "110").forEach { (v, l) ->
                        FilterChip(selected = mode == v, onClick = { Prefs.setLimitMode(v) }, label = { Text(l) })
                    }
                }
            }
            Footer("“Auto” usa o limite cadastrado no OpenStreetMap. Quando a via não tem limite cadastrado, o app estima pelo tipo de via (CTB) e mostra a placa com borda tracejada. Sempre obedeça à sinalização. Rua e limite: © colaboradores do OpenStreetMap.")
            SectionTitle("Unidade")
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedUnit.entries.forEach { u ->
                        FilterChip(selected = unit == u, onClick = { Prefs.setUnit(u) }, label = { Text(u.label) })
                    }
                }
            }
            SectionTitle("Viagem")
            Card {
                Text("Histórico de viagens", Modifier.fillMaxWidth().clickable(onClick = onHistory).padding(vertical = 12.dp))
                HorizontalDivider(color = Vel.line)
                Text("Zerar máx, média e distância", color = Vel.bad,
                    modifier = Modifier.fillMaxWidth().clickable { confirmReset = true }.padding(vertical = 12.dp))
            }
            SectionTitle("Android Auto e notificação")
            Card {
                InfoPicker("Primeira", widgetInfo[0]) { Prefs.setWidgetInfo(0, it); Telemetry.sync() }
                HorizontalDivider(color = Vel.line)
                InfoPicker("Segunda", widgetInfo[1]) { Prefs.setWidgetInfo(1, it); Telemetry.sync() }
            }
            Footer("As duas informações mostradas junto da velocidade. Força G, altitude e temperatura ligam os sensores do celular durante a viagem.")
            SectionTitle("Telemetria")
            Card {
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Telemetria", Modifier.weight(1f))
                    Switch(telemetry, onCheckedChange = {
                        Prefs.setTelemetry(it)
                        Telemetry.sync()
                    })
                }
            }
            Footer("Mostra a faixa de telemetria na tela principal e um botão para o painel para nerds: força G, altitude, barômetro, temperatura, GPS bruto e sensores disponíveis.")
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Zerar estatísticas?") },
        text = { Text("Máxima, média, distância e tempo voltam a zero. O histórico de viagens não é apagado.") },
        confirmButton = { TextButton({ Tracker.resetTotals(); confirmReset = false }) { Text("Zerar", color = Vel.bad) } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun InfoPicker(label: String, value: WidgetInfo, onPick: (WidgetInfo) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 12.dp)) {
        Text(label, Modifier.weight(1f))
        Box {
            Text(value.label, color = Vel.acc)
            DropdownMenu(open, onDismissRequest = { open = false }) {
                WidgetInfo.entries.forEach {
                    DropdownMenuItem(
                        text = { Text(it.label, color = if (it == value) Vel.acc else Color.Unspecified) },
                        onClick = { onPick(it); open = false })
                }
            }
        }
    }
}

// MARK: Telemetria

@Composable
fun TelemetryStrip(fix: Location?, modifier: Modifier = Modifier) {
    val t by Telemetry.state.collectAsStateWithLifecycle()
    val hasAccel = Telemetry.accel != null
    val alt = t.baroAltitude?.let { "${it.roundToInt()} m" to "barômetro" }
        ?: fix?.takeIf { it.hasAltitude() }?.let { "${it.altitude.roundToInt()} m" to "GPS" }
        ?: ("—" to "sem leitura")
    val temp = t.ambientTemp?.let { "${it.roundToInt()}°" to "ambiente" }
        ?: t.batteryTemp?.let { "${it.roundToInt()}°" to "bateria" } ?: ("—" to " ")
    Row(modifier.fillMaxWidth().widthIn(max = 560.dp).background(Color(0xFF0B0F12), RoundedCornerShape(14.dp))
        .border(1.dp, Vel.line, RoundedCornerShape(14.dp)).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tile("FORÇA G", if (hasAccel) fmtG(t.gHorizontal) else "—", if (hasAccel) "pico ${fmtG(t.gPeak)}" else "sem sensor",
            if (t.gHorizontal > 0.4) Vel.warn else Color.White)
        Sep(); Tile("ALTITUDE", alt.first, alt.second)
        Sep(); Tile("PRESSÃO", t.pressureHpa?.let { "${it.roundToInt()}" } ?: "—", if (Telemetry.barometer != null) "hPa" else "sem sensor")
        Sep(); Tile("TEMP", temp.first, temp.second, thermalColor(t.thermal))
    }
}

@Composable private fun RowScope.Tile(label: String, value: String, sub: String, color: Color = Color.White) =
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Vel.dim, letterSpacing = 0.6.sp)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(sub, fontSize = 11.sp, color = Vel.dim, maxLines = 1)
    }

@Composable private fun Sep() = Box(Modifier.width(1.dp).height(34.dp).background(Vel.line))

fun thermalColor(t: Int) = when (t) { 0 -> Vel.acc; 1, 2 -> Vel.warn; else -> Vel.bad }

@Composable
fun NerdScreen(onBack: () -> Unit) {
    val t by Telemetry.state.collectAsStateWithLifecycle()
    val s by Tracker.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { Telemetry.start() }
    Page("Painel para nerds", onBack) {
        Column(Modifier.verticalScrollCompat().padding(bottom = 24.dp)) {
            SectionTitle("Força G")
            Card {
                if (Telemetry.accel != null) {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GBall(t.gX, t.gY, Modifier.size(110.dp))
                        Spacer(Modifier.width(20.dp))
                        Column {
                            Text("${fmtG(t.gHorizontal)} g", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                            Text("horizontal (arrancada, freio, curva)", fontSize = 12.sp, color = Vel.dim)
                            Text("pico ${fmtG(t.gPeak)} g", fontWeight = FontWeight.SemiBold, color = if (t.gPeak > 0.4) Vel.warn else Vel.acc)
                        }
                    }
                    KV("Vertical (buracos)", "${fmtG(t.gVertical)} g")
                    KV("Total", "${fmtG(t.gTotal)} g")
                    KV("Eixos x / y / z", "${fmtG(t.gX)}  ${fmtG(t.gY)}  ${fmtG(t.gZ)}")
                    Text("Zerar pico", color = Vel.acc, modifier = Modifier.clickable { Telemetry.resetPeak() }.padding(vertical = 10.dp))
                } else Text("Acelerômetro indisponível neste aparelho", color = Vel.dim, modifier = Modifier.padding(vertical = 10.dp))
            }
            Footer("Aceleração sem a gravidade, separada em horizontal e vertical. Funciona com o celular em qualquer posição, desde que preso no suporte.")

            SectionTitle("Altitude")
            Card {
                val f = s.fix
                if (f != null && f.hasAltitude()) {
                    KV("GPS", "${f.altitude.roundToInt()} m" + (if (Build.VERSION.SDK_INT >= 26 && f.hasVerticalAccuracy()) "  ±${f.verticalAccuracyMeters.roundToInt()}" else ""))
                    if (Build.VERSION.SDK_INT >= 34 && f.hasMslAltitude()) KV("GPS (nível do mar)", "${f.mslAltitudeMeters.roundToInt()} m")
                } else KV("GPS", if (s.running) "aguardando sinal" else "inicie a viagem")
                if (Telemetry.barometer != null) {
                    KV("Barômetro (atm. padrão)", t.baroAltitude?.let { "${it.roundToInt()} m" } ?: "…")
                    KV("Pressão", t.pressureHpa?.let { String.format("%.1f hPa", it).replace('.', ',') } ?: "…")
                    KV("Variação desde que abriu", if (t.baroAltitude != null && t.baroStart != null)
                        String.format("%+.1f m", t.baroAltitude!! - t.baroStart!!).replace('.', ',') else "…")
                } else Text("Barômetro indisponível", color = Vel.dim, modifier = Modifier.padding(vertical = 9.dp))
            }

            SectionTitle("GPS")
            Card {
                val f = s.fix
                if (f != null) {
                    KV("Latitude", "%.6f".format(Locale.US, f.latitude))
                    KV("Longitude", "%.6f".format(Locale.US, f.longitude))
                    KV("Precisão horizontal", "±${f.accuracy.roundToInt()} m")
                    KV("Velocidade bruta", if (f.hasSpeed()) String.format("%.1f km/h", f.speed * 3.6).replace('.', ',') else "—")
                    KV("Rumo", if (f.hasBearing()) "${f.bearing.roundToInt()}° ${compass(f.bearing)}" else "—")
                    KV("Satélites", f.extras?.getInt("satellites")?.takeIf { it > 0 }?.toString() ?: "—")
                    KV("Origem", if (f.isMock) "simulada" else f.provider ?: "—")
                } else KV("Sem leitura", if (s.running) "aguardando sinal" else "inicie a viagem")
            }

            SectionTitle("Aparelho")
            Card {
                KV("Temperatura ambiente", t.ambientTemp?.let { "${it.roundToInt()} °C" } ?: "sem sensor")
                KV("Temperatura da bateria", t.batteryTemp?.let { String.format("%.1f °C", it).replace('.', ',') } ?: "—")
                KV("Estado térmico", Telemetry.thermalText(t.thermal), thermalColor(t.thermal))
                KV("Bateria", t.battery?.let { "$it%" + if (t.charging) " · carregando" else "" } ?: "—")
            }
            Footer("Poucos celulares têm termômetro ambiente; a temperatura da bateria é o melhor indicador de calor do aparelho no painel do carro, sob o sol.")

            SectionTitle("Sensores disponíveis")
            Card {
                Check("Acelerômetro", Telemetry.accel != null)
                Check("Giroscópio", Telemetry.gyro != null)
                Check("Magnetômetro (bússola)", Telemetry.magnet != null)
                Check("Barômetro", Telemetry.barometer != null)
                Check("Termômetro ambiente", Telemetry.thermometer != null)
            }
        }
    }
}

@Composable private fun Check(label: String, ok: Boolean) = Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f))
    Icon(if (ok) Icons.Filled.CheckCircle else Icons.Outlined.Cancel, null, tint = if (ok) Vel.acc else Vel.dim)
}

private fun compass(d: Float) = listOf("N", "NE", "L", "SE", "S", "SO", "O", "NO")[((d / 45).roundToInt()) % 8]

@Composable
private fun GBall(x: Double, y: Double, modifier: Modifier) = Canvas(modifier) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    drawCircle(Vel.line, r, c, style = Stroke(2f))
    drawCircle(Vel.line, r / 2, c, style = Stroke(2f))
    drawLine(Vel.line, Offset(c.x - r, c.y), Offset(c.x + r, c.y))
    drawLine(Vel.line, Offset(c.x, c.y - r), Offset(c.x, c.y + r))
    val dx = (x.coerceIn(-1.0, 1.0) * r).toFloat()
    val dy = (-y.coerceIn(-1.0, 1.0) * r).toFloat()
    drawCircle(Vel.acc, 7.dp.toPx(), Offset(c.x - dx, c.y - dy))
}

// MARK: Histórico

@Composable
fun HistoryScreen(activity: FragmentActivity, onBack: () -> Unit) {
    var unlocked by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var trips by remember { mutableStateOf(emptyList<TripRecord>()) }
    var detail by remember { mutableStateOf<TripRecord?>(null) }
    val unit by Prefs.unit.collectAsStateWithLifecycle()

    fun auth() {
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(activity).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            authError = "Configure um bloqueio de tela (PIN, digital ou rosto) para proteger o histórico."
            return
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true; authError = null; trips = TripStore.all()
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence) { authError = "Não foi possível confirmar que é você." }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Histórico de viagens").setSubtitle("Confirme que é você")
            .setAllowedAuthenticators(allowed).build())
    }
    LaunchedEffect(Unit) { auth() }
    // tranca de novo quando o app sai da tela
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { unlocked = false; trips = emptyList(); detail = null }

    detail?.let { d -> TripDetail(d, unit) { detail = null }; return }

    Page("Histórico de viagens", onBack) {
        if (!unlocked) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.Lock, null, tint = Vel.dim, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(16.dp))
                Text("Histórico protegido", fontWeight = FontWeight.SemiBold)
                authError?.let { Text(it, color = Vel.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(16.dp))
                Button({ auth() }) { Text("Desbloquear") }
            }
            return@Page
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (trips.isEmpty()) item {
                Text("Nenhuma viagem gravada ainda. Toque em Iniciar viagem e, ao terminar, em Parar viagem.",
                    color = Vel.dim, modifier = Modifier.padding(20.dp))
            }
            items(trips, key = { it.id }) { trip ->
                Row(Modifier.fillMaxWidth().clickable { detail = trip }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(fmtDate(trip.startedAt), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(trip.durationMs?.let { fmtDuration(it) } ?: "—", fontWeight = FontWeight.SemiBold)
                        }
                        Text(route(trip), color = Vel.dim, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(unit.distance(trip.distance) + when { trip.inProgress -> " · em andamento"; trip.interrupted -> " · interrompida"; else -> "" }, color = Vel.dim, fontSize = 12.sp)
                    }
                    IconButton({ TripStore.delete(trip.id); trips = TripStore.all() }) { Icon(Icons.Filled.Delete, "Apagar", tint = Vel.dim) }
                }
                HorizontalDivider(color = Vel.line)
            }
            item {
                Footer("Guardado só no armazenamento privado do app e no backup da sua conta Google, que é criptografado de ponta a ponta com o bloqueio de tela do aparelho. Ao trocar de celular, o histórico volta junto com o backup.")
            }
        }
    }
}

@Composable
private fun TripDetail(t: TripRecord, unit: SpeedUnit, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    Page(fmtDate(t.startedAt), onBack) {
        Column(Modifier.verticalScrollCompat()) {
            SectionTitle("Tempo")
            Card {
                KV("Início", fmtDate(t.startedAt))
                KV("Fim", t.endedAt?.let { fmtDate(it) } ?: if (t.inProgress) "em andamento" else t.updatedAt?.let { "interrompida, ${fmtDate(it)}" } ?: "interrompida")
                KV("Tempo decorrido", t.durationMs?.let { fmtDuration(it) } ?: "—")
            }
            SectionTitle("Trajeto")
            Card {
                PlaceRow("Saída", t.start)
                PlaceRow("Chegada", t.end)
                KV("Distância", unit.distance(t.distance))
                KV("Velocidade máxima", "${unit.speed(t.maxSpeed)} ${unit.label}")
                val ms = t.durationMs ?: 0
                if (ms > 0 && t.distance > 0) KV("Média", "${unit.speed(t.distance / (ms / 1000.0))} ${unit.label}")
            }
        }
    }
}

@Composable private fun PlaceRow(label: String, p: Place?) = Column(Modifier.padding(vertical = 8.dp)) {
    Text(label, fontSize = 12.sp, color = Vel.dim)
    if (p != null) {
        Text(p.address.ifEmpty { "Endereço não encontrado" })
        Text("%.5f, %.5f  ±%d m".format(Locale.US, p.lat, p.lon, p.accuracy.roundToInt()), fontSize = 12.sp, color = Vel.dim)
    } else Text("Sem sinal de GPS", color = Vel.dim)
}

private fun fmtDate(ms: Long) = SimpleDateFormat("d 'de' MMM, HH:mm", ptBR).format(Date(ms))
private fun fmtDuration(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0); val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
private fun route(t: TripRecord): String {
    fun p(x: Place?) = x?.address?.ifEmpty { "local sem endereço" } ?: "sem GPS"
    return "${p(t.start)} → ${if (t.endedAt == null) "…" else p(t.end)}"
}

// auxiliares
@Composable fun Modifier.verticalScrollCompat() = this.verticalScroll(androidx.compose.foundation.rememberScrollState())

@OptIn(ExperimentalLayoutApi::class)
@Composable fun FlowRowCompat(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
