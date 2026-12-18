package org.apwlabs.krypton.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import org.apwlabs.krypton.R

/**
 * Finds the login fields on screen and answers with an "Unlock Krypton" prompt only.
 * No secret is read or sent here; the vault is opened and a login chosen in [AutofillAuthActivity].
 */
@RequiresApi(26)
class KryptonAutofillService : AutofillService() {

    private class Found {
        var user: AutofillId? = null
        var password: AutofillId? = null
        var previousText: AutofillId? = null
        var domain: String = ""
    }

    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.last().structure
        val pkg = structure.activityComponent?.packageName.orEmpty()
        if (pkg == packageName) return callback.onSuccess(null)

        val found = Found()
        for (i in 0 until structure.windowNodeCount) walk(structure.getWindowNodeAt(i).rootViewNode, found)
        val passwordId = found.password ?: return callback.onSuccess(null)
        val userId = found.user ?: found.previousText

        val intent = Intent(this, AutofillAuthActivity::class.java)
            .putExtra(AutofillAuthActivity.EXTRA_USER, userId)
            .putExtra(AutofillAuthActivity.EXTRA_PASSWORD, passwordId)
            .putExtra(AutofillAuthActivity.EXTRA_DOMAIN, found.domain)
            .putExtra(AutofillAuthActivity.EXTRA_PACKAGE, pkg)
        // The autofill framework adds its own extras, so the PendingIntent has to be mutable on 31+.
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val sender = PendingIntent.getActivity(this, 0, intent, flags).intentSender
        val prompt = RemoteViews(packageName, R.layout.autofill_item)
            .apply { setTextViewText(R.id.autofill_text, getString(R.string.autofill_unlock)) }
        @Suppress("DEPRECATION")
        val response = FillResponse.Builder()
            .setAuthentication(listOfNotNull(userId, passwordId).toTypedArray(), sender, prompt)
            .build()
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    private fun walk(node: AssistStructure.ViewNode, found: Found) {
        if (found.domain.isEmpty()) node.webDomain?.let { found.domain = it }
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && found.password == null) {
            val hints = node.autofillHints.orEmpty()
            if (isPassword(node, hints)) found.password = id
            else if (found.user == null && hints.any { it == View.AUTOFILL_HINT_USERNAME || it == View.AUTOFILL_HINT_EMAIL_ADDRESS }) found.user = id
            else if (isPlainText(node)) found.previousText = id
        }
        for (i in 0 until node.childCount) walk(node.getChildAt(i), found)
    }

    private fun isPassword(node: AssistStructure.ViewNode, hints: Array<String>): Boolean {
        if (hints.contains(View.AUTOFILL_HINT_PASSWORD)) return true
        val type = node.inputType
        val variation = type and InputType.TYPE_MASK_VARIATION
        val password = when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        return password || node.htmlInfo?.attributes?.any { it.first == "type" && it.second == "password" } == true
    }

    private fun isPlainText(node: AssistStructure.ViewNode) =
        node.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
}
