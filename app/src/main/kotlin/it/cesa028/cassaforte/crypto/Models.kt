package it.cesa028.cassaforte.crypto

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class RecoveryCode(val code: String, val used: Boolean = false)

/** Un account (sottovoce) di un sito. `extra` conserva i campi sconosciuti scritti da altre versioni. */
data class Account(
    val id: String = UUID.randomUUID().toString().replace("-", ""),
    val label: String = "",
    val username: String = "",
    val password: String = "",
    val codes: List<RecoveryCode> = emptyList(),
    val extra: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject {
        val o = JSONObject(extra.toString())
        o.put("id", id); o.put("label", label); o.put("username", username); o.put("password", password)
        o.put("codes", JSONArray().apply { codes.forEach { put(JSONObject().put("code", it.code).put("used", it.used)) } })
        return o
    }

    companion object {
        private val KNOWN = setOf("id", "label", "username", "password", "codes")

        fun fromJson(o: JSONObject): Account {
            val codes = ArrayList<RecoveryCode>()
            o.optJSONArray("codes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = arr.opt(i)
                    if (c is JSONObject) codes.add(RecoveryCode(c.optString("code"), c.optBoolean("used")))
                    else if (c != null && c != JSONObject.NULL) codes.add(RecoveryCode(c.toString(), false))
                }
            }
            return Account(
                id = o.optString("id").ifEmpty { UUID.randomUUID().toString().replace("-", "") },
                label = o.optString("label"), username = o.optString("username"), password = o.optString("password"),
                codes = codes, extra = filtered(o, KNOWN),
            )
        }
    }
}

/** Una voce (un sito) con uno o più account. Tempi in secondi Unix (come il PC). */
data class Entry(
    val id: String = UUID.randomUUID().toString().replace("-", ""),
    val title: String = "",
    val url: String = "",
    val notes: String = "",
    val category: String = "",
    val fav: Boolean = false,
    val created: Double = System.currentTimeMillis() / 1000.0,
    val modified: Double = created,
    val accounts: List<Account> = emptyList(),
    val extra: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject {
        val o = JSONObject(extra.toString())
        o.put("id", id); o.put("title", title); o.put("url", url); o.put("notes", notes)
        o.put("category", category); o.put("fav", fav); o.put("created", created); o.put("modified", modified)
        o.put("accounts", JSONArray().apply { accounts.forEach { put(it.toJson()) } })
        return o
    }

    companion object {
        private val KNOWN = setOf("id", "title", "url", "notes", "category", "fav", "created", "modified", "accounts", "username", "password")

        fun fromJson(o: JSONObject): Entry {
            val accounts = ArrayList<Account>()
            val arr = o.optJSONArray("accounts")
            if (arr != null) {
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { accounts.add(Account.fromJson(it)) }
            } else if (o.optString("username").isNotEmpty() || o.optString("password").isNotEmpty()) {
                // voce del vecchio formato (utente/password piatti)
                accounts.add(Account(username = o.optString("username"), password = o.optString("password")))
            }
            val created = o.optDouble("created", System.currentTimeMillis() / 1000.0)
            return Entry(
                id = o.optString("id").ifEmpty { UUID.randomUUID().toString().replace("-", "") },
                title = o.optString("title"), url = o.optString("url"), notes = o.optString("notes"),
                category = o.optString("category"), fav = o.optBoolean("fav"),
                created = created, modified = o.optDouble("modified", created),
                accounts = accounts, extra = filtered(o, KNOWN),
            )
        }
    }
}

internal fun filtered(o: JSONObject, known: Set<String>): JSONObject {
    val r = JSONObject()
    val it = o.keys()
    while (it.hasNext()) {
        val k = it.next()
        if (k !in known) r.put(k, o.get(k))
    }
    return r
}
