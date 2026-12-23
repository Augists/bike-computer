package com.augists.bikecomputer.core.data

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Callable

/** A single local, typed row stream. Never accept SQL, table names or paths from the sender. */
object RideTransfer {
    const val AUTHORITY = "com.augists.bikecomputer.debug.transfer"
    private const val MAGIC = "bike-history-v4"
    private val tables = listOf("rides", "track_points", "laps", "routes")
    private const val MAX_FIELD = 8 * 1024 * 1024

    private fun columns(db: SupportSQLiteDatabase, table: String) =
        db.query("SELECT * FROM $table LIMIT 0").use { it.columnNames.sorted().joinToString(",") }

    private fun count(db: SupportSQLiteDatabase, table: String) =
        db.query("SELECT count(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    fun write(room: AppDatabase, output: OutputStream) {
        val out = DataOutputStream(output.buffered())
        room.runInTransaction {
            val db = room.openHelper.readableDatabase
            check(count(db, "rides WHERE finished = 0") == 0)
            out.writeUTF(MAGIC)
            for (table in tables) {
                val names = columns(db, table)
                out.writeUTF(names)
                db.query("SELECT $names FROM $table").use { cursor ->
                    out.writeInt(cursor.count)
                    while (cursor.moveToNext()) {
                        for (i in 0 until cursor.columnCount) {
                            val type = cursor.getType(i)
                            out.writeByte(type)
                            when (type) {
                                Cursor.FIELD_TYPE_INTEGER -> out.writeLong(cursor.getLong(i))
                                Cursor.FIELD_TYPE_FLOAT -> out.writeDouble(cursor.getDouble(i))
                                Cursor.FIELD_TYPE_STRING -> out.writeUTF(cursor.getString(i))
                                Cursor.FIELD_TYPE_BLOB -> {
                                    val bytes = cursor.getBlob(i)
                                    out.writeInt(bytes.size)
                                    out.write(bytes)
                                }
                                else -> error("Unsupported column")
                            }
                        }
                    }
                }
            }
            out.writeUTF(MAGIC)
            out.flush()
        }
    }

    fun read(room: AppDatabase, input: InputStream): List<Int> {
        val src = DataInputStream(input.buffered())
        check(src.readUTF() == MAGIC)
        return room.runInTransaction(Callable {
            val db = room.openHelper.writableDatabase
            check(tables.all { count(db, it) == 0 }) { "Target is not empty" }
            val counts = tables.map { table ->
                val names = columns(db, table)
                check(src.readUTF() == names)
                val size = src.readInt()
                check(size in 0..5_000_000)
                val fields = names.split(',').size
                val args = List(fields) { "?" }.joinToString(",")
                db.compileStatement("INSERT INTO $table ($names) VALUES ($args)").use { statement ->
                    repeat(size) {
                        for (i in 1..fields) {
                            when (src.readUnsignedByte()) {
                                Cursor.FIELD_TYPE_INTEGER -> statement.bindLong(i, src.readLong())
                                Cursor.FIELD_TYPE_FLOAT -> statement.bindDouble(i, src.readDouble())
                                Cursor.FIELD_TYPE_STRING -> statement.bindString(i, src.readUTF())
                                Cursor.FIELD_TYPE_BLOB -> {
                                    val length = src.readInt()
                                    check(length in 0..MAX_FIELD)
                                    statement.bindBlob(i, ByteArray(length).also { src.readFully(it) })
                                }
                                else -> error("Invalid column")
                            }
                        }
                        statement.executeInsert()
                    }
                }
                check(count(db, table) == size)
                size
            }
            check(src.readUTF() == MAGIC)
            check(count(db, "rides WHERE finished = 0") == 0)
            counts
        })
    }
}
