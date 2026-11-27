package ar.edu.anden

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET

/** Unidad ya validada: es lo único que entra a la base y a la UI. */
data class Robot(val id: String, val sector: String, val battery: Int)

/** Lo que llega de la API tal cual: entrada externa, cualquier campo puede faltar. */
data class RobotRemoto(val id: String?, val sector: String?, val battery: Int?)

interface FleetApi {
    @GET("fleet") suspend fun read(): List<RobotRemoto?>
}

/** La ronda trae datos inválidos: se rechaza completa. */
class RondaInvalida(motivo: String) : Exception(motivo)

/**
 * Valida la ronda entera antes de tocar la base. Si una sola unidad está mal, no se acepta ninguna.
 * Una lista vacía es una ronda válida.
 */
fun validarRonda(remotos: List<RobotRemoto?>): List<Robot> {
    val vistos = mutableSetOf<String>()
    return remotos.mapIndexed { i, r ->
        if (r == null) throw RondaInvalida("la unidad ${i + 1} viene vacía")
        val id = r.id?.takeIf { it.isNotBlank() } ?: throw RondaInvalida("la unidad ${i + 1} no tiene id")
        val sector = r.sector?.takeIf { it.isNotBlank() } ?: throw RondaInvalida("$id no informa sector")
        val bateria = r.battery ?: throw RondaInvalida("$id no informa batería")
        if (bateria !in 0..100) throw RondaInvalida("$id informa batería $bateria % (fuera de 0..100)")
        if (!vistos.add(id)) throw RondaInvalida("$id aparece repetido")
        Robot(id, sector, bateria)
    }
}

class FleetStore(context: Context) : SQLiteOpenHelper(context, "anden.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fleet(id TEXT PRIMARY KEY, sector TEXT NOT NULL, battery INTEGER NOT NULL)")
        db.execSQL("INSERT INTO fleet VALUES ('DEMO-01','Taller (muestra)',68)")
        crearRevisadas(db)
    }

    // v1 -> v2: agrega la tabla de revisadas sin tocar la flota guardada.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) crearRevisadas(db)
    }

    // Tabla aparte: replace() borra "fleet" en cada ronda, pero las marcas del operador tienen que sobrevivir.
    private fun crearRevisadas(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS reviewed(id TEXT PRIMARY KEY)")

    fun read(): List<Robot> = readableDatabase.rawQuery(
        "SELECT id,sector,battery FROM fleet ORDER BY id", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(Robot(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
        }
    }

    fun replace(rows: List<Robot>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("fleet", null, null)
            rows.forEach { robot ->
                val values = ContentValues().apply {
                    put("id", robot.id)
                    put("sector", robot.sector)
                    put("battery", robot.battery)
                }
                db.insertOrThrow("fleet", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun reviewed(): Set<String> = readableDatabase.rawQuery("SELECT id FROM reviewed", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    /** Idempotente: marcar dos veces deja una sola fila (CONFLICT_IGNORE). */
    fun markReviewed(id: String) {
        val values = ContentValues().apply { put("id", id) }
        writableDatabase.insertWithOnConflict("reviewed", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }
}

class FleetRepository(context: Context) {
    private val store = FleetStore(context)
    private val api = Retrofit.Builder().baseUrl("http://localhost:8765/")
        .addConverterFactory(GsonConverterFactory.create()).build().create(FleetApi::class.java)

    fun local() = store.read()
    fun reviewed() = store.reviewed()
    fun markReviewed(id: String) = store.markReviewed(id)

    /** Si la ronda es inválida, validarRonda lanza RondaInvalida antes de escribir: la copia anterior queda intacta. */
    suspend fun refresh(): List<Robot> {
        store.replace(validarRonda(api.read()))
        return local()
    }
    fun close() = store.close()
}
