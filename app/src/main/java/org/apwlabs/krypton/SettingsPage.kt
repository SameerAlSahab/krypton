@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.apwlabs.krypton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun SettingsPage(vm: VaultViewModel, biometric: (Boolean) -> Unit) {
    val s = vm.settings
    val context = androidx.compose.ui.platform.LocalContext.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection), topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                expandedHeight = 128.dp,
                scrollBehavior = scroll,
                navigationIcon = {
                    IconButton(onClick = { vm.page = Page.Home }) {
                        Icon(
                            painterResource(id = R.drawable.ic_back), contentDescription = "Back"
                        )
                    }
                })
        }) { inner ->
        Column(
            modifier = Modifier
                .padding(paddingValues = inner)
                .verticalScroll(state = rememberScrollState())
                .padding(16.dp, 0.dp, 16.dp, 32.dp)
        ) {
            Header(text = "Security")
            Group {
                if (vm.biometricSupported) Entry(
                    title = "Biometric unlock",
                    summary = "Use your fingerprint or face",
                    onClick = { if (vm.biometricOn) vm.turnOffBiometrics() else biometric(true) },
                    trailing = { Switch(vm.biometricOn, null) })
                Choice(
                    title = "Auto-lock after", pref = Pref.AutoLock, s = s, options = listOf(
                        30 to "30 seconds",
                        60 to "1 minute",
                        120 to "2 minutes",
                        300 to "5 minutes",
                        600 to "10 minutes"
                    )
                )
                Choice(
                    title = "Hide password after",
                    pref = Pref.RevealSeconds,
                    s = s,
                    options = listOf(
                        10 to "10 seconds", 20 to "20 seconds", 30 to "30 seconds", 60 to "1 minute"
                    )
                )
                Choice(
                    title = "Ask to confirm again",
                    pref = Pref.ReauthSeconds,
                    s = s,
                    options = listOf(
                        0 to "Every time", 60 to "After 1 minute", 300 to "After 5 minutes"
                    )
                )
                Toggle(
                    title = "Confirm before showing links",
                    pref = Pref.LinkAuth,
                    s = s,
                    summary = "Ask for fingerprint or password to view or open a saved link"
                )
                Choice(
                    title = "Open links in",
                    pref = Pref.LinkOpenMode,
                    s = s,
                    options = listOf(
                        0 to "Private tab (recommended)",
                        1 to "Browser"
                    )
                )
                Choice(
                    title = "Clear clipboard after",
                    pref = Pref.ClipboardSeconds,
                    s = s,
                    options = listOf(10, 30, 60, 120).map { it to "$it seconds" })
                Entry(title = "Screen capture", summary = "Always blocked")
            }
            Header(text = "Password generator")
            Group {
                Choice(
                    title = "Default length",
                    pref = Pref.GenLength,
                    s = s,
                    options = listOf(12, 16, 20, 24, 32, 48).map { it to "$it characters" })
                Toggle(title = "Include symbols", Pref.GenSymbols, s)
                Toggle(title = "Avoid look-alike characters", Pref.GenLookalike, s)
            }
            Header(text = "Appearance")
            Group {
                Choice(
                    title = "Theme",
                    pref = Pref.Theme,
                    s = s,
                    options = listOf(0 to "System default", 1 to "Light", 2 to "Dark")
                )
                Toggle(title = "Wallpaper colors", Pref.Dynamic, s, summary = "Android 12 or later")
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                Header(text = "Autofill")
                Group {
                    Entry(
                        title = "Autofill in other apps",
                        summary = "Choose Krypton as your autofill service",
                        onClick = {
                            try {
                                context.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                        .setData(android.net.Uri.parse("package:${context.packageName}"))
                                )
                            } catch (e: android.content.ActivityNotFoundException) {
                                vm.backupNotice = "Open Android Settings > Passwords & accounts > Autofill service."
                            }
                        })
                }
            }
            Header(text = "Backup")
            Group {
                Entry(
                    title = "Export vault",
                    summary = "Save an encrypted .krypto file you can keep in your cloud",
                    onClick = { vm.requireAuth { vm.backupAction = VaultViewModel.BackupAction.Export } })
                Entry(
                    title = "Import .krypto file",
                    summary = "Add items from a file exported by Krypton",
                    onClick = { vm.backupAction = VaultViewModel.BackupAction.ImportPick })
            }
            Header(text = "About")
            Group {
                Entry(
                    title = "About Krypton",
                    summary = "Version, privacy and contributors",
                    onClick = { vm.page = Page.About })
            }
        }
    }
}

@Composable
private fun Toggle(title: String, pref: Pref, s: AppSettings, summary: String? = null) = Entry(
    title = title,
    summary = summary ?: if (s.flag(pref)) "On" else "Off",
    onClick = { s[pref] = if (s.flag(pref)) 0 else 1 },
    trailing = { Switch(s.flag(pref), null) })

@Composable
private fun Choice(title: String, pref: Pref, s: AppSettings, options: List<Pair<Int, String>>) {
    var open by remember { mutableStateOf(false) }
    Entry(
        title = title,
        summary = options.firstOrNull { it.first == s[pref] }?.second ?: options.first().second,
        onClick = { open = true })
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        confirmButton = {},
        dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = s[pref] == value,
                                role = Role.RadioButton,
                                onClick = { s[pref] = value; open = false })
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = s[pref] == value, onClick = null); Text(label)
                    }
                }
            }
        })
}