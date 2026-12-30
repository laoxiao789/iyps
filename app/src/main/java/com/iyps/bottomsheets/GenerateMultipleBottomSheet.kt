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

package com.iyps.bottomsheets

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.iyps.R
import com.iyps.activities.MainActivity
import com.iyps.adapters.GenerateMultiAdapter
import com.iyps.database.PasswordHistoryRepository
import com.iyps.databinding.BottomSheetFooterBinding
import com.iyps.databinding.BottomSheetHeaderBinding
import com.iyps.databinding.BottomSheetRvBinding
import com.iyps.objects.GenerateMultiList
import com.iyps.preferences.PreferenceManager
import com.iyps.preferences.PreferenceManager.Companion.SAVE_PWD_HISTORY
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class GenerateMultipleBottomSheet(private val isPassphraseFragment: Boolean = false) : BottomSheetDialogFragment() {
    
    private var _binding: BottomSheetRvBinding? = null
    private val bottomSheetBinding get() = _binding!!
    private val prefManager by inject<PreferenceManager>()
    private val historyRepository by inject<PasswordHistoryRepository>()
    
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return (super.onCreateDialog(savedInstanceState) as BottomSheetDialog).apply {
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }
    
    override fun onCreateView(inflater: LayoutInflater,
                              container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        _binding = BottomSheetRvBinding.inflate(inflater, container, false)
        return bottomSheetBinding.root
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        
        val footerBinding = BottomSheetFooterBinding.bind(bottomSheetBinding.root)
        
        // Title
        BottomSheetHeaderBinding.bind(bottomSheetBinding.root).bottomSheetTitle.text = getString(R.string.generate_multiple)
        
        val mainActivity = requireActivity() as MainActivity
        bottomSheetBinding.licensesRecyclerView.adapter =
            GenerateMultiAdapter(
                GenerateMultiList.multiList,
                mainActivity,
                isPassphrase = isPassphraseFragment,
                onCopySave = { genItem ->
                    if (!genItem.isSaved && prefManager.getBoolean(SAVE_PWD_HISTORY, defValue = false)) {
                        genItem.isSaved = true
                        mainActivity.lifecycleScope.launch {
                            val saved = historyRepository.save(
                                password = genItem.password,
                                createdAt = genItem.createdAt,
                                isPassphrase = isPassphraseFragment
                            )
                            if (!saved) {
                                genItem.isSaved = false
                            }
                        }
                    }
                }
            )
        
        // Cancel
        footerBinding.cancelBtn.apply {
            text = getString(R.string.dismiss)
            setOnClickListener { dismiss() }
        }
        
        // Regenerate
        /*footerBinding.doneBtn.apply {
            text = getString(R.string.regenerate)
            visibility = View.VISIBLE
            isEnabled = true
        }*/
    }
    
    override fun onDestroyView() {
        super.onDestroyView()
        GenerateMultiList.multiList.clear()
        _binding = null
    }
}