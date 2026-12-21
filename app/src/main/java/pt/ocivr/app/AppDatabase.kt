package pt.ocivr.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabase(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "ocivr_local_v2.db"
        private const val DATABASE_VERSION = 4

        // Tabelas
        const val TABELA_OLT = "tabela_olt"
        const val TABELA_CIRCUITOS = "tabela_circuitos"
        const val TABELA_MOVEL = "tabela_movel"
        const val TABELA_SIRESP = "tabela_siresp"
        const val TABELA_FIXA = "tabela_fixa"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = AppDatabase(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        // Tabela de OLTs
        db.execSQL(
            """
            CREATE TABLE $TABELA_OLT (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                olt TEXT,
                acl TEXT,
                sr TEXT,
                debito TEXT,
                interface_sr TEXT,
                geca TEXT,
                localidade TEXT,
                lat TEXT,
                lon TEXT,
                maps TEXT
            )
            """.trimIndent()
        )

        // Tabelas genéricas para buscas ultra-rápidas por linha
        criarTabelaGenerica(db, TABELA_CIRCUITOS)
        criarTabelaGenerica(db, TABELA_MOVEL)
        criarTabelaGenerica(db, TABELA_SIRESP)
        criarTabelaGenerica(db, TABELA_FIXA)
    }

    private fun criarTabelaGenerica(db: SQLiteDatabase, nomeTabela: String) {
        db.execSQL(
            """
            CREATE TABLE $nomeTabela (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                conteudo_linha TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABELA_OLT")
        db.execSQL("DROP TABLE IF EXISTS $TABELA_CIRCUITOS")
        db.execSQL("DROP TABLE IF EXISTS $TABELA_MOVEL")
        db.execSQL("DROP TABLE IF EXISTS $TABELA_SIRESP")
        db.execSQL("DROP TABLE IF EXISTS $TABELA_FIXA")
        onCreate(db)
    }

    // ─────────────────────────────────────────
    // 1. Guardar e Pesquisar OLTs
    // ─────────────────────────────────────────
    fun guardarOLTs(lista: List<Map<String, String>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM $TABELA_OLT")
            for (item in lista) {
                val cv = ContentValues().apply {
                    put("olt", item["OLT"] ?: "")
                    put("acl", item["ACL"] ?: "")
                    put("sr", item["SR"] ?: "")
                    put("debito", item["Débito"] ?: "")
                    put("interface_sr", item["Interface SR"] ?: "")
                    put("geca", item["GECA"] ?: "")
                    put("localidade", item["Localidade"] ?: "")
                    put("lat", item["LAT"] ?: "")
                    put("lon", item["LON"] ?: "")
                    put("maps", item["MAPS"] ?: "")
                }
                db.insert(TABELA_OLT, null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun pesquisarOLTs(termo: String): List<Map<String, String>> {
        val resultados = mutableListOf<Map<String, String>>()
        val db = readableDatabase
        val q = "%${termo.trim()}%"
        val cursor = db.rawQuery(
            "SELECT * FROM $TABELA_OLT WHERE olt LIKE ? OR acl LIKE ? OR localidade LIKE ?",
            arrayOf(q, q, q)
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                val map = mapOf(
                    "OLT" to c.getString(c.getColumnIndexOrThrow("olt")),
                    "ACL" to c.getString(c.getColumnIndexOrThrow("acl")),
                    "SR" to c.getString(c.getColumnIndexOrThrow("sr")),
                    "Débito" to c.getString(c.getColumnIndexOrThrow("debito")),
                    "Interface SR" to c.getString(c.getColumnIndexOrThrow("interface_sr")),
                    "GECA" to c.getString(c.getColumnIndexOrThrow("geca")),
                    "Localidade" to c.getString(c.getColumnIndexOrThrow("localidade")),
                    "LAT" to c.getString(c.getColumnIndexOrThrow("lat")),
                    "LON" to c.getString(c.getColumnIndexOrThrow("lon")),
                    "MAPS" to c.getString(c.getColumnIndexOrThrow("maps"))
                )
                resultados.add(map)
            }
        }
        return resultados
    }

    // ─────────────────────────────────────────
    // 2. Guardar e Pesquisar Tabelas Genéricas (CSV)
    // ─────────────────────────────────────────
    fun guardarTabelaGenerica(nomeTabela: String, linhas: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM $nomeTabela")
            for (linha in linhas) {
                if (linha.isBlank()) continue
                val cv = ContentValues().apply {
                    put("conteudo_linha", linha)
                }
                db.insert(nomeTabela, null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun pesquisarTabelaGenerica(nomeTabela: String, termo: String): List<String> {
        val resultados = mutableListOf<String>()
        val db = readableDatabase
        val q = "%${termo.trim()}%"
        val cursor = db.rawQuery(
            "SELECT conteudo_linha FROM $nomeTabela WHERE conteudo_linha LIKE ?",
            arrayOf(q)
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                resultados.add(c.getString(0))
            }
        }
        return resultados
    }

    fun temDadosEmTabela(nomeTabela: String): Boolean {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $nomeTabela", null)
        var count = 0
        cursor.use { c ->
            if (c.moveToNext()) count = c.getInt(0)
        }
        return count > 0
    }
}