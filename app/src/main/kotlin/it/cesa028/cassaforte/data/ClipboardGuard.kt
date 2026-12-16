package it.cesa028.cassaforte.data

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * Appunti: i segreti si copiano marcati come SENSIBILI (Android 13+ non li mostra nell'anteprima né nelle cronologie
 * che rispettano il flag) e si svuotano dopo N secondi, al blocco e se l'app viene chiusa dall'utente.
 */
class ClipboardGuard(private val ctx: Context) {
    private val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val handler = Handler(Looper.getMainLooper())
    private var lastCopied: String? = null
    private val clearTask = Runnable { clearNow() }

    fun copy(label: String, text: String, clearAfterSec: Int, sensitive: Boolean = true) {
        val clip = ClipData.newPlainText(label, text)
        if (sensitive) clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        cm.setPrimaryClip(clip)
        lastCopied = text
        handler.removeCallbacks(clearTask)
        if (sensitive && clearAfterSec > 0) handler.postDelayed(clearTask, clearAfterSec * 1000L)
    }

    /** Svuota gli appunti se contengono ancora ciò che abbiamo copiato (o se non si può leggere: meglio svuotare). */
    fun clearNow() {
        handler.removeCallbacks(clearTask)
        val mine = lastCopied ?: return
        lastCopied = null
        val current = try { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() } catch (e: Exception) { null }
        if (current == null || current == mine) {
            try {
                if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            } catch (e: Exception) { /* niente da fare */ }
        }
    }
}
