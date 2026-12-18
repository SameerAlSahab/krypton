@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.apwlabs.krypton

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.nio.CharBuffer

internal fun TextFieldState.utf8(): ByteArray {
    val buf = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text))
    return ByteArray(buf.remaining()).also { buf.get(it); if (buf.hasArray()) buf.array().fill(0) }
}

@Composable
fun VaultScreen(
    vm: VaultViewModel,
    biometric: (Boolean) -> Unit,
    unlocked: @Composable () -> Unit = { Pages(vm, biometric) }
) {
    Surface(Modifier.fillMaxSize()) {
        AnimatedContent(vm.screen, label = "screen", transitionSpec = {
            (fadeIn() + slideInHorizontally { it / 6 }) togetherWith fadeOut()
        }) { screen ->
            when (screen) {
                Screen.Setup -> Setup(vm)
                Screen.Locked -> Unlock(vm, biometric)
                Screen.Unlocked -> unlocked()
            }
        }
    }
}

@Composable
private fun Page(
    title: String,
    body: String,
    bottomBar: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) = Box(
    Modifier
        .fillMaxSize()
        .safeDrawingPadding(), Alignment.TopCenter
) {
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(32.dp))
            Icon(
                painterResource(R.drawable.ic_lock_outline),
                null,
                Modifier
                    .padding(start = 4.dp)
                    .size(28.dp, 34.dp),
                MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(32.dp))
            Text(title, style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(16.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            content()
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = bottomBar
        )
    }
}

@Composable
private fun PasswordField(
    state: TextFieldState,
    label: String,
    hint: String? = null,
    error: String? = null,
    onDone: () -> Unit
) = OutlinedSecureTextField(
    state,
    Modifier.fillMaxWidth(),
    label = { Text(label) },
    isError = error != null,
    supportingText = (error ?: hint)?.let {
        { Text(it, Modifier.semantics { if (error != null) liveRegion = LiveRegionMode.Assertive }) }
    },
    textObfuscationMode = TextObfuscationMode.Hidden,
    shape = RoundedCornerShape(8.dp),
    onKeyboardAction = { onDone() })

@Composable
private fun Pill(text: String, busy: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick,
    shapes = ButtonDefaults.shapes(),
    modifier = Modifier.heightIn(min = 48.dp),
    enabled = !busy,
    contentPadding = PaddingValues(horizontal = 28.dp)
) {
    if (busy) LoadingIndicator(Modifier.size(32.dp)) else Text(
        text, style = MaterialTheme.typography.titleMedium
    )
}

@Composable
private fun Setup(vm: VaultViewModel) {
    val first = remember { TextFieldState() }
    val second = remember { TextFieldState() }
    var tooShort by remember { mutableStateOf(false) }
    val length = first.text.length
    val submit = submit@{
        if (vm.busy) return@submit
        tooShort = first.text.length < 14
        if (tooShort) return@submit
        val a = first.utf8();
        val b = second.utf8()
        val same = a.contentEquals(b); b.fill(0)
        if (same) {
            first.clearText(); second.clearText(); vm.create(a)
        } else {
            a.fill(0); vm.message = "The passwords don't match"
        }
    }
    LaunchedEffect(length) { if (length >= 14) tooShort = false }
    LaunchedEffect(second.text.length) { if (second.text.isNotEmpty()) vm.message = null }

    Page(
        "Create your vault",
        "Choose a master password. It can’t be recovered if you forget it.",
        bottomBar = {
            Spacer(Modifier.weight(1f))
            Pill("Create vault", vm.busy, submit)
        }) {
        PasswordField(
            first,
            "Master password",
            hint = "${length.coerceAtMost(14)} of 14 characters",
            error = if (tooShort) "Use at least 14 characters" else null,
            onDone = submit
        )
        Spacer(Modifier.height(16.dp))
        PasswordField(second, "Confirm password", error = vm.message, onDone = submit)
    }
}

@Composable
private fun Unlock(vm: VaultViewModel, biometric: (Boolean) -> Unit) {
    val pw = remember { TextFieldState() }
    val submit = {
        if (!vm.busy && pw.text.isNotEmpty()) {
            val b = pw.utf8(); pw.clearText(); vm.unlock(b)
        }
    }
    LaunchedEffect(pw.text.length) { if (pw.text.isNotEmpty()) vm.message = null }

    Page("Unlock Krypton", "Enter your master password to continue", bottomBar = {
        if (vm.biometricOn) TextButton(
            onClick = { biometric(false) }, shapes = ButtonDefaults.shapes(), enabled = !vm.busy
        ) {
            Text("Use biometrics", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.weight(1f))
        Pill("Unlock", vm.busy, submit)
    }) {
        PasswordField(pw, "Master password", error = vm.message, onDone = submit)
    }
}

/** Grouped row, used by the dashboard. */
@Composable
internal fun Setting(
    title: String,
    summary: String,
    first: Boolean = false,
    last: Boolean = false,
    trailing: @Composable () -> Unit = {}
) {
    val top = if (first) 24.dp else 4.dp
    val bottom = if (last) 24.dp else 4.dp
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(
            topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom
        )
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(20.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            trailing()
        }
    }
}

//@Composable
//private fun Home(vm: VaultViewModel, biometric: (Boolean) -> Unit) {
//    Page(
//        "Vault open",
//        "Your vault locks as soon as you leave the app.",
//        bottomBar = {},
////        actions = { Primary("Lock vault", true) { vm.lock() } }
//    ) {
//        Text(
//            "Security",
//            style = MaterialTheme.typography.titleSmall,
//            color = MaterialTheme.colorScheme.primary
//        )
//        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
//            if (vm.biometricSupported) Setting(
//                "Biometric unlock", "Use your fingerprint or face", first = true
//            ) {
//                Switch(vm.biometricOn, { if (it) biometric(true) else vm.turnOffBiometrics() })
//            }
//            Setting(
//                "Screen capture",
//                "Screenshots and recent previews are blocked",
//                first = !vm.biometricSupported
//            )
//            Setting("Master password", "Protected with Argon2id", last = true)
//        }
//        vm.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
//    }
//}

@Composable
private fun Primary(text: String, enabled: Boolean, busy: Boolean = false, onClick: () -> Unit) =
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        enabled = enabled && !busy
    ) {
        if (busy) LoadingIndicator(Modifier.size(32.dp)) else Text(
            text, style = MaterialTheme.typography.titleMedium
        )
    }