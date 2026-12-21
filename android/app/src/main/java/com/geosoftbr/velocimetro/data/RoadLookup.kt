package com.geosoftbr.velocimetro.data

import android.location.Location
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

/** Rua atual e limite de velocidade da via, vindos do OpenStreetMap (Nominatim). */
data class RoadInfo(
    val name: String = "",
    val area: String = "",
    val limitKmh: Int? = null,
    val estimated: Boolean = false,
)

class RoadLookup {
    private var lastLocation: Location? = null
    private var lastTime = 0L
    @Volatile private var busy = false

    /** No máximo a cada 5 s e depois de andar 35 m (ou a cada 60 s parado): política do Nominatim. */
    fun shouldLookup(loc: Location): Boolean {
        if (busy || !loc.hasAccuracy() || loc.accuracy > 60) return false
        val last = lastLocation ?: return true
        val dt = System.currentTimeMillis() - lastTime
        if (dt >= 60_000) return true
        return dt >= 5_000 && loc.distanceTo(last) >= 35
    }

    suspend fun lookup(loc: Location): RoadInfo? {
        busy = true
        lastLocation = loc
        lastTime = System.currentTimeMillis()
        try { return fetch(loc.latitude, loc.longitude) } finally { busy = false }
    }

    companion object {
        /** Limites padrão do CTB (art. 61), usados quando a via não tem maxspeed no OSM. */
        private val CTB = mapOf(
            "motorway" to 110, "motorway_link" to 80, "trunk" to 80, "trunk_link" to 60,
            "primary" to 60, "primary_link" to 40, "secondary" to 60, "secondary_link" to 40,
            "tertiary" to 40, "tertiary_link" to 40, "unclassified" to 30, "residential" to 30,
            "living_street" to 30, "service" to 30, "road" to 30,
        )

        /** Endereço curto para o histórico: "Av. Paulista · Bela Vista · São Paulo". */
        suspend fun address(lat: Double, lon: Double): String? {
            val info = fetch(lat, lon) ?: return null
            return listOf(info.name, info.area).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null }
        }

        suspend fun fetch(lat: Double, lon: Double): RoadInfo? = withContext(Dispatchers.IO) {
            runCatching {
                val url = URL(String.format(Locale.US,
                    "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=17" +
                        "&addressdetails=1&extratags=1&accept-language=pt-BR", lat, lon))
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("User-Agent", "VelocimetroGPS-Android/1.0")
                if (c.responseCode != 200) return@runCatching null
                parse(JSONObject(c.inputStream.bufferedReader().readText()))
            }.getOrNull()
        }

        private fun parse(j: JSONObject): RoadInfo {
            val a = j.optJSONObject("address") ?: JSONObject()
            val x = j.optJSONObject("extratags") ?: JSONObject()
            val isRoad = j.optString("category") == "highway"
            val type = j.optString("type")
            fun s(k: String) = a.optString(k).takeIf { it.isNotEmpty() }
            val jName = j.optString("name").takeIf { it.isNotEmpty() }
            val name = (if (isRoad) jName else null) ?: s("road") ?: s("pedestrian") ?: s("footway") ?: jName ?: ""
            val bairro = s("suburb") ?: s("neighbourhood") ?: s("city_district") ?: s("quarter")
            val cidade = s("city") ?: s("town") ?: s("village") ?: s("municipality")

            var lim = parseMax(x.optString("maxspeed"))
            if (lim == null) {
                val f = parseMax(x.optString("maxspeed:forward"))
                val b = parseMax(x.optString("maxspeed:backward"))
                if (f != null || b != null) lim = minOf(f ?: Int.MAX_VALUE, b ?: Int.MAX_VALUE)
            }
            var estimated = false
            if (lim == null && isRoad && s("country_code") == "br") {
                CTB[type]?.let { lim = it; estimated = true }
            }
            return RoadInfo(name, listOfNotNull(bairro, cidade).joinToString(" · "), lim, estimated)
        }

        /** "50" → 50 km/h, "30 mph" → 48 km/h, "BR:urban"/"none" → null. */
        fun parseMax(v: String?): Int? {
            if (v.isNullOrEmpty()) return null
            val n = Regex("""\d+(\.\d+)?""").find(v)?.value?.toDoubleOrNull() ?: return null
            return if (v.lowercase().contains("mph")) (n * 1.609344).roundToInt() else n.toInt()
        }
    }
}
