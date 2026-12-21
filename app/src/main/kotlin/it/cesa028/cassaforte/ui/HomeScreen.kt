package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.Screen
import it.cesa028.cassaforte.crypto.Entry
import it.cesa028.cassaforte.net.SiteUrl

val DEFAULT_CATEGORIES = listOf("Web", "Email", "Banca", "Lavoro", "Social", "Altro")

/** Ricerca come sul PC. Di una carta si cercano nome, intestatario, banca e tipo: il numero (e gli altri codici) mai. */
fun matches(e: Entry, q: String): Boolean {
    if (q.isBlank()) return true
    val n = q.trim().lowercase()
    val card = e.card.takeIf { e.isCard }
    val hay = listOf(e.title, e.url, e.category, e.notes) + e.accounts.flatMap { listOf(it.username, it.label) } +
        (card?.let { listOf(it.holder, it.bank, it.typeLabel) } ?: emptyList())
    return hay.any { it.lowercase().contains(n) }
}

@Composable
fun HomeScreen(model: AppModel, copy: (String, String) -> Unit, onInstall: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }              // "" tutte, "*" preferiti, altrimenti categoria
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val logins = remember(model.entries) { model.entries.filter { !it.isCard } }
    val categories = remember(logins) { logins.map { it.category }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() } }
    if (filter !in listOf("", "*") && filter !in categories) filter = ""
    val shown = remember(logins, query, filter) {
        logins.filter { matches(it, query) && when (filter) { "" -> true; "*" -> it.fav; else -> it.category == filter } }
            .sortedWith(compareByDescending<Entry> { it.fav }.thenBy { it.title.lowercase() })
    }
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Password", null) {
            IconAction(Lu.Lock, "Blocca ora", { model.lock() }, tint = T.accentText)
            IconAction(Lu.Plus, "Aggiungi una password", { model.go(Screen.Edit(null)) }, tint = T.accentText)
        }
        if (logins.isNotEmpty()) SearchField(query, { query = it }, Modifier.padding(horizontal = Sp.s4), "Cerca tra le password")
        if (model.update != null) Banner("È disponibile la versione ${model.update!!.version}.", "info", Modifier.padding(start = Sp.s4, end = Sp.s4, top = Sp.s3)) {
            TextButton({ model.go(Screen.About) }) { Text("Apri", color = T.accentText) }
        }
        if (logins.any { it.fav } || categories.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = Sp.s4, vertical = Sp.s3), horizontalArrangement = Arrangement.spacedBy(Sp.s2)) {
            val chips = buildList {
                add("" to "Tutte")
                if (logins.any { it.fav }) add("*" to "Preferiti")
                categories.forEach { add(it to it) }
            }
            items(chips) { (key, label) -> FilterPill(label, filter == key) { filter = key } }
        } else Spacer(Modifier.height(Sp.s3))
        when {
            logins.isEmpty() -> EmptyState(Lu.Key, "Nessuna password ancora",
                "Aggiungi la prima con «+», oppure importa l'archivio del PC dalle Impostazioni. Le carte sono nella scheda Carte.", Modifier.padding(top = Sp.s6)) {
                LinkButton("Aggiungi una password", { model.go(Screen.Edit(null)) })
            }
            shown.isEmpty() -> EmptyState(Lu.Search, "Nessun risultato", "Nessuna password corrisponde alla ricerca.", Modifier.padding(top = Sp.s6)) {
                LinkButton("Azzera la ricerca", { query = ""; filter = "" })
            }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = Sp.s4, end = Sp.s4, bottom = Sp.s6 + LocalBarInset.current)) {
                itemsIndexed(shown, key = { _, e -> e.id }) { i, e ->
                    val r = Rad.md
                    val shape = RoundedCornerShape(topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp,
                        bottomStart = if (i == shown.lastIndex) r else 0.dp, bottomEnd = if (i == shown.lastIndex) r else 0.dp)
                    Column(Modifier.fillMaxWidth().clip(shape).background(if (LocalGlass.current) T.glassTint else T.surf)) {
                        EntryRow(model, e, expanded[e.id] == true, { expanded[e.id] = !(expanded[e.id] ?: false) }, copy)
                        if (i < shown.lastIndex) Divider(72.dp)
                    }
                }
                item { Text(if (shown.size == 1) "1 password" else "${shown.size} password", Modifier.fillMaxWidth().padding(top = Sp.s3),
                    color = T.muted, style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
        }
    }
}

/** Una cella della lista: icona del sito, nome e utente, copia rapida (o freccia per aprire gli account). */
@Composable
private fun EntryRow(model: AppModel, e: Entry, open: Boolean, toggle: () -> Unit, copy: (String, String) -> Unit) {
    val multi = e.accounts.size > 1
    val png = model.iconPng(SiteUrl.hostKey(e.url))
    Row(Modifier.fillMaxWidth().clickable { model.go(Screen.Detail(e.id)) }.padding(start = Sp.s4, top = 10.dp, bottom = 10.dp, end = Sp.s1)
        .semantics { contentDescription = "${e.title}, ${if (multi) "${e.accounts.size} account" else e.accounts.firstOrNull()?.username.orEmpty()}. Apri il dettaglio" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
        SiteIcon(e.title, png, size = 40)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.title.ifBlank { "Senza nome" }, style = MaterialTheme.typography.bodyLarge, color = T.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                if (e.fav) Ico(Lu.Star, "Preferita", Modifier.padding(start = Sp.s2), tint = T.warn, size = 15)
            }
            Text(if (multi) "${e.accounts.size} account" else e.accounts.firstOrNull()?.username.orEmpty().ifBlank { e.category.ifBlank { " " } },
                style = MaterialTheme.typography.bodyMedium, color = T.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (multi) IconAction(if (open) Lu.ChevronUp else Lu.ChevronDown, if (open) "Comprimi gli account" else "Mostra gli account", toggle)
        else if (e.accounts.firstOrNull()?.password?.isNotEmpty() == true)
            IconAction(Lu.Copy, "Copia la password di ${e.title}", { copy("Password", e.accounts[0].password) }, tint = T.accentText)
    }
    if (multi && open) e.accounts.forEachIndexed { i, a ->
        Divider(72.dp)
        Row(Modifier.fillMaxWidth().padding(start = 72.dp, end = Sp.s1, top = Sp.s1, bottom = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.label.ifBlank { "Account ${i + 1}" }, color = T.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (a.username.isNotEmpty()) Text(a.username, color = T.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (a.username.isNotEmpty()) IconAction(Lu.User, "Copia l'utente di ${a.label.ifBlank { "account ${i + 1}" }}", { copy("Utente", a.username) })
            if (a.password.isNotEmpty()) IconAction(Lu.Copy, "Copia la password di ${a.label.ifBlank { "account ${i + 1}" }}", { copy("Password", a.password) }, tint = T.accentText)
        }
    }
}

/** Scheda Carte, come Wallet: le carte disegnate una sotto l'altra; tocco per il dettaglio. */
@Composable
fun CardsScreen(model: AppModel, copy: (String, String) -> Unit) {
    var chooser by remember { mutableStateOf(false) }
    val cards = remember(model.entries) { model.entries.filter { it.isCard }.sortedWith(compareByDescending<Entry> { it.fav }.thenBy { it.title.lowercase() }) }
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Carte", null) {
            IconAction(Lu.Lock, "Blocca ora", { model.lock() }, tint = T.accentText)
            IconAction(Lu.Plus, "Aggiungi una carta", { chooser = true }, tint = T.accentText)
        }
        if (cards.isEmpty()) EmptyState(Lu.CreditCard, "Nessuna carta",
            "Salva qui carte di credito, di debito e bancomat: numero, scadenza, CVC e PIN restano cifrati come le password.", Modifier.padding(top = Sp.s6)) {
            PrimaryButton("Aggiungi una carta", { chooser = true }, Modifier.widthIn(max = 280.dp))
        } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = Sp.s4, end = Sp.s4, top = Sp.s2, bottom = Sp.s6 + LocalBarInset.current),
            verticalArrangement = Arrangement.spacedBy(Sp.s4), horizontalAlignment = Alignment.CenterHorizontally) {
            items(cards, key = { it.id }) { e -> CardFace(e.card!!, false, title = e.title, fav = e.fav, onClick = { model.go(Screen.Detail(e.id)) }) }
            item { Text(if (cards.size == 1) "1 carta" else "${cards.size} carte", color = T.muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (chooser) NewEntrySheet(model, cardsOnly = true) { chooser = false }
}
