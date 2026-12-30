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

package com.iyps.activities

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.Window
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.transition.platform.MaterialSharedAxis
import com.iyps.R
import com.iyps.adapters.PasswordHistoryAdapter
import com.iyps.database.PasswordHistoryRepository
import com.iyps.databinding.ActivityPasswordHistoryBinding
import com.iyps.models.PasswordHistoryItem
import com.iyps.preferences.PreferenceManager
import com.iyps.preferences.PreferenceManager.Companion.SAVE_PWD_HISTORY
import com.iyps.utils.ClipboardUtils.Companion.hideSensitiveContent
import com.iyps.utils.ClipboardUtils.Companion.scheduleClipboardClear
import com.iyps.utils.UiUtils.Companion.blockScreenshots
import com.iyps.utils.UiUtils.Companion.setNavBarContrastEnforced
import com.iyps.utils.UiUtils.Companion.showSnackbar
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class PasswordHistoryActivity : AppCompatActivity() {

    private lateinit var activityBinding: ActivityPasswordHistoryBinding
    private val historyRepository by inject<PasswordHistoryRepository>()
    private val prefManager by inject<PreferenceManager>()
    private lateinit var historyAdapter: PasswordHistoryAdapter

    private var isUnlocked = false
    private var isAuthenticating = false
    private var promptSuppressed = false
    private var isMasked = false
    private var unreadableRowCount = 0

    private val confirmDeviceCredentialLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            isAuthenticating = false
            if (result.resultCode == Activity.RESULT_OK) {
                onUnlockSucceeded()
            } else {
                promptSuppressed = true
                activityBinding.historyLockMessage.text = getString(R.string.biometric_auth_cancelled)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.apply {
            setNavBarContrastEnforced()
            requestFeature(Window.FEATURE_CONTENT_TRANSITIONS)
            enterTransition = MaterialSharedAxis(MaterialSharedAxis.Y, true)
            returnTransition = MaterialSharedAxis(MaterialSharedAxis.Y, false)
        }
        super.onCreate(savedInstanceState)
        activityBinding = ActivityPasswordHistoryBinding.inflate(layoutInflater)
        setContentView(activityBinding.root)

        // Always block screenshots and recents preview on the saved password history screen
        window.blockScreenshots(true)

        ViewCompat.setOnApplyWindowInsetsListener(activityBinding.historyRootContainer) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }

        historyAdapter = PasswordHistoryAdapter(
            onCopyClick = { item -> copyHistoryPassword(item) },
            onDeleteClick = { item -> confirmDeleteSingle(item) }
        )

        activityBinding.historyRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@PasswordHistoryActivity)
            adapter = historyAdapter
        }

        activityBinding.historyBackBtn.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        activityBinding.historyUnlockBtn.setOnClickListener {
            promptSuppressed = false
            authenticateUser()
        }

        activityBinding.historyToggleMaskBtn.setOnClickListener {
            isMasked = !isMasked
            historyAdapter.setMasked(isMasked)
            updateMaskButtonIcon()
        }

        activityBinding.historyClearAllBtn.setOnClickListener {
            confirmClearAll()
        }

        updateMaskButtonIcon()
        lockView(clearPromptSuppression = false)
    }

    override fun onStart() {
        super.onStart()
        if (!isUnlocked && !isAuthenticating && !promptSuppressed) {
            authenticateUser()
        }
    }

    override fun onStop() {
        super.onStop()
        // Re-lock and clear decrypted entries from memory whenever leaving the screen
        if (!isAuthenticating && !isChangingConfigurations) {
            lockView(clearPromptSuppression = true)
        }
    }

    private fun lockView(clearPromptSuppression: Boolean) {
        isUnlocked = false
        if (clearPromptSuppression) {
            promptSuppressed = false
        }
        unreadableRowCount = 0
        historyAdapter.clear()
        activityBinding.historyLockedLayout.isVisible = true
        activityBinding.historyContentLayout.isVisible = false
        activityBinding.historyCountText.isVisible = false
        activityBinding.historyToggleMaskBtn.isVisible = false
        activityBinding.historyClearAllBtn.isVisible = false
        activityBinding.historyUnreadableBanner.isVisible = false
        activityBinding.historyLockMessage.text = getString(R.string.history_locked_desc)
    }

    private fun authenticateUser() {
        if (isAuthenticating || isUnlocked) return

        val biometricManager = BiometricManager.from(this)
        val selectedAuthenticators = resolveAllowedAuthenticators(biometricManager)

        if (selectedAuthenticators != null) {
            showBiometricPrompt(selectedAuthenticators)
            return
        }

        // API < 30 fallback to system PIN/pattern/password lock screen if configured
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && keyguardManager.isDeviceSecure) {
            @Suppress("DEPRECATION")
            val credentialIntent = keyguardManager.createConfirmDeviceCredentialIntent(
                getString(R.string.biometric_prompt_title),
                getString(R.string.biometric_prompt_subtitle)
            )
            if (credentialIntent != null) {
                isAuthenticating = true
                confirmDeviceCredentialLauncher.launch(credentialIntent)
                return
            }
        }

        // Fail closed when no biometric or device lock is configured
        promptSuppressed = true
        activityBinding.historyLockMessage.text = getString(R.string.biometric_not_available)
    }

    private fun resolveAllowedAuthenticators(biometricManager: BiometricManager): Int? {
        val candidates =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                intArrayOf(
                    BIOMETRIC_STRONG or DEVICE_CREDENTIAL,
                    BIOMETRIC_WEAK or DEVICE_CREDENTIAL
                )
            } else {
                intArrayOf(
                    BIOMETRIC_WEAK,
                    BIOMETRIC_STRONG
                )
            }
        return candidates.firstOrNull { authenticators ->
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        }
    }

    private fun showBiometricPrompt(allowedAuthenticators: Int) {
        isAuthenticating = true
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    isAuthenticating = false
                    onUnlockSucceeded()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    isAuthenticating = false
                    promptSuppressed = true
                    val isUserCancel =
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.ERROR_CANCELED
                    activityBinding.historyLockMessage.text =
                        if (isUserCancel) getString(R.string.biometric_auth_cancelled)
                        else errString
                }
            }
        )

        val promptBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.biometric_prompt_title))
            .setSubtitle(getString(R.string.biometric_prompt_subtitle))
            .setAllowedAuthenticators(allowedAuthenticators)

        // AndroidX forbids setting negative button text when DEVICE_CREDENTIAL is allowed
        if ((allowedAuthenticators and DEVICE_CREDENTIAL) == 0) {
            promptBuilder.setNegativeButtonText(getString(R.string.cancel))
        }

        biometricPrompt.authenticate(promptBuilder.build())
    }

    private fun onUnlockSucceeded() {
        isUnlocked = true
        promptSuppressed = false
        activityBinding.historyLockedLayout.isVisible = false
        activityBinding.historyContentLayout.isVisible = true
        loadHistory()
    }

    private fun loadHistory() {
        lifecycleScope.launch {
            val result = historyRepository.getAll()
            if (!isUnlocked) return@launch
            unreadableRowCount = result.unreadableCount
            historyAdapter.submitList(result.items)
            updateContentState()
        }
    }

    private fun updateContentState() {
        val count = historyAdapter.itemCount
        val hasItems = count > 0
        val hasAnyRows = hasItems || unreadableRowCount > 0

        activityBinding.historyCountText.apply {
            isVisible = isUnlocked
            text = getString(R.string.history_record_count, count)
        }
        activityBinding.historyToggleMaskBtn.isVisible = isUnlocked && hasItems
        activityBinding.historyClearAllBtn.isVisible = isUnlocked && hasAnyRows
        activityBinding.historyTableWrapper.isVisible = hasItems
        activityBinding.historyEmptyLayout.isVisible = !hasItems

        if (!hasItems) {
            val isSaveEnabled = prefManager.getBoolean(SAVE_PWD_HISTORY, defValue = false)
            activityBinding.historyEmptyDesc.text = getString(
                if (isSaveEnabled) R.string.history_empty_desc_enabled
                else R.string.history_empty_desc
            )
        }

        activityBinding.historyUnreadableBanner.apply {
            isVisible = unreadableRowCount > 0
            if (unreadableRowCount > 0) {
                text = getString(R.string.history_unreadable_warning, unreadableRowCount)
            }
        }
    }

    private fun updateMaskButtonIcon() {
        activityBinding.historyToggleMaskBtn.icon = ContextCompat.getDrawable(
            this,
            if (isMasked) R.drawable.ic_visibility else R.drawable.ic_visibility_off
        )
    }

    private fun copyHistoryPassword(item: PasswordHistoryItem) {
        val clipData = ClipData.newPlainText("", item.password)
        clipData.hideSensitiveContent()
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clipData)
        if (Build.VERSION.SDK_INT <= 32) {
            showSnackbar(
                activityBinding.historyCoordLayout,
                getString(R.string.copied_to_clipboard),
                null
            )
        }
        scheduleClipboardClear(this)
    }

    private fun confirmDeleteSingle(item: PasswordHistoryItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_password_confirm_title)
            .setMessage(R.string.delete_password_confirm_msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch {
                    if (historyRepository.deleteById(item.id)) {
                        historyAdapter.removeById(item.id)
                        updateContentState()
                    }
                }
            }
            .show()
    }

    private fun confirmClearAll() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_all_confirm_title)
            .setMessage(R.string.clear_all_confirm_msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear_all) { _, _ ->
                lifecycleScope.launch {
                    if (historyRepository.clearAll()) {
                        unreadableRowCount = 0
                        historyAdapter.clear()
                        updateContentState()
                        showSnackbar(
                            activityBinding.historyCoordLayout,
                            getString(R.string.history_cleared),
                            null
                        )
                    }
                }
            }
            .show()
    }
}
