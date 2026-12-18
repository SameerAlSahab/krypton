package org.apwlabs.krypton

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import org.apwlabs.krypton.ui.splash.SplashScreen
import org.apwlabs.krypton.ui.theme.KryptonTheme

class MainActivity : FragmentActivity() {
    private val vm: VaultViewModel by viewModels()

    override fun onCreate(state: Bundle?) {
        installSplashScreen()
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        window.decorView.filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= 26) window.decorView.importantForAutofill =
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        takeImport(intent)
        setContent {
            var splash by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(splash) {
                val dark = SystemBarStyle.dark(Color.TRANSPARENT)
                if (splash) enableEdgeToEdge(dark, dark) else enableEdgeToEdge()
            }
            val dark = when (vm.settings[Pref.Theme]) {
                1 -> false; 2 -> true; else -> isSystemInDarkTheme()
            }
            KryptonTheme(dark, vm.settings.flag(Pref.Dynamic)) {
                Crossfade(splash, animationSpec = tween(600), label = "launch") {
                    if (it) SplashScreen { splash = false } else VaultScreen(vm, ::biometric)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeImport(intent)
    }

    /** A .krypto file opened from a file manager or cloud app waits for unlock, then asks for its passphrase. */
    private fun takeImport(intent: android.content.Intent?) {
        if (intent?.action == android.content.Intent.ACTION_VIEW) intent.data?.let { vm.pendingImport = it }
    }

    override fun onStart() {
        super.onStart(); vm.foreground = true
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            vm.foreground = false; vm.lock()
        }
        super.onStop()
    }

    private fun biometric(enroll: Boolean) = vaultBiometric(vm, enroll)
}
