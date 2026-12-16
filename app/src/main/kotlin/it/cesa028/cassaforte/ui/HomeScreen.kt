package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
    var filter by remember { mutableStateOf("") }              // "" tutte, "*" preferiti, "@login"/"@card" per tipo, altrimenti categoria
    var chooser by remember { mutableStateOf(false) }
    val nCards = remember(model.entries) { model.entries.count { it.isCard } }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val categories = remember(model.entries) { model.entries.map { it.category }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() } }
    if (filter !in listOf("", "*", "@login", "@card") && filter !in categories) filter = ""
    val shown = remember(model.entries, query, filter) {
        model.entries.filter {
            matches(it, query) && when (filter) {
                "" -> true; "*" -> it.fav; "@card" -> it.isCard; "@login" -> !it.isCard
                else -> !it.isCard && it.category == filter
            }
        }
            .sortedWith(compareByDescending<Entry> { it.fav }.thenBy { it.title.lowercase() })
    }
    Box(Modifier.fillMaxSize().background(T.bg)) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Cassaforte", null) {
                IconAction(Lu.Refresh, "Generatore di password", { model.go(Screen.Generator) }, tint = T.text)
                IconAction(Lu.Settings, "Impostazioni", { model.go(Screen.Settings) }, tint = T.text)
                IconAction(Lu.Lock, "Blocca ora", { model.lock() }, tint = T.accentText)
            }
            Field(query, { query = it }, "Cerca", Modifier.padding(horizontal = Sp.s4),
                trailing = { if (query.isNotEmpty()) IconAction(Lu.Close, "Cancella la ricerca", { query = "" }) else Ico(Lu.Search, null, Modifier.padding(end = Sp.s3)) })
            if (model.update != null) Banner("È disponibile la versione ${model.update!!.version}.", "info", Modifier.padding(horizontal = Sp.s4, vertical = Sp.s2)) {
                TextButton({ model.go(Screen.About) }) { Text("Apri", color = T.accentText) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = Sp.s4, vertical = Sp.s2), horizontalArrangement = Arrangement.spacedBy(Sp.s2)) {
                val chips = buildList {
                    add("" to "Tutte")
                    if (model.entries.isNotEmpty()) { add("@login" to "Password ${model.entries.size - nCards}"); add("@card" to "Carte $nCards") }
                    if (model.entries.any { it.fav }) add("*" to "Preferiti")
                    categories.forEach { add(it to it) }
                }
                items(chips) { (key, label) ->
                    FilterChip(filter == key, { filter = key }, label = { Text(label) }, shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(containerColor = T.surf, labelColor = T.text2,
                            selectedContainerColor = T.accentSoft, selectedLabelColor = T.accentText),
                        border = FilterChipDefaults.filterChipBorder(true, filter == key, borderColor = T.border, selectedBorderColor = T.accent))
                }
            }
            if (model.entries.isEmpty()) {
                EmptyState(Lu.Lock, "Nessuna voce ancora", "Aggiungi una password o una carta con il pulsante «+», oppure importa l'archivio del PC dalle Impostazioni.",
                    Modifier.padding(top = Sp.s6))
            } else if (shown.isEmpty() && filter == "@card" && query.isBlank()) {
                EmptyState(Lu.CreditCard, "Nessuna carta", "Salva qui carte di credito, di debito e bancomat: numero, scadenza, CVC e PIN restano cifrati.", Modifier.padding(top = Sp.s6)) {
                    LinkButton("Aggiungi una carta", { chooser = true })
                }
            } else if (shown.isEmpty()) {
                EmptyState(Lu.Search, "Nessun risultato", "Nessuna voce corrisponde alla ricerca.", Modifier.padding(top = Sp.s6)) {
                    LinkButton("Azzera la ricerca", { query = ""; filter = "" })
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = Sp.s4, end = Sp.s4, top = Sp.s1, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(Sp.s2)) {
                    items(shown, key = { it.id }) { e -> EntryCard(model, e, expanded[e.id] == true, { expanded[e.id] = !(expanded[e.id] ?: false) }, copy) }
                }
            }
        }
        FloatingActionButton({ chooser = true }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(Sp.s4),
            containerColor = T.accent, contentColor = T.onAccent, shape = RoundedCornerShape(Rad.lg)) { Ico(Lu.Plus, "Aggiungi una password o una carta", tint = T.onAccent, size = 26) }
    }
    if (chooser) NewEntrySheet(model) { chooser = false }
}

@Composable
private fun EntryCard(model: AppModel, e: Entry, open: Boolean, toggle: () -> Unit, copy: (String, String) -> Unit) {
    if (e.isCard) { CardRow(model, e, copy); return }
    val multi = e.accounts.size > 1
    val png = model.iconPng(SiteUrl.hostKey(e.url))
    Panel {
        Row(Modifier.fillMaxWidth().clickable { model.go(Screen.Detail(e.id)) }.padding(start = Sp.s3, top = Sp.s3, bottom = Sp.s3, end = Sp.s1)
            .semantics { contentDescription = "${e.title}, ${if (multi) "${e.accounts.size} account" else e.accounts.firstOrNull()?.username.orEmpty()}. Apri il dettaglio" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
            SiteIcon(e.title, png)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title.ifBlank { "Senza nome" }, style = MaterialTheme.typography.titleMedium, color = T.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    if (e.fav) Ico(Lu.Star, "Preferita", Modifier.padding(start = Sp.s2), tint = T.warn, size = 16)
                }
                Text(if (multi) "${e.accounts.size} account" else e.accounts.firstOrNull()?.username.orEmpty().ifBlank { e.category.ifBlank { " " } },
                    style = MaterialTheme.typography.bodyMedium, color = T.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (multi) IconAction(if (open) Lu.ChevronUp else Lu.ChevronDown, if (open) "Comprimi gli account" else "Mostra gli account", toggle)
            else if (e.accounts.firstOrNull()?.password?.isNotEmpty() == true)
                IconAction(Lu.Copy, "Copia la password di ${e.title}", { copy("Password", e.accounts[0].password) })
        }
        if (multi && open) {
            Divider()
            e.accounts.forEachIndexed { i, a ->
                Row(Modifier.fillMaxWidth().padding(start = 68.dp, end = Sp.s1, top = Sp.s1, bottom = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label.ifBlank { "Account ${i + 1}" }, color = T.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (a.username.isNotEmpty()) Text(a.username, color = T.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (a.username.isNotEmpty()) IconAction(Lu.User, "Copia l'utente di ${a.label.ifBlank { "account ${i + 1}" }}", { copy("Utente", a.username) })
                    if (a.password.isNotEmpty()) IconAction(Lu.Copy, "Copia la password di ${a.label.ifBlank { "account ${i + 1}" }}", { copy("Password", a.password) })
                }
                if (i < e.accounts.lastIndex) Divider()
            }
        }
    }
}

@Composable
private fun CardRow(model: AppModel, e: Entry, copy: (String, String) -> Unit) {
    val c = e.card!!
    val sub = cardSubtitle(c)
    Panel {
        Row(Modifier.fillMaxWidth().clickable { model.go(Screen.Detail(e.id)) }.padding(start = Sp.s3, top = Sp.s3, bottom = Sp.s3, end = Sp.s1)
            .semantics { contentDescription = "${e.title}, $sub. Apri il dettaglio" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
            CardBadge(c.type)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title.ifBlank { "Senza nome" }, style = MaterialTheme.typography.titleMedium, color = T.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    if (e.fav) Ico(Lu.Star, "Preferita", Modifier.padding(start = Sp.s2), tint = T.warn, size = 16)
                }
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = T.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (c.digits.isNotEmpty()) IconAction(Lu.Copy, "Copia il numero di ${e.title}", { copy("Numero della carta", c.digits) })
        }
    }
}
