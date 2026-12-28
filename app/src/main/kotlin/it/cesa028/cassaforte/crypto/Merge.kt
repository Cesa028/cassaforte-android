package it.cesa028.cassaforte.crypto

import it.cesa028.cassaforte.net.SiteUrl
import org.json.JSONObject
import java.util.UUID

/** Esito di un'unione: quante cose sono state aggiunte e quante aggiornate. */
data class Merged(val added: Int, val updated: Int)

/**
 * Unione di due archivi già aperti: aggiunge ciò che manca e, se la stessa password è diversa, tiene la più recente.
 * Le STESSE regole di merge.py dell'app per Windows (lì sono spiegate): vanno cambiate insieme.
 */
object Merge {
    private const val CHANGED = "changed"

    /** Quando sono cambiati utente o password. Le versioni vecchie segnavano solo la data dell'intera voce. */
    fun changedAt(a: Account, e: Entry): Double =
        if (a.extra.has(CHANGED)) (a.extra.opt(CHANGED) as? Number)?.toDouble() ?: 0.0 else e.modified

    fun stamp(a: Account, at: Double) = a.copy(extra = JSONObject(a.extra.toString()).put(CHANGED, at))

    /** Dopo una modifica: la data di un account cambia solo se cambiano utente o password (non per stella, note o codici). */
    fun stampEdited(old: Entry, new: Entry, now: Double): List<Account> = new.accounts.map { a ->
        val before = old.accounts.firstOrNull { it.id == a.id }
        stamp(a, if (before != null && creds(before) == creds(a)) changedAt(before, old) else now)
    }

    private fun fold(s: String) = s.trim().lowercase()
    private fun creds(a: Account) = a.username to a.password
    private fun who(a: Account) = fold(a.username).let { if (it.isNotEmpty()) "user" to it else "label" to fold(a.label) }
    private fun newId() = UUID.randomUUID().toString().replace("-", "")

    /** Ciò che identifica il sito: il dominio, oppure il nome se la voce non ha un indirizzo. */
    private fun site(e: Entry): Pair<String, String>? {
        SiteUrl.hostKey(e.url)?.let { return "host" to it }
        return fold(e.title).takeIf { it.isNotEmpty() && fold(e.url).isEmpty() }?.let { "title" to it }
    }

    /** Tutti i codici, senza doppioni; un codice usato su uno dei due dispositivi è usato. */
    private fun codes(mine: List<RecoveryCode>, theirs: List<RecoveryCode>): List<RecoveryCode> {
        val used = theirs.filter { it.used }.map { it.code }.toSet()
        val known = mine.map { it.code }.toSet()
        return mine.map { if (it.code in used) it.copy(used = true) else it } + theirs.filter { it.code !in known }
    }

    private fun card(m: Entry, t: Entry): Entry? {
        val same = m.card!!.toJson().toString() == t.card!!.toJson().toString() && m.title == t.title && m.notes == t.notes && m.category == t.category
        return if (t.modified <= m.modified || same) null
        else m.copy(card = t.card, title = t.title, notes = t.notes, category = t.category, modified = t.modified)
    }

    private class Login(val entry: Entry, val added: Int, val updated: Boolean)

    private fun login(m: Entry, t: Entry, originals: Set<String>, taken: MutableSet<String>): Login {
        val sameEntry = m.id == t.id
        val newer = t.modified > m.modified
        // la data della voce sta per cambiare: non deve ringiovanire le password
        val accounts = m.accounts.map { stamp(it, changedAt(it, m)) }.toMutableList()
        var e = m
        var added = 0
        var updated = false
        if (sameEntry && newer) e = m.copy(title = t.title, url = t.url, notes = t.notes, category = t.category)
        else if (!sameEntry) {
            val notes = t.notes.trim()
            if (notes.isNotEmpty() && notes !in m.notes) e = e.copy(notes = (m.notes + "\n\n" + notes).trim())
            if (m.category.isEmpty()) e = e.copy(category = t.category)
        }
        if (e.title != m.title || e.url != m.url || e.notes != m.notes || e.category != m.category) updated = true
        fun sameId(ta: Account) = accounts.filter { it.id == ta.id }
        fun identical(ta: Account) = accounts.filter { creds(it) == creds(ta) && who(it) == who(ta) }.take(1)
        // prima gli abbinamenti certi, poi quelli per nome utente (un account di qui si abbina così una volta sola)
        for (ta in t.accounts.sortedBy { if (sameId(it).isNotEmpty()) 0 else if (identical(it).isNotEmpty()) 1 else 2 }) {
            val found = sameId(ta).ifEmpty { identical(ta) }.ifEmpty { accounts.filter { it.id in originals && it.id !in taken && who(it) == who(ta) } }
            val at = changedAt(ta, t)
            if (found.size != 1) { accounts += stamp(ta, at); added++; continue }        // nuovo, oppure non si capisce a quale corrisponde
            val a = found[0]
            taken += a.id
            var n = a
            if (creds(a) != creds(ta) && at > changedAt(a, m) && (ta.password.isNotEmpty() || a.password.isEmpty()))
                n = stamp(n.copy(username = ta.username, password = ta.password), at)
            if (a.label.isEmpty() || (sameEntry && newer && ta.label.isNotEmpty())) n = n.copy(label = ta.label)
            n = n.copy(codes = codes(a.codes, ta.codes))
            if (creds(n) != creds(a) || n.label != a.label || n.codes != a.codes) updated = true
            accounts[accounts.indexOfFirst { it === a }] = n
        }
        if (added > 0 || updated) e = e.copy(modified = maxOf(m.modified, t.modified))
        return Login(e.copy(accounts = accounts), added, updated)
    }

    /** Le voci unite e l'esito. Non modifica le liste ricevute. */
    fun entries(mine: List<Entry>, theirs: List<Entry>): Pair<MutableList<Entry>, Merged> {
        val out = mine.toMutableList()
        val base = mine.indices                          // si confronta solo con ciò che c'era già qui, mai con le voci appena aggiunte
        val originals = mine.flatMap { e -> e.accounts.map { it.id } }.toSet()
        val taken = HashSet<String>()
        val updated = HashSet<Int>()
        var added = 0

        fun twin(t: Entry) = base.firstOrNull { out[it].id == t.id && out[it].isCard == t.isCard }
        fun similar(t: Entry): Int? {
            if (t.isCard) return t.card!!.digits.let { n -> base.firstOrNull { n.isNotEmpty() && out[it].isCard && out[it].card!!.digits == n } }
            val site = site(t) ?: return null
            val same = base.filter { !out[it].isCard && site(out[it]) == site }
            val people = t.accounts.map(::who).toSet()    // tra più voci dello stesso sito, quella con lo stesso utente
            return same.firstOrNull { i -> out[i].accounts.any { who(it) in people } } ?: same.firstOrNull()
        }

        // prima le voci con lo stesso id: l'abbinamento è certo
        for (t in theirs.sortedBy { if (twin(it) != null) 0 else 1 }) {
            val i = twin(t) ?: similar(t)
            if (i == null) {
                out += if (out.any { it.id == t.id }) t.copy(id = newId()) else t
                added++
            } else if (t.isCard) card(out[i], t)?.let { out[i] = it; updated += i }
            else login(out[i], t, originals, taken).let { r ->
                out[i] = r.entry; added += r.added
                if (r.updated) updated += i
            }
        }
        return out to Merged(added, updated.size)
    }
}
