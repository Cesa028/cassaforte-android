package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.Screen
import it.cesa028.cassaforte.crypto.Card
import it.cesa028.cassaforte.crypto.Entry

/** Gli stessi colori dell'app per Windows: credito blu→viola, debito verde, bancomat arancio. */
private val CARD_COLORS = mapOf(
    "credit" to (Color(0xFF2B59C3) to Color(0xFF6A3FD0)),
    "debit" to (Color(0xFF0F766E) to Color(0xFF14B8A6)),
    "bancomat" to (Color(0xFFB45309) to Color(0xFFF59E0B)),
)

private fun cardBrush(type: String?) = (CARD_COLORS[type] ?: CARD_COLORS.getValue("credit")).let { (a, b) -> Brush.linearGradient(listOf(a, b)) }

/** Riga sotto il nome nell'elenco: «Tipo · •••• 1234 · banca». */
fun cardSubtitle(c: Card) = listOf(c.typeLabel, if (c.last4.isNotEmpty()) "•••• ${c.last4}" else "", c.bank).filter { it.isNotBlank() }.joinToString(" · ")

/** Riquadro colorato col simbolo della carta, al posto dell'icona del sito. */
@Composable
fun CardBadge(type: String?, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * .3f).dp)).background(cardBrush(type)), contentAlignment = Alignment.Center) {
        Ico(Lu.CreditCard, null, tint = Color.White, size = (size * .56f).toInt())
    }
}

/** Il numero si scrive solo in cifre e si vede a gruppi di 4 (il cursore resta al suo posto). */
private object GroupBy4 : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val out = Card.group(text.text)
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + if (offset == 0) 0 else (offset - 1) / 4
            override fun transformedToOriginal(offset: Int) = (offset - offset / 5).coerceIn(0, text.length)
        })
    }
}

/** Scadenza: si scrivono 4 cifre, la barra compare da sola (MM/AA). */
private object ExpirySlash : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val t = text.text
        val out = if (t.length < 3) t else t.take(2) + "/" + t.drop(2)
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (t.length >= 3 && offset > 2) offset + 1 else offset
            override fun transformedToOriginal(offset: Int) = (if (t.length >= 3 && offset > 2) offset - 1 else offset).coerceIn(0, t.length)
        })
    }
}

/** «Nuova voce»: password o uno dei tre tipi di carta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewEntrySheet(model: AppModel, cardsOnly: Boolean = false, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, containerColor = T.surf) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Sp.s4)) {
            Text(if (cardsOnly) "Che carta vuoi aggiungere?" else "Che cosa vuoi aggiungere?", Modifier.padding(horizontal = Sp.s5, vertical = Sp.s2), style = MaterialTheme.typography.titleMedium, color = T.text)
            @Composable fun option(text: String, sub: String, icon: @Composable () -> Unit, go: () -> Unit) =
                Row(Modifier.fillMaxWidth().clickable { onDismiss(); go() }.semantics { role = Role.Button }.padding(horizontal = Sp.s5, vertical = Sp.s3),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s4)) {
                    icon()
                    Column(Modifier.weight(1f)) {
                        Text(text, color = T.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(sub, color = T.muted, fontSize = 13.sp)
                    }
                }
            if (!cardsOnly) option("Password", "Accesso a un sito o a un servizio", {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(T.accentSoft), contentAlignment = Alignment.Center) { Ico(Lu.Key, null, tint = T.accent) }
            }) { model.go(Screen.Edit(null)) }
            Card.TYPES.forEach { (key, label) ->
                option(label, "Numero, scadenza, CVC e PIN", { CardBadge(key, 40) }) { model.go(Screen.Edit(null, key)) }
            }
        }
    }
}

@Composable
fun CardEditScreen(model: AppModel, id: String?, newType: String) {
    val orig = remember(id) { model.entries.firstOrNull { it.id == id && it.isCard } }
    val oc = orig?.card ?: Card(type = newType)
    val isNew = orig == null
    var type by remember { mutableStateOf(oc.type.takeIf { it in Card.TYPES } ?: "credit") }
    var title by remember { mutableStateOf(orig?.title.orEmpty()) }
    var number by remember { mutableStateOf(oc.digits.take(19)) }
    var holder by remember { mutableStateOf(oc.holder) }
    var expiry by remember { mutableStateOf(oc.expiry.filter { it.isDigit() }.take(4)) }
    var cvc by remember { mutableStateOf(oc.cvc) }
    var pin by remember { mutableStateOf(oc.pin) }
    var key6 by remember { mutableStateOf(oc.key6) }
    var bank by remember { mutableStateOf(oc.bank) }
    var notes by remember { mutableStateOf(orig?.notes.orEmpty()) }
    var err by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    val expiryText = if (expiry.length < 3) expiry else expiry.take(2) + "/" + expiry.drop(2)
    val dirty = type != oc.type || title != orig?.title.orEmpty() || number != oc.digits || holder != oc.holder ||
        expiry != oc.expiry.filter { it.isDigit() } || cvc != oc.cvc || pin != oc.pin || key6 != oc.key6 || bank != oc.bank || notes != orig?.notes.orEmpty()
    val exit: () -> Unit = { if (dirty) confirmExit = true else model.back() }
    androidx.activity.compose.BackHandler(enabled = dirty) { confirmExit = true }

    fun save() {
        err = Card.validate(number, expiryText, cvc, pin)
        if (err != null) return
        val card = oc.copy(type = type, bank = bank.trim(), number = number, holder = holder.trim(), expiry = expiryText.trim(),
            cvc = cvc.trim(), key6 = key6.trim(), pin = pin.trim())
        val base = orig ?: Entry(kind = "card")
        // un titolo automatico non toccato segue il tipo e il numero nuovi
        val auto = title.trim().isEmpty() || (orig != null && title.trim() == Card.autoTitle(oc.type, oc.number))
        val e = base.copy(kind = "card", title = if (auto) Card.autoTitle(type, number) else title.trim(), url = "", category = "",
            notes = notes, accounts = emptyList(), card = card)
        model.saveEntry(e, isNew); model.back()
    }
    // nei campi stretti (mezza riga) basta un messaggio corto
    val short = mapOf("expiry" to "Formato MM/AA, es. 09/28.", "cvc" to "Da 3 a 4 cifre.", "pin" to "Da 4 a 8 cifre.")
    fun errFor(k: String) = err?.takeIf { it.first == k }?.let { short[k] ?: it.second }

    Column(Modifier.fillMaxSize().background(T.bg).imePadding()) {
        TopBar(if (isNew) "Nuova carta" else "Modifica carta", exit, backLabel = "Annulla") {
            TextButton({ save() }, Modifier.heightIn(min = 48.dp)) { Text("Salva", color = T.accentText, fontWeight = FontWeight.SemiBold) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Sp.s4, vertical = Sp.s2),
            verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Sp.s2)) {
                Card.TYPES.forEach { (k, label) ->
                    FilterChip(type == k, { type = k }, label = { Text(label.removePrefix("Carta di ").replaceFirstChar { it.uppercase() }) }, shape = RoundedCornerShape(50),
                        leadingIcon = { CardBadge(k, 18) },
                        colors = FilterChipDefaults.filterChipColors(containerColor = T.surf, labelColor = T.text2, selectedContainerColor = T.accentSoft, selectedLabelColor = T.accentText),
                        border = FilterChipDefaults.filterChipBorder(true, type == k, borderColor = T.border, selectedBorderColor = T.accent))
                }
            }
            Field(number, { number = it.filter(Char::isDigit).take(19); if (err?.first == "number") err = null }, "Numero della carta",
                keyboard = KeyboardType.Number, mono = true, transform = GroupBy4, placeholder = "1234 5678 9012 3456",
                error = errFor("number"), supporting = if (errFor("number") == null) "Obbligatorio. Da 8 a 19 cifre." else null)
            Field(title, { title = it }, "Nome della carta (facoltativo)",
                placeholder = if (number.length >= 4) Card.autoTitle(type, number) else "Es. Visa Intesa")
            Field(holder, { holder = it }, "Intestatario", placeholder = "Nome e cognome come sulla carta")
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Field(expiry, { expiry = it.filter(Char::isDigit).take(4); if (err?.first == "expiry") err = null }, "Scadenza", Modifier.weight(1f),
                    keyboard = KeyboardType.Number, transform = ExpirySlash, placeholder = "MM/AA", error = errFor("expiry"))
                Field(cvc, { cvc = it.filter(Char::isDigit).take(4); if (err?.first == "cvc") err = null }, "CVC", Modifier.weight(1f),
                    secret = true, keyboard = KeyboardType.Number, error = errFor("cvc"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Field(pin, { pin = it.filter(Char::isDigit).take(8); if (err?.first == "pin") err = null }, "PIN", Modifier.weight(1f),
                    secret = true, keyboard = KeyboardType.Number, error = errFor("pin"))
                Field(key6, { key6 = it.take(32) }, "Key6", Modifier.weight(1f), secret = true)
            }
            Field(bank, { bank = it }, "Banca o emittente", placeholder = "Es. Intesa Sanpaolo")
            Field(notes, { notes = it }, "Note", singleLine = false, minLines = 3)
            Spacer(Modifier.height(Sp.s6))
        }
    }
    if (confirmExit) ConfirmDialog("Scartare le modifiche?", "Le modifiche non salvate andranno perse.", "Scarta", { confirmExit = false; model.back() }, { confirmExit = false }, danger = true)
}

/** Disegno della carta: numero mascherato salvo le ultime 4 cifre (intero solo se l'utente preme l'occhio). */
@Composable
fun CardFace(c: Card, revealed: Boolean, title: String? = null, fav: Boolean = false, onClick: (() -> Unit)? = null) {
    val digits = c.digits
    val shown = when { digits.isEmpty() -> "•••• •••• •••• ••••"; revealed -> Card.group(digits); else -> Card.masked(digits) }
    val desc = buildString {
        if (!title.isNullOrBlank()) append("$title, ")
        append(c.typeLabel)
        if (c.last4.isNotEmpty()) append(" che termina con ${c.last4.toList().joinToString(" ")}")
        if (c.holder.isNotBlank()) append(", intestata a ${c.holder}")
        if (c.expiry.isNotBlank()) append(", scadenza ${c.expiry}")
    }
    val base = Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1.586f)
        .shadow(if (onClick != null) 6.dp else 0.dp, RoundedCornerShape(Rad.card)).clip(RoundedCornerShape(Rad.card)).background(cardBrush(c.type))
    Box((if (onClick != null) base.clickable(onClick = onClick) else base)
        .clearAndSetSemantics { contentDescription = desc + (if (fav) ", preferita" else "") + (if (onClick != null) ". Apri il dettaglio" else ""); if (onClick != null) role = Role.Button }
        .padding(Sp.s5)) {
        Row(Modifier.fillMaxWidth().align(Alignment.TopStart), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                if (!title.isNullOrBlank()) Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // sotto il nome il tipo, oppure la banca se il nome dice già il tipo (es. «Carta di debito •••• 1111»)
                val sub = if (!title.isNullOrBlank() && title.contains(c.typeLabel, ignoreCase = true) && c.bank.isNotBlank()) c.bank else c.typeLabel
                Text(sub.uppercase(), color = Color.White.copy(alpha = .8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (fav) Ico(Lu.Star, null, Modifier.padding(end = Sp.s2), tint = Color.White, size = 18)
            Ico(Lu.CreditCard, null, tint = Color.White, size = 28)
        }
        Text(shown, Modifier.align(Alignment.CenterStart), color = Color.White, fontFamily = Mono, fontSize = 21.sp, maxLines = 1)
        Row(Modifier.fillMaxWidth().align(Alignment.BottomStart), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("INTESTATARIO", color = Color.White.copy(alpha = .75f), fontSize = 10.sp, letterSpacing = .6.sp)
                Text(c.holder.uppercase().ifBlank { " " }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("SCADENZA", color = Color.White.copy(alpha = .75f), fontSize = 10.sp, letterSpacing = .6.sp)
                Text(c.expiry.ifBlank { " " }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Parte del dettaglio di una carta: disegno, poi numero/CVC/PIN/Key6 nascosti con l'occhio e dati in chiaro copiabili. */
@Composable
fun CardDetail(c: Card, copy: (String, String) -> Unit) {
    val shown = remember { mutableStateMapOf<String, Boolean>() }
    CardFace(c, shown["num"] == true)
    // key = null: dato in chiaro (solo copia); altrimenti segreto con l'occhio
    data class Item(val key: String?, val label: String, val value: String, val display: String = value)
    val rows = buildList {
        if (c.digits.isNotEmpty()) add(Item("num", "Numero della carta", c.digits, Card.group(c.digits)))
        if (c.holder.isNotBlank()) add(Item(null, "Intestatario", c.holder))
        if (c.expiry.isNotBlank()) add(Item(null, "Scadenza", c.expiry))
        if (c.cvc.isNotEmpty()) add(Item("cvc", "CVC", c.cvc))
        if (c.pin.isNotEmpty()) add(Item("pin", "PIN", c.pin))
        if (c.key6.isNotEmpty()) add(Item("key6", "Key6", c.key6))
        if (c.bank.isNotBlank()) add(Item(null, "Banca o emittente", c.bank))
    }
    if (rows.isNotEmpty()) Panel {
        rows.forEachIndexed { i, r ->
            val what = spokenLabel(r.label)
            if (r.key == null) {
                DetailRow(r.label, r.value) { IconAction(Lu.Copy, "Copia: $what", { copy(r.label, r.value) }) }
            } else {
                val on = shown[r.key] == true
                DetailRow(r.label, if (on) r.display else "•".repeat(if (r.key == "num") 16 else minOf(r.value.length, 8)), mono = on, hidden = !on) {
                    IconAction(if (on) Lu.EyeOff else Lu.Eye, if (on) "Nascondi: $what" else "Mostra: $what", { shown[r.key] = !on })
                    IconAction(Lu.Copy, "Copia: $what", { copy(r.label, r.value) })
                }
            }
            if (i < rows.lastIndex) Divider()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false, hidden: Boolean = false, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Sp.s4, end = Sp.s1, top = Sp.s1, bottom = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = Sp.s2)) {
            Text(label, color = T.muted, fontSize = 12.sp)
            Text(value, color = T.text, fontFamily = if (mono) Mono else null, fontSize = 17.sp,
                modifier = if (hidden) Modifier.semantics { contentDescription = "${spokenLabel(label)} nascosto" } else Modifier)
        }
        actions()
    }
}
