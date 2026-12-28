package it.cesa028.cassaforte.crypto

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Archivio cifrato, formato 2, IDENTICO a quello dell'app per Windows (vault.py): lo stesso file si apre su entrambe.
 *
 * Una chiave dati casuale (DK, 256 bit) cifra tutto con AES-256-GCM. La DK è "avvolta" da due chiavi derivate con
 * scrypt: dalla master password e dalla chiave di recupero. Né la master né la DK sono mai scritte su disco.
 */
open class VaultException(message: String, cause: Throwable? = null) : Exception(message, cause)
open class WrongPassword(message: String = "Master password errata.") : VaultException(message)
class WrongRecoveryKey : WrongPassword("Chiave di recupero non corretta.")
class CorruptVault(message: String = "Il file dell'archivio è illeggibile o danneggiato.", cause: Throwable? = null) :
    VaultException(message, cause)

object VaultFormat {
    const val FORMAT = 2
    val AAD_DATA = "cassaforte/2/data".toByteArray()
    val AAD_MASTER = "cassaforte/2/wrap/master".toByteArray()
    val AAD_RECOVERY = "cassaforte/2/wrap/recovery".toByteArray()
    const val KDF_N = 1 shl 16
    const val KDF_R = 8
    const val KDF_P = 1
    const val RK_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    const val RK_LEN = 30
    const val MAX_FILE = 64L * 1024 * 1024

    private val rng = SecureRandom()
    fun randomBytes(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)

    fun generateRecoveryKey(): String =
        (0 until 6).joinToString("-") { (0 until 5).map { RK_ALPHABET[rng.nextInt(RK_ALPHABET.length)] }.joinToString("") }

    fun normalizeRecoveryKey(text: String?): String =
        (text ?: "").uppercase(java.util.Locale.ROOT).filter { it in RK_ALPHABET }

    class Kdf(val n: Int, val r: Int, val p: Int, val salt: ByteArray)

    /** Stessi limiti del PC: un file manipolato non deve poter esaurire la memoria. */
    fun checkKdf(kdf: JSONObject?): Kdf {
        try {
            if (kdf == null) throw CorruptVault()
            val n = intOf(kdf.get("n")); val r = intOf(kdf.get("r")); val p = intOf(kdf.get("p"))
            val salt = unb64(kdf.getString("salt"))
            if (!(n in (1 shl 14)..(1 shl 18) && n and (n - 1) == 0 && r in 1..8 && p in 1..2) || salt.size < 8)
                throw CorruptVault("Parametri di cifratura non validi.")
            return Kdf(n, r, p, salt)
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault(cause = e)
        }
    }

    private fun intOf(v: Any): Int = when (v) {
        is Int -> v
        is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else throw CorruptVault()
        is String -> v.trim().toInt()
        else -> throw CorruptVault()
    }

    fun derive(secret: String, k: Kdf): ByteArray {
        if (secret.isEmpty()) throw WrongPassword()
        val pw = secret.toByteArray(Charsets.UTF_8)
        try {
            return Scrypt.derive(pw, k.salt, k.n, k.r, k.p)
        } catch (e: OutOfMemoryError) {
            throw CorruptVault("Memoria insufficiente per aprire questo archivio.", e)
        } finally {
            pw.fill(0)
        }
    }

    fun encrypt(key: ByteArray, nonce: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad)
        return c.doFinal(plain)
    }

    /** @return null se l'autenticazione fallisce (password/chiave errata o dati alterati). */
    fun decrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad)
        c.doFinal(data)
    } catch (e: GeneralSecurityException) {
        null
    }

    /** Controlla che i byte siano un archivio di formato 2 ben formato (senza password). Per importare. */
    fun validateFile(bytes: ByteArray): JSONObject {
        try {
            val doc = JSONObject(String(bytes, Charsets.UTF_8))
            when (doc.opt("format")) {
                VaultFormat.FORMAT -> {}
                1 -> throw CorruptVault("Questo archivio è del formato vecchio: aprilo prima con Cassaforte per Windows per aggiornarlo.")
                else -> throw CorruptVault("Versione del file non supportata.")
            }
            val m = doc.getJSONObject("wraps").getJSONObject("master")
            checkKdf(m.getJSONObject("kdf")); unb64(m.getString("nonce")); unb64(m.getString("data"))
            unb64(doc.getString("nonce")); unb64(doc.getString("data"))
            doc.getJSONObject("wraps").optJSONObject("recovery")?.let {
                checkKdf(it.getJSONObject("kdf")); unb64(it.getString("nonce")); unb64(it.getString("data"))
            }
            return doc
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault(cause = e)
        }
    }
}

class Vault(val file: File) {
    var entries: MutableList<Entry> = ArrayList()
        private set
    var recoveryKey: String? = null
        private set
    var icons: JSONObject = JSONObject()
        private set
    private var payloadExtra = JSONObject()
    private var dk: ByteArray? = null
    private var mkdf: JSONObject? = null
    private var mkek: ByteArray? = null
    private var mwrap: JSONObject? = null
    private var rwrap: JSONObject? = null

    val exists get() = file.isFile
    val unlocked get() = dk != null
    val backupFile get() = File(file.path + ".bak")

    private fun readDoc(): JSONObject {
        try {
            if (file.length() > VaultFormat.MAX_FILE) throw CorruptVault()
            return JSONObject(String(file.readBytes(), Charsets.UTF_8))
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault(cause = e)
        }
    }

    @Synchronized fun hasRecoveryWrap(): Boolean = try {
        readDoc().optJSONObject("wraps")?.optJSONObject("recovery") != null
    } catch (e: VaultException) {
        false
    }

    private fun setDk(newDk: ByteArray) {
        val nonce = VaultFormat.randomBytes(12)
        mwrap = JSONObject().put("kdf", mkdf).put("nonce", VaultFormat.b64(nonce))
            .put("data", VaultFormat.b64(VaultFormat.encrypt(mkek!!, nonce, newDk, VaultFormat.AAD_MASTER)))
        rwrap = null
        recoveryKey?.let { rk ->
            val salt = VaultFormat.randomBytes(16)
            val kdf = JSONObject().put("n", VaultFormat.KDF_N).put("r", VaultFormat.KDF_R).put("p", VaultFormat.KDF_P)
                .put("salt", VaultFormat.b64(salt))
            val kek = VaultFormat.derive(VaultFormat.normalizeRecoveryKey(rk), VaultFormat.checkKdf(kdf))
            val rn = VaultFormat.randomBytes(12)
            rwrap = JSONObject().put("kdf", kdf).put("nonce", VaultFormat.b64(rn))
                .put("data", VaultFormat.b64(VaultFormat.encrypt(kek, rn, newDk, VaultFormat.AAD_RECOVERY)))
            kek.fill(0)
        }
        dk = newDk
    }

    private fun newMasterKdf(master: String) {
        val salt = VaultFormat.randomBytes(16)
        mkdf = JSONObject().put("n", VaultFormat.KDF_N).put("r", VaultFormat.KDF_R).put("p", VaultFormat.KDF_P)
            .put("salt", VaultFormat.b64(salt))
        mkek = VaultFormat.derive(master, VaultFormat.checkKdf(mkdf))
    }

    private fun rotate(newMaster: String? = null, newRecovery: Boolean = false) {
        if (newMaster != null) newMasterKdf(newMaster)
        if (newRecovery) recoveryKey = VaultFormat.generateRecoveryKey()
        setDk(VaultFormat.randomBytes(32))
        save()
        backupFile.delete()          // la copia precedente è avvolta con la VECCHIA password/chiave
    }

    @Synchronized fun create(master: String) {
        newMasterKdf(master)
        recoveryKey = VaultFormat.generateRecoveryKey()
        entries = ArrayList(); icons = JSONObject(); payloadExtra = JSONObject()
        backupFile.delete()
        setDk(VaultFormat.randomBytes(32))
        save()
    }

    private fun loadPayload(doc: JSONObject, key: ByteArray) {
        try {
            val plain = VaultFormat.decrypt(key, VaultFormat.unb64(doc.getString("nonce")), VaultFormat.unb64(doc.getString("data")), VaultFormat.AAD_DATA)
                ?: throw CorruptVault("Il contenuto dell'archivio è danneggiato.")
            val payload = JSONObject(String(plain, Charsets.UTF_8))
            val arr = payload.getJSONArray("entries")
            entries = ArrayList<Entry>().also { l -> for (i in 0 until arr.length()) l.add(Entry.fromJson(arr.getJSONObject(i))) }
            recoveryKey = if (payload.isNull("recovery_key")) null else payload.optString("recovery_key").ifEmpty { null }
            icons = payload.optJSONObject("icons") ?: JSONObject()
            payloadExtra = filtered(payload, setOf("entries", "recovery_key", "icons"))
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault("Il contenuto dell'archivio è danneggiato.", e)
        }
    }

    @Synchronized fun unlock(master: String) {
        val doc = readDoc()
        when (doc.opt("format")) {
            VaultFormat.FORMAT -> {}
            1 -> throw CorruptVault("Questo archivio è del formato vecchio: aprilo prima con Cassaforte per Windows per aggiornarlo.")
            else -> throw CorruptVault("Versione del file non supportata.")
        }
        val m: JSONObject
        val kdf: VaultFormat.Kdf
        val nonce: ByteArray
        val data: ByteArray
        try {
            m = doc.getJSONObject("wraps").getJSONObject("master")
            kdf = VaultFormat.checkKdf(m.getJSONObject("kdf"))
            nonce = VaultFormat.unb64(m.getString("nonce")); data = VaultFormat.unb64(m.getString("data"))
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault(cause = e)
        }
        val kek = VaultFormat.derive(master, kdf)
        val key = VaultFormat.decrypt(kek, nonce, data, VaultFormat.AAD_MASTER) ?: throw WrongPassword()
        loadPayload(doc, key)
        mkdf = JSONObject(m.getJSONObject("kdf").toString()); mkek = kek; dk = key
        mwrap = m; rwrap = doc.getJSONObject("wraps").optJSONObject("recovery")
    }

    /** Password dimenticata: apre con la chiave di recupero e imposta una nuova master password. */
    @Synchronized fun resetWithRecovery(recoveryKeyText: String, newMaster: String) {
        val doc = readDoc()
        if (doc.opt("format") != VaultFormat.FORMAT) throw VaultException("Questo archivio non ha una chiave di recupero.")
        val rw = doc.optJSONObject("wraps")?.optJSONObject("recovery")
            ?: throw VaultException("Questo archivio non ha una chiave di recupero.")
        val norm = VaultFormat.normalizeRecoveryKey(recoveryKeyText)
        if (norm.length != VaultFormat.RK_LEN) throw WrongRecoveryKey()
        val kdf: VaultFormat.Kdf; val nonce: ByteArray; val data: ByteArray
        try {
            kdf = VaultFormat.checkKdf(rw.getJSONObject("kdf"))
            nonce = VaultFormat.unb64(rw.getString("nonce")); data = VaultFormat.unb64(rw.getString("data"))
        } catch (e: VaultException) {
            throw e
        } catch (e: Exception) {
            throw CorruptVault(cause = e)
        }
        val rkek = VaultFormat.derive(norm, kdf)
        val key = try { VaultFormat.decrypt(rkek, nonce, data, VaultFormat.AAD_RECOVERY) } finally { rkek.fill(0) } ?: throw WrongRecoveryKey()
        loadPayload(doc, key)
        rotate(newMaster = newMaster)
    }

    @Synchronized fun lock() {
        dk?.fill(0); mkek?.fill(0)
        dk = null; mkek = null; mwrap = null; rwrap = null; recoveryKey = null
        entries = ArrayList(); icons = JSONObject(); payloadExtra = JSONObject()
    }

    @Synchronized fun verify(master: String): Boolean {
        val k = VaultFormat.derive(master, VaultFormat.checkKdf(mkdf))
        return MessageDigest.isEqual(k, mkek)
    }

    @Synchronized fun changeMaster(newMaster: String) = rotate(newMaster = newMaster)

    @Synchronized fun newRecoveryKey(): String {
        rotate(newRecovery = true)
        return recoveryKey!!
    }

    @Synchronized fun save() {
        // Sotto lo stesso lucchetto di lock(): non può mai scrivere un archivio senza wrap o con la chiave azzerata.
        val key = dk ?: throw VaultException("Archivio bloccato.")
        val wrap = mwrap ?: throw VaultException("Archivio bloccato.")
        val nonce = VaultFormat.randomBytes(12)
        val payload = JSONObject(payloadExtra.toString())
        payload.put("entries", JSONArray().apply { entries.forEach { put(it.toJson()) } })
        payload.put("recovery_key", recoveryKey ?: JSONObject.NULL)
        payload.put("icons", icons)
        val wraps = JSONObject().put("master", wrap)
        rwrap?.let { wraps.put("recovery", it) }
        val doc = JSONObject().put("format", VaultFormat.FORMAT).put("app", "cassaforte").put("wraps", wraps)
            .put("nonce", VaultFormat.b64(nonce))
            .put("data", VaultFormat.b64(VaultFormat.encrypt(key, nonce, payload.toString().toByteArray(Charsets.UTF_8), VaultFormat.AAD_DATA)))
        writeAtomically(doc.toString().toByteArray(Charsets.UTF_8))
    }

    /** Scrive su file temporaneo, ne forza la scrittura su disco, conserva l'ultima versione valida in .bak e sostituisce. */
    @Synchronized fun writeAtomically(bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes); it.flush(); it.fd.sync() }
        if (file.isFile) Files.copy(file.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    // ---- trasferimento tra dispositivi (come vault.py) ----
    /** L'archivio così com'è su disco (cifrato), da inviare a un altro dispositivo. */
    @Synchronized fun fileBytes(): ByteArray = file.readBytes()

    /** Chiave dati e contenuto dell'archivio ricevuto, se ha la stessa master di quello aperto qui. */
    private fun openWithCurrentKeys(doc: JSONObject): Pair<ByteArray, Vault>? {
        val keys = ArrayList<ByteArray>()
        dk?.let { keys += it.copyOf() }                 // stessa chiave dati = nessun cambio di master nel frattempo
        val m = doc.getJSONObject("wraps").getJSONObject("master")
        val theirs = VaultFormat.checkKdf(m.getJSONObject("kdf")); val ours = VaultFormat.checkKdf(mkdf)
        if (theirs.n == ours.n && theirs.r == ours.r && theirs.p == ours.p && theirs.salt.contentEquals(ours.salt))
            VaultFormat.decrypt(mkek!!, VaultFormat.unb64(m.getString("nonce")), VaultFormat.unb64(m.getString("data")), VaultFormat.AAD_MASTER)?.let { keys += it }
        for (k in keys) {
            val probe = Vault(file)                     // a parte: se il contenuto non va bene, questo archivio resta com'è
            try { probe.loadPayload(doc, k); return k to probe } catch (e: CorruptVault) { continue }
        }
        return null
    }

    /**
     * Mette l'archivio ricevuto al posto di questo; quello vecchio finisce in [replaced]. Vero se resta aperto (stessa
     * master password), falso se va sbloccato con la master dell'archivio ricevuto.
     */
    @Synchronized fun replaceWith(bytes: ByteArray, replaced: File): Boolean {
        val doc = VaultFormat.validateFile(bytes)
        val opened = if (unlocked) openWithCurrentKeys(doc) else null
        if (file.isFile) Files.copy(file.toPath(), replaced.toPath(), StandardCopyOption.REPLACE_EXISTING)
        writeAtomically(bytes)
        if (opened == null) { lock(); return false }
        val (key, v) = opened
        entries = v.entries; recoveryKey = v.recoveryKey; icons = v.icons; payloadExtra = v.payloadExtra
        val wraps = doc.getJSONObject("wraps")
        mwrap = wraps.getJSONObject("master"); mkdf = JSONObject(mwrap!!.getJSONObject("kdf").toString())
        rwrap = wraps.optJSONObject("recovery"); dk = key
        return true
    }

    /**
     * Aggiunge a questo archivio ciò che manca da quello ricevuto e aggiorna le password cambiate dopo ([Merge]). Null se
     * per leggerlo serve la sua master password. Master e chiave di recupero restano quelle di qui; l'archivio com'era
     * prima finisce in [replaced].
     */
    @Synchronized fun mergeWith(bytes: ByteArray, replaced: File, master: String? = null): Merged? {
        if (!unlocked) throw VaultException("Archivio bloccato.")
        val doc = VaultFormat.validateFile(bytes)
        val theirs = if (master == null) openWithCurrentKeys(doc)?.second ?: return null else {
            val m = doc.getJSONObject("wraps").getJSONObject("master")
            val kek = VaultFormat.derive(master, VaultFormat.checkKdf(m.getJSONObject("kdf")))
            val key = try {
                VaultFormat.decrypt(kek, VaultFormat.unb64(m.getString("nonce")), VaultFormat.unb64(m.getString("data")), VaultFormat.AAD_MASTER)
            } finally { kek.fill(0) } ?: throw WrongPassword()
            Vault(file).also { it.loadPayload(doc, key); key.fill(0) }
        }
        val (merged, result) = Merge.entries(entries, theirs.entries)
        if (result.added == 0 && result.updated == 0) return result
        Files.copy(file.toPath(), replaced.toPath(), StandardCopyOption.REPLACE_EXISTING)
        val oldEntries = entries; val oldIcons = icons
        val allIcons = JSONObject(icons.toString())
        for (k in theirs.icons.keys()) if (allIcons.optJSONObject(k)?.optString("png").isNullOrEmpty()) allIcons.put(k, theirs.icons.get(k))
        entries = merged; icons = allIcons
        try { save() } catch (e: Throwable) { entries = oldEntries; icons = oldIcons; throw e }
        return result
    }

    @Synchronized fun restoreBackup() {
        Files.copy(backupFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    // ---- voci ----
    fun categories(): List<String> = entries.map { it.category }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }

    @Synchronized fun add(e: Entry) { entries.add(e); save() }

    @Synchronized fun update(e: Entry) {
        val i = entries.indexOfFirst { it.id == e.id }
        val now = System.currentTimeMillis() / 1000.0
        if (i >= 0) entries[i] = e.copy(modified = now, accounts = Merge.stampEdited(entries[i], e, now))
        save()
    }

    @Synchronized fun remove(id: String): Int {
        val i = entries.indexOfFirst { it.id == id }
        if (i >= 0) entries.removeAt(i)
        save()
        return i
    }

    @Synchronized fun insert(i: Int, e: Entry) { entries.add(i.coerceIn(0, entries.size), e); save() }

    @Synchronized fun putIcon(host: String, png: ByteArray?) {
        icons.put(host, JSONObject().put("png", if (png != null) VaultFormat.b64(png) else "").put("t", System.currentTimeMillis() / 1000))
    }
}
