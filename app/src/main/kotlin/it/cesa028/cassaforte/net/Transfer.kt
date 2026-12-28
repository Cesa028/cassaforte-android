package it.cesa028.cassaforte.net

import it.cesa028.cassaforte.crypto.VaultException
import it.cesa028.cassaforte.crypto.VaultFormat
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Trasferimento dell'archivio tra due dispositivi della stessa rete: lo STESSO protocollo di `transfer.py` dell'app per
 * Windows (docs/trasferimento.md in quel progetto). Chiavi usa e getta (ECDH P-384), lo stesso codice a 6 cifre sui due
 * schermi e, solo dopo la conferma su entrambi, l'archivio cifrato con AES-256-GCM. La master password non viene mai inviata.
 */
class TransferException(message: String) : IOException(message)
/** Annullato da qui: non serve nessun messaggio. */
class TransferCancelled : IOException()

enum class Action(val wire: String) { SEND("send"), RECEIVE("receive") }

data class LanAddress(val ip: String, val port: Int)

object Protocol {
    const val VERSION = 1
    const val PORT = 47820
    const val PORT_TRIES = 10
    const val MAX_HELLO = 4096
    const val CHUNK = 256 * 1024
    const val MAX_FRAME = CHUNK + 64
    const val CONNECT_MS = 5_000
    const val HANDSHAKE_MS = 10_000L
    const val CONFIRM_MS = 120_000L
    const val IDLE_MS = 30_000L
    val AAD = "cassaforte/transfer/1".toByteArray()

    /** Ogni parte è preceduta dalla lunghezza (2 byte), così campi diversi non possono confondersi. */
    fun join(label: String, vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in listOf(label.toByteArray(), *parts)) { out.write(p.size shr 8); out.write(p.size and 0xFF); out.write(p) }
        return out.toByteArray()
    }

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun commitment(key: ByteArray, nonce: ByteArray) = sha256(join("Cassaforte-commit-v1", key, nonce))
    fun transcript(vararg frames: ByteArray) = sha256(join("Cassaforte-transfer-v1", *frames))

    fun shortCode(transcript: ByteArray): String {
        val n = sha256(join("Cassaforte-code-v1", transcript)).take(6).fold(0L) { t, b -> (t shl 8) or (b.toLong() and 0xFF) }
        return (n % 1_000_000).toString().padStart(6, '0')
    }

    private fun hmac(key: ByteArray, vararg data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); data.forEach(::update); doFinal() }

    /** HKDF-SHA256: (chiave di chi inizia, chiave di chi risponde). */
    fun sessionKeys(shared: ByteArray, transcript: ByteArray): Pair<ByteArray, ByteArray> {
        val prk = hmac(transcript, shared)
        val info = "Cassaforte-keys-v1".toByteArray()
        val a = hmac(prk, info, byteArrayOf(1))
        return a to hmac(prk, a, info, byteArrayOf(2))
    }

    fun cleanName(text: String?): String = (text ?: "").filter {
        !it.isISOControl() && it.category != CharCategory.FORMAT && it.category != CharCategory.LINE_SEPARATOR && it.category != CharCategory.PARAGRAPH_SEPARATOR
    }.trim().take(40).ifEmpty { "Dispositivo" }

    /** Solo IPv4 privati (rete di casa): niente Internet e niente VPN tipo Tailscale (100.64.0.0/10). */
    fun isLan(ip: String): Boolean {
        val p = ip.split('.')
        val n = p.map { s -> s.takeIf { it.length in 1..3 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it <= 255 } ?: return false }
        return n.size == 4 && (n[0] == 10 || n[0] == 127 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168))
    }

    /** «192.168.1.20» o «192.168.1.20:47821», altrimenti null. */
    fun parseAddress(text: String): LanAddress? {
        val p = text.trim().split(':')
        if (p.size > 2 || !isLan(p[0])) return null
        val port = if (p.size == 2) p[1].takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toIntOrNull() ?: return null else PORT
        return if (port in 1..65535) LanAddress(p[0], port) else null
    }

    /** Indirizzi di questo telefono in rete locale (Wi-Fi, hotspot, cavo), senza VPN né rete mobile. */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { n -> n.isUp && !n.isLoopback && listOf("tun", "ppp", "rmnet", "ccmni", "pdp", "dummy").none { n.name.startsWith(it) } }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.filter(::isLan)
    }.getOrDefault(emptyList())
}

/** Un trasferimento con un altro dispositivo. Lavora sul thread di rete; [confirm] e [cancel] si chiamano da fuori. */
class Session(private val socket: Socket, name: String) {
    private val name = Protocol.cleanName(name)
    var peer = ""; private set
    var code = ""; private set
    var sending = false; private set
    private var buf = ByteArray(8192)
    private var have = 0
    private var tx: ByteArray? = null
    private var rx: ByteArray? = null
    private var sent = 0L
    private var received = 0L
    @Volatile private var accepted = false
    @Volatile private var cancelled = false

    init { socket.soTimeout = 200; socket.tcpNoDelay = true }

    fun confirm() { accepted = true }
    fun cancel() { cancelled = true }

    private fun invalid() = TransferException("L'altro dispositivo ha inviato dati non validi.")
    private fun unsafe() = TransferException("Il collegamento non è sicuro: trasferimento annullato.")

    // ---- cornici: 4 byte di lunghezza + contenuto
    private fun sendFrame(data: ByteArray) {
        if (cancelled) throw TransferCancelled()
        try {
            socket.getOutputStream().run { write(ByteBuffer.allocate(4 + data.size).putInt(data.size).put(data).array()); flush() }
        } catch (e: IOException) {
            if (cancelled) throw TransferCancelled()
            throw TransferException("La connessione si è interrotta.")
        }
    }

    /** Prossima cornice completa, oppure null se entro 0,2 secondi non è arrivata. */
    private fun pollFrame(limit: Int): ByteArray? {
        while (true) {
            if (cancelled) throw TransferCancelled()
            if (have >= 4) {
                val n = ByteBuffer.wrap(buf, 0, 4).int
                if (n < 0 || n > limit) throw invalid()
                if (have >= 4 + n) {
                    val out = buf.copyOfRange(4, 4 + n)
                    System.arraycopy(buf, 4 + n, buf, 0, have - 4 - n)
                    have -= 4 + n
                    return out
                }
                if (buf.size < 4 + n) buf = buf.copyOf(4 + n)
            }
            val n = try {
                socket.getInputStream().read(buf, have, buf.size - have)
            } catch (e: SocketTimeoutException) {
                return null
            } catch (e: IOException) {
                if (cancelled) throw TransferCancelled()
                throw TransferException("La connessione si è interrotta.")
            }
            if (n < 0) throw TransferException("L'altro dispositivo ha chiuso il collegamento.")
            have += n
        }
    }

    internal fun recvFrame(limit: Int, millis: Long): ByteArray {
        var end = System.nanoTime() + millis * 1_000_000
        while (System.nanoTime() < end) {
            val before = have
            pollFrame(limit)?.let { return it }
            // qualcosa sta arrivando: rete lenta, non ferma
            if (have != before && limit > Protocol.MAX_HELLO) end = System.nanoTime() + millis * 1_000_000
        }
        throw TransferException("L'altro dispositivo non risponde.")
    }

    private fun nonce(n: Long): ByteArray = ByteBuffer.allocate(12).putInt(0).putLong(n).array()

    private fun send(kind: Char, body: ByteArray = ByteArray(0)) =
        sendFrame(VaultFormat.encrypt(tx!!, nonce(sent++), byteArrayOf(kind.code.toByte()) + body, Protocol.AAD))

    private fun open(frame: ByteArray): Pair<Char, ByteArray> {
        val plain = VaultFormat.decrypt(rx!!, nonce(received++), frame, Protocol.AAD) ?: throw unsafe()
        if (plain.isEmpty()) throw invalid()
        when (val kind = plain[0].toInt().toChar()) {
            'X' -> throw TransferException("Trasferimento annullato su $peer.")
            'E' -> throw TransferException("$peer non ha accettato l'archivio: il suo è rimasto com'era.")
            else -> return kind to plain.copyOfRange(1, plain.size)
        }
    }

    private fun recv(expected: Char): ByteArray {
        val (kind, body) = open(recvFrame(Protocol.MAX_FRAME, Protocol.IDLE_MS))
        if (kind != expected) throw invalid()
        return body
    }

    // ---- accordo sulle chiavi
    private fun parse(raw: ByteArray): JSONObject {
        val doc = try { JSONObject(String(raw, Charsets.UTF_8)) } catch (e: Exception) { throw invalid() }
        if (doc.has("error")) throw TransferException(when (doc.optString("error")) {
            "busy" -> "L'altro dispositivo sta già facendo un trasferimento."
            "empty" -> "Sull'altro dispositivo non c'è ancora un archivio da inviare."
            "version" -> OLD_VERSION
            else -> "L'altro dispositivo ha rifiutato il collegamento."
        })
        return doc
    }

    private fun bytes(o: JSONObject, name: String): ByteArray = try { VaultFormat.unb64(o.getString(name)) } catch (e: Exception) { throw invalid() }

    private class Ephemeral {
        val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp384r1")) }.generateKeyPair()
        val key: ByteArray = pair.public.encoded
        val nonce = VaultFormat.randomBytes(32)
    }

    private fun finish(mine: Ephemeral, peerKey: ByteArray, initiator: Boolean, vararg frames: ByteArray) {
        val shared = try {
            val theirs = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerKey)) as ECPublicKey
            val own = (mine.pair.public as ECPublicKey).params
            if (theirs.params.curve != own.curve || theirs.params.generator != own.generator) throw invalid()
            KeyAgreement.getInstance("ECDH").run { init(mine.pair.private); doPhase(theirs, true); generateSecret() }
        } catch (e: Exception) { throw invalid() }      // chiave malformata o di un altro tipo
        val t = Protocol.transcript(*frames)
        val (a, b) = Protocol.sessionKeys(shared, t)
        shared.fill(0)
        tx = if (initiator) a else b; rx = if (initiator) b else a
        code = Protocol.shortCode(t)
    }

    /** Chi ha scelto l'altro dispositivo: [action] dice se da qui l'archivio si invia o si riceve. */
    fun start(action: Action) {
        val mine = Ephemeral()
        val f1 = JSONObject().put("app", "cassaforte").put("v", Protocol.VERSION).put("name", name).put("action", action.wire)
            .put("commit", VaultFormat.b64(Protocol.commitment(mine.key, mine.nonce))).toString().toByteArray()
        sendFrame(f1)
        val f2 = recvFrame(Protocol.MAX_HELLO, Protocol.HANDSHAKE_MS)
        val doc = parse(f2)
        val peerKey = bytes(doc, "key")
        if (bytes(doc, "nonce").size != 32) throw invalid()
        val f3 = JSONObject().put("key", VaultFormat.b64(mine.key)).put("nonce", VaultFormat.b64(mine.nonce)).toString().toByteArray()
        peer = Protocol.cleanName(doc.optString("name")); sending = action == Action.SEND
        sendFrame(f3)
        finish(mine, peerKey, true, f1, f2, f3)
    }

    fun refuse(reason: String) = sendFrame(JSONObject().put("error", reason).toString().toByteArray())

    /** Chi è stato scelto. L'altro si è già impegnato sulla sua chiave: non può sceglierla per pilotare il codice. */
    fun answer(canSend: Boolean) {
        val f1 = recvFrame(Protocol.MAX_HELLO, Protocol.HANDSHAKE_MS)
        val doc = parse(f1)
        val theirs = Action.entries.firstOrNull { it.wire == doc.opt("action") }
        if (doc.opt("app") != "cassaforte" || theirs == null) throw invalid()
        if (doc.opt("v") != Protocol.VERSION) { refuse("version"); throw TransferException(OLD_VERSION) }
        if (theirs == Action.RECEIVE && !canSend) { refuse("empty"); throw TransferException("Qui non c'è ancora un archivio da inviare.") }
        val mine = Ephemeral()
        val f2 = JSONObject().put("v", Protocol.VERSION).put("name", name).put("key", VaultFormat.b64(mine.key))
            .put("nonce", VaultFormat.b64(mine.nonce)).toString().toByteArray()
        sendFrame(f2)
        val f3 = recvFrame(Protocol.MAX_HELLO, Protocol.HANDSHAKE_MS)
        val reveal = parse(f3)
        val peerKey = bytes(reveal, "key")
        if (!MessageDigest.isEqual(Protocol.commitment(peerKey, bytes(reveal, "nonce")), bytes(doc, "commit"))) throw unsafe()
        peer = Protocol.cleanName(doc.optString("name")); sending = theirs == Action.RECEIVE
        finish(mine, peerKey, false, f1, f2, f3)
    }

    // ---- conferma e trasferimento
    /** Ritorna solo quando il codice è stato confermato qui e sull'altro dispositivo. */
    fun waitConfirmations() {
        val end = System.nanoTime() + Protocol.CONFIRM_MS * 1_000_000
        var mine = false; var theirs = false
        while (!(mine && theirs)) {
            if (System.nanoTime() > end) throw TransferException("Tempo scaduto: il codice non è stato confermato su entrambi i dispositivi.")
            // se l'altro aveva già confermato, dopo questo il prossimo messaggio è già l'archivio
            if (accepted && !mine) { send('C'); mine = true; continue }
            val f = pollFrame(Protocol.MAX_FRAME) ?: continue
            if (open(f).first != 'C' || theirs) throw invalid()
            theirs = true
        }
    }

    fun sendFile(data: ByteArray, progress: (Float) -> Unit) {
        send('M', JSONObject().put("size", data.size).put("sha256", Protocol.hex(Protocol.sha256(data))).toString().toByteArray())
        for (i in data.indices step Protocol.CHUNK) {
            val end = minOf(i + Protocol.CHUNK, data.size)
            send('D', data.copyOfRange(i, end))
            progress(end.toFloat() / data.size)
        }
        recv('K')
    }

    /** Riceve l'archivio e chiama [apply], che lo controlla e lo mette al posto di quello attuale. */
    fun <R> receiveFile(progress: (Float) -> Unit, apply: (ByteArray) -> R): R {
        val meta = recv('M')
        val size: Int; val digest: String
        try {
            val o = JSONObject(String(meta, Charsets.UTF_8))
            size = o.getInt("size"); digest = o.getString("sha256")
        } catch (e: Exception) { throw invalid() }
        if (size !in 1..VaultFormat.MAX_FILE.toInt()) throw invalid()
        val out = ByteArrayOutputStream()               // cresce con i dati arrivati, non con la dimensione dichiarata
        while (out.size() < size) {
            val part = recv('D')
            if (part.isEmpty() || out.size() + part.size > size) throw invalid()
            out.write(part)
            progress(out.size().toFloat() / size)
        }
        val data = out.toByteArray()
        if (Protocol.hex(Protocol.sha256(data)) != digest) throw TransferException("L'archivio ricevuto è incompleto: il tuo è rimasto com'era.")
        val result = try { apply(data) } catch (e: Throwable) { quietly('E'); throw e }
        quietly('K')                                    // l'archivio è già a posto: se l'altro è sparito non cambia nulla
        return result
    }

    private fun quietly(kind: Char) { cancelled = false; try { send(kind) } catch (_: IOException) { } }
    fun sayGoodbye() { if (tx != null) quietly('X') }

    /** Chiude lasciando all'altro il tempo di leggere l'ultimo messaggio (chiudere con dati non letti lo scarterebbe). */
    fun close() {
        try {
            socket.shutdownOutput()
            val end = System.nanoTime() + 1_000_000_000
            val trash = ByteArray(65536)
            while (System.nanoTime() < end && socket.getInputStream().read(trash) >= 0) { }
        } catch (_: IOException) { }
        abort()
        tx?.fill(0); rx?.fill(0)
    }

    fun abort() { try { socket.close() } catch (_: IOException) { } }

    private companion object { const val OLD_VERSION = "I due dispositivi hanno versioni diverse di Cassaforte: aggiornale entrambe." }
}

/** Eventi del trasferimento: arrivano tutti dal thread di rete. */
interface TransferEvents {
    fun onCode(s: Session)
    fun onWorking(s: Session)
    fun onProgress(fraction: Float)
    /** [result] solo per chi riceve: ciò che ha restituito la funzione che applica l'archivio. */
    fun onDone(s: Session, result: Any?)
    fun onFailed(text: String)
}

/** Aperto finché la schermata è visibile: ascolta, si collega e gestisce un trasferimento per volta. */
class Transfer(private val name: String, private val canSend: Boolean, private val read: () -> ByteArray,
               private val apply: (ByteArray) -> Any?, private val events: TransferEvents) {
    private val gate = Any()
    private var busy = false
    private var stop = false                            // annullato mentre ci si stava ancora collegando
    @Volatile private var closed = false
    private var session: Session? = null
    private val server: ServerSocket? = (Protocol.PORT until Protocol.PORT + Protocol.PORT_TRIES).firstNotNullOfOrNull { p ->
        val s = ServerSocket()
        try { s.bind(InetSocketAddress("0.0.0.0", p), 4); s } catch (e: IOException) { s.close(); null }
    }
    /** 0 se non è stato possibile ascoltare: si può comunque scegliere l'altro dispositivo da qui. */
    val port: Int = server?.localPort ?: 0

    init { if (server != null) thread(isDaemon = true) { accept(server) } }

    private fun claim() = synchronized(gate) { if (busy || closed) false else { busy = true; stop = false; true } }
    private fun release() = synchronized(gate) { busy = false; session = null }

    private fun accept(server: ServerSocket) {
        while (!closed) {
            val sock = try { server.accept() } catch (e: IOException) { return }
            if (!Protocol.isLan(sock.inetAddress.hostAddress.orEmpty())) { sock.close(); continue }
            thread(isDaemon = true) {
                val s = try { Session(sock, name) } catch (e: IOException) { return@thread }
                if (claim()) run(s, null) else {
                    try { s.recvFrame(Protocol.MAX_HELLO, Protocol.HANDSHAKE_MS); s.refuse("busy") } catch (_: IOException) { }
                    s.close()
                }
            }
        }
    }

    fun connect(addresses: List<LanAddress>, name: String, action: Action): Boolean {
        if (!claim()) return false
        thread(isDaemon = true) {
            val s = addresses.take(4).firstNotNullOfOrNull { a ->
                val sock = Socket()
                try { sock.connect(InetSocketAddress(a.ip, a.port), Protocol.CONNECT_MS); Session(sock, this.name) } catch (e: IOException) { sock.close(); null }
            }
            if (s != null) run(s, action) else {
                release()
                if (!closed && !synchronized(gate) { stop }) events.onFailed("Non riesco a raggiungere $name. Prova a scegliere questo telefono da $name: a volte il firewall lascia passare solo in un verso.")
            }
        }
        return true
    }

    private fun run(s: Session, action: Action?) {
        var shown = action != null                      // un collegamento in arrivo che fallisce subito non disturba l'utente
        var end: (() -> Unit)? = null
        var done = false
        try {
            synchronized(gate) { session = s; if (closed || stop) throw TransferCancelled() }
            if (action != null) s.start(action) else s.answer(canSend)
            shown = true
            events.onCode(s)
            s.waitConfirmations()
            events.onWorking(s)
            val result = if (s.sending) { s.sendFile(read(), events::onProgress); null } else s.receiveFile(events::onProgress, apply)
            done = true
            end = { events.onDone(s, result) }
        } catch (e: TransferCancelled) {
            s.sayGoodbye()
        } catch (e: Throwable) {
            s.sayGoodbye()
            val text = if (e is TransferException || e is VaultException) e.message.orEmpty() else "Non riesco a leggere o scrivere l'archivio."
            if (shown) end = { events.onFailed(text) }
        }
        // Prima l'interfaccia, poi la chiusura gentile del collegamento (può richiedere un secondo).
        release()
        if (done || !closed) end?.invoke()
        s.close()
    }

    fun cancel() {
        val s = synchronized(gate) { stop = true; session } ?: return
        s.cancel()
        thread(isDaemon = true) { Thread.sleep(2_000); s.abort() }      // se l'altro non legge più, una scrittura resterebbe ferma
    }

    fun close() {
        closed = true
        try { server?.close() } catch (_: IOException) { }
        cancel()
    }
}
