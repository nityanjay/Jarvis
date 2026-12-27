package com.nityanjay.jarvis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Message(val fromUser: Boolean, val text: String)

class Store(context: Context) : SQLiteOpenHelper(context, "jarvis.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, from_user INTEGER, text TEXT)")
        db.execSQL("CREATE TABLE facts(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun addMessage(m: Message) {
        writableDatabase.insert("messages", null, ContentValues().apply {
            put("from_user", if (m.fromUser) 1 else 0)
            put("text", m.text)
        })
    }

    fun messages(): List<Message> =
        readableDatabase.rawQuery("SELECT from_user, text FROM messages ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(Message(c.getInt(0) == 1, c.getString(1))) }
        }

    fun remember(fact: String): Long =
        writableDatabase.insert("facts", null, ContentValues().apply { put("text", fact) })

    fun facts(): List<Pair<Long, String>> =
        readableDatabase.rawQuery("SELECT id, text FROM facts ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }

    fun forget(id: Long): Boolean = writableDatabase.delete("facts", "id = ?", arrayOf(id.toString())) > 0
}
