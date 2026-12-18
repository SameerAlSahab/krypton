package org.apwlabs.krypton

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MIN_PASSPHRASE = 8

/** Hosts the .krypto export/import dialogs and file pickers. Mounted only while the vault is unlocked. */
@Composable
fun BackupHost(vm: VaultViewModel) {
    var exportPass by remember { mutableStateOf<ByteArray?>(null) }
    val create = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pass = exportPass
        exportPass = null
        if (pass != null) if (uri != null) vm.exportKrypto(uri, pass) else pass.fill(0)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pendingImport = uri
    }
    LaunchedEffect(vm.backupAction) {
        if (vm.backupAction == VaultViewModel.BackupAction.ImportPick) {
            vm.backupAction = null
            pick.launch(arrayOf("*/*"))
        }
    }
    if (vm.backupAction == VaultViewModel.BackupAction.Export) PassphraseDialog(
        title = "Export vault",
        body = "Choose a passphrase for the .krypto file. You need it to import the file, and it can't be recovered.",
        confirm = true,
        onDismiss = { vm.backupAction = null }) { pass ->
        vm.backupAction = null
        exportPass = pass
        create.launch("krypton-${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}.krypto")
    }
    vm.pendingImport?.let { uri ->
        PassphraseDialog(
            title = "Import .krypto file",
            body = "Enter the passphrase that was used when the file was exported.",
            confirm = false,
            onDismiss = { vm.pendingImport = null }) { pass ->
            vm.pendingImport = null
            vm.importKrypto(uri, pass)
        }
    }
    vm.backupNotice?.let {
        AlertDialog(
            onDismissRequest = { vm.backupNotice = null },
            confirmButton = { TextButton({ vm.backupNotice = null }) { Text("OK") } },
            text = { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
        )
    }
}

@Composable
private fun PassphraseDialog(
    title: String,
    body: String,
    confirm: Boolean,
    onDismiss: () -> Unit,
    onDone: (ByteArray) -> Unit
) {
    val pass = rememberTextFieldState()
    val again = rememberTextFieldState()
    val matches = !confirm || pass.text.toString() == again.text.toString()
    val ok = pass.text.length >= (if (confirm) MIN_PASSPHRASE else 1) && matches
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        text = {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                Text(body)
                OutlinedSecureTextField(pass, Modifier.fillMaxWidth(), label = { Text("Passphrase") })
                if (confirm) OutlinedSecureTextField(
                    again,
                    Modifier.fillMaxWidth(),
                    label = { Text("Repeat passphrase") },
                    isError = !matches,
                    supportingText = {
                        Text(
                            if (!matches) "Passphrases don't match"
                            else "At least $MIN_PASSPHRASE characters"
                        )
                    })
            }
        },
        confirmButton = { TextButton({ onDone(pass.utf8()) }, enabled = ok) { Text("Continue") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
