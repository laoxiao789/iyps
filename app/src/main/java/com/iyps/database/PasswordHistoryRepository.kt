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

import com.iyps.models.PasswordHistoryItem
import com.iyps.security.PasswordHistoryCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PasswordHistoryRepository(
    private val dbHelper: PasswordHistoryDbHelper,
    private val crypto: PasswordHistoryCrypto
) {

    data class HistoryLoadResult(
        val items: List<PasswordHistoryItem>,
        val unreadableCount: Int
    )

    suspend fun save(password: String, createdAt: Long, isPassphrase: Boolean): Boolean {
        if (password.isEmpty()) return false
        return withContext(Dispatchers.IO) {
            try {
                val payload = crypto.encrypt(password)
                dbHelper.insertEncrypted(
                    encryptedPassword = payload.cipherTextBase64,
                    iv = payload.ivBase64,
                    createdAt = createdAt,
                    isPassphrase = isPassphrase
                ) != -1L
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun getAll(): HistoryLoadResult {
        return withContext(Dispatchers.IO) {
            try {
                val rawRows = dbHelper.getAllRows()
                val items = mutableListOf<PasswordHistoryItem>()
                var unreadableCount = 0
                rawRows.forEach { row ->
                    val decrypted = crypto.decrypt(row.encryptedPassword, row.iv)
                    if (decrypted != null) {
                        items.add(
                            PasswordHistoryItem(
                                id = row.id,
                                password = decrypted,
                                createdAt = row.createdAt,
                                isPassphrase = row.isPassphrase
                            )
                        )
                    } else {
                        unreadableCount++
                    }
                }
                HistoryLoadResult(items = items, unreadableCount = unreadableCount)
            } catch (_: Exception) {
                HistoryLoadResult(items = emptyList(), unreadableCount = 0)
            }
        }
    }

    suspend fun deleteById(id: Long): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                dbHelper.deleteById(id) > 0
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun clearAll(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                dbHelper.deleteAll()
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
