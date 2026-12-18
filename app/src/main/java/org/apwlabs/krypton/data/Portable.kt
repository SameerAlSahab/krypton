package org.apwlabs.krypton.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Plain (pre-encryption) payload of a .krypto file. Secrets stay in their packed per-kind form. */
object Portable {
    class Entry(val kind: Kind, val title: String, val tags: String, val created: Long, val updated: Long, val secret: ByteArray?)

    fun encode(entries: List<Entry>): ByteArray {
        val arr = JSONArray()
        entries.forEach {
            arr.put(JSONObject().put("k", it.kind.name).put("t", it.title).put("g", it.tags)
                .put("c", it.created).put("u", it.updated)
                .apply { it.secret?.let { s -> put("s", Base64.encodeToString(s, Base64.NO_WRAP)) } })
        }
        return JSONObject().put("v", 1).put("items", arr).toString().toByteArray()
    }

    fun decode(bytes: ByteArray): List<Entry> {
        val items = JSONObject(String(bytes)).getJSONArray("items")
        return (0 until items.length()).mapNotNull { i ->
            val o = items.getJSONObject(i)
            val kind = Kind.entries.firstOrNull { it.name == o.getString("k") } ?: return@mapNotNull null
            Entry(kind, o.getString("t"), o.optString("g"), o.optLong("c"), o.optLong("u"),
                if (o.has("s")) Base64.decode(o.getString("s"), Base64.NO_WRAP) else null)
        }
    }
}
