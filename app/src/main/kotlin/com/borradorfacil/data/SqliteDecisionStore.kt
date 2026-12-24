package com.borradorfacil.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.borradorfacil.core.Decision
import com.borradorfacil.core.DecisionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SqliteDecisionStore(context: Context) : DecisionStore {

    private val helper = Helper(context.applicationContext)

    // Un solo hilo: las escrituras no se cruzan entre sí.
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    override suspend fun load(libraryVersion: String): Map<Long, Decision> = withContext(dispatcher) {
        helper.writableDatabase.transaction {
            val saved = rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(VERSION_KEY)).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            if (saved != libraryVersion) {
                delete("decision", null, null)
                val values = ContentValues().apply {
                    put("key", VERSION_KEY)
                    put("value", libraryVersion)
                }
                replaceOrThrow("meta", null, values)
            }
            rawQuery("SELECT id, keep FROM decision", null).use {
                buildMap {
                    while (it.moveToNext()) {
                        put(it.getLong(0), if (it.getInt(1) != 0) Decision.KEEP else Decision.DELETE)
                    }
                }
            }
        }
    }

    override suspend fun put(id: Long, decision: Decision) = withContext(dispatcher) {
        val values = ContentValues().apply {
            put("id", id)
            put("keep", if (decision == Decision.KEEP) 1 else 0)
        }
        helper.writableDatabase.replaceOrThrow("decision", null, values)
        Unit
    }

    override suspend fun remove(ids: Collection<Long>) = withContext(dispatcher) {
        if (ids.isNotEmpty()) {
            helper.writableDatabase.transaction {
                // SQLite limita los parámetros por sentencia.
                ids.chunked(CHUNK).forEach { chunk ->
                    val marks = chunk.joinToString(",") { "?" }
                    delete("decision", "id IN ($marks)", Array(chunk.size) { chunk[it].toString() })
                }
            }
        }
    }

    private class Helper(context: Context) :
        SQLiteOpenHelper(context, "decisiones.db", null, 1) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE decision (id INTEGER PRIMARY KEY, keep INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val VERSION_KEY = "library_version"
        const val CHUNK = 500
    }
}
