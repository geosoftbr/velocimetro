package com.geosoftbr.velocimetro.data

import android.app.backup.BackupManager
import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Place(val lat: Double, val lon: Double, val accuracy: Float, val address: String = "") {
    constructor(l: Location) : this(l.latitude, l.longitude, l.accuracy)

    fun toJson() = JSONObject().put("lat", lat).put("lon", lon).put("accuracy", accuracy.toDouble()).put("address", address)

    companion object {
        fun from(o: JSONObject?) = o?.let {
            Place(it.getDouble("lat"), it.getDouble("lon"), it.optDouble("accuracy", 0.0).toFloat(), it.optString("address"))
        }
    }
}

/** Uma viagem: onde e quando começou, onde e quando terminou. */
data class TripRecord(
    val id: String = UUID.randomUUID().toString(),
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val start: Place? = null,
    val end: Place? = null,
    val distance: Double = 0.0,   // m
    val maxSpeed: Double = 0.0,   // m/s
    /** Última vez em que a viagem foi gravada. Nulo só em registros de versões antigas. */
    val updatedAt: Long? = startedAt,
) {
    /** Sem fim e sem atividade recente: o app foi encerrado no meio da viagem. */
    val interrupted get() = endedAt == null && System.currentTimeMillis() - (updatedAt ?: 0) > STALE_MS
    val inProgress get() = endedAt == null && !interrupted
    /** Até o fim, até agora (em andamento) ou até a última gravação (interrompida; nulo se não se sabe). */
    val durationMs: Long? get() = (endedAt ?: if (interrupted) updatedAt else System.currentTimeMillis())?.minus(startedAt)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("startedAt", startedAt)
        .put("endedAt", endedAt ?: JSONObject.NULL).put("start", start?.toJson() ?: JSONObject.NULL)
        .put("end", end?.toJson() ?: JSONObject.NULL).put("distance", distance).put("maxSpeed", maxSpeed)
        .put("updatedAt", updatedAt ?: JSONObject.NULL)

    companion object {
        /** A viagem é gravada a cada 30 s; depois disto sem gravar, conta como interrompida. */
        const val STALE_MS = 5 * 60_000L

        fun from(o: JSONObject) = TripRecord(
            o.getString("id"), o.getLong("startedAt"),
            if (o.isNull("endedAt")) null else o.getLong("endedAt"),
            Place.from(o.optJSONObject("start")), Place.from(o.optJSONObject("end")),
            o.optDouble("distance", 0.0), o.optDouble("maxSpeed", 0.0),
            if (o.isNull("updatedAt")) null else o.getLong("updatedAt"),
        )
    }
}

/**
 * Histórico de viagens.
 *
 * Fica no armazenamento privado do app (outros apps não leem) e entra no backup da conta Google
 * só quando o backup tem criptografia de ponta a ponta (Android 9+ com bloqueio de tela);
 * veja res/xml/data_extraction_rules.xml. A tela do histórico pede biometria ou o PIN do aparelho.
 */
object TripStore {
    private lateinit var file: File
    private lateinit var backup: BackupManager
    private val lock = Any()

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "trips.json")
        backup = BackupManager(ctx)
    }

    fun all(): List<TripRecord> = synchronized(lock) { read() }.sortedByDescending { it.startedAt }

    fun save(r: TripRecord) = synchronized(lock) {
        val list = read().filterNot { it.id == r.id } + r
        write(list)
    }

    fun delete(id: String) = synchronized(lock) { write(read().filterNot { it.id == id }) }

    private fun read(): List<TripRecord> = runCatching {
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { TripRecord.from(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun write(list: List<TripRecord>) {
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        val tmp = File(file.parentFile, "trips.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
        backup.dataChanged()
    }
}
