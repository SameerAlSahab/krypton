@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package org.apwlabs.krypton

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.apwlabs.krypton.crypto.PasswordGenerator
import org.apwlabs.krypton.data.Credentials
import org.apwlabs.krypton.data.Kind
import org.apwlabs.krypton.ui.theme.colors

private val Kind.icon
    get() = when (this) {
        Kind.Link -> R.drawable.ic_link
        Kind.Password -> R.drawable.ic_key
        Kind.Card -> R.drawable.ic_card
        Kind.Document -> R.drawable.ic_document
    }
private val tileOrder = listOf(Kind.Password, Kind.Card, Kind.Link, Kind.Document)
private val privateKeyboard =
    KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)

@Composable
fun Dashboard(vm: VaultViewModel, biometric: (Boolean) -> Unit) {
    val index = vm.index ?: return
    val colors = MaterialTheme.colorScheme
    val search = rememberTextFieldState()
    var filter by remember { mutableStateOf<Kind?>(null) }
    var adding by remember { mutableStateOf(false) }
//    var selected by remember { mutableStateOf<Item?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val query = search.text.toString().trim()
    val counts = remember(version) { index.counts() }
    val results = remember(query, filter, version) { index.search(query, filter) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    LaunchedEffect(query) { vm.touch() }

    Scaffold(modifier = Modifier.nestedScroll(scroll.nestedScrollConnection), topBar = {
        LargeTopAppBar(
            title = { Text("Krypton") }, actions = {
            IconButton(onClick = {
                vm.page = Page.Settings
            }) {
                Icon(painterResource(R.drawable.ic_settings), "Settings")
            }
            IconButton(onClick = vm::lock) {
                Icon(
                    painterResource(R.drawable.ic_lock_outline),
                    "Lock vault",
                    Modifier.size(20.dp, 24.dp)
                )
            }
        }, expandedHeight = 128.dp, colors = TopAppBarDefaults.topAppBarColors(
            containerColor = colors.surface, scrolledContainerColor = colors.surface
        ), scrollBehavior = scroll
        )
    }, floatingActionButton = {
        ExtendedFloatingActionButton(
            text = { Text("Add item") },
            icon = { Icon(painterResource(R.drawable.ic_add), "Add item") },
            expanded = scroll.state.collapsedFraction < 0.5f,
            onClick = { adding = true })
    }) { inner ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)
        ) {
            item {
                TextField(
                    search,
                    Modifier.fillMaxWidth(),
                    placeholder = { Text("Search your vault") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                    keyboardOptions = privateKeyboard,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }
            if (query.isEmpty()) item {
                Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                    tileOrder.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { kind ->
                                Tile(kind, counts[kind] ?: 0, filter == kind, Modifier.weight(1f)) {
                                    filter = if (filter == kind) null else kind
                                }
                            }
                        }
                    }
                }
            }
            item {
                Header(if (query.isNotEmpty()) "Results" else filter?.label ?: "Recent")
                if (results.isEmpty()) Text(
                    if (query.isEmpty()) "Nothing saved yet" else "No matches",
                    Modifier.padding(16.dp),
                    colors.onSurfaceVariant
                )
                else Group {
                    results.forEach { item ->
                        key(item.id) {
                            val (container, content) = item.kind.colors()
                            Entry(
                                item.title, item.tags.ifEmpty { item.kind.label }, leading = {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .background(container, CircleShape),
                                    Alignment.Center
                                ) {
                                    Icon(
                                        painterResource(item.kind.icon),
                                        null,
                                        Modifier.size(20.dp),
                                        content
                                    )
                                }
                            }, onClick = when (item.kind) {
                                Kind.Password -> ({ vm.page = Page.Password(item) })
                                Kind.Link -> ({ vm.page = Page.Link(item) })
                                Kind.Document -> ({ vm.page = Page.Document(item) })
                                else -> null
                            }
                            )
                        }
                    }
                }
            }
            if (query.isEmpty()) item {
                Header("Security")
                Group {
                    if (vm.biometricSupported) Entry(
                        "Biometric unlock", "Use your fingerprint or face", trailing = {
                            Switch(
                                vm.biometricOn,
                                { if (it) biometric(true) else vm.turnOffBiometrics() })
                        })
                    Entry("Auto-lock", "When you leave, or after 2 minutes idle")
                    Entry("Screen capture", "Blocked")
                }
            }
        }
    }

    if (adding) AddSheet(vm, onDismiss = { adding = false }) { version++; adding = false }
//    selected?.let { PasswordSheet(vm, it) { selected = null } }
}

@Composable
private fun Tile(
    kind: Kind, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit
) {
    val (container, content) = kind.colors()
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            stateDescription = if (selected) "Filter on" else "Filter off"
        },
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
        border = if (selected) BorderStroke(2.dp, content) else null
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(painterResource(kind.icon), null)
            Spacer(Modifier.height(24.dp))
            Text(kind.label, style = MaterialTheme.typography.titleMedium)
            Text(
                if (count == 1) "1 item" else "$count items",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun AddSheet(vm: VaultViewModel, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var kind by remember { mutableStateOf(Kind.Password) }
    val title = rememberTextFieldState()
    val tags = rememberTextFieldState()
    val user = remember { TextFieldState() }
    val password = remember { TextFieldState() }
    var generating by remember { mutableStateOf(false) }
    val website = remember { TextFieldState() }
    val notes = remember { TextFieldState() }
    val address = remember { TextFieldState() }
    var addressError by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val alt = remember { TextFieldState() }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var photoError by remember { mutableStateOf<String?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            photo = ImageUtil.toJpeg(context, uri)
            photoError = if (photo == null) "Couldn't read that picture" else null
        }
    }

    LaunchedEffect(
        title.text.toString(), tags.text.toString(), user.text.length, password.text.length
    ) { vm.touch() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        NoAutofill()
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)
        ) {
            Text("Add item", style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tileOrder.forEach { FilterChip(kind == it, { kind = it }, { Text(it.label) }) }
            }
            OutlinedTextField(
                title,
                Modifier.fillMaxWidth(),
                label = { Text("Title") },
                keyboardOptions = privateKeyboard,
                lineLimits = TextFieldLineLimits.SingleLine
            )
            OutlinedTextField(
                tags,
                Modifier.fillMaxWidth(),
                label = { Text("Tags") },
                supportingText = { Text("Don't put passwords or card numbers here") },
                keyboardOptions = privateKeyboard,
                lineLimits = TextFieldLineLimits.SingleLine
            )
            if (kind == Kind.Password) {
                OutlinedTextField(
                    user,
                    Modifier.fillMaxWidth(),
                    label = { Text("Username") },
                    keyboardOptions = privateKeyboard,
                    lineLimits = TextFieldLineLimits.SingleLine
                )
                OutlinedSecureTextField(
                    password,
                    Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    textObfuscationMode = TextObfuscationMode.Hidden
                )
                OutlinedTextField(
                    website,
                    Modifier.fillMaxWidth(),
                    label = { Text("Website") },
                    keyboardOptions = privateKeyboard,
                    lineLimits = TextFieldLineLimits.SingleLine
                )
                OutlinedTextField(
                    notes,
                    Modifier.fillMaxWidth(),
                    label = { Text("Notes") },
                    keyboardOptions = privateKeyboard
                )
                TextButton(onClick = {
                    val chars = PasswordGenerator.generate(20)
                    password.setTextAndPlaceCursorAtEnd(String(chars))
                    chars.fill(' ')
                }) { Text("Generate strong password") }
            }
            if (kind == Kind.Link) {
                OutlinedTextField(
                    state = address,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Web address") },
                    isError = addressError != null,
                    supportingText = addressError?.let { { Text(it) } },
                    keyboardOptions = privateKeyboard,
                    lineLimits = TextFieldLineLimits.SingleLine
                )
                OutlinedTextField(
                    state = notes,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Notes") },
                    keyboardOptions = privateKeyboard
                )
            }
            if (kind == Kind.Document) {
                TextButton(onClick = {
                    picker.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                }) { Text(if (photo == null) "Choose a picture" else "Replace picture") }
                photo?.let {
                    Text(
                        "Picture added (${it.size / 1024} KB). Stored encrypted; location data removed.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                photoError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(
                    alt,
                    Modifier.fillMaxWidth(),
                    label = { Text("Picture description") },
                    supportingText = { Text("Read aloud by screen readers like TalkBack") },
                    keyboardOptions = privateKeyboard
                )
                OutlinedTextField(
                    notes,
                    Modifier.fillMaxWidth(),
                    label = { Text("Notes") },
                    keyboardOptions = privateKeyboard
                )
            }
            Button(
                onClick = onClick@{
                    val name = title.text.toString().trim()
                    val labels = tags.text.toString().trim()
                    when (kind) {
                        Kind.Password -> vm.savePassword(
                            name,
                            labels,
                            Credentials(user.utf8(), password.utf8(), website.utf8(), notes.utf8())
                        )

                        Kind.Link -> {
                            val problem = vm.saveLink(
                                name, labels, address.text.toString(), notes.text.toString()
                            )
                            if (problem != null) {
                                addressError = problem; return@onClick
                            }
                        }

                        Kind.Document -> {
                            val problem = vm.saveDocument(
                                name, labels, notes.text.toString(), alt.text.toString(),
                                photo ?: ByteArray(0)
                            )
                            if (problem != null) {
                                photoError = problem; return@onClick
                            }
                        }

                        else -> vm.index?.add(kind, name, labels)
                    }
                    onSaved()
                },
                modifier = Modifier.align(Alignment.End),
                enabled = title.text.isNotBlank() && (kind != Kind.Password || password.text.isNotEmpty()) && (kind != Kind.Link || address.text.isNotEmpty()) && (kind != Kind.Document || photo != null || notes.text.isNotBlank())
            ) { Text("Save") }
            if (generating) GeneratorDialog(vm.settings, { generating = false }) { chars ->
                password.setTextAndPlaceCursorAtEnd(String(chars)); chars.fill(' '); generating =
                false
            }
        }
    }
}

@Composable
internal fun Header(text: String) = Text(
    text,
    Modifier.padding(start = 16.dp, top = 24.dp, bottom = 12.dp),
    MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmall
)

@Composable
internal fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.clip(RoundedCornerShape(24.dp)), Arrangement.spacedBy(2.dp), content = content)

@Composable
internal fun Entry(
    title: String,
    summary: String,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) = Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(4.dp)) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing?.invoke()
    }
}