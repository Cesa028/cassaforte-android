package it.cesa028.cassaforte.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.data.Generator

@Composable
fun Ico(icon: ImageVector, desc: String?, modifier: Modifier = Modifier, tint: Color = T.muted, size: Int = 22) =
    Icon(icon, desc, modifier.size(size.dp), tint)

/** Pulsante icona con area di tocco 48 dp e descrizione per i lettori di schermo. */
@Composable
fun IconAction(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color = T.muted, enabled: Boolean = true) {
    if (LocalInTopBar.current) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {      // bottone di vetro nella barra
        // Il cerchio è disegnato a parte: IconButton si allarga sempre a 48 dp e i cerchi vicini si toccherebbero.
        Box(Modifier.size(40.dp).glass(CircleShape, fallback = Color.Transparent))
        IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
            Icon(icon, desc, Modifier.size(21.dp), if (enabled) tint else tint.copy(alpha = .4f))
        }
    } else IconButton(onClick, Modifier.size(48.dp), enabled = enabled) { Icon(icon, desc, Modifier.size(22.dp), if (enabled) tint else tint.copy(alpha = .4f)) }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) =
    Button(onClick, modifier.heightIn(min = 52.dp).fillMaxWidth()
        .glass(RoundedCornerShape(Rad.md), tint = if (enabled || busy) T.accent else T.fill, fallback = if (enabled || busy) T.accent else T.fill),
        enabled = enabled && !busy, shape = RoundedCornerShape(Rad.md),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = T.onAccent,
            disabledContainerColor = Color.Transparent, disabledContentColor = if (busy) T.onAccent else T.muted)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = T.onAccent, strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.labelLarge)
    }

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, enabled: Boolean = true) =
    Button(onClick, modifier.heightIn(min = 52.dp).fillMaxWidth()
        .glass(RoundedCornerShape(Rad.md), tint = if (!enabled) T.fill else if (danger) T.errBg else T.accentSoft, fallback = if (!enabled) T.fill else if (danger) T.errBg else T.accentSoft),
        enabled = enabled, shape = RoundedCornerShape(Rad.md), elevation = null,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = if (danger) T.err else T.accentText,
            disabledContainerColor = Color.Transparent, disabledContentColor = T.muted)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = T.accentText)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, secret: Boolean = false,
          singleLine: Boolean = true, minLines: Int = 1, error: String? = null, keyboard: KeyboardType = KeyboardType.Text,
          mono: Boolean = false, trailing: (@Composable () -> Unit)? = null, supporting: String? = null,
          transform: VisualTransformation = VisualTransformation.None, placeholder: String? = null) {
    var shown by remember { mutableStateOf(false) }
    val kb = when {
        secret && keyboard == KeyboardType.Number -> KeyboardType.NumberPassword
        secret -> KeyboardType.Password
        else -> keyboard
    }
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = singleLine, minLines = minLines,
        isError = error != null,
        placeholder = placeholder?.let { { Text(it, color = T.muted) } },
        visualTransformation = if (secret && !shown) PasswordVisualTransformation() else transform,
        keyboardOptions = KeyboardOptions(keyboardType = kb, autoCorrectEnabled = !secret && keyboard == KeyboardType.Text),
        textStyle = MaterialTheme.typography.bodyLarge.let { if (mono) it.copy(fontFamily = Mono) else it },
        trailingIcon = if (secret || trailing != null) ({
            Row {
                trailing?.invoke()
                if (secret) IconAction(if (shown) Lu.EyeOff else Lu.Eye, if (shown) "Nascondi" else "Mostra", { shown = !shown })
            }
        }) else null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        shape = RoundedCornerShape(Rad.md),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = T.accent, unfocusedBorderColor = Color.Transparent, focusedContainerColor = T.surf, unfocusedContainerColor = T.surf,
            focusedLabelColor = T.accentText, unfocusedLabelColor = T.muted, cursorColor = T.accent,
            focusedTextColor = T.text, unfocusedTextColor = T.text, errorBorderColor = T.err, errorSupportingTextColor = T.err),
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().glass(RoundedCornerShape(Rad.md))
    Column(if (onClick != null) m.clickable(onClick = onClick) else m, content = content)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier.padding(start = Sp.s4, top = Sp.s5, bottom = Sp.s2), color = T.muted, fontSize = 13.sp, letterSpacing = .2.sp)

/** Separatore sottile come nelle liste di iOS, rientrato dal bordo sinistro della cella. */
@Composable
fun Divider(inset: androidx.compose.ui.unit.Dp = Sp.s4) =
    Box(Modifier.fillMaxWidth().padding(start = inset).height(.6.dp).background(T.border))

/** Barra superiore come su iOS: riga con «‹ Indietro» e le azioni, poi il titolo grande (34 nelle schede principali,
 *  28 nelle pagine aperte da lì). Rispetta la barra di stato (schermo a bordo pieno). */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, backLabel: String = "Indietro", actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(T.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Sp.s1), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) Row(Modifier.padding(start = Sp.s2).heightIn(min = 48.dp).padding(vertical = 3.dp)
                .glass(RoundedCornerShape(50), fallback = Color.Transparent).clickable(onClickLabel = backLabel, onClick = onBack)
                .semantics { role = Role.Button; contentDescription = backLabel }.padding(start = Sp.s1, end = Sp.s3),
                verticalAlignment = Alignment.CenterVertically) {
                Ico(Lu.ChevronLeft, null, tint = T.accentText, size = 28)
                Text(backLabel, color = T.accentText, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.weight(1f))
            CompositionLocalProvider(LocalInTopBar provides true) { actions() }
        }
        Text(title, Modifier.fillMaxWidth().padding(start = Sp.s4, end = Sp.s4, bottom = Sp.s2).semantics { heading() },
            style = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
            color = T.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Campo di ricerca grigio e arrotondato, come quello di iOS. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "Cerca") {
    androidx.compose.foundation.text.BasicTextField(value, onChange, modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = T.text),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(T.accent),
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search)) { inner ->
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).glass(RoundedCornerShape(Rad.md), fallback = T.fill).padding(start = Sp.s3),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s2)) {
            Ico(Lu.Search, null, tint = T.muted, size = 18)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(placeholder, color = T.muted, style = MaterialTheme.typography.bodyLarge)
                inner()
            }
            if (value.isNotEmpty()) IconAction(Lu.Close, "Cancella la ricerca", { onChange("") }) else Spacer(Modifier.width(Sp.s2))
        }
    }
}

/** Pillola di filtro: piena di blu quando è scelta (stato annunciato ai lettori di schermo). */
@Composable
fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 36.dp).glass(RoundedCornerShape(50), tint = if (selected) T.accent else T.glassTint, fallback = if (selected) T.accent else T.surf)
        .clickable(onClick = onClick).semantics { role = Role.Tab; this.selected = selected }.padding(horizontal = Sp.s4),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) T.onAccent else T.text, style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(Sp.s6), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(T.accentSoft), contentAlignment = Alignment.Center) {
            Ico(icon, null, tint = T.accent, size = 32)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = T.text, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = T.muted, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

/** Messaggio nella pagina: tipo errore, avviso, informazione o successo (mai affidato solo al colore: c'è sempre l'icona). */
@Composable
fun Banner(text: String, kind: String = "info", modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val (icon, fg, bg) = when (kind) {
        "error" -> Triple(Lu.Warning, T.err, T.errBg)
        "warn" -> Triple(Lu.Warning, T.warn, T.warnBg)
        "ok" -> Triple(Lu.CheckCircle, T.ok, T.accentSoft)
        else -> Triple(Lu.Info, T.accentText, T.accentSoft)
    }
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(Rad.md)).background(bg).padding(Sp.s3),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
        Ico(icon, null, tint = fg)
        Text(text, Modifier.weight(1f), color = T.text, style = MaterialTheme.typography.bodyMedium)
        action?.invoke()
    }
}

private val AvatarColors = listOf(0xFF0071E3, 0xFF30A46C, 0xFFE5484D, 0xFFF76B15, 0xFF8E4EC6, 0xFF0894B3, 0xFFD6409F, 0xFF6E56CF)

/** Icona del sito (PNG salvato cifrato nell'archivio) oppure iniziale su fondo colorato. */
@Composable
fun SiteIcon(title: String, png: ByteArray?, size: Int = 44) {
    val bmp = remember(png) { png?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(if (bmp != null) T.surf2 else Color(AvatarColors[(title.lowercase().hashCode() and 0x7fffffff) % AvatarColors.size])),
        contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, null, Modifier.size((size - 12).dp))
        else Text(title.trim().take(1).uppercase().ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size * .42).sp)
    }
}

@Composable
fun StrengthBar(password: String, modifier: Modifier = Modifier) {
    val s = Generator.strength(password)
    val color = when (s.score) { 0 -> T.err; 1 -> T.warn; 2 -> T.warn; 3 -> T.ok; 4 -> T.ok; else -> T.border }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Sp.s1)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Sp.s1)) {
            for (i in 0..4) Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= s.score) color else T.surf3))
        }
        if (s.score >= 0) Text("${s.label} · ${s.bits.toInt()} bit", color = T.muted, fontSize = 12.sp)
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) =
    AlertDialog(onDismissRequest = onDismiss, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(confirm, color = if (danger) T.err else T.accentText, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla", color = T.accentText) } })

/** Chiede la master password (per operazioni delicate). */
@Composable
fun PasswordPrompt(title: String, text: String, confirm: String, busy: Boolean, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(Sp.s3)) { Text(text); Field(pw, { pw = it }, "Master password", secret = true) } },
        confirmButton = { TextButton({ onConfirm(pw) }, enabled = pw.isNotEmpty() && !busy) { Text(confirm, color = T.accentText, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Annulla", color = T.accentText) } })
}

/** Etichetta dentro una frase: minuscola, ma le sigle (PIN, CVC) restano come sono. */
fun spokenLabel(label: String) = if (label.any { it.isLowerCase() }) label.lowercase() else label
