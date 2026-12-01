package br.drael.hugo.core.job

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.util.UUID

data class Job(
    val id: String, val rotulo: String, val categoria: String,
    val ambiente: String, val estado: String, val checkpoint: String?
)

/**
 * Fila persistente com checkpoint (seções 20/22). SQLite WAL sobrevive a queda de energia;
 * retomarAbertos() recoloca jobs incompletos após reinicialização do app.
 */
class JobStore(private val ctx: Context) {
    private val db = ctx.openOrCreateDatabase("hugo_jobs.db", 0, object : SQLiteDatabase.Callback() {
        override fun onConfigure(db: SQLiteDatabase) { db.execSQL("PRAGMA journal_mode=WAL") }
        override fun onOpen(db: SQLiteDatabase) {}
        override fun onCreate(db: SQLiteDatabase) {}
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }).apply {
        execSQL("""CREATE TABLE IF NOT EXISTS jobs(
            id TEXT PRIMARY KEY, rotulo TEXT, categoria TEXT, ambiente TEXT,
            estado TEXT, checkpoint TEXT, criado_em INTEGER, atualizado_em INTEGER)""")
    }

    fun criar(rotulo: String, categoria: String, ambiente: String): Job {
        val id = UUID.randomUUID().toString()
        val agora = System.currentTimeMillis()
        db.insert("jobs", null, ContentValues().apply {
            put("id", id); put("rotulo", rotulo); put("categoria", categoria)
            put("ambiente", ambiente); put("estado", "planejando")
            put("criado_em", agora); put("atualizado_em", agora)
        })
        return Job(id, rotulo, categoria, ambiente, "planejando", null)
    }

    fun marcar(id: String, estado: String, checkpoint: String? = null) {
        db.update("jobs", ContentValues().apply {
            put("estado", estado); put("checkpoint", checkpoint); put("atualizado_em", System.currentTimeMillis())
        }, "id=?", arrayOf(id))
    }

    fun pausar(id: String) = marcar(id, "pausado")
    fun retomar(id: String) = marcar(id, "planejando")
    fun cancelar(id: String) = marcar(id, "cancelado")

    fun listar(): List<Job> =
        db.rawQuery("SELECT id,rotulo,categoria,ambiente,estado,checkpoint FROM jobs ORDER BY atualizado_em DESC LIMIT 200", null).use { c ->
            buildList { while (c.moveToNext())
                add(Job(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5))) }
        }

    fun abertos(): List<Job> =
        db.rawQuery("SELECT id,rotulo,categoria,ambiente,estado,checkpoint FROM jobs WHERE estado NOT IN ('concluido','cancelado')", null).use { c ->
            buildList { while (c.moveToNext())
                add(Job(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5))) }
        }

    suspend fun retomarAbertos() {
        abertos().forEach { marcar(it.id, "planejando", it.checkpoint) }
    }
}
