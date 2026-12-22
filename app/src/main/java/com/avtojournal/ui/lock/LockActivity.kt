package com.avtojournal.ui.lock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.avtojournal.AvtoApp
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.theme.AvtoTheme

/**
 * Экран PIN — отдельный, поверх главного. Так он закрывает ВСЁ: и открытые окна с меню, и те, что появятся позже
 * (например, «Объединить или заменить» при открытии файла копии). «Назад» сворачивает приложение, а не листает его.
 */
class LockActivity : FragmentActivity() {
    private val container get() = (application as AvtoApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val locked by container.lock.locked.collectAsState()
            LaunchedEffect(locked) { if (!locked) close() }
            BackHandler { moveTaskToBack(true) }
            CompositionLocalProvider(LocalAppContainer provides container) {
                AvtoTheme {
                    LockScreen(
                        onUnlocked = { container.lock.unlock() },
                        onBiometric = if (canUseBiometric()) ({ showBiometric() }) else null,
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun close() {
        finish()
        overridePendingTransition(0, 0)
    }

    private fun canUseBiometric(): Boolean =
        container.settings.biometricEnabled.value &&
            BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun showBiometric() {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    container.lock.unlock()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("АвтоЖурнал")
            .setSubtitle("Подтвердите вход")
            .setNegativeButtonText("Ввести PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
