package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.data.BiometricVault

@Composable
private fun Logo(size: Int = 72) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)).background(T.accent), contentAlignment = Alignment.Center) {
        Ico(Lu.Lock, null, tint = T.onAccent, size = size / 2)
    }
}

/** Primo avvio: crea un archivio nuovo oppure importa quello del PC. */
@Composable
fun WelcomeScreen(model: AppModel, onImport: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val err = when {
        pw.isNotEmpty() && pw.length < 10 -> "Almeno 10 caratteri."
        pw2.isNotEmpty() && pw != pw2 -> "Le due password non coincidono."
        else -> null
    }
    Column(Modifier.fillMaxSize().background(T.bg).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(Sp.s6),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sp.s4)) {
        Spacer(Modifier.height(Sp.s6))
        Logo(88)
        Text("Cassaforte", style = MaterialTheme.typography.headlineMedium, color = T.text)
        Text("Le tue password, cifrate sul telefono. Nessun account, nessun cloud.", color = T.muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Sp.s2))
        if (!creating) {
            PrimaryButton("Crea un nuovo archivio", { creating = true })
            SecondaryButton("Ricevi da un altro dispositivo", { model.openTransfer() })
            LinkButton("Importa da un file", onImport)
            Banner("Hai già Cassaforte sul PC o su un altro telefono? Ricevi l'archivio attraverso la rete Wi-Fi: si apre con la stessa master password.")
        } else {
            Banner("La master password non si può recuperare: se la dimentichi serve la chiave di recupero che ti mostro subito dopo.", "warn")
            Field(pw, { pw = it }, "Master password (almeno 10 caratteri)", secret = true)
            Field(pw2, { pw2 = it }, "Ripeti la master password", secret = true, error = err)
            StrengthBar(pw, Modifier.fillMaxWidth())
            PrimaryButton("Crea archivio", { model.createVault(pw) }, enabled = pw.length >= 10 && pw == pw2, busy = model.busy)
            LinkButton("Indietro", { creating = false; pw = ""; pw2 = "" })
        }
    }
}

@Composable
fun UnlockScreen(model: AppModel, activity: FragmentActivity?, onImport: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    val bioOn = remember(model.phase, model.bioEnabled) { activity != null && model.bio.enabled && model.bio.available(activity) }
    fun bioUnlock() {
        val a = activity ?: return
        model.externalUiOpen = false
        model.bioPrompting = true
        model.bio.unlock(a) { master, msg ->
            model.bioPromptDone()
            if (master != null) model.unlock(master, viaBio = true) else if (msg != null) model.toast(msg, true)
        }
    }
    // All'apertura dell'app (avvio o ritorno dallo sfondo) la finestra dell'impronta/volto parte da sola, una volta.
    androidx.lifecycle.compose.LifecycleResumeEffect(bioOn) {
        if (bioOn && model.autoBioArmed && !model.busy) { model.autoBioArmed = false; bioUnlock() }
        onPauseOrDispose { }
    }
    Column(Modifier.fillMaxSize().background(T.bg).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(Sp.s6),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sp.s4)) {
        Spacer(Modifier.height(Sp.s6))
        Logo()
        Text("Cassaforte è bloccata", style = MaterialTheme.typography.titleLarge, color = T.text)
        Field(pw, { pw = it }, "Master password", secret = true, error = model.unlockError)
        PrimaryButton("Sblocca", { model.unlock(pw); pw = "" }, enabled = pw.isNotEmpty(), busy = model.busy)
        if (bioOn) SecondaryButton("Sblocca con impronta o volto", { bioUnlock() })
        LinkButton("Password dimenticata?", { forgot = true })
        LinkButton("Importa un altro archivio", { confirmImport = true })
        if (model.hasReplaced) LinkButton("Ripristina l'archivio sostituito", { confirmRestore = true })
    }
    if (forgot) ForgotDialog(model, onDismiss = { forgot = false })
    if (confirmImport) ConfirmDialog("Sostituire l'archivio?",
        "L'archivio di questo telefono viene sostituito da quello che scegli e lo sblocco biometrico si disattiva. " +
            "Quello attuale resta da parte: potrai ripristinarlo da qui.", "Scegli il file",
        { confirmImport = false; onImport() }, { confirmImport = false })
    if (confirmRestore) ConfirmDialog("Ripristinare l'archivio precedente?",
        "Torna l'archivio che c'era prima dell'ultimo import, con la sua master password. Quello attuale viene sostituito.", "Ripristina",
        { confirmRestore = false; model.restoreReplaced() }, { confirmRestore = false }, danger = true)
}

@Composable
private fun ForgotDialog(model: AppModel, onDismiss: () -> Unit) {
    var rk by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    if (!model.hasRecovery) {
        AlertDialog(onDismissRequest = onDismiss, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
            title = { Text("Nessuna chiave di recupero") },
            text = { Text("Questo archivio non contiene una chiave di recupero. Senza la master password i dati non sono recuperabili.") },
            confirmButton = { TextButton(onDismiss) { Text("Ho capito", color = T.accentText) } })
        return
    }
    val err = when {
        pw.isNotEmpty() && pw.length < 10 -> "Almeno 10 caratteri."
        pw2.isNotEmpty() && pw != pw2 -> "Le due password non coincidono."
        else -> null
    }
    AlertDialog(onDismissRequest = { if (!model.busy) onDismiss() }, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        title = { Text("Password dimenticata") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Text("Inserisci la chiave di recupero (30 caratteri, la trovi dove l'hai salvata) e scegli una nuova master password.")
                Field(rk, { rk = it.uppercase() }, "Chiave di recupero", mono = true, singleLine = false, minLines = 2)
                Field(pw, { pw = it }, "Nuova master password", secret = true)
                Field(pw2, { pw2 = it }, "Ripeti la nuova master password", secret = true, error = err)
            }
        },
        confirmButton = {
            TextButton({ model.resetWithRecovery(rk, pw) { ok -> if (ok) onDismiss() } },
                enabled = rk.isNotBlank() && pw.length >= 10 && pw == pw2 && !model.busy) {
                if (model.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Reimposta", color = T.accentText, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !model.busy) { Text("Annulla", color = T.accentText) } })
}

/** La chiave di recupero si vede una volta sola: l'utente deve confermare di averla salvata. */
@Composable
fun RecoveryKeyDialog(key: String, onCopy: (String) -> Unit, onDone: () -> Unit) {
    var saved by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = {}, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        title = { Text("La tua chiave di recupero") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Text("Se dimentichi la master password, solo questa chiave riapre l'archivio. Scrivila su carta o salvala fuori dal telefono: non la mostrerò più.")
                // 3 gruppi per riga: un gruppo non va mai spezzato a metà
                Text(key.split("-").chunked(3).joinToString("\n") { it.joinToString("-") }, Modifier.fillMaxWidth().clip(RoundedCornerShape(Rad.md)).background(T.surf2).padding(Sp.s4),
                    fontFamily = Mono, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = T.text, textAlign = TextAlign.Center, lineHeight = 28.sp)
                SecondaryButton("Copia (si cancella dopo 30 s)", { onCopy(key) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(saved, { saved = it }, colors = CheckboxDefaults.colors(checkedColor = T.accent))
                    Text("L'ho salvata in un posto sicuro", Modifier.weight(1f), color = T.text)
                }
            }
        },
        confirmButton = { TextButton(onDone, enabled = saved) { Text("Continua", color = if (saved) T.accentText else T.muted, fontWeight = FontWeight.SemiBold) } })
}

/**
 * Proposta di sblocco biometrico: dopo la creazione dell'archivio o il primo sblocco con password (una volta sola),
 * oppure dalle Impostazioni se il telefono ha sia l'impronta sia il volto. Mostra solo i metodi che il telefono offre.
 */
@Composable
fun BioOfferDialog(model: AppModel, activity: FragmentActivity) {
    val master = model.bioOffer ?: return
    val kinds = remember(master) { model.bio.kinds(activity) }
    if (kinds.isEmpty()) { LaunchedEffect(master) { model.bioOffer = null }; return }
    val fromSettings = model.screen == it.cesa028.cassaforte.Screen.Settings
    val both = kinds.size > 1
    val face = kinds.first() == BiometricVault.Kind.FACE
    fun pick(f: Boolean) { model.bioOffer = null; model.enableBio(activity, master, f) }
    fun later() {
        model.bioOffer = null; model.prefs.bioAsked = true
        if (!fromSettings) model.toast("Puoi attivarlo quando vuoi da Impostazioni › Sicurezza.")
    }
    AlertDialog(onDismissRequest = { later() }, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        icon = { Ico(Lu.Fingerprint, null, tint = T.accent, size = 32) },
        title = { Text(when { both -> "Sbloccare con impronta o volto?"; face -> "Sbloccare con il volto?"; else -> "Sbloccare con l'impronta?" }, textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Text("Così non dovrai scrivere la master password ogni volta che apri Cassaforte. La master password resta valida e servirà se cambi le impronte o il volto registrati.")
                if (both) Text("L'impronta è la scelta più sicura: Android libera la chiave solo dopo aver riconosciuto il dito. Con il volto il controllo è fatto dall'app.", fontSize = 13.sp, color = T.muted)
                else if (face) Text("Il controllo del volto è fatto dall'app: protegge da chi prende il telefono sbloccato.", fontSize = 13.sp, color = T.muted)
                Spacer(Modifier.height(Sp.s1))
                if (both) {
                    PrimaryButton("Usa l'impronta", { pick(false) }, Modifier.fillMaxWidth())
                    SecondaryButton("Usa il volto", { pick(true) }, Modifier.fillMaxWidth())
                } else PrimaryButton(if (face) "Attiva il volto" else "Attiva l'impronta", { pick(face) }, Modifier.fillMaxWidth())
                LinkButton(if (fromSettings) "Annulla" else "Non ora", { later() }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {})
}
