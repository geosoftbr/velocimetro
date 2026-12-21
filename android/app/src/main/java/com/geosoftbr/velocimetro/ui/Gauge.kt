package com.geosoftbr.velocimetro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val A0 = -125f
private const val A1 = 125f
private val gradientStops = arrayOf(
    0f to Color(0xFF1E5BFF), 0.3f to Color(0xFF3AA8FF), 0.55f to Color(0xFF8B3CFF),
    0.8f to Color(0xFFFF2A6D), 1f to Color(0xFFFF3B1F),
)

/** Mostrador em arco igual ao do iPhone e da web: 250°, faixa azul→vermelho, ponteiro laranja e marcador no limite. */
@Composable
fun Gauge(speed: Int, maxValue: Int, limit: Int?, unitLabel: String, over: Boolean, modifier: Modifier = Modifier) {
    val v by animateFloatAsState(speed.toFloat(), tween(400), label = "speed")
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(400f / 320f).semantics { contentDescription = "$speed $unitLabel" }) {
        val k = min(maxWidth.value / 400f, maxHeight.value / 320f)
        Canvas(Modifier.matchParentSizeCompat()) {
            val ks = min(size.width / 400f, size.height / 320f)
            withTransform({
                translate((size.width - 400 * ks) / 2, (size.height - 320 * ks) / 2)
                scale(ks, ks, Offset.Zero)
            }) { drawGauge(v, maxValue.toFloat(), limit) }
        }
        Column(
            Modifier.align(Alignment.TopCenter).offset(y = (212 * k - 62 * k).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("$speed", fontSize = (92 * k).sp, fontWeight = FontWeight.Bold,
                color = if (over) Color(0xFFFF4D4D) else Color(0xFFF4F6FB), lineHeight = (96 * k).sp)
            Text(unitLabel.uppercase(), fontSize = (17 * k).sp, letterSpacing = (3 * k).sp, color = Color(0xFF9AA6C0))
        }
    }
}

private fun Modifier.matchParentSizeCompat() = this.then(Modifier.fillMaxWidth().aspectRatio(400f / 320f))

private fun angle(v: Float, max: Float) = A0 + (A1 - A0) * (v / max).coerceIn(0f, 1f)
private fun pt(r: Float, a: Float): Offset {
    val t = Math.toRadians(a.toDouble())
    return Offset((200 + r * sin(t)).toFloat(), (200 - r * cos(t)).toFloat())
}

private fun DrawScope.arc(r: Float, from: Float, to: Float, brush: Brush, width: Float, alpha: Float = 1f) =
    drawArc(brush, startAngle = from - 90, sweepAngle = to - from, useCenter = false,
        topLeft = Offset(200 - r, 200 - r), size = Size(2 * r, 2 * r), alpha = alpha, style = Stroke(width))

private fun DrawScope.drawGauge(value: Float, max: Float, limit: Int?) {
    val white = Color.White
    // anel externo
    arc(182f, A0 - 4, A1 + 4, Brush.linearGradient(listOf(white, white)), 2f, 0.55f)

    // marcações
    var v = 0f
    while (v <= max + 0.01f) {
        val a = angle(v, max)
        val major = v % 20f == 0f
        val mid = !major && v % 10f == 0f
        drawLine(white.copy(alpha = if (major) 1f else 0.7f), pt(if (major) 158f else if (mid) 164f else 168f, a), pt(174f, a),
            strokeWidth = if (major) 3.5f else if (mid) 2f else 1.2f, cap = StrokeCap.Round)
        v += 5f
    }

    // faixa e progresso
    arc(140f, A0, A1, Brush.linearGradient(listOf(Color(0xFF0B1022), Color(0xFF0B1022))), 32f)
    if (value > 0) {
        arc(140f, A0, angle(value, max),
            Brush.linearGradient(colorStops = gradientStops, start = Offset(40f, 0f), end = Offset(360f, 0f)), 32f, 0.92f)
    }

    // números
    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.WHITE; textSize = 21f; isAntiAlias = true
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD_ITALIC)
        textAlign = android.graphics.Paint.Align.CENTER
    }
    v = 0f
    while (v <= max + 0.01f) {
        val p = pt(140f, angle(v, max))
        drawContext.canvas.nativeCanvas.drawText("${v.toInt()}", p.x, p.y + 7.5f, paint)
        v += 20f
    }

    // marcador do limite
    if (limit != null) {
        val a = angle(limit.toFloat(), max)
        val red = Color(0xFFFF3B3B)
        val tri = Path().apply {
            val p1 = pt(200f, a - 3.2f); val p2 = pt(200f, a + 3.2f); val p3 = pt(185f, a)
            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
        }
        drawPath(tri, red)
        drawLine(red, pt(182f, a), pt(142f, a), strokeWidth = 4f, cap = StrokeCap.Round)
    }

    // disco central
    drawCircle(Brush.radialGradient(listOf(Color(0xFF0E1630), Color(0xFF02040A)), center = Offset(200f, 190f), radius = 115f),
        radius = 96f, center = Offset(200f, 200f))
    drawCircle(Brush.linearGradient(listOf(Color(0xFF2F7BFF), Color(0xFF8B3CFF)), Offset(102f, 102f), Offset(298f, 298f)),
        radius = 98f, center = Offset(200f, 200f), style = Stroke(3f))

    // ponteiro
    rotate(angle(value, max), pivot = Offset(200f, 200f)) {
        val needle = Path().apply {
            moveTo(200f, 20f); lineTo(205f, 82f); lineTo(200f, 92f); lineTo(195f, 82f); close()
        }
        drawPath(needle, Color(0xFFFF7A1A))
    }
}

/** Placa de limite (círculo vermelho, fundo branco); borda tracejada quando o limite é estimado. */
@Composable
fun LimitSign(limit: Int?, estimated: Boolean, sizeDp: Int = 68, modifier: Modifier = Modifier) {
    val border = sizeDp * 0.1f
    Box(modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(sizeDp.dp)) {
            val bw = border * density
            drawCircle(Color.White.copy(alpha = if (limit == null) 0.3f else 1f))
            drawCircle(Color(0xFFD62828).copy(alpha = if (limit == null) 0.3f else 1f), radius = size.minDimension / 2 - bw / 2,
                style = Stroke(bw, pathEffect = if (estimated) PathEffect.dashPathEffect(floatArrayOf(bw * 0.9f, bw * 0.6f)) else null))
        }
        Text(limit?.toString() ?: "–", color = Color(0xFF111111).copy(alpha = if (limit == null) 0.5f else 1f),
            fontWeight = FontWeight.Bold, fontSize = (sizeDp * if ((limit ?: 0) >= 100) 0.32f else 0.38f).sp)
    }
}
