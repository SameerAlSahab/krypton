package org.apwlabs.krypton

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.apwlabs.krypton.data.Item
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun DocumentPage(vm: VaultViewModel, item: Item) {
    var picture by remember(item.id) { mutableStateOf<ByteArray?>(null) }
    var alt by remember(item.id) { mutableStateOf("") }
    var notes by remember(item.id) { mutableStateOf("") }
    var failed by remember(item.id) { mutableStateOf(false) }
    var shown by remember(item.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun load() {
        try {
            val d = vm.revealDocument(item.id)
            if (d == null) failed = true else {
                picture = d.image.takeIf { it.isNotEmpty() }?.copyOf()
                alt = d.alt.decodeToString(); notes = d.notes.decodeToString()
                d.wipe(); shown = true
            }
        } catch (e: Exception) {
            failed = true
        }
    }
    LaunchedEffect(item.id) { vm.requireAuth { load() } }
    LaunchedEffect(shown) {
        if (shown) {
            delay((vm.settings[Pref.RevealSeconds] * 1000L).milliseconds)
            picture?.fill(0); picture = null; alt = ""; notes = ""; shown = false
        }
    }
    val bitmap = remember(picture) {
        picture?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }

    Scaffold(topBar = {
        TopAppBar(title = {}, navigationIcon = {
            IconButton(onClick = { vm.page = Page.Home }) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
            }
        }, actions = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more), contentDescription = "More options")
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = { menu = false; confirmDelete = true })
                }
            }
        })
    }) { inner ->
        Column(
            Modifier
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(16.dp)
        ) {
            Text(
                item.title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall
            )
            when {
                failed -> Text("Couldn't open this document")
                !shown -> Text("Hidden. Open the item again to view it.")
                else -> {
                    bitmap?.let {
                        Image(
                            it,
                            // The description the owner wrote is what a screen reader announces.
                            contentDescription = alt.ifBlank { "Picture without a description" },
                            Modifier.fillMaxWidth(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    if (alt.isNotBlank()) Text(
                        "Description: $alt", color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (notes.isNotBlank()) Text(notes)
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this document?") },
        text = { Text("It will be removed from your vault. This can't be undone.") },
        confirmButton = { TextButton({ vm.deleteItem(item.id) }) { Text("Delete") } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } })
}
