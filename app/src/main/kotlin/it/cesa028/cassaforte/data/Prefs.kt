package it.cesa028.cassaforte.data

import android.content.Context
import android.content.SharedPreferences

/** Impostazioni dell'app (nessun dato dell'archivio: solo preferenze). Restano nella memoria privata dell'app. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme: String                       // system | light | dark
        get() = sp.getString("theme", "system") ?: "system"
        set(v) = sp.edit().putString("theme", v).apply()
    var autolockMin: Int                    // inattività con l'app aperta; 0 = mai
        get() = sp.getInt("autolock_min", 2)
        set(v) = sp.edit().putInt("autolock_min", v).apply()
    var backgroundLockSec: Int              // dopo quanto bloccare se l'app va in secondo piano; 0 = subito
        get() = sp.getInt("bg_lock_s", 60)
        set(v) = sp.edit().putInt("bg_lock_s", v).apply()
    var clipClearSec: Int                   // 0 = mai
        get() = sp.getInt("clip_clear_s", 30)
        set(v) = sp.edit().putInt("clip_clear_s", v).apply()
    var showIcons: Boolean
        get() = sp.getBoolean("show_icons", true)
        set(v) = sp.edit().putBoolean("show_icons", v).apply()
    var glass: Boolean                      // effetto vetro (si spegne per colori pieni)
        get() = sp.getBoolean("glass", true)
        set(v) = sp.edit().putBoolean("glass", v).apply()
    var checkUpdates: Boolean
        get() = sp.getBoolean("check_updates", true)
        set(v) = sp.edit().putBoolean("check_updates", v).apply()
    var genLength: Int
        get() = sp.getInt("gen_length", 20)
        set(v) = sp.edit().putInt("gen_length", v).apply()
    var genUpper: Boolean
        get() = sp.getBoolean("gen_upper", true)
        set(v) = sp.edit().putBoolean("gen_upper", v).apply()
    var genLower: Boolean
        get() = sp.getBoolean("gen_lower", true)
        set(v) = sp.edit().putBoolean("gen_lower", v).apply()
    var genDigits: Boolean
        get() = sp.getBoolean("gen_digits", true)
        set(v) = sp.edit().putBoolean("gen_digits", v).apply()
    var genSymbols: Boolean
        get() = sp.getBoolean("gen_symbols", true)
        set(v) = sp.edit().putBoolean("gen_symbols", v).apply()
    var genAmbiguous: Boolean
        get() = sp.getBoolean("gen_ambiguous", true)
        set(v) = sp.edit().putBoolean("gen_ambiguous", v).apply()
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    // sblocco biometrico: la master password cifrata con una chiave dello Android Keystore (mai in chiaro)
    var bioBlob: String?
        get() = sp.getString("bio_blob", null)
        set(v) = sp.edit().apply { if (v == null) remove("bio_blob") else putString("bio_blob", v) }.apply()
    /** Vero dopo che all'utente è stato proposto (una volta) lo sblocco biometrico. */
    var bioAsked: Boolean
        get() = sp.getBoolean("bio_asked", false)
        set(v) = sp.edit().putBoolean("bio_asked", v).apply()
    /** Ultima versione già notificata (la notifica suona una volta sola per versione). */
    var notifiedVersion: String
        get() = sp.getString("notified_version", "") ?: ""
        set(v) = sp.edit().putString("notified_version", v).apply()
    var notifAsked: Boolean
        get() = sp.getBoolean("notif_asked", false)
        set(v) = sp.edit().putBoolean("notif_asked", v).apply()
    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0)
        set(v) = sp.edit().putLong("last_update_check", v).apply()
}
