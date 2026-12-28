package it.cesa028.cassaforte

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.cesa028.cassaforte.crypto.*
import it.cesa028.cassaforte.data.BiometricVault
import it.cesa028.cassaforte.data.ClipboardGuard
import it.cesa028.cassaforte.data.Prefs
import it.cesa028.cassaforte.data.UpdateNotifier
import it.cesa028.cassaforte.data.readUpTo
import it.cesa028.cassaforte.net.Action
import it.cesa028.cassaforte.net.Device
import it.cesa028.cassaforte.net.Favicons
import it.cesa028.cassaforte.net.LanAddress
import it.cesa028.cassaforte.net.Nearby
import it.cesa028.cassaforte.net.Protocol
import it.cesa028.cassaforte.net.Session
import it.cesa028.cassaforte.net.SiteUrl
import it.cesa028.cassaforte.net.Transfer
import it.cesa028.cassaforte.net.TransferEvents
import it.cesa028.cassaforte.net.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class Phase { Loading, NoVault, Locked, Unlocked }

sealed interface Screen {
    data object Home : Screen
    data object Cards : Screen
    data class Detail(val id: String) : Screen
    /** `cardType` (credit, debit, bancomat) solo per una carta nuova; una carta esistente si riconosce dalla voce. */
    data class Edit(val id: String?, val cardType: String? = null) : Screen
    data object Generator : Screen
    data object Settings : Screen
    data object About : Screen
}

data class Toast(val text: String, val error: Boolean = false, val action: String? = null, val onAction: (() -> Unit)? = null)

/** Schermata «Trasferisci tra dispositivi». */
sealed interface TransferStep {
    data class Find(val error: String? = null) : TransferStep
    data class Connecting(val name: String) : TransferStep
    data class Compare(val session: Session, val confirmed: Boolean = false) : TransferStep
    data class Working(val session: Session, val progress: Float = 0f) : TransferStep
    data class Done(val peer: String) : TransferStep
    /** Da unire, ma l'archivio ricevuto ha un'altra master password: va scritta qui. */
    class AskMaster(val peer: String, val bytes: ByteArray, val error: String? = null, val busy: Boolean = false) : TransferStep
}

class AppModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val clipboard = ClipboardGuard(app)
    val bio = BiometricVault(prefs)
    private val vault = Vault(File(app.filesDir, "cassaforte.vault"))
    private val mutex = Mutex()

    var phase by mutableStateOf(Phase.Loading); private set
    var entries by mutableStateOf<List<Entry>>(emptyList()); private set
    var iconsVersion by mutableStateOf(0); private set
    var busy by mutableStateOf(false); private set
    var unlockError by mutableStateOf<String?>(null); private set
    var recoveryKeyToShow by mutableStateOf<String?>(null)
    var hasRecovery by mutableStateOf(false); private set
    var theme by mutableStateOf(prefs.theme); private set
    var update by mutableStateOf<Updater.Update?>(null); private set
    var updateStatus by mutableStateOf<String?>(null); private set
    var updateProgress by mutableStateOf<Float?>(null); private set
    /** Stato visibile dello sblocco biometrico (le impostazioni e la schermata di blocco lo osservano). */
    var bioEnabled by mutableStateOf(bio.enabled); private set
    /** Master appena confermata, in attesa che l'utente risponda alla proposta di sblocco biometrico. */
    var bioOffer by mutableStateOf<String?>(null)
    val stack = mutableStateListOf<Screen>(Screen.Home)
    private val toastChannel = Channel<Toast>(Channel.BUFFERED)
    val toasts = toastChannel.receiveAsFlow()

    /** Vero mentre è aperto un selettore di file di sistema: l'app passa in secondo piano ma non va bloccata. */
    var externalUiOpen = false
    private var lastActivity = System.currentTimeMillis()
    private var backgroundSince = 0L
    private var failed = 0
    private var iconJob: Job? = null
    private var updateJob: Job? = null
    /** Notifica d'aggiornamento toccata con l'archivio bloccato: si apre Informazioni subito dopo lo sblocco. */
    private var pendingOpenUpdate = false
    /** Dopo il primo sblocco, se serve, si chiede il permesso per le notifiche (Android 13+). */
    var askNotifications by mutableStateOf(false)

    init {
        refreshPhase()
        viewModelScope.launch {
            while (true) { delay(5000); checkAutoLock() }
        }
    }

    private fun refreshPhase() {
        phase = if (vault.exists) Phase.Locked else Phase.NoVault
        hasRecovery = vault.exists && vault.hasRecoveryWrap()
    }

    fun toast(text: String, error: Boolean = false, action: String? = null, onAction: (() -> Unit)? = null) {
        toastChannel.trySend(Toast(text, error, action, onAction))
    }

    // ---- navigazione ----
    val screen: Screen get() = stack.last()
    fun go(s: Screen) { stack.add(s) }
    fun back(): Boolean { if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }; return false }
    fun resetNav() { stack.clear(); stack.add(Screen.Home) }
    /** Schede della barra in basso: ognuna è la radice della propria pila. */
    val tabs = listOf(Screen.Home, Screen.Cards, Screen.Generator, Screen.Settings)
    val onTabRoot: Boolean get() = stack.size == 1 && stack[0] in tabs
    fun tab(s: Screen) { if (stack.size != 1 || stack[0] != s) { stack.clear(); stack.add(s) } }

    // ---- blocco automatico ----
    fun touch() { lastActivity = System.currentTimeMillis() }

    /** Fuori dall'app per una finestra di sistema aperta da noi (selettore file, impostazioni): tolleranza, ma con un tetto. */
    private var externalAway = false
    private fun awayLimitMs() = (if (externalAway) maxOf(prefs.backgroundLockSec, EXTERNAL_UI_GRACE_SEC) else prefs.backgroundLockSec) * 1000L

    private fun checkAutoLock() {
        if (phase != Phase.Unlocked) return
        val now = System.currentTimeMillis()
        if (backgroundSince != 0L) {
            if (now - backgroundSince >= awayLimitMs()) lock()
        } else if (prefs.autolockMin > 0 && now - lastActivity >= prefs.autolockMin * 60_000L &&
            (!externalUiOpen || now - lastActivity >= EXTERNAL_UI_GRACE_SEC * 1000L)) lock()
    }

    fun onAppStopped() {
        closeTransfer()
        if (phase != Phase.Unlocked) return
        // Si registra sempre l'uscita: anche da una finestra esterna l'utente può premere Home e andarsene.
        backgroundSince = System.currentTimeMillis()
        externalAway = externalUiOpen
        if (!externalUiOpen && prefs.backgroundLockSec == 0) lock()
    }

    fun onAppStarted() {
        // Non si riarma se si torna dalla finestra biometrica appena chiusa (altrimenti si riaprirebbe all'infinito).
        if (!bioPrompting && System.currentTimeMillis() - bioPromptEnded > 1500) autoBioArmed = true
        if (backgroundSince != 0L) {
            val away = System.currentTimeMillis() - backgroundSince
            val limit = awayLimitMs()
            backgroundSince = 0L
            if (phase == Phase.Unlocked && away >= limit) lock()
        }
        externalUiOpen = false; externalAway = false
        touch()
        maybeCheckUpdates()
    }

    fun enableBio(activity: androidx.fragment.app.FragmentActivity, master: String, face: Boolean) {
        prefs.bioAsked = true
        bio.enable(activity, master, face) { ok, msg ->
            bioEnabled = bio.enabled
            if (ok) toast(msg ?: if (face) "Sblocco con il volto attivato." else "Sblocco con l'impronta attivato.", msg != null)
            else if (msg != null) toast(msg, true)
        }
    }

    fun disableBio() { bio.disable(); bioEnabled = false }

    fun refreshBio() { bioEnabled = bio.enabled }

    /** Vero all'avvio e a ogni ritorno nell'app: la schermata di blocco può aprire da sola la finestra biometrica. */
    var autoBioArmed = true
    /** Vero mentre è aperta la finestra biometrica: su alcuni telefoni manda l'app in secondo piano. */
    var bioPrompting = false
    private var bioPromptEnded = 0L
    fun bioPromptDone() { bioPrompting = false; bioPromptEnded = System.currentTimeMillis() }

    /** Dopo creazione o sblocco con password: propone una volta lo sblocco biometrico. */
    private fun offerBio(master: String) {
        if (!bio.enabled && !prefs.bioAsked) bioOffer = master
    }

    fun lock() {
        closeTransfer()
        bioOffer = null
        clipboard.clearNow()
        iconJob?.cancel()
        vault.lock()
        entries = emptyList()
        recoveryKeyToShow = null
        backgroundSince = 0L
        resetNav()
        if (phase == Phase.Unlocked) phase = Phase.Locked
    }

    // ---- archivio ----
    private fun fail(e: Throwable): String = when (e) {
        is WrongRecoveryKey -> "Chiave di recupero non corretta."
        is WrongPassword -> "Master password errata."
        is VaultException -> e.message ?: "Operazione non riuscita."
        is java.io.IOException -> "Non riesco a leggere o scrivere il file dell'archivio."
        else -> "Qualcosa è andato storto."
    }

    private fun opened() {
        entries = vault.entries.toList(); phase = Phase.Unlocked; unlockError = null; failed = 0
        hasRecovery = vault.recoveryKey != null
        touch(); resetNav(); refreshIcons()
        if (pendingOpenUpdate) { pendingOpenUpdate = false; go(Screen.About) } else if (update != null) announceUpdate()
        if (prefs.checkUpdates && !prefs.notifAsked && android.os.Build.VERSION.SDK_INT >= 33 &&
            !UpdateNotifier.allowed(getApplication())) askNotifications = true
        maybeCheckUpdates()
    }

    fun createVault(master: String) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            mutex.withLock { vault.create(master) }
            recoveryKeyToShow = vault.recoveryKey
            opened()
            offerBio(master)
        } catch (e: Throwable) { toast(fail(e), true) } finally { busy = false }
    }

    fun unlock(master: String, viaBio: Boolean = false) = viewModelScope.launch(Dispatchers.Default) {
        busy = true; unlockError = null
        try {
            mutex.withLock { vault.unlock(master) }
            opened()
            if (!viaBio) offerBio(master)
        } catch (e: WrongPassword) {
            failed++
            unlockError = if (viaBio) "Master password cambiata: inseriscila e riattiva lo sblocco biometrico." else "Master password errata."
            if (viaBio) disableBio()
            delay(minOf(failed, 6) * 700L)           // breve pausa crescente dopo ogni errore
        } catch (e: Throwable) { unlockError = fail(e) } finally { busy = false }
    }

    fun resetWithRecovery(rk: String, newMaster: String, onDone: (Boolean) -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            mutex.withLock { vault.resetWithRecovery(rk, newMaster) }
            disableBio()
            opened(); toast("Fatto: da ora vale la nuova master password."); onDone(true)
        } catch (e: Throwable) { toast(fail(e), true); onDone(false) } finally { busy = false }
    }

    private fun persist(block: () -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        try {
            mutex.withLock { block() }
            entries = vault.entries.toList()
        } catch (e: Throwable) { toast(fail(e), true); entries = vault.entries.toList() }
    }

    fun saveEntry(e: Entry, isNew: Boolean) {
        persist { if (isNew) vault.add(e) else vault.update(e) }
        refreshIcons()
        toast(when { e.isCard && isNew -> "Carta aggiunta."; e.isCard -> "Carta salvata."; isNew -> "Voce aggiunta."; else -> "Modifiche salvate." })
    }

    fun deleteEntry(id: String) {
        val removed = entries.firstOrNull { it.id == id } ?: return
        val index = entries.indexOf(removed)
        persist { vault.remove(id) }
        toast("«${removed.title.ifBlank { "Senza nome" }}» eliminata.", action = "Annulla") { persist { vault.insert(index, removed) } }
    }

    fun toggleFav(e: Entry) = persist { vault.update(e.copy(fav = !e.fav)) }

    fun toggleCodeUsed(entryId: String, accountId: String, codeIndex: Int) {
        val e = entries.firstOrNull { it.id == entryId } ?: return
        persist {
            vault.update(e.copy(accounts = e.accounts.map { a ->
                if (a.id != accountId) a else a.copy(codes = a.codes.mapIndexed { i, c -> if (i == codeIndex) c.copy(used = !c.used) else c })
            }))
        }
    }

    fun changeMaster(current: String, new: String, onDone: (Boolean) -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            mutex.withLock {
                if (!vault.verify(current)) throw WrongPassword("La master password attuale non è corretta.")
                vault.changeMaster(new)
            }
            disableBio()
            toast("Master password cambiata. Lo sblocco biometrico va riattivato."); onDone(true)
        } catch (e: Throwable) { toast(fail(e), true); onDone(false) } finally { busy = false }
    }

    fun newRecoveryKey(current: String, onDone: (Boolean) -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            val rk = mutex.withLock {
                if (!vault.verify(current)) throw WrongPassword("La master password non è corretta.")
                vault.newRecoveryKey()
            }
            hasRecovery = true; recoveryKeyToShow = rk; disableBio(); onDone(true)
        } catch (e: Throwable) { toast(fail(e), true); onDone(false) } finally { busy = false }
    }

    fun verifyMaster(master: String, onResult: (Boolean) -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        val ok = try { mutex.withLock { vault.verify(master) } } catch (e: Throwable) { false } finally { busy = false }
        // Il risultato torna sul thread principale: chi lo riceve può aprire finestre (es. il prompt biometrico).
        kotlinx.coroutines.withContext(Dispatchers.Main) { onResult(ok) }
    }

    // ---- importa / esporta (selettore file di sistema: nessun cloud, nessun account) ----
    fun importVault(uri: Uri) = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            val ctx = getApplication<Application>()
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readUpTo(VaultFormat.MAX_FILE.toInt() + 1) }
                ?: throw java.io.IOException()
            if (bytes.size > VaultFormat.MAX_FILE) throw CorruptVault("Il file è troppo grande per essere un archivio.")
            VaultFormat.validateFile(bytes)
            mutex.withLock {
                if (vault.unlocked) vault.lock()
                // L'archivio sostituito non si perde: resta da parte finché non lo si ripristina o non si importa ancora.
                val cur = File(ctx.filesDir, "cassaforte.vault")
                if (cur.isFile) cur.copyTo(replacedFile, overwrite = true)
                vault.writeAtomically(bytes)
            }
            hasReplaced = replacedFile.isFile
            disableBio()
            lock(); refreshPhase()
            toast("Archivio importato. Inserisci la sua master password.")
        } catch (e: Throwable) { toast(fail(e), true) } finally { busy = false }
    }

    /** Copia dell'archivio sostituito dall'ultimo import (cifrata come l'originale). */
    private val replacedFile get() = File(getApplication<Application>().filesDir, "cassaforte.vault.replaced")
    var hasReplaced by mutableStateOf(File(app.filesDir, "cassaforte.vault.replaced").isFile); private set

    /** Rimette l'archivio che c'era prima dell'ultimo import. */
    fun restoreReplaced() = viewModelScope.launch(Dispatchers.Default) {
        busy = true
        try {
            mutex.withLock {
                val bytes = replacedFile.readBytes()
                VaultFormat.validateFile(bytes)
                if (vault.unlocked) vault.lock()
                vault.writeAtomically(bytes)
                replacedFile.delete()
            }
            hasReplaced = false
            disableBio()
            lock(); refreshPhase()
            toast("Archivio precedente ripristinato. Inserisci la sua master password.")
        } catch (e: Throwable) { toast(fail(e), true) } finally { busy = false }
    }

    // ---- trasferimento tra dispositivi ----
    /** Null se la schermata è chiusa: solo quando è aperta il telefono si annuncia in rete e accetta collegamenti. */
    var transferStep by mutableStateOf<TransferStep?>(null); private set
    var nearbyDevices by mutableStateOf<List<Device>>(emptyList()); private set
    var transferSelf by mutableStateOf(""); private set
    var canSendVault by mutableStateOf(false); private set
    /** Scelta di chi riceve, fissata quando conferma il codice: unire al proprio archivio o sostituirlo. */
    @Volatile private var mergeReceived = false
    private var transfer: Transfer? = null
    private var nearby: Nearby? = null

    fun openTransfer() {
        if (transferStep != null || (phase != Phase.Unlocked && phase != Phase.NoVault)) return
        val ctx = getApplication<Application>()
        val name = Nearby.deviceName(ctx)
        canSendVault = vault.exists; nearbyDevices = emptyList(); transferStep = TransferStep.Find()
        viewModelScope.launch(Dispatchers.IO) {
            lateinit var mine: Transfer
            val events = object : TransferEvents {
                // Sul thread principale, e solo se la schermata è ancora quella che ha aperto questo trasferimento.
                private fun ui(block: () -> Unit) = viewModelScope.launch(Dispatchers.Main) { if (transfer === mine) block() }
                override fun onCode(s: Session) { ui { touch(); transferStep = TransferStep.Compare(s) } }
                override fun onWorking(s: Session) { ui { transferStep = TransferStep.Working(s) } }
                override fun onProgress(fraction: Float) { ui { (transferStep as? TransferStep.Working)?.let { transferStep = it.copy(progress = fraction) } } }
                override fun onFailed(text: String) { ui { transferStep = TransferStep.Find(text) } }
                override fun onDone(s: Session, result: Any?) {
                    if (s.sending) ui { transferStep = TransferStep.Done(s.peer) }
                    else if (result is ByteArray) ui { touch(); transferStep = TransferStep.AskMaster(s.peer, result) }
                    else viewModelScope.launch(Dispatchers.Main) { if (result is Merged) mergeApplied(s.peer, result) else transferApplied(s.peer, result == true) }
                }
            }
            mine = Transfer(name, canSendVault, { vault.fileBytes() },
                { bytes -> kotlinx.coroutines.runBlocking { mutex.withLock {
                    // unendo, un archivio con un'altra master torna indietro com'è: la password si chiede dopo
                    if (mergeReceived) vault.mergeWith(bytes, replacedFile) ?: bytes else vault.replaceWith(bytes, replacedFile)
                } } }, events)
            val ips = Protocol.localAddresses()
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (transferStep == null || transfer != null) { mine.close(); return@withContext }      // chiusa nel frattempo
                transfer = mine
                transferSelf = name + if (ips.isEmpty() || mine.port == 0) "" else " (${ips[0]}${if (mine.port == Protocol.PORT) "" else ":${mine.port}"})"
                nearby = Nearby(ctx, name, mine.port, canSendVault) { list -> viewModelScope.launch(Dispatchers.Main) { if (transfer === mine) nearbyDevices = list } }
            }
        }
    }

    fun closeTransfer() {
        val t = transfer; val n = nearby
        transfer = null; nearby = null; transferStep = null
        if (t != null || n != null) kotlin.concurrent.thread { n?.close(); t?.close() }
    }

    fun connectTo(addresses: List<LanAddress>, name: String, action: Action) {
        if (transfer?.connect(addresses, name, action) == true) transferStep = TransferStep.Connecting(name)
    }

    fun confirmTransfer(merge: Boolean) {
        val s = transferStep as? TransferStep.Compare ?: return
        mergeReceived = merge && canSendVault && !s.session.sending
        s.session.confirm(); transferStep = s.copy(confirmed = true)
    }

    /** «Annulla» durante un trasferimento: si torna all'elenco. */
    fun cancelTransfer() { transfer?.cancel(); transferStep = TransferStep.Find() }

    /** L'archivio ricevuto è già al suo posto: con la stessa master password l'app resta aperta e si aggiorna da sola. */
    private fun transferApplied(peer: String, sameMaster: Boolean) {
        hasReplaced = replacedFile.isFile
        iconJob?.cancel()
        if (!sameMaster) disableBio()                   // la master salvata per l'impronta non apre questo archivio
        closeTransfer()
        if (vault.unlocked) {
            entries = vault.entries.toList(); hasRecovery = vault.recoveryKey != null; iconsVersion++
            resetNav(); toast("Archivio aggiornato da $peer.")
        } else {
            lock(); refreshPhase()
            toast("Archivio ricevuto da $peer. Aprilo con la sua master password.")
        }
    }

    fun mergeReceivedWith(master: String) {
        val step = transferStep as? TransferStep.AskMaster ?: return
        if (step.busy || master.isEmpty()) return
        val working = TransferStep.AskMaster(step.peer, step.bytes, busy = true)
        transferStep = working
        viewModelScope.launch(Dispatchers.Default) {
            val result = runCatching { mutex.withLock { vault.mergeWith(step.bytes, replacedFile, master)!! } }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                result.onSuccess { mergeApplied(step.peer, it) }
                    .onFailure { if (transferStep === working) transferStep = TransferStep.AskMaster(step.peer, step.bytes, fail(it)) }
            }
        }
    }

    private fun mergeApplied(peer: String, r: Merged) {
        hasReplaced = replacedFile.isFile
        closeTransfer()
        if (!vault.unlocked) return                     // bloccato nel frattempo: si vedrà al prossimo sblocco
        entries = vault.entries.toList(); iconsVersion++
        resetNav(); refreshIcons()
        toast(if (r.added + r.updated == 0) "Nessuna novità da $peer: hai già tutto." else "Novità da $peer: aggiunte ${r.added}, aggiornate ${r.updated}.")
    }

    fun exportVault(uri: Uri) = viewModelScope.launch(Dispatchers.Default) {
        try {
            val ctx = getApplication<Application>()
            val src = File(ctx.filesDir, "cassaforte.vault")
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { out -> src.inputStream().use { it.copyTo(out) } } ?: throw java.io.IOException()
            toast("Copia salvata. È cifrata con la tua master password.")
        } catch (e: Throwable) { toast("Non sono riuscito a salvare la copia.", true) }
    }

    // ---- icone dei siti ----
    fun iconPng(host: String?): ByteArray? {
        @Suppress("UNUSED_VARIABLE") val v = iconsVersion
        if (host == null || !prefs.showIcons || !vault.unlocked) return null
        val png = vault.icons.optJSONObject(host)?.optString("png").orEmpty()
        return if (png.isEmpty()) null else runCatching { VaultFormat.unb64(png) }.getOrNull()
    }

    fun refreshIcons() {
        if (!prefs.showIcons || !vault.unlocked || iconJob?.isActive == true) return
        iconJob = viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis() / 1000
            val todo = entries.mapNotNull { SiteUrl.hostKey(it.url) }.distinct().filter { h ->
                val rec = vault.icons.optJSONObject(h)
                rec == null || (rec.optString("png").isEmpty() && now - rec.optLong("t", 0) > 14 * 86400)
            }.take(40)
            if (todo.isEmpty()) return@launch
            var changed = false
            for (h in todo) {
                val png = Favicons.fetch(h)
                mutex.withLock { if (vault.unlocked) { vault.putIcon(h, png); changed = true } }
                iconsVersion++
            }
            if (changed) mutex.withLock { if (vault.unlocked) runCatching { vault.save() } }
        }
    }

    // ---- impostazioni ----
    fun chooseTheme(t: String) { prefs.theme = t; theme = t }
    var glass by mutableStateOf(prefs.glass); private set
    fun chooseGlass(on: Boolean) { prefs.glass = on; glass = on }

    // ---- aggiornamenti ----
    /** A ogni apertura, come sul PC. Un minimo di 5 minuti tra due controlli evita di superare i limiti di GitHub
     *  quando si passa da un'app all'altra. */
    fun maybeCheckUpdates() {
        if (!prefs.checkUpdates || updateJob?.isActive == true) return
        if (System.currentTimeMillis() - prefs.lastUpdateCheck < 5 * 60_000L) return
        updateJob = checkUpdates(silent = true)
    }

    /** Avviso nell'app (solo se sbloccata) con il pulsante per aprire la pagina dell'aggiornamento. */
    private fun announceUpdate() {
        val u = update ?: return
        if (phase == Phase.Unlocked) toast("È disponibile Cassaforte ${u.version}.", action = "Aggiorna") { openUpdate() }
    }

    /** Permesso appena concesso: se un aggiornamento è già stato trovato, la notifica arriva subito. */
    fun notifyPendingUpdate() {
        val u = update ?: return
        if (UpdateNotifier.show(getApplication(), u.version, quiet = prefs.notifiedVersion == u.version)) prefs.notifiedVersion = u.version
    }

    /** Dalla notifica o dall'avviso: pagina Informazioni, dove si scarica e si installa. */
    fun openUpdate() {
        if (phase != Phase.Unlocked) { pendingOpenUpdate = true; return }
        if (screen != Screen.About) go(Screen.About)
    }

    fun checkUpdates(silent: Boolean = false) = viewModelScope.launch(Dispatchers.IO) {
        if (!silent) updateStatus = "Controllo in corso…"
        try {
            val u = Updater.check(BuildConfig.VERSION_NAME)
            prefs.lastUpdateCheck = System.currentTimeMillis()
            val before = update
            update = u
            val ctx = getApplication<Application>()
            if (u == null) UpdateNotifier.cancel(ctx)
            else if (prefs.checkUpdates) {
                // a ogni controllo la notifica resta visibile; suona solo la prima volta per ogni versione
                if (UpdateNotifier.show(ctx, u.version, quiet = prefs.notifiedVersion == u.version)) prefs.notifiedVersion = u.version
            }
            if (silent && u != null && before?.version != u.version) kotlinx.coroutines.withContext(Dispatchers.Main) { announceUpdate() }
            if (!silent) updateStatus = if (u == null) "Hai già l'ultima versione (${BuildConfig.VERSION_NAME})." else "È disponibile la versione ${u.version}."
        } catch (e: Updater.UpdateError) { if (!silent) updateStatus = e.message } catch (e: Exception) { if (!silent) updateStatus = "Controllo non riuscito." }
    }

    fun downloadUpdate(onReady: (File) -> Unit) {
        val u = update ?: return
        viewModelScope.launch(Dispatchers.IO) {
            updateProgress = 0f; updateStatus = "Scarico ${u.name}…"
            try {
                val f = Updater.download(u, File(getApplication<Application>().cacheDir, "update"), { got, total -> updateProgress = got.toFloat() / total })
                updateStatus = "Verificato (SHA-256). Android ti chiederà di confermare l'installazione."
                updateProgress = null
                kotlinx.coroutines.withContext(Dispatchers.Main) { onReady(f) }
            } catch (e: Updater.UpdateError) { updateStatus = e.message; updateProgress = null } catch (e: Exception) { updateStatus = "Download non riuscito."; updateProgress = null }
        }
    }
}

/** Tetto (secondi) alla tolleranza per le finestre di sistema aperte dall'app. */
private const val EXTERNAL_UI_GRACE_SEC = 300
