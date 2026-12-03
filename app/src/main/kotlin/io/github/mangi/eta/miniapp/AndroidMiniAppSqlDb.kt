package io.github.mangi.eta.miniapp

import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class AndroidMiniAppSqlDb(private val dbFile: File) {
    private val lock = ReentrantLock()
    private var db: SQLiteDatabase? = null

    private fun open(): SQLiteDatabase {
        val current = db
        if (current != null && current.isOpen) return current
        dbFile.parentFile?.mkdirs()
        return SQLiteDatabase.openOrCreateDatabase(dbFile, null).also { opened ->
            runCatching { opened.enableWriteAheadLogging() }
            db = opened
        }
    }

    fun exec(sql: String, args: Array<Any?> = emptyArray()): String = lock.withLock {
        runCatching {
            val d = open()
            if (args.isEmpty()) d.execSQL(sql) else d.execSQL(sql, args)
            JSONObject().put("ok", true).toString()
        }.getOrElse { err -> JSONObject().put("ok", false).put("error", err.message ?: "SQL error").toString() }
    }

    fun queryJson(sql: String, args: Array<String> = emptyArray()): String = lock.withLock {
        runCatching {
            val d = open(); val rows = JSONArray()
            d.rawQuery(sql, args).use { cursor ->
                val cols = cursor.columnNames
                while (cursor.moveToNext()) {
                    val obj = JSONObject()
                    for (i in cols.indices) {
                        when (cursor.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> obj.put(cols[i], JSONObject.NULL)
                            android.database.Cursor.FIELD_TYPE_INTEGER -> obj.put(cols[i], cursor.getLong(i))
                            android.database.Cursor.FIELD_TYPE_FLOAT -> obj.put(cols[i], cursor.getDouble(i))
                            else -> obj.put(cols[i], cursor.getString(i))
                        }
                    }
                    rows.put(obj)
                }
            }
            JSONObject().put("ok", true).put("rows", rows).toString()
        }.getOrElse { err -> JSONObject().put("ok", false).put("error", err.message ?: "SQL query error").toString() }
    }

    fun close() = lock.withLock { runCatching { db?.close() }; db = null }
}
