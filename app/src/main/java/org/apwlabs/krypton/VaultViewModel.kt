package org.apwlabs.krypton

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apwlabs.krypton.crypto.ItemCrypto
import org.apwlabs.krypton.crypto.KryptoFile
import org.apwlabs.krypton.crypto.UrlGuard
import org.apwlabs.krypton.crypto.VaultKeys
import org.apwlabs.krypton.data.Credentials
import org.apwlabs.krypton.data.DocSecret
import org.apwlabs.krypton.data.Portable
import org.apwlabs.krypton.data.Item
import org.apwlabs.krypton.data.Kind
import org.apwlabs.krypton.data.LinkSecret
import org.apwlabs.krypton.data.VaultIndex
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import kotlin.time.Duration.Companion.milliseconds

enum class Screen {
    Unlocked, Locked, Setup
}

fun interface AuditHook {
    fun record(event: String): Unit
}

sealed interface Page {
    data object Home : Page
    data object Settings : Page
    data object About : Page

    data class Link(val item: Item) : Page
    data class Password(val item: Item) : Page
    data class Document(val item: Item) : Page
}

class VaultViewModel(
    app: Application
) : AndroidViewModel(application = app) {
    private val keys = VaultKeys(app)
    private val prefs = app.getSharedPreferences("throttle", 0)
    private var vmk: ByteArray? = null
    private var clipJob: Job? = null

    var foreground = true
    var audit = AuditHook {}
    var screen by mutableStateOf(if (keys.exists()) Screen.Locked else Screen.Setup); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var biometricOn by mutableStateOf(android.os.Build.VERSION.SDK_INT >= 30 && keys.biometricEnabled()); private set
    val settings = AppSettings(app)
    var page by mutableStateOf<Page>(Page.Home)
    val biometricSupported = android.os.Build.VERSION.SDK_INT >= 30

    var index by mutableStateOf<VaultIndex?>(null); private set

    enum class BackupAction { Export, ImportPick }

    var backupAction by mutableStateOf<BackupAction?>(null)
    var pendingImport by mutableStateOf<Uri?>(null)
    var backupNotice by mutableStateOf<String?>(null)
    private var idle: Job? = null

    var authAction by mutableStateOf<(() -> Unit)?>(null); private set
    var authFallback by mutableStateOf(false)
    var authError by mutableStateOf<String?>(null); private set
    var verifying by mutableStateOf(false); private set
    private var authedAt = 0L
    private var authFails = 0

    private fun recentlyAuthed(): Boolean {
        val window = settings[Pref.ReauthSeconds]
        return authedAt != 0L && window > 0 && SystemClock.elapsedRealtime() - authedAt < window * 1000L
    }

    fun requireAuth(action: () -> Unit) {
        touch()
        if (recentlyAuthed()) {
            action()
            return
        }
        authError = null
        authFallback = false
        authAction = action
    }

    fun cancelAuth() {
        authAction = null; authFallback = false
        authError = null
    }

    private fun authSucceeded() {
        authedAt = SystemClock.elapsedRealtime()
        authFails = 0
        val action = authAction
        cancelAuth()
        action?.invoke()
    }

    fun reauthCipher(): Cipher? = try {
        keys.unlockCipher()
    } catch (e: Exception) {
        keys.disableBiometric(); biometricOn = false
        null
    }

    fun onReauthBiometric(cipher: Cipher) {
        try {
            val candidate = keys.finishUnlock(cipher)
            val same = vmk?.let { MessageDigest.isEqual(candidate, it) } == true
            candidate.fill(0)
            if (same) authSucceeded() else cancelAuth()
        } catch (e: Exception) {
            cancelAuth()
        }
    }

    fun verifyPassword(pw: ByteArray) {
        if (verifying) {
            pw.fill(0)
            return
        }
        verifying = true
        authError = null
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.Default) {
                    val candidate = keys.unlock(pw)
                    try {
                        vmk?.let { MessageDigest.isEqual(candidate, it) } == true
                    } finally {
                        candidate.fill(0)
                    }
                }
            } catch (e: Exception) {
                false
            } finally {
                pw.fill(0)
            }
            verifying = false
            if (ok) authSucceeded()
            else if (++authFails >= 5) lock()
            else authError = "Wrong master password"
        }
    }

    fun touch() {
        idle?.cancel()
        if (vmk != null) idle = viewModelScope.launch {
            delay((settings[Pref.AutoLock] * 1000L).milliseconds)
            lock()
        }
    }

    fun create(pw: ByteArray): Unit = derive(pw) {
        keys.create(pw)
    }

    fun unlock(pw: ByteArray) {
        val wait = waitMillis()
        if (busy || wait > 0) {
            pw.fill(0)
            if (wait > 0) message = "Try again in ${wait / 1000 + 1} s"
            return
        }
        prefs.edit(commit = true) {
            putInt("fails", prefs.getInt("fails", 0) + 1)
            putLong("since", SystemClock.elapsedRealtime())
        }
        derive(pw) { keys.unlock(pw) }
    }

    fun waitMillis(): Long {
        val extra = prefs.getInt("fails", 0) - 5

        if (extra < 0) return 0
        val now = SystemClock.elapsedRealtime()
        var since = prefs.getLong("since", now)

        if (now < since) {
            since = now
            prefs.edit { putLong("since", now) }
        }

        return ((30_000L shl extra.coerceAtMost(7)) - (now - since)).coerceAtLeast(0)
    }

    fun derive(pw: ByteArray, work: () -> ByteArray): Unit {
        if (busy) {
            pw.fill(0)
            return
        }

        busy = true
        message = null
        viewModelScope.launch {
            try {
                open(withContext(Dispatchers.Default + NonCancellable) { work() })
            } catch (e: AEADBadTagException) {
                audit.record("unlock_failed")
                message = "Wrong master password"
            } catch (e: VaultKeys.Damaged) {
                message = "Vault data is damaged or was moved from another device"
            } catch (e: Exception) {
                message = "Couldn't open the vault"
            } finally {
                pw.fill(0)
                busy = false
            }
        }
    }

    private fun open(key: ByteArray): Unit {
        prefs.edit { clear() }

        if (!foreground) {
            key.fill(0)
            screen = Screen.Locked
            return
        }

        index = VaultIndex(getApplication<Application>(), key)
        vmk = key
        screen = Screen.Unlocked
        audit.record("unlocked")
        touch()
    }

    fun lock(): Unit {
        idle?.cancel()
        index?.close()
        index = null
        vmk?.fill(0)
        vmk = null
        message = null
        page = Page.Home
        backupAction = null
        backupNotice = null

        if (screen == Screen.Unlocked) {
            screen = Screen.Locked
        }
    }

    fun biometricCipher(enroll: Boolean): Cipher? = try {
        if (enroll) {
            keys.enrollCipher()
        } else {
            keys.unlockCipher()
        }
    } catch (e: Exception) {
        keys.disableBiometric(); biometricOn = false
        message = if (enroll) "Biometrics unavailable. Add a fingerprint in Settings."
        else "Biometrics changed. Use your master password."
        null
    }

    fun onBiometric(cipher: Cipher, enroll: Boolean) {
        try {
            if (enroll) {
                keys.finishEnroll(cipher, vmk ?: return)
                biometricOn = true
            } else open(keys.finishUnlock(cipher))
        } catch (e: Exception) {
            message = "Biometric check failed. Use your master password."
        }
    }

    fun turnOffBiometrics() {
        keys.disableBiometric();
        biometricOn = false;
    }

    fun savePassword(title: String, tags: String, entry: Credentials) {
        val plain = entry.pack()
        try {
            val key = vmk ?: return
            index?.addWithSecret(Kind.Password, title, tags) { id ->
                ItemCrypto.encrypt(key, Kind.Password.ordinal, id, plain)
            }
        } finally {
            plain.fill(0)
            entry.wipe()
        }
    }

    fun copySecret(text: String, seconds: Int) {
        val cm = getApplication<Application>().getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText("krypton", text)
        clip.description.extras =
            PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        cm.setPrimaryClip(clip)
        clipJob?.cancel()
        clipJob = viewModelScope.launch {
            delay((seconds * 1000L).milliseconds)
            if (cm.primaryClipDescription?.label == "krypton") {
                if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(
                    ClipData.newPlainText("", "")
                )
            }
        }
    }

    fun reveal(id: Long): Credentials? {
        val key = vmk ?: return null
        val blob = index?.secret(id) ?: return null
        val plain = ItemCrypto.decrypt(key, Kind.Password.ordinal, id, blob)
        return try {
            Credentials.unpack(plain)
        } finally {
            plain.fill(0)
        }
    }

    fun deleteItem(id: Long) {
        index?.delete(id)
        page = Page.Home
    }

    fun saveLink(title: String, tags: String, address: String, notes: String): String? {
        val checked = try {
            UrlGuard.check(address)
        } catch (e: IllegalArgumentException) {
            return e.message
        }
        val secret = LinkSecret(checked.url.toByteArray(), notes.toByteArray())
        val plain = secret.pack()
        try {
            val key = vmk ?: return "The vault is locked"
            index?.addWithSecret(Kind.Link, title, tags) { id ->
                ItemCrypto.encrypt(key, Kind.Link.ordinal, id, plain)
            }
            return null
        } finally {
            plain.fill(0)
            secret.wipe()
        }
    }

    fun revealLink(id: Long): LinkSecret? {
        val key = vmk ?: return null
        val blob = index?.secret(id) ?: return null
        val plain = ItemCrypto.decrypt(key, Kind.Link.ordinal, id, blob)
        return try {
            LinkSecret.unpack(plain)
        } finally {
            plain.fill(0)
        }
    }

    fun saveDocument(title: String, tags: String, notes: String, alt: String, image: ByteArray): String? {
        val key = vmk ?: return "The vault is locked"
        val secret = DocSecret(notes.toByteArray(), alt.toByteArray(), image)
        val plain = secret.pack()
        try {
            index?.addWithSecret(Kind.Document, title, tags) { id ->
                ItemCrypto.encrypt(key, Kind.Document.ordinal, id, plain)
            }
            return null
        } finally {
            plain.fill(0)
            secret.wipe()
        }
    }

    fun revealDocument(id: Long): DocSecret? {
        val key = vmk ?: return null
        val blob = index?.secret(id) ?: return null
        val plain = ItemCrypto.decrypt(key, Kind.Document.ordinal, id, blob)
        return try {
            DocSecret.unpack(plain)
        } finally {
            plain.fill(0)
        }
    }

    /** Writes every item into one passphrase-encrypted .krypto file at [uri]. Wipes [pass]. */
    fun exportKrypto(uri: Uri, pass: ByteArray) {
        val key = vmk
        val idx = index
        if (key == null || idx == null || busy) {
            pass.fill(0); return
        }
        busy = true
        viewModelScope.launch {
            backupNotice = try {
                withContext(Dispatchers.Default) {
                    val entries = idx.all().map { item ->
                        val plain = idx.secret(item.id)
                            ?.let { ItemCrypto.decrypt(key, item.kind.ordinal, item.id, it) }
                        Portable.Entry(item.kind, item.title, item.tags, item.created, item.updated, plain)
                    }
                    val payload = Portable.encode(entries)
                    entries.forEach { it.secret?.fill(0) }
                    val file = try {
                        KryptoFile.seal(pass, payload)
                    } finally {
                        payload.fill(0)
                    }
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!
                        .use { it.write(file) }
                    "Exported ${entries.size} item(s). Keep the passphrase safe: it can't be recovered."
                }
            } catch (e: Exception) {
                "Export failed"
            } finally {
                pass.fill(0)
                busy = false
            }
        }
    }

    /** Adds the items of a .krypto file to the open vault, skipping ones already there. Wipes [pass]. */
    fun importKrypto(uri: Uri, pass: ByteArray) {
        val key = vmk
        val idx = index
        if (key == null || idx == null || busy) {
            pass.fill(0); return
        }
        busy = true
        viewModelScope.launch {
            backupNotice = try {
                withContext(Dispatchers.Default) {
                    val payload = KryptoFile.open(pass, readLimited(uri))
                    try {
                        var added = 0
                        var skipped = 0
                        for (e in Portable.decode(payload)) {
                            if (idx.has(e.kind, e.title, e.created)) {
                                skipped++; continue
                            }
                            val secret = e.secret
                            if (secret == null) idx.add(e.kind, e.title, e.tags, e.created, e.updated)
                            else idx.addWithSecret(e.kind, e.title, e.tags, e.created, e.updated) { id ->
                                ItemCrypto.encrypt(key, e.kind.ordinal, id, secret)
                            }
                            secret?.fill(0)
                            added++
                        }
                        "Imported $added item(s)" + if (skipped > 0) ", skipped $skipped already in your vault" else ""
                    } finally {
                        payload.fill(0)
                    }
                }
            } catch (e: AEADBadTagException) {
                "Wrong passphrase, or the file was modified"
            } catch (e: IllegalArgumentException) {
                e.message ?: "Not a Krypton file"
            } catch (e: Exception) {
                "Couldn't import this file"
            } finally {
                pass.fill(0)
                busy = false
            }
        }
    }

    private fun readLimited(uri: Uri): ByteArray {
        getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= KryptoFile.MAX_BYTES) { "File is too large" }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    override fun onCleared() = lock()
}