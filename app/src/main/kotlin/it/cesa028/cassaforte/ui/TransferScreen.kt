package it.cesa028.cassaforte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.TransferStep
import it.cesa028.cassaforte.net.Action
import it.cesa028.cassaforte.net.LanAddress
import it.cesa028.cassaforte.net.Protocol

/** «Trasferisci tra dispositivi»: elenco dei dispositivi in rete, confronto del codice, avanzamento ed esito. */
@Composable
fun TransferScreen(model: AppModel) {
    // Lo schermo che si spegne chiuderebbe il collegamento mentre si confrontano i codici.
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    when (val step = model.transferStep) {
        null -> Unit
        is TransferStep.Find -> FindPage(model, step.error)
        is TransferStep.Connecting -> StatusPage("Mi collego a ${step.name}…", null, onCancel = model::cancelTransfer)
        is TransferStep.Compare -> if (step.confirmed) StatusPage("Ora conferma su ${step.session.peer}", null, "Il codice è ${spaced(step.session.code)}.", model::cancelTransfer)
            else ComparePage(model, step)
        is TransferStep.Working -> StatusPage(if (step.session.sending) "Invio a ${step.session.peer}…" else "Ricevo da ${step.session.peer}…", step.progress, onCancel = model::cancelTransfer)
        is TransferStep.Done -> CenterPage {
            Ico(Lu.CheckCircle, null, tint = T.ok, size = 56)
            PageTitle("Fatto")
            Text("${step.peer} ha ricevuto l'archivio.", color = T.muted, textAlign = TextAlign.Center)
            PrimaryButton("Chiudi", model::closeTransfer)
        }
        is TransferStep.AskMaster -> AskMasterPage(model, step)
    }
}

private fun spaced(code: String) = code.take(3) + " " + code.drop(3)

@Composable
private fun PageTitle(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = T.text, textAlign = TextAlign.Center)

@Composable
private fun CenterPage(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(T.bg), Alignment.Center) {
    Column(Modifier.widthIn(max = 520.dp).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(Sp.s6),
        Arrangement.spacedBy(Sp.s4), Alignment.CenterHorizontally, content)
}

@Composable
private fun StatusPage(title: String, progress: Float?, text: String? = null, onCancel: () -> Unit) = CenterPage {
    PageTitle(title)
    if (text != null) Text(text, color = T.muted, textAlign = TextAlign.Center)
    if (progress == null) CircularProgressIndicator(color = T.accent) else LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = T.accent, trackColor = T.surf3)
    SecondaryButton("Annulla", onCancel)
}

@Composable
private fun FindPage(model: AppModel, error: String?) {
    var typing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Trasferisci tra dispositivi", model::closeTransfer)
        Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Sp.s4), Arrangement.spacedBy(Sp.s3)) {
            Text("Apri «Trasferisci tra dispositivi» anche sull'altro PC o telefono, collegato alla stessa rete Wi-Fi. Poi sceglilo qui sotto.", color = T.muted)
            if (error != null) Banner(error, "error")
            Panel {
                if (model.nearbyDevices.isEmpty()) Row(Modifier.fillMaxWidth().padding(Sp.s4), Arrangement.spacedBy(Sp.s3), Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = T.accent, strokeWidth = 2.dp)
                    Text("Sto cercando altri dispositivi…", color = T.muted)
                }
                model.nearbyDevices.forEachIndexed { i, d ->
                    if (i > 0) Divider()
                    Column(Modifier.fillMaxWidth().padding(Sp.s4), Arrangement.spacedBy(Sp.s3)) {
                        Row(Modifier, Arrangement.spacedBy(Sp.s3), Alignment.CenterVertically) {
                            Ico(Lu.Devices, null, tint = T.accent)
                            Text(d.name, Modifier.weight(1f), color = T.text, style = MaterialTheme.typography.titleMedium)
                        }
                        Actions(model.canSendVault, d.hasVault, d.name) { model.connectTo(d.addresses, d.name, it) }
                    }
                }
            }
            LinkButton("Non lo vedi? Scrivi il suo indirizzo", { typing = true })
            if (model.transferSelf.isNotEmpty()) Text("Questo telefono: ${model.transferSelf}", color = T.muted, fontSize = 13.sp)
            Text("La master password non viene mai inviata.", color = T.muted, fontSize = 13.sp)
            Spacer(Modifier.height(Sp.s4))
        }
    }
    if (typing) AddressDialog(model.canSendVault, { typing = false }) { address, action -> typing = false; model.connectTo(listOf(address), address.ip, action) }
}

@Composable
private fun Actions(canSend: Boolean, canReceive: Boolean, name: String, enabled: Boolean = true, onPick: (Action) -> Unit) {
    if (!canSend && !canReceive) Text("Nessun archivio da ricevere.", color = T.muted)
    else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Sp.s3)) {
        if (canSend) SecondaryButton("Invia", { onPick(Action.SEND) }, Modifier.weight(1f).semantics { contentDescription = "Invia l'archivio a $name" }, enabled = enabled)
        if (canReceive) SecondaryButton("Ricevi", { onPick(Action.RECEIVE) }, Modifier.weight(1f).semantics { contentDescription = "Ricevi l'archivio da $name" }, enabled = enabled)
    }
}

@Composable
private fun AddressDialog(canSend: Boolean, onClose: () -> Unit, onPick: (LanAddress, Action) -> Unit) {
    var text by remember { mutableStateOf("") }
    val address = Protocol.parseAddress(text)
    AlertDialog(onDismissRequest = onClose, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
        title = { Text("Indirizzo dell'altro dispositivo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                Text("Lo trovi in fondo alla stessa schermata sull'altro dispositivo.")
                Field(text, { text = it }, "Per esempio 192.168.1.20", keyboard = KeyboardType.Uri)
                Actions(canSend, true, "questo indirizzo", address != null) { a -> address?.let { onPick(it, a) } }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClose) { Text("Annulla", color = T.accentText) } })
}

@Composable
private fun ComparePage(model: AppModel, step: TransferStep.Compare) = CenterPage {
    val s = step.session
    val choose = model.canSendVault && !s.sending
    var merge by remember(s) { mutableStateOf(true) }
    PageTitle("È lo stesso codice?")
    Text("Confrontalo con quello che appare su ${s.peer}. Se è diverso, annulla.", color = T.muted, textAlign = TextAlign.Center)
    Panel {
        Text(spaced(s.code), Modifier.fillMaxWidth().padding(vertical = Sp.s6).semantics { contentDescription = "Codice " + s.code.toList().joinToString(" ") },
            color = T.text, fontSize = 44.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
    }
    if (choose) Panel {
        Column(Modifier.selectableGroup()) {
            Choice("Aggiungi solo le novità", "Tieni il tuo archivio e aggiungi quello che manca. Se una password è diversa, resta la più recente.", merge) { merge = true }
            Divider()
            Choice("Sostituisci tutto", "Usi solo l'archivio ricevuto, con la sua master password.", !merge) { merge = false }
        }
    }
    Banner(when {
        s.sending -> "${s.peer} riceverà una copia di questo archivio. Se ne ha già uno, si sceglie lì se aggiungere solo le novità o sostituirlo."
        choose -> "In tutti e due i casi l'archivio di adesso resta da parte: potrai ripristinarlo dalla schermata di blocco."
        else -> "Questo telefono riceverà l'archivio di ${s.peer}."
    })
    PrimaryButton("Sì, è uguale", { model.confirmTransfer(merge) })
    SecondaryButton("No, annulla", model::cancelTransfer)
}

@Composable
private fun Choice(title: String, text: String, selected: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(Sp.s3), Arrangement.spacedBy(Sp.s3), Alignment.CenterVertically) {
        RadioButton(selected, null, colors = RadioButtonDefaults.colors(selectedColor = T.accent))
        Column(Modifier.weight(1f)) {
            Text(title, color = T.text, fontWeight = FontWeight.SemiBold)
            Text(text, color = T.muted, fontSize = 13.sp)
        }
    }

@Composable
private fun AskMasterPage(model: AppModel, step: TransferStep.AskMaster) = CenterPage {
    var pw by remember { mutableStateOf("") }
    PageTitle("Master password dell'altro archivio")
    Text("L'archivio di ${step.peer} ha una master password diversa. Scrivila per leggere le novità: si usa solo adesso e la tua non cambia.",
        color = T.muted, textAlign = TextAlign.Center)
    Field(pw, { pw = it }, "Master password", secret = true, error = step.error)
    PrimaryButton("Aggiungi le novità", { model.mergeReceivedWith(pw) }, enabled = pw.isNotEmpty(), busy = step.busy)
    SecondaryButton("Annulla", model::closeTransfer)
}
