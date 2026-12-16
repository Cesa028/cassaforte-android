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
        BackHandler(enabled = model.phase == Phase.Unlocked && model.stack.size > 1) { model.back() }
        Box(Modifier.fillMaxSize().background(T.bg).pointerInput(Unit) {
            awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); model.touch() } }
        }) {
            when (model.phase) {
                Phase.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = T.accent) }
                Phase.NoVault -> WelcomeScreen(model, files::importVault)
                Phase.Locked -> UnlockScreen(model, activity, files::importVault)
                Phase.Unlocked -> when (val s = model.screen) {
                    Screen.Home -> HomeScreen(model, copy) { }
                    is Screen.Detail -> DetailScreen(model, s.id, copy)
                    is Screen.Edit -> if (s.cardType != null || model.entries.firstOrNull { it.id == s.id }?.isCard == true)
                        CardEditScreen(model, s.id, s.cardType ?: "credit") else EditScreen(model, s.id)
                    Screen.Generator -> GeneratorScreen(model, copy)
                    Screen.Settings -> SettingsScreen(model, activity, files, copy)
                    Screen.About -> AboutScreen(model, onInstall)
                }
            }
            model.recoveryKeyToShow?.let { rk ->
                RecoveryKeyDialog(rk, { copy("Chiave di recupero", it) }, { model.recoveryKeyToShow = null })
            }
            // Dopo la chiave di recupero (se c'è), la proposta di sblocco biometrico.
            if (model.recoveryKeyToShow == null && model.phase == Phase.Unlocked) BioOfferDialog(model, activity)
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (model.screen == Screen.Home && model.phase == Phase.Unlocked) 80.dp else 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) { d ->
                Snackbar(d, containerColor = T.surf3, contentColor = T.text, actionColor = T.accentText, shape = androidx.compose.foundation.shape.RoundedCornerShape(Rad.md))
            }
        }
    }
}
