package br.drael.hugo.core.memory

import android.content.ContentValues
import android.content.Context
import java.io.File

/**
 * Memória permanente local-first (D-04). Fatos, preferências, episódios, documentos,
 * procedimentos nomeados (acionáveis por voz) e correções. Suplanta em vez de apagar.
 * Embeddings + sqlite-vec entram na Etapa 2 (P-06); interface já antecipa busca semântica.
 */
class MemoryStore(private val ctx: Context) {
    val permissoes = Permissoes(ctx)
    val auditoria = Auditoria(ctx)
    private val db = ctx.openOrCreateDatabase("hugo_memoria.db", 0, null).apply {
        execSQL("""CREATE TABLE IF NOT EXISTS memoria(
            id INTEGER PRIMARY KEY AUTOINCREMENT, tipo TEXT, conteudo TEXT,
            origem TEXT, suplantado INTEGER DEFAULT 0, criado_em INTEGER)""")
        execSQL("""CREATE TABLE IF NOT EXISTS procedimentos(
            id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT UNIQUE, passos TEXT, criado_em INTEGER)""")
        execSQL("CREATE INDEX IF NOT EXISTS idx_memoria_tipo ON memoria(tipo)")
    }

    fun memorizar(tipo: String, conteudo: String, origem: String = "usuario"): Long =
        db.insert("memoria", null, ContentValues().apply {
            put("tipo", tipo); put("conteudo", conteudo); put("origem", origem)
            put("criado_em", System.currentTimeMillis())
        })

    fun suplantear(antigoId: Long) =
        db.update("memoria", ContentValues().apply { put("suplantado", 1) }, "id=?", arrayOf(antigoId.toString()))

    fun excluir(antigoId: Long) = db.delete("memoria", "id=?", arrayOf(antigoId.toString()))

    /** v0: palavra-chave; v1: híbrido vetorial (sqlite-vec) + FTS5. */
    fun buscar(consulta: String, k: Int = 5): List<String> =
        db.rawQuery(
            "SELECT conteudo FROM memoria WHERE suplantado=0 AND conteudo LIKE ? ORDER BY criado_em DESC LIMIT ?",
            arrayOf("%$consulta%", k.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    fun listar(tipo: String? = null): List<Pair<Long, String>> {
        val c = if (tipo == null)
            db.rawQuery("SELECT id,conteudo FROM memoria WHERE suplantado=0 ORDER BY criado_em DESC LIMIT 500", null)
        else
            db.rawQuery("SELECT id,conteudo FROM memoria WHERE suplantado=0 AND tipo=? ORDER BY criado_em DESC LIMIT 500", arrayOf(tipo))
        return c.use { cur -> buildList { while (cur.moveToNext()) add(cur.getLong(0) to cur.getString(1)) } }
    }

    fun registrarProcedimento(nome: String, passos: List<String>) {
        db.delete("procedimentos", "nome=?", arrayOf(nome))
        db.insert("procedimentos", null, ContentValues().apply {
            put("nome", nome); put("passos", passos.joinToString("\n")); put("criado_em", System.currentTimeMillis())
        })
    }

    fun listarProcedimentos(): List<Pair<String, List<String>>> =
        db.rawQuery("SELECT nome,passos FROM procedimentos ORDER BY nome", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1).split("\n")) }
        }

    /** Bundle exportável (RECOVERY.md): memória + procedimentos + permissões. */
    fun caminhoExportacao(): File = File(ctx.filesDir, "hugobak").also { it.mkdirs() }
}

class Permissoes(private val ctx: Context) {
    private val db = ctx.openOrCreateDatabase("hugo_memoria.db", 0, null).apply {
        execSQL("""CREATE TABLE IF NOT EXISTS permissoes(
            dominio TEXT, nivel TEXT, motivo TEXT, concedido_em INTEGER, PRIMARY KEY(dominio,nivel))""")
    }
    fun registrar(dominio: String, nivel: String, motivo: String): Boolean {
        db.insertWithOnConflict("permissoes", null, ContentValues().apply {
            put("dominio", dominio); put("nivel", nivel); put("motivo", motivo)
            put("concedido_em", System.currentTimeMillis())
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        return true
    }
    fun tem(dominio: String, nivel: String): Boolean =
        db.rawQuery("SELECT 1 FROM permissoes WHERE dominio=? AND nivel=?", arrayOf(dominio, nivel)).use { it.moveToFirst() }
    fun listar(): List<String> =
        db.rawQuery("SELECT dominio || '=' || nivel || ' (' || motivo || ')' FROM permissoes", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
}

class Auditoria(private val ctx: Context) {
    private val db = ctx.openOrCreateDatabase("hugo_memoria.db", 0, null).apply {
        execSQL("""CREATE TABLE IF NOT EXISTS auditoria(
            id INTEGER PRIMARY KEY AUTOINCREMENT, acao TEXT, detalhe TEXT, quando INTEGER)""")
    }
    fun gravar(acao: String, detalhe: String) =
        db.insert("auditoria", null, ContentValues().apply {
            put("acao", acao); put("detalhe", detalhe); put("quando", System.currentTimeMillis())
        })
    fun recentes(n: Int = 30): List<String> =
        db.rawQuery("SELECT acao || ': ' || detalhe FROM auditoria ORDER BY id DESC LIMIT ?", arrayOf(n.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
}
