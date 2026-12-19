package it.cesa028.cassaforte.ui

import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.fragment.app.FragmentActivity
import it.cesa028.cassaforte.*
import java.io.File

@Composable
fun CassaforteRoot(model: AppModel, activity: FragmentActivity, files: FileActions, copy: (String, String) -> Unit, onInstall: (File) -> Unit) {
    CassaforteTheme(model.theme) {
        val snack = remember { SnackbarHostState() }
        val dark = T.dark
        SideEffect {        // icone della barra di stato/navigazione leggibili nel tema scelto dall'app
            val bar = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            activity.enableEdgeToEdge(bar, bar)
        }
        LaunchedEffect(Unit) {
            model.toasts.collect { t ->
                snack.currentSnackbarData?.dismiss()
                val r = snack.showSnackbar(t.text, t.action, duration = if (t.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) t.onAction?.invoke()
            }
        }
        // Indietro: chiude la pagina aperta; dalla radice di un'altra scheda torna a Password (come le app di Apple su Android).
        BackHandler(enabled = model.phase == Phase.Unlocked && (model.stack.size > 1 || model.screen != Screen.Home)) { if (!model.back()) model.resetNav() }
        Box(Modifier.fillMaxSize().background(T.bg).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); model.touch() } }
        }) {
            when (model.phase) {
                Phase.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = T.accent) }
                Phase.NoVault -> WelcomeScreen(model, files::importVault)
                Phase.Locked -> UnlockScreen(model, activity, files::importVault)
                Phase.Unlocked -> Column(Modifier.fillMaxSize()) {
                  val tabbed = model.onTabRoot
                  Box(Modifier.weight(1f).let { if (tabbed) it.consumeWindowInsets(WindowInsets.navigationBars) else it }) {
                  when (val s = model.screen) {
                    Screen.Home -> HomeScreen(model, copy) { }
                    Screen.Cards -> CardsScreen(model, copy)
                    is Screen.Detail -> DetailScreen(model, s.id, copy)
                    is Screen.Edit -> if (s.cardType != null || model.entries.firstOrNull { it.id == s.id }?.isCard == true)
                        CardEditScreen(model, s.id, s.cardType ?: "credit") else EditScreen(model, s.id)
                    Screen.Generator -> GeneratorScreen(model, copy)
                    Screen.Settings -> SettingsScreen(model, activity, files, copy)
                    Screen.About -> AboutScreen(model, onInstall)
                  }
                  }
                  if (tabbed) TabBar(model)
                }
            }
            model.recoveryKeyToShow?.let { rk ->
                RecoveryKeyDialog(rk, { copy("Chiave di recupero", it) }, { model.recoveryKeyToShow = null })
            }
            // Dopo la chiave di recupero (se c'è), la proposta di sblocco biometrico.
            if (model.recoveryKeyToShow == null && model.phase == Phase.Unlocked) BioOfferDialog(model, activity)
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (model.onTabRoot && model.phase == Phase.Unlocked) 64.dp else 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) { d ->
                Snackbar(d, containerColor = T.surf3, contentColor = T.text, actionColor = T.accentText, shape = androidx.compose.foundation.shape.RoundedCornerShape(Rad.md))
            }
        }
    }
}

/** Barra a schede in basso, come su iOS: icona sopra, etichetta sotto, la scheda attiva in blu. */
@Composable
private fun TabBar(model: AppModel) {
    val items = listOf(Triple(Screen.Home, "Password", Lu.Key), Triple(Screen.Cards, "Carte", Lu.CreditCard),
        Triple(Screen.Generator, "Generatore", Lu.Sparkles), Triple(Screen.Settings, "Impostazioni", Lu.Settings))
    Column(Modifier.fillMaxWidth().background(T.bar)) {
        Box(Modifier.fillMaxWidth().height(.6.dp).background(T.border))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup()) {
            items.forEach { (s, label, icon) ->
                val on = model.screen == s
                Column(Modifier.weight(1f).heightIn(min = 54.dp)
                    .selectable(on, role = Role.Tab, onClick = { model.tab(s) }).padding(top = 6.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ico(icon, null, tint = if (on) T.accent else T.tabIdle, size = 24)
                    Text(label, color = if (on) T.accentText else T.tabIdle, style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}
