package it.cesa028.cassaforte.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import it.cesa028.cassaforte.MainActivity
import it.cesa028.cassaforte.R

/**
 * Notifica «È disponibile Cassaforte X.Y.Z». Contiene solo il numero di versione, mai dati dell'archivio.
 * Toccandola si apre l'app sulla pagina Informazioni (dopo lo sblocco).
 */
object UpdateNotifier {
    private const val CHANNEL = "aggiornamenti"
    private const val ID = 1001
    const val EXTRA_OPEN_UPDATE = "it.cesa028.cassaforte.OPEN_UPDATE"

    /** Android 13+ chiede il permesso; prima basta che le notifiche dell'app non siano spente. */
    fun allowed(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** Vero se la notifica è stata mostrata (falso se le notifiche sono spente o senza permesso). */
    fun show(ctx: Context, version: String, quiet: Boolean = false): Boolean {
        if (!allowed(ctx)) return false
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Aggiornamenti", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Avvisa quando su GitHub c'è una nuova versione di Cassaforte."
        })
        val open = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_UPDATE, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("È disponibile Cassaforte $version")
            .setContentText("Tocca per scaricarla e installarla.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(quiet)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        return try { NotificationManagerCompat.from(ctx).notify(ID, n); true } catch (_: SecurityException) { false }
    }

    fun cancel(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID)
}
