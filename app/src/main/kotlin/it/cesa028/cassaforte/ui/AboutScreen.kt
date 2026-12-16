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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.BuildConfig
import it.cesa028.cassaforte.net.Updater
import java.io.File

private fun asset(ctx: android.content.Context, name: String) =
    runCatching { ctx.assets.open(name).use { String(it.readBytes(), Charsets.UTF_8) } }.getOrDefault("File non trovato.")

@Composable
fun AboutScreen(model: AppModel, onInstall: (File) -> Unit) {
    val ctx = LocalContext.current
    var licenseOpen by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Informazioni", { model.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Sp.s4, vertical = Sp.s2),
            verticalArrangement = Arrangement.spacedBy(Sp.s3), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Cassaforte", style = MaterialTheme.typography.headlineMedium, color = T.text)
            Text("Versione ${BuildConfig.VERSION_NAME} per Android", color = T.muted)
            Text("© 2026 Cesa028 · Licenza MIT", color = T.text2)
            Text("Gestore di password cifrato, solo sul tuo telefono. Nessun account, nessun cloud, nessuna analisi d'uso.", color = T.muted, textAlign = TextAlign.Center)

            SectionLabel("Aggiornamenti", Modifier)
            Panel(Modifier) {
                Column(Modifier.padding(Sp.s4), verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
                    model.updateStatus?.let { Text(it, color = T.text) }
                    model.updateProgress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth(), color = T.accent, trackColor = T.surf3) }
                    val u = model.update
                    if (u != null) PrimaryButton("Scarica e installa ${u.version}", { model.downloadUpdate(onInstall) }, enabled = model.updateProgress == null)
                    SecondaryButton("Cerca aggiornamenti", { model.checkUpdates() })
                    Text("Controllo su ${Updater.REPO}: solo HTTPS, nome del file atteso e impronta SHA-256. Android accetta l'aggiornamento solo se è firmato con la stessa chiave.", color = T.muted, fontSize = 12.sp)
                }
            }

            SectionLabel("Licenze", Modifier)
            Panel(Modifier) {
                ClickRow("Licenza MIT di Cassaforte") { licenseOpen = "LICENSE.txt" }
                Divider()
                ClickRow("Componenti di terze parti") { licenseOpen = "THIRD-PARTY-NOTICES.txt" }
            }
            Text("Codice sorgente: github.com/${Updater.REPO}", color = T.accentText, fontSize = 13.sp)
        }
    }
    licenseOpen?.let { f ->
        AlertDialog(onDismissRequest = { licenseOpen = null }, containerColor = T.surf, titleContentColor = T.text, textContentColor = T.text2,
            title = { Text(if (f == "LICENSE.txt") "Licenza MIT" else "Terze parti") },
            text = { Text(asset(ctx, f), Modifier.verticalScroll(rememberScrollState()), fontSize = 12.sp, fontFamily = Mono) },
            confirmButton = { TextButton({ licenseOpen = null }) { Text("Chiudi", color = T.accentText) } })
    }
}

@Composable
private fun ClickRow(text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = Sp.s4), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = T.text)
        Ico(Lu.ChevronRight, null, size = 18)
    }
}
