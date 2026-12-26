package com.geosoftbr.velocimetro.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geosoftbr.velocimetro.GpsQuality
import com.geosoftbr.velocimetro.Telemetry
import com.geosoftbr.velocimetro.Tracker
import com.geosoftbr.velocimetro.TripCountdown
import com.geosoftbr.velocimetro.data.Prefs
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class Screen { MAIN, SETTINGS, NERD, HISTORY }

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent { VelTheme { App(this) } }
    }

    override fun onResume() {
        super.onResume()
        Telemetry.visible = true
        Telemetry.sync()
    }

    override fun onPause() {
        super.onPause()
        if (!isChangingConfigurations) TripCountdown.onLeavingApp(this)
        Telemetry.visible = false
        Telemetry.sync()   // sensores seguem ligados só durante a viagem
    }
}

@Composable
private fun App(activity: FragmentActivity) {
    var screen by remember { mutableStateOf(Screen.MAIN) }
    BackHandler(screen != Screen.MAIN) { screen = if (screen == Screen.HISTORY) Screen.SETTINGS else Screen.MAIN }
    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        when (screen) {
            Screen.MAIN -> MainScreen(activity, onSettings = { screen = Screen.SETTINGS }, onNerd = { screen = Screen.NERD })
            Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.MAIN }, onHistory = { screen = Screen.HISTORY })
            Screen.NERD -> NerdScreen(onBack = { screen = Screen.MAIN })
            Screen.HISTORY -> HistoryScreen(activity, onBack = { screen = Screen.SETTINGS })
        }
    }
}

@Composable
private fun MainScreen(activity: FragmentActivity, onSettings: () -> Unit, onNerd: () -> Unit) {
    val s by Tracker.state.collectAsStateWithLifecycle()
    val unit by Prefs.unit.collectAsStateWithLifecycle()
    val limitMode by Prefs.limitMode.collectAsStateWithLifecycle()
    val telemetryOn by Prefs.telemetry.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    val speed = unit.speed(s.speed)
    val limit = Tracker.limit(s, unit, limitMode)
    val over = limit != null && speed > limit
    var denied by remember { mutableStateOf(false) }

    // tela sempre acesa durante a viagem
    LaunchedEffect(s.running) {
        if (s.running) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(over) { while (over) { delay(500); blink = !blink }; blink = false }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.ACCESS_FINE_LOCATION] == true) TripCountdown.toggle(ctx) else denied = true
    }
    fun startTrip() {
        val need = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) TripCountdown.toggle(ctx) else perms.launch(need.toTypedArray())
    }

    if (denied) AlertDialog(
        onDismissRequest = { denied = false },
        title = { Text("Localização negada") },
        text = { Text("Libere a localização para o Velocímetro nas configurações do Android.") },
        confirmButton = { TextButton({
            denied = false
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
        }) { Text("Abrir configurações") } },
        dismissButton = { TextButton({ denied = false }) { Text("Fechar") } },
    )

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        // barra superior
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(
                when (s.quality) { GpsQuality.OK -> Vel.acc; GpsQuality.WEAK -> Vel.warn; GpsQuality.NONE -> Vel.bad }))
            Spacer(Modifier.width(8.dp))
            Text(s.status, color = Vel.dim, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
            if (telemetryOn) {
                PillButton(onClick = onNerd) { Icon(Icons.Default.MonitorHeart, "Painel para nerds", tint = Vel.acc) }
                Spacer(Modifier.width(8.dp))
            }
            PillButton(onClick = onSettings) { Text("Ajustes", fontWeight = FontWeight.SemiBold) }
        }
        // rua e placa
        Row(Modifier.padding(horizontal = 16.dp).heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(when {
                    s.road.name.isNotEmpty() -> s.road.name
                    !s.running -> "Toque em Iniciar"
                    s.roadSearched -> "Rua não identificada"
                    else -> "Procurando a rua…"
                }, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.road.area.isNotEmpty()) Text(s.road.area, color = Vel.dim, fontSize = 14.sp, maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            val scale by animateFloatAsState(if (over && blink) 1.1f else 1f, label = "sign")
            LimitSign(limit, Tracker.limitEstimated(s), modifier = Modifier.graphicsScale(scale))
        }

        val gauge = @Composable { m: Modifier ->
            Gauge(speed, unit.scaleMax, limit, unit.label, over, m.widthIn(max = 560.dp).graphicsAlpha(if (over && blink) 0.6f else 1f))
        }
        val bar = @Composable { m: Modifier -> LimitBar(speed, limit, Tracker.limitEstimated(s), unit.scaleMax, m) }
        if (landscape) {
            Row(Modifier.weight(1f).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                gauge(Modifier.weight(1f))
                Spacer(Modifier.width(24.dp))
                Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (telemetryOn) TelemetryStrip(s.fix, Modifier.clickable(onClick = onNerd))
                    bar(Modifier)
                }
            }
        } else {
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (telemetryOn) TelemetryStrip(s.fix, Modifier.padding(top = 8.dp).clickable(onClick = onNerd))
                Spacer(Modifier.weight(1f))
                gauge(Modifier)
                bar(Modifier)
                Spacer(Modifier.weight(1f))
            }
        }

        // estatísticas
        HorizontalDivider(color = Vel.line)
        Row(Modifier.height(64.dp)) {
            val t = s.totals
            val m = (t.moving / 60).toInt()
            Stat("${unit.speed(t.max)}", "máx")
            VerticalDivider(color = Vel.line)
            Stat("${if (t.moving > 0) unit.speed(t.dist / t.moving) else 0}", "média")
            VerticalDivider(color = Vel.line)
            Stat(String.format("%.1f", t.dist / unit.distMeters).replace('.', ','), unit.distLabel)
            VerticalDivider(color = Vel.line)
            Stat("${m / 60}:${"%02d".format(m % 60)}", "tempo")
        }
        TripButton(s.running) { if (s.running || TripCountdown.since.value != null) TripCountdown.toggle(ctx) else startTrip() }
    }
}

/** Um toque começa a contagem regressiva; a ação só acontece ao fim dela. Tocar de novo cancela. */
@Composable
private fun TripButton(running: Boolean, onClick: () -> Unit) {
    val since by TripCountdown.since.collectAsStateWithLifecycle()
    var left by remember { mutableLongStateOf(TripCountdown.DELAY_MS) }
    LaunchedEffect(since) {
        val start = since ?: return@LaunchedEffect
        while (true) withFrameMillis {
            left = (TripCountdown.DELAY_MS - (SystemClock.elapsedRealtime() - start)).coerceIn(0, TripCountdown.DELAY_MS)
        }
    }
    val view = LocalView.current
    LaunchedEffect(Unit) {
        TripCountdown.confirmed.collect {
            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
        }
    }
    val pending = since != null
    val base = if (running) Color(0xFF1C2428) else Vel.acc
    val text = if (!pending) (if (running) "Parar viagem" else "Iniciar viagem")
        else "${if (running) "Parando" else "Iniciando"} em ${((left + 999) / 1000).coerceAtLeast(1)} · toque para cancelar"
    Box(
        Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 4.dp).height(52.dp).clip(RoundedCornerShape(14.dp))
            .drawBehind {
                // a barra diminui até a confirmação
                drawRect(if (pending) if (running) base.copy(alpha = 0.45f) else Color(0xFF1F9A6C) else base)
                if (pending) drawRect(base, size = Size(size.width * left / TripCountdown.DELAY_MS, size.height))
            }
            .clickable(role = Role.Button, onClickLabel = if (pending) "cancelar" else null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            color = if (running) Color.White else Color(0xFF002200))
    }
}

@Composable
private fun RowScope.Stat(value: String, label: String) {
    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 13.sp, color = Vel.dim)
    }
}

@Composable
fun PillButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).background(Vel.panel)
        .border(1.dp, Vel.line, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun LimitBar(v: Int, limit: Int?, estimated: Boolean, scaleMax: Int, modifier: Modifier) {
    val ref = (limit ?: scaleMax).coerceAtLeast(1)
    val frac by animateFloatAsState((v.toFloat() / ref).coerceIn(0f, 1f), label = "bar")
    val color = when { limit == null -> Vel.acc; v > limit -> Vel.bad; frac >= 0.9f -> Vel.warn; else -> Vel.acc }
    Column(modifier.fillMaxWidth().widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(Color(0xFF12181C))
            .border(1.dp, Color(0xFF1F282D), CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(CircleShape).background(color))
        }
        Row {
            if (limit != null) {
                Text(if (v > limit) "${v - limit} acima do limite" else "faltam ${limit - v}", color = Vel.dim, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text("limite${if (estimated) " estimado" else ""} ", color = Vel.dim, fontSize = 13.sp)
                Text("$limit", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            } else Text("sem limite definido", color = Vel.dim, fontSize = 13.sp)
        }
    }
}

fun Modifier.graphicsScale(s: Float) = this.graphicsLayer { scaleX = s; scaleY = s }
fun Modifier.graphicsAlpha(a: Float) = this.graphicsLayer { alpha = a }

fun fmtG(g: Double) = String.format("%.2f", g).replace('.', ',')
fun Double.r0() = this.roundToInt()
