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
    /** Mai la password nei log o nei messaggi d'errore. */
    override fun toString() = "Account($id)"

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

/**
 * Dati di una carta (credito, debito, bancomat), come `new_card` dell'app per Windows 1.6.
 * `number`, `cvc`, `pin` e `key6` sono segreti: mai in log, mai nella ricerca. `extra` conserva i campi sconosciuti.
 */
data class Card(
    val type: String = "credit",
    val bank: String = "",
    val number: String = "",
    val holder: String = "",
    val expiry: String = "",
    val cvc: String = "",
    val key6: String = "",
    val pin: String = "",
    val extra: JSONObject = JSONObject(),
) {
    val digits: String get() = number.filter { it.isDigit() }
    val last4: String get() = digits.takeLast(4)
    val typeLabel: String get() = TYPES[type] ?: "Carta"

    fun toJson(): JSONObject {
        val o = JSONObject(extra.toString())
        o.put("type", type); o.put("bank", bank); o.put("number", number); o.put("holder", holder)
        o.put("expiry", expiry); o.put("cvc", cvc); o.put("key6", key6); o.put("pin", pin)
        return o
    }

    /** Sempre mascherato: una data class mostrerebbe numero e PIN in un eventuale log o messaggio d'errore. */
    override fun toString() = "Card($typeLabel •••• $last4)"

    companion object {
        val TYPES = linkedMapOf("credit" to "Carta di credito", "debit" to "Carta di debito", "bancomat" to "Bancomat")
        private val KNOWN = setOf("type", "bank", "number", "holder", "expiry", "cvc", "key6", "pin")

        fun fromJson(o: JSONObject) = Card(
            type = o.optString("type").ifEmpty { "credit" }, bank = o.optString("bank"), number = o.optString("number"),
            holder = o.optString("holder"), expiry = o.optString("expiry"), cvc = o.optString("cvc"),
            key6 = o.optString("key6"), pin = o.optString("pin"), extra = filtered(o, KNOWN),
        )

        /** Le stesse regole del PC: numero 8–19 cifre, scadenza MM/AA, CVC 3–4 e PIN 4–8 cifre se presenti. Null se va bene. */
        fun validate(number: String, expiry: String, cvc: String, pin: String): Pair<String, String>? {
            val d = number.filter { it.isDigit() }
            if (d.length !in 8..19) return "number" to "Inserisci il numero della carta (da 8 a 19 cifre)."
            val e = expiry.trim()
            if (e.isNotEmpty() && !Regex("(0[1-9]|1[0-2])/\\d\\d").matches(e)) return "expiry" to "La scadenza va scritta come MM/AA, per esempio 09/28."
            val c = cvc.trim()
            if (c.isNotEmpty() && !(c.all { it.isDigit() } && c.length in 3..4)) return "cvc" to "Il CVC deve avere da 3 a 4 cifre."
            val p = pin.trim()
            if (p.isNotEmpty() && !(p.all { it.isDigit() } && p.length in 4..8)) return "pin" to "Il PIN deve avere da 4 a 8 cifre."
            return null
        }

        fun group(digits: String) = digits.chunked(4).joinToString(" ")

        /** Numero mascherato salvo le ultime 4 cifre, a gruppi di 4. */
        fun masked(digits: String) = digits.chunked(4).let { g -> g.mapIndexed { i, s -> if (i < g.lastIndex) "••••" else s }.joinToString(" ") }

        fun autoTitle(type: String, number: String) = "${TYPES[type] ?: "Carta"} •••• ${number.filter { it.isDigit() }.takeLast(4)}"
    }
}

/** Una voce: un sito con uno o più account (kind "login") oppure una carta (kind "card"). Tempi in secondi Unix (come il PC). */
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
    val kind: String = "login",
    val card: Card? = null,
    val extra: JSONObject = JSONObject(),
) {
    val isCard: Boolean get() = kind == "card" && card != null

    fun toJson(): JSONObject {
        val o = JSONObject(extra.toString())
        o.put("id", id); o.put("kind", kind); o.put("title", title); o.put("url", url); o.put("notes", notes)
        o.put("category", category); o.put("fav", fav); o.put("created", created); o.put("modified", modified)
        o.put("accounts", JSONArray().apply { accounts.forEach { put(it.toJson()) } })
        if (card != null) o.put("card", card.toJson())
        return o
    }

    override fun toString() = "Entry($id, $kind)"

    companion object {
        private val KNOWN = setOf("id", "kind", "title", "url", "notes", "category", "fav", "created", "modified", "accounts", "username", "password", "card")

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
            val extra = filtered(o, KNOWN)
            val rawCard = o.opt("card")
            // un "card" che non è un oggetto non è nostro da interpretare: si conserva tale e quale
            if (rawCard != null && rawCard !is JSONObject) extra.put("card", rawCard)
            return Entry(
                id = o.optString("id").ifEmpty { UUID.randomUUID().toString().replace("-", "") },
                title = o.optString("title"), url = o.optString("url"), notes = o.optString("notes"),
                category = o.optString("category"), fav = o.optBoolean("fav"),
                created = created, modified = o.optDouble("modified", created),
                accounts = accounts, kind = o.optString("kind").ifEmpty { "login" },
                card = (rawCard as? JSONObject)?.let { Card.fromJson(it) }, extra = extra,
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
