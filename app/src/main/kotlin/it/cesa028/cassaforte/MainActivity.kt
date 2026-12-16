package it.cesa028.cassaforte

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import it.cesa028.cassaforte.ui.CassaforteRoot
import it.cesa028.cassaforte.ui.FileActions
import it.cesa028.cassaforte.ui.spokenLabel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {
    private val model: AppModel by viewModels()

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        model.externalUiOpen = false
        if (uri != null) model.importVault(uri)
    }
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        model.externalUiOpen = false
        if (uri != null) model.exportVault(uri)
    }

    private val files = object : FileActions {
        override fun importVault() { model.externalUiOpen = true; importLauncher.launch(arrayOf("*/*")) }
        override fun exportVault(backup: Boolean) {
            model.externalUiOpen = true
            val name = if (backup) "cassaforte-" + SimpleDateFormat("yyyy-MM-dd", Locale.ITALY).format(Date()) + ".vault" else "cassaforte.vault"
            exportLauncher.launch(name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Niente schermate né anteprime nelle app recenti (le prove su emulatore usano la build debug).
        if (!BuildConfig.SCREENSHOTS_ALLOWED) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        setContent {
            CassaforteRoot(model, this, files, copy = { label, text -> copySecret(label, text) }, onInstall = { installApk(it) })
        }
    }

    private fun copySecret(label: String, text: String) {
        val s = model.prefs.clipClearSec
        model.clipboard.copy(label, text, s)
        model.toast(if (s > 0) "Copiato: ${spokenLabel(label)}. Gli appunti si svuotano tra $s secondi." else "Copiato: ${spokenLabel(label)}.")
    }

    private fun installApk(f: File) {
        if (!packageManager.canRequestPackageInstalls()) {
            model.externalUiOpen = true
            model.toast("Consenti a Cassaforte di installare app, poi riprova.")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        model.externalUiOpen = true
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.onAppStopped()
    }

    override fun onStart() {
        super.onStart()
        model.onAppStarted()
    }
}
