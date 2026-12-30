/*
 *     Copyright (C) 2022-present StellarSand
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.iyps.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PasswordHistoryDbHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class RawHistoryRow(
        val id: Long,
        val encryptedPassword: String,
        val iv: String,
        val createdAt: Long,
        val isPassphrase: Boolean
    )

    companion object {
        private const val DB_NAME = "password_history.db"
        private const val DB_VERSION = 1

        private const val TABLE_NAME = "password_history"
        private const val COL_ID = "id"
        private const val COL_ENCRYPTED_PASSWORD = "encrypted_password"
        private const val COL_IV = "iv"
        private const val COL_CREATED_AT = "created_at"
        private const val COL_IS_PASSPHRASE = "is_passphrase"
        private const val IDX_CREATED_AT = "idx_password_history_created_at"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_NAME (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_ENCRYPTED_PASSWORD TEXT NOT NULL,
                $COL_IV TEXT NOT NULL,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_IS_PASSPHRASE INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS $IDX_CREATED_AT ON $TABLE_NAME ($COL_CREATED_AT DESC, $COL_ID DESC)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future schema migrations can be added here while preserving user history.
    }

    fun insertEncrypted(
        encryptedPassword: String,
        iv: String,
        createdAt: Long,
        isPassphrase: Boolean
    ): Long {
        val values = ContentValues().apply {
            put(COL_ENCRYPTED_PASSWORD, encryptedPassword)
            put(COL_IV, iv)
            put(COL_CREATED_AT, createdAt)
            put(COL_IS_PASSPHRASE, if (isPassphrase) 1 else 0)
        }
        return writableDatabase.insert(TABLE_NAME, null, values)
    }

    fun getAllRows(): List<RawHistoryRow> {
        val rows = mutableListOf<RawHistoryRow>()
        val projection = arrayOf(COL_ID, COL_ENCRYPTED_PASSWORD, COL_IV, COL_CREATED_AT, COL_IS_PASSPHRASE)
        readableDatabase.query(
            TABLE_NAME,
            projection,
            null,
            null,
            null,
            null,
            "$COL_CREATED_AT DESC, $COL_ID DESC"
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(COL_ID)
            val pwdIdx = cursor.getColumnIndexOrThrow(COL_ENCRYPTED_PASSWORD)
            val ivIdx = cursor.getColumnIndexOrThrow(COL_IV)
            val createdIdx = cursor.getColumnIndexOrThrow(COL_CREATED_AT)
            val typeIdx = cursor.getColumnIndexOrThrow(COL_IS_PASSPHRASE)

            while (cursor.moveToNext()) {
                rows.add(
                    RawHistoryRow(
                        id = cursor.getLong(idIdx),
                        encryptedPassword = cursor.getString(pwdIdx),
                        iv = cursor.getString(ivIdx),
                        createdAt = cursor.getLong(createdIdx),
                        isPassphrase = cursor.getInt(typeIdx) != 0
                    )
                )
            }
        }
        return rows
    }

    fun deleteById(id: Long): Int {
        return writableDatabase.delete(TABLE_NAME, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun deleteAll(): Int {
        return writableDatabase.delete(TABLE_NAME, null, null)
    }
}
