package it.cesa028.cassaforte.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.Screen
import it.cesa028.cassaforte.crypto.Account
import it.cesa028.cassaforte.crypto.Entry
import it.cesa028.cassaforte.net.SiteUrl
import java.text.DateFormat
import java.util.Date

@Composable
fun DetailScreen(model: AppModel, id: String, copy: (String, String) -> Unit) {
    val e = model.entries.firstOrNull { it.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    if (e == null) { LaunchedEffect(Unit) { model.back() }; return }
    val link = SiteUrl.safe(e.url)
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar(e.title.ifBlank { "Senza nome" }, { model.back() }) {
            IconAction(Lu.Star, if (e.fav) "Togli dai preferiti" else "Aggiungi ai preferiti", { model.toggleFav(e) }, tint = if (e.fav) T.warn else T.muted)
            IconAction(Lu.Pencil, "Modifica", { model.go(Screen.Edit(e.id)) }, tint = T.text)
            IconAction(Lu.Trash, "Elimina", { confirmDelete = true }, tint = T.err)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Sp.s4, vertical = Sp.s2),
            verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
            if (e.isCard) CardDetail(e.card!!, copy) else EntryBody(model, e, link, ctx, copy)
            if (e.notes.isNotBlank()) {
                SectionLabel("Note", Modifier.padding(start = 0.dp))
                Panel { Text(e.notes, Modifier.padding(Sp.s4), color = T.text) }
            }
            Text("Modificata il " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, java.util.Locale.ITALY).format(Date((e.modified * 1000).toLong())),
                color = T.muted, fontSize = 12.sp, modifier = Modifier.padding(top = Sp.s2, bottom = Sp.s6))
        }
    }
    val what = if (e.isCard) "La carta" else "La voce"
    if (confirmDelete) ConfirmDialog("Eliminare «${e.title.ifBlank { "Senza nome" }}»?", "$what sparisce dall'archivio. Subito dopo potrai annullare.", "Elimina",
        { confirmDelete = false; model.deleteEntry(e.id); model.back() }, { confirmDelete = false }, danger = true)
}

@Composable
private fun EntryBody(model: AppModel, e: Entry, link: String?, ctx: android.content.Context, copy: (String, String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
        SiteIcon(e.title, model.iconPng(SiteUrl.hostKey(e.url)), 56)
        Column(Modifier.weight(1f)) {
            if (e.category.isNotEmpty()) Text(e.category, color = T.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (e.url.isNotEmpty()) Text(e.url, color = T.muted, maxLines = 2)
        }
        if (link != null) IconAction(Lu.External, "Apri il sito nel browser", {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, tint = T.accentText)
    }
    if (e.accounts.isEmpty()) Banner("Questa voce non ha account. Premi la matita per aggiungerne uno.")
    e.accounts.forEachIndexed { i, a -> AccountCard(model, e, a, i, e.accounts.size > 1, copy) }
}

@Composable
private fun AccountCard(model: AppModel, e: Entry, a: Account, index: Int, multi: Boolean, copy: (String, String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Panel {
        if (multi || a.label.isNotBlank()) {
            Text(a.label.ifBlank { "Account ${index + 1}" }, Modifier.padding(start = Sp.s4, end = Sp.s4, top = Sp.s3), color = T.accentText, fontWeight = FontWeight.SemiBold)
        }
        if (a.username.isNotEmpty()) {
            ValueRow("Utente", a.username, false) { IconAction(Lu.Copy, "Copia l'utente", { copy("Utente", a.username) }) }
            Divider()
        }
        if (a.password.isNotEmpty()) {
            ValueRow("Password", if (show) a.password else "••••••••••••", true, mono = show) {
                IconAction(if (show) Lu.EyeOff else Lu.Eye, if (show) "Nascondi la password" else "Mostra la password", { show = !show })
                IconAction(Lu.Copy, "Copia la password", { copy("Password", a.password) })
            }
        }
        if (a.codes.isNotEmpty()) {
            Divider()
            val used = a.codes.count { it.used }
            Text("Codici di recupero · $used/${a.codes.size} usati", Modifier.padding(start = Sp.s4, top = Sp.s3), color = T.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            a.codes.forEachIndexed { ci, c ->
                Row(Modifier.fillMaxWidth().padding(start = Sp.s4, end = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.code, Modifier.weight(1f), fontFamily = Mono, color = if (c.used) T.muted else T.text,
                        textDecoration = if (c.used) TextDecoration.LineThrough else null)
                    Checkbox(c.used, { model.toggleCodeUsed(e.id, a.id, ci) }, Modifier.semantics { contentDescription = "Codice ${ci + 1}: segna come usato" },
                        colors = CheckboxDefaults.colors(checkedColor = T.accent))
                    IconAction(Lu.Copy, "Copia il codice ${ci + 1}", { copy("Codice di recupero", c.code) })
                }
            }
            Spacer(Modifier.height(Sp.s2))
        }
        if (a.username.isEmpty() && a.password.isEmpty() && a.codes.isEmpty()) Text("Account vuoto", Modifier.padding(Sp.s4), color = T.muted)
    }
}

@Composable
private fun ValueRow(label: String, value: String, secret: Boolean, mono: Boolean = false, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Sp.s4, end = Sp.s1, top = Sp.s1, bottom = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = Sp.s2)) {
            Text(label, color = T.muted, fontSize = 12.sp)
            Text(value, color = T.text, fontFamily = if (mono) Mono else null, fontSize = 17.sp,
                modifier = if (secret) Modifier.semantics { contentDescription = if (value.startsWith("•")) "password nascosta" else "password visibile" } else Modifier)
        }
        actions()
    }
}
