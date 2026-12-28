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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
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
      // Vetro: scelto nelle Impostazioni, da Android 12 (sfocatura) e non con «testo ad alto contrasto» (chi lo usa vuole colori pieni).
      val highContrast = remember { runCatching { android.provider.Settings.Secure.getInt(activity.contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false) }
      val glass = model.glass && android.os.Build.VERSION.SDK_INT >= 31 && !highContrast
      CompositionLocalProvider(LocalGlass provides glass) {
        val snack = remember { SnackbarHostState() }
        val density = LocalDensity.current
        var barH by remember { mutableStateOf(0.dp) }
        var barTop by remember { mutableFloatStateOf(0f) }
        val pageLayer = rememberGraphicsLayer()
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
            if (model.transferStep != null) TransferScreen(model) else when (model.phase) {
                Phase.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = T.accent) }
                Phase.NoVault -> WelcomeScreen(model, files::importVault)
                Phase.Locked -> UnlockScreen(model, activity, files::importVault)
                Phase.Unlocked -> Box(Modifier.fillMaxSize()) {
                  val tabbed = model.onTabRoot
                  // La pagina scorre sotto la barra delle schede: la si registra in un livello che la barra disegna sfocato.
                  Box(Modifier.fillMaxSize().let { m -> if (tabbed && glass) m.drawWithContent {
                      pageLayer.record { this@drawWithContent.drawContent() }
                      drawLayer(pageLayer)
                  } else m }) {
                  CompositionLocalProvider(LocalBarInset provides if (tabbed) barH else 0.dp) {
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
                  }
                  if (tabbed) TabBar(model, if (glass) pageLayer else null, barTop, Modifier.align(Alignment.BottomCenter).onGloballyPositioned {
                      barTop = it.positionInParent().y; barH = with(density) { it.size.height.toDp() }
                  })
                }
            }
            model.recoveryKeyToShow?.let { rk ->
                RecoveryKeyDialog(rk, { copy("Chiave di recupero", it) }, { model.recoveryKeyToShow = null })
            }
            BackHandler(enabled = model.transferStep != null) { if (model.transferStep is TransferStep.Find || model.transferStep is TransferStep.Done || model.transferStep is TransferStep.AskMaster) model.closeTransfer() else model.cancelTransfer() }
            // Dopo la chiave di recupero (se c'è), la proposta di sblocco biometrico.
            if (model.recoveryKeyToShow == null && model.phase == Phase.Unlocked) BioOfferDialog(model, activity)
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (model.onTabRoot && model.phase == Phase.Unlocked) barH + 8.dp else 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) { d ->
                Snackbar(d, containerColor = T.surf3, contentColor = T.text, actionColor = T.accentText, shape = androidx.compose.foundation.shape.RoundedCornerShape(Rad.md))
            }
        }
    }
  }
}

/** Barra a schede in basso, come su iOS: icona sopra, etichetta sotto, la scheda attiva in blu. */
@Composable
private fun TabBar(model: AppModel, backdrop: GraphicsLayer?, top: Float, modifier: Modifier) {
    val items = listOf(Triple(Screen.Home, "Password", Lu.Key), Triple(Screen.Cards, "Carte", Lu.CreditCard),
        Triple(Screen.Generator, "Generatore", Lu.Sparkles), Triple(Screen.Settings, "Impostazioni", Lu.Settings))
    Box(modifier.fillMaxWidth()) {
      if (backdrop != null) Backdrop(backdrop, top)          // vetro: la pagina sotto, sfocata e curvata ai bordi
      Column(Modifier.fillMaxWidth().background(if (backdrop != null) T.barGlass else T.bar.copy(alpha = 1f))) {
        if (backdrop != null) Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(T.rimHi2, T.rimLo, T.rimHi))))
        else Box(Modifier.fillMaxWidth().height(.6.dp).background(T.border))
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
}
