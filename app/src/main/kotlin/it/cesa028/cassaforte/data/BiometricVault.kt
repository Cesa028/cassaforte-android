package it.cesa028.cassaforte.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Sblocco biometrico opzionale. La master password viene cifrata con una chiave AES-GCM che vive nello Android Keystore
 * (hardware, non esportabile) e che si può usare SOLO dopo un'autenticazione biometrica forte. Se si aggiunge o si
 * toglie un'impronta, Android invalida la chiave e resta solo la master password.
 */
class BiometricVault(private val prefs: Prefs) {
    private val alias = "cassaforte_bio_v1"
    private val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
    private val weak = BiometricManager.Authenticators.BIOMETRIC_WEAK

    private fun codes(activity: FragmentActivity): Pair<Int, Int> {
        val bm = BiometricManager.from(activity)
        val s = bm.canAuthenticate(strong); val w = bm.canAuthenticate(weak)
        android.util.Log.i("Cassaforte", "biometria: forte=$s debole=$w (Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER})")
        return s to w
    }

    /** 2 = forte, 1 = debole, 0 = non disponibile. Un esito «sconosciuto» si prova come forte: lo dirà la finestra di Android. */
    private fun level(activity: FragmentActivity): Int {
        val (s, w) = codes(activity)
        return when {
            s == BiometricManager.BIOMETRIC_SUCCESS || s == BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> 2
            w == BiometricManager.BIOMETRIC_SUCCESS || w == BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> 1
            else -> 0
        }
    }

    enum class Kind { FINGER, FACE }

    /**
     * Metodi che il telefono dichiara (sensore presente) e che le app possono usare. Android non dice quale metodo è
     * registrato, né permette a un'app di scegliere il sensore: la scelta decide la protezione (vedi [enable]).
     */
    fun kinds(activity: FragmentActivity): List<Kind> {
        if (!available(activity)) return emptyList()
        val pm = activity.packageManager
        val out = mutableListOf<Kind>()
        if (pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)) out += Kind.FINGER
        if (Build.VERSION.SDK_INT >= 29 && pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FACE)) out += Kind.FACE
        return out.ifEmpty { listOf(Kind.FINGER) }
    }

    /** Impronta o volto registrati sul telefono (di qualsiasi classe). */
    fun available(activity: FragmentActivity): Boolean = level(activity) > 0

    /** Perché non è disponibile, in parole semplici, con il codice di Android per la diagnosi. Null se è disponibile. */
    fun unavailableReason(activity: FragmentActivity): String? {
        if (available(activity)) return null
        val (s, w) = codes(activity)
        // Si spiega il motivo più utile: quello della biometria debole se anche lei è registrata, altrimenti della forte.
        val c = if (w != BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED && w != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) w else s
        val why = when (c) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "registra prima un'impronta nelle impostazioni del telefono."
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "questo telefono non offre alle app un sensore biometrico."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "il sensore è momentaneamente occupato o non disponibile. Riprova tra poco."
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Android chiede di installare un aggiornamento di sicurezza del telefono."
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> "questa versione di Android non lo supporta."
            18 -> "nelle impostazioni dell'impronta del telefono attiva l'uso dell'impronta nelle app."   // NOT_ENABLED_FOR_APPS (Android 16)
            else -> "Android non lo permette su questo telefono."
        }
        return "Non disponibile: $why (codici $s/$w)"
    }

    val enabled: Boolean get() = prefs.bioBlob != null

    private fun ks() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /**
     * Chiave AES-GCM nel Keystore. Con biometria FORTE (classe 3: impronta, volto sicuro) la chiave è utilizzabile solo
     * dopo l'autenticazione ed è invalidata se cambiano i dati biometrici. Con biometria DEBOLE (classe 2, es. molti
     * sblocchi con il volto) Android non permette di legare la chiave alla biometria: resta non esportabile nel Keystore,
     * ma il controllo biometrico è fatto dall'app.
     */
    private fun createKey(bound: Boolean): SecretKey {
        val b = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (bound) {
            b.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else if (Build.VERSION.SDK_INT >= 28) {
            // Chiave non legata alla biometria: almeno inutilizzabile a telefono bloccato.
            b.setUnlockedDeviceRequired(true)
            try {
                return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(b.build()) }.generateKey()
            } catch (e: Exception) { b.setUnlockedDeviceRequired(false) }   // alcuni telefoni non lo accettano
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(b.build()) }.generateKey()
    }

    fun disable() {
        prefs.bioBlob = null
        runCatching { ks().deleteEntry(alias) }
    }

    private fun prompt(activity: FragmentActivity, title: String, authenticators: Int, cipher: Cipher?,
                       onOk: (Cipher?) -> Unit, onFail: (String?) -> Unit) {
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (cipher != null) result.cryptoObject?.cipher?.let(onOk) ?: onFail(null) else onOk(null)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val user = errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onFail(if (user) null else errString.toString())
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Impronta digitale o riconoscimento del volto")
            .setNegativeButtonText("Usa la master password").setAllowedAuthenticators(authenticators).setConfirmationRequired(false).build()
        val p = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), cb)
        if (cipher != null) p.authenticate(info, BiometricPrompt.CryptoObject(cipher)) else p.authenticate(info)
    }

    private fun pack(mode: String, iv: ByteArray, ct: ByteArray) =
        "$mode:" + Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)

    /** Attiva: chiede impronta o volto e salva la master cifrata. */
    private fun detail(e: Throwable) = "${e.javaClass.simpleName}: ${e.message ?: ""}".take(160)

    /** Chiave + cifrario per cifrare. Se il telefono rifiuta la chiave legata alla biometria, ripiega su quella non legata. */
    private fun encryptCipher(wantBound: Boolean): Pair<Cipher, Boolean> {
        if (wantBound) {
            try {
                return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, createKey(true)) } to true
            } catch (e: Exception) {
                android.util.Log.w("Cassaforte", "chiave legata alla biometria rifiutata, ripiego: ${detail(e)}")
                runCatching { ks().deleteEntry(alias) }
            }
        }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, createKey(false)) } to false
    }

    /** BiometricPrompt va creato e mostrato sul thread principale: se arriviamo da un lavoro in background, ci si sposta. */
    private fun onMain(activity: FragmentActivity, block: () -> Unit): Boolean {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false
        activity.runOnUiThread(block); return true
    }

    /**
     * Attiva lo sblocco. Con [face] = false si usa, se il telefono lo consente, la chiave legata alla biometria forte
     * (impronta). Con [face] = true si accetta anche la biometria «debole», perché molti sblocchi col volto sono di
     * classe 2: la chiave resta nel Keystore ma il controllo è fatto dall'app.
     */
    fun enable(activity: FragmentActivity, master: String, face: Boolean = false, done: (Boolean, String?) -> Unit) {
        if (onMain(activity) { enable(activity, master, face, done) }) return
        try {
            runCatching { ks().deleteEntry(alias) }
            val lvl = level(activity)
            if (lvl == 0) return done(false, unavailableReason(activity) ?: "Registra prima un'impronta nelle impostazioni del telefono.")
            val (cipher, bound) = encryptCipher(lvl == 2 && !face)
            // Senza chiave legata il controllo è dell'app (BIOMETRIC_WEAK comprende anche la biometria forte).
            prompt(activity, if (face) "Attiva lo sblocco con il volto" else "Attiva lo sblocco con l'impronta", if (bound) strong else weak, if (bound) cipher else null, { c ->
                try {
                    val enc = c ?: cipher
                    val ct = enc.doFinal(master.toByteArray(Charsets.UTF_8))
                    prefs.bioBlob = pack(if (bound) "S" else "W", enc.iv, ct)
                    // Chi ha scelto l'impronta deve sapere se il telefono non ha permesso di legarle la chiave.
                    done(true, if (!face && !bound) "Sblocco con l'impronta attivato, ma con protezione ridotta: questo telefono non permette " +
                        "di legare la chiave all'impronta (il controllo lo fa l'app). Dettagli in Impostazioni › Informazioni." else null)
                } catch (e: Exception) { disable(); done(false, "Non sono riuscito a salvare la chiave. (${detail(e)})") }
            }, { msg -> disable(); done(false, msg) })
        } catch (e: Exception) {
            android.util.Log.e("Cassaforte", "attivazione biometria fallita", e)
            disable(); done(false, "Il telefono ha rifiutato lo sblocco biometrico. Dettaglio per la diagnosi: ${detail(e)}")
        }
    }

    /** Chiede impronta o volto e restituisce la master password, oppure null (annullato) con eventuale messaggio. */
    fun unlock(activity: FragmentActivity, done: (String?, String?) -> Unit) {
        if (onMain(activity) { unlock(activity, done) }) return
        val blob = prefs.bioBlob ?: return done(null, null)
        try {
            val parts = blob.split(":")
            val bound = parts[0] == "S"
            val iv = Base64.decode(parts[1], Base64.NO_WRAP); val ct = Base64.decode(parts[2], Base64.NO_WRAP)
            val key = ks().getKey(alias, null) as SecretKey
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
            prompt(activity, "Sblocca Cassaforte", if (bound) strong else weak, if (bound) cipher else null, { c ->
                try { done(String((c ?: cipher).doFinal(ct), Charsets.UTF_8), null) } catch (e: Exception) { done(null, "Sblocco biometrico non riuscito. (${detail(e)})") }
            }, { msg -> done(null, msg) })
        } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
            disable()      // impronte cambiate: Android ha invalidato la chiave, si torna alla master password
            done(null, "I dati biometrici sono cambiati: usa la master password e riattiva lo sblocco biometrico.")
        } catch (e: Exception) {
            android.util.Log.e("Cassaforte", "sblocco biometrico fallito", e)
            done(null, "Sblocco biometrico non riuscito: usa la master password. Dettaglio per la diagnosi: ${detail(e)}")
        }
    }
}
