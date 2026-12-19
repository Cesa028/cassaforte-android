package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.crypto.Account
import it.cesa028.cassaforte.crypto.Entry
import it.cesa028.cassaforte.crypto.RecoveryCode
import it.cesa028.cassaforte.data.Generator
import it.cesa028.cassaforte.net.SiteUrl
import java.util.UUID

private class AccDraft(val src: Account, label: String, user: String, pw: String, codes: String) {
    var label by mutableStateOf(label); var user by mutableStateOf(user); var pw by mutableStateOf(pw); var codes by mutableStateOf(codes)
}

@Composable
fun EditScreen(model: AppModel, id: String?) {
    val orig = remember(id) { model.entries.firstOrNull { it.id == id } }
    val isNew = orig == null
    var title by remember { mutableStateOf(orig?.title.orEmpty()) }
    var url by remember { mutableStateOf(orig?.url.orEmpty()) }
    var category by remember { mutableStateOf(orig?.category.orEmpty()) }
    var notes by remember { mutableStateOf(orig?.notes.orEmpty()) }
    val accs = remember {
        mutableStateListOf<AccDraft>().also { l ->
            val src = orig?.accounts?.ifEmpty { null } ?: listOf(Account())
            src.forEach { l.add(AccDraft(it, it.label, it.username, it.password, it.codes.joinToString("\n") { c -> c.code })) }
        }
    }
    var showErr by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    val dirty = title != orig?.title.orEmpty() || url != orig?.url.orEmpty() || category != orig?.category.orEmpty() || notes != orig?.notes.orEmpty() ||
        accs.any { d -> d.label != d.src.label || d.user != d.src.username || d.pw != d.src.password || d.codes != d.src.codes.joinToString("\n") { it.code } } ||
        accs.size != (orig?.accounts?.size ?: 1)
    val exit: () -> Unit = { if (dirty) confirmExit = true else model.back() }
    androidx.activity.compose.BackHandler(enabled = dirty) { confirmExit = true }

    fun save() {
        if (title.isBlank()) { showErr = true; return }
        val accounts = accs.map { d ->
            // i codici già segnati come usati restano tali se il testo non cambia
            val oldUsed = d.src.codes.associate { it.code to it.used }
            Account(id = d.src.id, label = d.label.trim(), username = d.user.trim(), password = d.pw,
                codes = d.codes.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { RecoveryCode(it, oldUsed[it] ?: false) }, extra = d.src.extra)
        }.filter { it.username.isNotEmpty() || it.password.isNotEmpty() || it.codes.isNotEmpty() || it.label.isNotEmpty() }
        val e = (orig ?: Entry()).copy(title = title.trim(), url = url.trim(), category = category.trim(), notes = notes, accounts = accounts)
        model.saveEntry(e, isNew); model.back()
    }

    Column(Modifier.fillMaxSize().background(T.bg).imePadding()) {
        TopBar(if (isNew) "Nuova password" else "Modifica password", exit, backLabel = "Annulla") {
            TextButton({ save() }, Modifier.heightIn(min = 48.dp)) { Text("Salva", color = T.accentText, fontWeight = FontWeight.SemiBold) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Sp.s4, vertical = Sp.s2),
            verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
            Field(title, { title = it }, "Nome del sito o servizio", error = if (showErr && title.isBlank()) "Scrivi un nome." else null)
            Field(url, { url = it }, "Indirizzo (facoltativo)", keyboard = KeyboardType.Uri,
                error = if (url.isNotBlank() && SiteUrl.safe(url) == null) "Non sembra un indirizzo web valido (http o https)." else null)
            Field(category, { category = it }, "Categoria")
            val suggestions = remember(model.entries) { (DEFAULT_CATEGORIES + model.entries.map { it.category }).filter { it.isNotEmpty() }.distinct() }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Sp.s2)) {
                suggestions.forEach { c ->
                    FilterChip(category == c, { category = c }, label = { Text(c) }, shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(containerColor = T.surf, labelColor = T.text2, selectedContainerColor = T.accentSoft, selectedLabelColor = T.accentText),
                        border = FilterChipDefaults.filterChipBorder(true, category == c, borderColor = T.border, selectedBorderColor = T.accent))
                }
            }
            accs.forEachIndexed { i, d ->
                SectionLabel(if (accs.size > 1) "Account ${i + 1}" else "Account", Modifier.padding(start = 0.dp))
                Panel(Modifier) {
                    Column(Modifier.padding(Sp.s3), verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                        Field(d.label, { d.label = it }, "Etichetta (es. Personale, Lavoro)")
                        Field(d.user, { d.user = it }, "Utente o email", keyboard = KeyboardType.Email)
                        Field(d.pw, { d.pw = it }, "Password", secret = true)
                        StrengthBar(d.pw, Modifier.fillMaxWidth())
                        SecondaryButton("Genera una password sicura", {
                            val p = model.prefs
                            d.pw = Generator.generate(p.genLength, p.genLower, p.genUpper, p.genDigits, p.genSymbols, p.genAmbiguous)
                        })
                        Field(d.codes, { d.codes = it }, "Codici di recupero (uno per riga)", singleLine = false, minLines = 3, mono = true)
                        if (accs.size > 1) SecondaryButton("Rimuovi questo account", { accs.removeAt(i) }, danger = true)
                    }
                }
            }
            SecondaryButton("Aggiungi un altro account", { accs.add(AccDraft(Account(id = UUID.randomUUID().toString().replace("-", "")), "", "", "", "")) })
            Field(notes, { notes = it }, "Note", singleLine = false, minLines = 3)
            Spacer(Modifier.height(Sp.s6))
        }
    }
    if (confirmExit) ConfirmDialog("Scartare le modifiche?", "Le modifiche non salvate andranno perse.", "Scarta", { confirmExit = false; model.back() }, { confirmExit = false }, danger = true)
}
