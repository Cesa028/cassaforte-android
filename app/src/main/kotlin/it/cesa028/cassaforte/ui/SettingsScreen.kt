package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.data.UpdateNotifier
import it.cesa028.cassaforte.Screen

interface FileActions {
    fun importVault()
    fun exportVault(backup: Boolean)
}

@Composable
private fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, current: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { open = true }.padding(horizontal = Sp.s4, vertical = Sp.s2), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = T.text)
        Text(options.firstOrNull { it.first == current }?.second.orEmpty(), color = T.accentText)
        Ico(Lu.ChevronRight, null, Modifier.padding(start = Sp.s1), size = 18)
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, containerColor = T.surf, titleContentColor = T.text,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (v, label) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onSelect(v); open = false }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(v == current, { onSelect(v); open = false }, colors = RadioButtonDefaults.colors(selectedColor = T.accent))
                        Text(label, color = T.text)
                    }
                }
            }
        }, confirmButton = {}, dismissButton = { TextButton({ open = false }) { Text("Chiudi", color = T.accentText) } })
}

@Composable
private fun ActionRow(title: String, supporting: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = Sp.s4, vertical = Sp.s3), verticalArrangement = Arrangement.Center) {
        Text(title, color = if (danger) T.err else T.text)
        if (supporting != null) Text(supporting, color = T.muted, fontSize = 13.sp)
    }
}

@Composable
fun SettingsScreen(model: AppModel, activity: FragmentActivity?, files: FileActions, copy: (String, String) -> Unit) {
    val p = model.prefs
    var autolock by remember { mutableIntStateOf(p.autolockMin) }
    var bgLock by remember { mutableIntStateOf(p.backgroundLockSec) }
    var clip by remember { mutableIntStateOf(p.clipClearSec) }
    var icons by remember { mutableStateOf(p.showIcons) }
    var updates by remember { mutableStateOf(p.checkUpdates) }
    val bioOn = model.bioEnabled
    // Si ricalcola a ogni ritorno nell'app: l'utente può aver appena cambiato le impostazioni dell'impronta.
    var resumes by remember { mutableIntStateOf(0) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumes++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    // «Gestisci l'app se inutilizzata»: un'app non può spegnerla da sola, può solo leggerne lo stato e aprire la pagina di sistema.
    var unused by remember { mutableIntStateOf(androidx.core.content.UnusedAppRestrictionsConstants.ERROR) }
    androidx.compose.runtime.LaunchedEffect(resumes) {
        if (activity != null) {
            val f = androidx.core.content.PackageManagerCompat.getUnusedAppRestrictionsStatus(activity)
            f.addListener({ unused = runCatching { f.get() }.getOrDefault(androidx.core.content.UnusedAppRestrictionsConstants.ERROR) },
                androidx.core.content.ContextCompat.getMainExecutor(activity))
        }
    }
    val bioWhy = remember(resumes) { if (activity == null) "Non disponibile." else model.bio.unavailableReason(activity) }
    val bioAvail = bioWhy == null
    var dialog by remember { mutableStateOf<String?>(null) }
    var newPw by remember { mutableStateOf("") }
    var newPw2 by remember { mutableStateOf("") }
    var confirmImport by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Impostazioni", if (model.onTabRoot) null else ({ model.back() }))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).bottomInset(Sp.s4).padding(horizontal = Sp.s4)) {
            SectionLabel("Aspetto", Modifier.padding(start = 0.dp))
            Panel {
                ChoiceRow("Tema", listOf("system" to "Come il sistema", "light" to "Chiaro", "dark" to "Scuro"), model.theme) { model.chooseTheme(it) }
                Divider()
                val canGlass = android.os.Build.VERSION.SDK_INT >= 31
                SwitchRow("Effetto vetro", model.glass && canGlass, enabled = canGlass,
                    supporting = if (canGlass) "Superfici traslucide e barra sfocata. Spento: colori pieni, più contrasto."
                    else "Serve Android 12 o successivo: qui l'app usa colori pieni.") { model.chooseGlass(it) }
            }

            SectionLabel("Sicurezza", Modifier.padding(start = 0.dp))
            Panel {
                ChoiceRow("Blocca dopo inattività", listOf(1 to "1 minuto", 2 to "2 minuti", 5 to "5 minuti", 10 to "10 minuti", 15 to "15 minuti", 0 to "Mai"), autolock) { autolock = it; p.autolockMin = it }
                Divider()
                ChoiceRow("Blocca se esco dall'app", listOf(0 to "Subito", 30 to "Dopo 30 secondi", 60 to "Dopo 1 minuto", 300 to "Dopo 5 minuti", 900 to "Dopo 15 minuti"), bgLock) { bgLock = it; p.backgroundLockSec = it }
                Divider()
                ChoiceRow("Svuota gli appunti dopo", listOf(15 to "15 secondi", 30 to "30 secondi", 60 to "1 minuto", 0 to "Mai"), clip) { clip = it; p.clipClearSec = it }
                Divider()
                SwitchRow("Sblocco con impronta o volto", bioOn, enabled = bioAvail || bioOn,
                    supporting = if (!bioAvail && !bioOn) bioWhy else "La master password resta cifrata nel Keystore di Android.") { want ->
                    if (!want) model.disableBio() else dialog = "bio"
                }
                Divider()
                ActionRow("Cambia la master password") { dialog = "change" }
                Divider()
                ActionRow("Nuova chiave di recupero", "La vecchia smette di funzionare.") { dialog = "newrk" }
            }

            SectionLabel("Archivio", Modifier.padding(start = 0.dp))
            Panel {
                ActionRow("Trasferisci tra dispositivi", "Invia o ricevi l'archivio da un altro PC o telefono nella stessa rete.") { model.openTransfer() }
                Divider()
                ActionRow("Importa un archivio", "Dal PC o da un backup. Sostituisce quello di questo telefono.") { confirmImport = true }
                Divider()
                ActionRow("Esporta l'archivio", "Salva «cassaforte.vault» per portarlo sul PC.") { files.exportVault(false) }
                Divider()
                ActionRow("Backup con data", "Una copia cifrata con la data di oggi nel nome.") { files.exportVault(true) }
            }
            Text("Nessun cloud: l'archivio passa direttamente da un dispositivo all'altro, e solo quando lo chiedi tu. Il file è sempre cifrato con la tua master password.", Modifier.padding(Sp.s2), color = T.muted, fontSize = 13.sp)

            SectionLabel("Rete", Modifier.padding(start = 0.dp))
            Panel {
                SwitchRow("Icone dei siti", icons, supporting = "Si scaricano dal sito stesso e restano cifrate nell'archivio.") { icons = it; p.showIcons = it; if (it) model.refreshIcons() }
                Divider()
                SwitchRow("Cerca aggiornamenti all'apertura", updates,
                    supporting = "A ogni apertura controlla su GitHub, senza inviare dati. Se c'è una versione nuova ricevi una notifica.") {
                    updates = it; p.checkUpdates = it
                    if (!it) cancelUpdateNotice(model) else { p.lastUpdateCheck = 0; model.maybeCheckUpdates() }
                }
                if (updates && activity != null) {
                    val notifOk = remember(resumes) { UpdateNotifier.allowed(activity) }
                    if (!notifOk) {
                        Divider()
                        ActionRow("Notifiche disattivate", "Per ricevere l'avviso degli aggiornamenti, attivale nelle impostazioni di Android.") {
                            model.externalUiOpen = true
                            runCatching {
                                activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, activity.packageName))
                            }.onFailure { model.externalUiOpen = false }
                        }
                    }
                }
            }

            SectionLabel("Altro", Modifier.padding(start = 0.dp))
            Panel {
                if (activity != null && unused >= androidx.core.content.UnusedAppRestrictionsConstants.DISABLED) {
                    val on = unused != androidx.core.content.UnusedAppRestrictionsConstants.DISABLED
                    ActionRow("Gestisci l'app se inutilizzata: " + if (on) "attiva" else "disattivata",
                        if (on) "Se non apri Cassaforte per qualche mese, Android può sospenderla. Tocca e disattiva l'opzione nella pagina del telefono."
                        else "Android non sospenderà Cassaforte anche se resta inutilizzata a lungo.") {
                        runCatching {
                            model.externalUiOpen = true
                            activity.startActivity(androidx.core.content.IntentCompat.createManageUnusedAppRestrictionsIntent(activity, activity.packageName))
                        }.onFailure { model.externalUiOpen = false; model.toast("Apri Impostazioni › App › Cassaforte e disattiva «Gestisci l'app se inutilizzata».", true) }
                    }
                    Divider()
                }
                ActionRow("Informazioni, licenza e aggiornamenti") { model.go(Screen.About) }
            }
            Spacer(Modifier.height(Sp.s6))
        }
    }

    if (confirmImport) ConfirmDialog("Sostituire l'archivio?", "L'archivio attuale di questo telefono viene sostituito da quello scelto (ne resta una copia di sicurezza interna). Per aprirlo servirà la sua master password.",
        "Scegli il file", { confirmImport = false; files.importVault() }, { confirmImport = false }, danger = true)

    when (dialog) {
        "bio" -> PasswordPrompt("Attiva lo sblocco biometrico", "Conferma la master password: verrà conservata cifrata e sbloccata solo con la tua impronta o il tuo volto.", "Continua", model.busy, onConfirm = { pw ->
            model.verifyMaster(pw) { ok ->
                if (!ok) model.toast("Master password errata.", true)
                else activity?.let { a ->
                    val kinds = model.bio.kinds(a)
                    // Impronta e volto entrambi presenti: la scelta la fa la finestra comune (BioOfferDialog).
                    if (kinds.size > 1) model.bioOffer = pw
                    else model.enableBio(a, pw, face = kinds.firstOrNull() == it.cesa028.cassaforte.data.BiometricVault.Kind.FACE)
                }
            }
            dialog = null
        }, onDismiss = { dialog = null })
        "newrk" -> PasswordPrompt("Nuova chiave di recupero", "Conferma la master password. Genererò una nuova chiave e quella vecchia non varrà più.", "Genera", model.busy,
            onConfirm = { pw -> model.newRecoveryKey(pw) { ok -> if (ok) dialog = null } }, onDismiss = { dialog = null })
        "change" -> AlertDialog(onDismissRequest = { if (!model.busy) dialog = null }, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
            title = { Text("Cambia la master password") },
            text = {
                var cur by remember { mutableStateOf("") }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                    Field(cur, { cur = it; newPw = newPw }, "Password attuale", secret = true)
                    Field(newPw, { newPw = it }, "Nuova master password (almeno 10 caratteri)", secret = true)
                    Field(newPw2, { newPw2 = it }, "Ripeti la nuova password", secret = true,
                        error = if (newPw2.isNotEmpty() && newPw != newPw2) "Le due password non coincidono." else null)
                    StrengthBar(newPw, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(0.dp))
                    TextButton({ model.changeMaster(cur, newPw) { ok -> if (ok) { dialog = null; newPw = ""; newPw2 = "" } } },
                        enabled = cur.isNotEmpty() && newPw.length >= 10 && newPw == newPw2 && !model.busy) {
                        if (model.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Cambia password", color = T.accentText)
                    }
                }
            }, confirmButton = {}, dismissButton = { TextButton({ dialog = null; newPw = ""; newPw2 = "" }, enabled = !model.busy) { Text("Annulla", color = T.accentText) } })
    }
}

private fun cancelUpdateNotice(model: AppModel) = UpdateNotifier.cancel(model.getApplication())
