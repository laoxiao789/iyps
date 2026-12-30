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

package com.iyps.adapters

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.textview.MaterialTextView
import com.iyps.R
import com.iyps.models.PasswordHistoryItem
import com.iyps.utils.UiUtils.Companion.setGenTextWithColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class PasswordHistoryAdapter(
    private val onCopyClick: (PasswordHistoryItem) -> Unit,
    private val onDeleteClick: (PasswordHistoryItem) -> Unit
) : RecyclerView.Adapter<PasswordHistoryAdapter.RowViewHolder>() {

    private val items = mutableListOf<PasswordHistoryItem>()
    private var isMasked = false

    private companion object {
        private const val MASK_TEXT = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022"
        private val DATE_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd\nHH:mm:ss", Locale.ROOT)
    }

    class RowViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val passwordText: MaterialTextView = itemView.findViewById(R.id.historyPasswordText)
        val createdAtText: MaterialTextView = itemView.findViewById(R.id.historyCreatedAtText)
        val typeText: MaterialTextView = itemView.findViewById(R.id.historyTypeText)
        val copyBtn: MaterialButton = itemView.findViewById(R.id.historyRowCopyBtn)
        val deleteBtn: MaterialButton = itemView.findViewById(R.id.historyRowDeleteBtn)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
        return RowViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_password_history, parent, false)
        )
    }

    override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context

        if (isMasked) {
            holder.passwordText.setTextColor(
                MaterialColors.getColor(holder.passwordText, com.google.android.material.R.attr.colorOnSurfaceVariant)
            )
            holder.passwordText.text = MASK_TEXT
        } else {
            holder.passwordText.setGenTextWithColor(item.password, item.isPassphrase)
        }

        holder.createdAtText.text =
            Instant.ofEpochMilli(item.createdAt)
                .atZone(ZoneId.systemDefault())
                .format(DATE_TIME_FORMATTER)

        holder.typeText.text =
            context.getString(if (item.isPassphrase) R.string.history_type_passphrase else R.string.history_type_password)

        holder.copyBtn.setOnClickListener { onCopyClick(item) }
        holder.deleteBtn.setOnClickListener { onDeleteClick(item) }
    }

    override fun getItemCount(): Int = items.size

    @SuppressLint("NotifyDataSetChanged")
    fun submitList(newItems: List<PasswordHistoryItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun setMasked(masked: Boolean) {
        if (isMasked == masked) return
        isMasked = masked
        notifyDataSetChanged()
    }

    fun removeById(id: Long) {
        val index = items.indexOfFirst { it.id == id }
        if (index != -1) {
            items.removeAt(index)
            notifyItemRemoved(index)
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }
}
