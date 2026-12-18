package org.apwlabs.krypton

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Shared by MainActivity and the autofill picker so both unlock the same way. */
internal fun FragmentActivity.vaultBiometric(vm: VaultViewModel, enroll: Boolean) {
    val cipher = vm.biometricCipher(enroll) ?: return
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            result.cryptoObject?.cipher?.let { vm.onBiometric(it, enroll) }
        }
    }
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(if (enroll) "Turn on biometric unlock" else "Unlock vault")
        .setAllowedAuthenticators(BIOMETRIC_STRONG).setNegativeButtonText("Cancel").build()
    BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(
        info, BiometricPrompt.CryptoObject(cipher)
    )
}
