package org.apwlabs.krypton.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import org.apwlabs.krypton.Entry
import org.apwlabs.krypton.Group
import org.apwlabs.krypton.Header
import org.apwlabs.krypton.Pref
import org.apwlabs.krypton.R
import org.apwlabs.krypton.Screen
import org.apwlabs.krypton.VaultScreen
import org.apwlabs.krypton.VaultViewModel
import org.apwlabs.krypton.data.Item
import org.apwlabs.krypton.data.Kind
import org.apwlabs.krypton.ui.theme.KryptonTheme
import org.apwlabs.krypton.vaultBiometric

/** Opened by the system when the user taps "Unlock Krypton". Unlocks the vault, lets the user pick a login. */
@RequiresApi(26)
class AutofillAuthActivity : FragmentActivity() {
    private val vm: VaultViewModel by viewModels()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        window.decorView.filterTouchesWhenObscured = true
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (vm.screen == Screen.Setup) return cancel()

        val userId = IntentCompat.getParcelableExtra(intent, EXTRA_USER, AutofillId::class.java)
        val passwordId = IntentCompat.getParcelableExtra(intent, EXTRA_PASSWORD, AutofillId::class.java)
            ?: return cancel()
        val domain = intent.getStringExtra(EXTRA_DOMAIN).orEmpty()
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()

        setContent {
            val dark = when (vm.settings[Pref.Theme]) {
                1 -> false; 2 -> true; else -> isSystemInDarkTheme()
            }
            KryptonTheme(dark, vm.settings.flag(Pref.Dynamic)) {
                VaultScreen(vm, { enroll -> vaultBiometric(vm, enroll) }) {
                    Picker(vm, domain, pkg, onCancel = ::cancel) { item -> fill(item, userId, passwordId) }
                }
            }
        }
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

    private fun cancel() {
        setResult(Activity.RESULT_CANCELED); finish()
    }

    @Suppress("DEPRECATION")
    private fun fill(item: Item, userId: AutofillId?, passwordId: AutofillId) {
        val creds = (try {
            vm.reveal(item.id)
        } catch (e: Exception) {
            null
        }) ?: return cancel()
        val label = RemoteViews(packageName, R.layout.autofill_item)
            .apply { setTextViewText(R.id.autofill_text, item.title) }
        val dataset = Dataset.Builder(label)
        if (userId != null) dataset.setValue(userId, AutofillValue.forText(creds.user.decodeToString()))
        dataset.setValue(passwordId, AutofillValue.forText(creds.password.decodeToString()))
        creds.wipe()
        val response = FillResponse.Builder().addDataset(dataset.build()).build()
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response))
        vm.lock()
        finish()
    }

    companion object {
        const val EXTRA_USER = "krypton.autofill.user"
        const val EXTRA_PASSWORD = "krypton.autofill.password"
        const val EXTRA_DOMAIN = "krypton.autofill.domain"
        const val EXTRA_PACKAGE = "krypton.autofill.package"
    }
}

@Composable
private fun Picker(
    vm: VaultViewModel, domain: String, pkg: String, onCancel: () -> Unit, onPick: (Item) -> Unit
) {
    // Matching only orders the list. Nothing is filled until the user taps a login.
    val (suggested, others) = remember {
        val rows = vm.index?.search("", Kind.Password).orEmpty().map { item ->
            item to try {
                vm.reveal(item.id)?.let { c -> c.website.decodeToString().also { c.wipe() } }.orEmpty()
            } catch (e: Exception) {
                ""
            }
        }
        rows.partition { (item, site) -> matches(site, item.tags, domain, pkg) }
    }
    val target = domain.ifEmpty { pkg }
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "Fill with Krypton",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall
        )
        if (target.isNotEmpty()) Text(
            "For $target", color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (suggested.isNotEmpty()) {
            Header("Suggested")
            Group { suggested.forEach { (item, _) -> Entry(item.title, item.tags.ifEmpty { "Login" }, onClick = { onPick(item) }) } }
        } else Text(
            "No saved login matches this ${if (domain.isNotEmpty()) "site" else "app"}. Only pick one you trust it with.",
            Modifier.padding(vertical = 16.dp)
        )
        if (others.isNotEmpty()) {
            Header("Other logins")
            Group { others.forEach { (item, _) -> Entry(item.title, item.tags.ifEmpty { "Login" }, onClick = { onPick(item) }) } }
        }
        TextButton(onCancel, Modifier.padding(top = 8.dp)) { Text("Cancel") }
    }
}

private fun host(site: String): String = site.trim().lowercase()
    .substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.")

private fun matches(site: String, tags: String, domain: String, pkg: String): Boolean {
    val h = host(site)
    if (domain.isNotEmpty()) {
        val d = host(domain)
        return h.isNotEmpty() && (h == d || d.endsWith(".$h") || h.endsWith(".$d"))
    }
    if (pkg.isEmpty()) return false
    // Native apps: "com.twitter.android" is suggested for twitter.com. Heuristic, so it only reorders.
    val label = h.split('.').dropLast(1).lastOrNull().orEmpty()
    return tags.contains(pkg, ignoreCase = true) || (label.length > 2 && pkg.split('.').contains(label))
}
