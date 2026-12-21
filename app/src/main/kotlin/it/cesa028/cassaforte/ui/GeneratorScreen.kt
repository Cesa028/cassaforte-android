package it.cesa028.cassaforte.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.cesa028.cassaforte.AppModel
import it.cesa028.cassaforte.data.Generator

@Composable
fun GeneratorScreen(model: AppModel, copy: (String, String) -> Unit) {
    val p = model.prefs
    var length by remember { mutableIntStateOf(p.genLength) }
    var lower by remember { mutableStateOf(p.genLower) }
    var upper by remember { mutableStateOf(p.genUpper) }
    var digits by remember { mutableStateOf(p.genDigits) }
    var symbols by remember { mutableStateOf(p.genSymbols) }
    var amb by remember { mutableStateOf(p.genAmbiguous) }
    var pw by remember { mutableStateOf("") }
    fun regen() {
        p.genLength = length; p.genLower = lower; p.genUpper = upper; p.genDigits = digits; p.genSymbols = symbols; p.genAmbiguous = amb
        pw = Generator.generate(length, lower, upper, digits, symbols, amb)
    }
    LaunchedEffect(length, lower, upper, digits, symbols, amb) { regen() }
    Column(Modifier.fillMaxSize().background(T.bg)) {
        TopBar("Generatore", if (model.onTabRoot) null else ({ model.back() }))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).bottomInset(Sp.s4).padding(horizontal = Sp.s4, vertical = Sp.s2),
            verticalArrangement = Arrangement.spacedBy(Sp.s3)) {
            Text(pw, Modifier.fillMaxWidth().clip(RoundedCornerShape(Rad.md)).background(T.surf).padding(Sp.s5),
                fontFamily = Mono, fontSize = 22.sp, lineHeight = 30.sp, color = T.text, textAlign = TextAlign.Center)
            StrengthBar(pw, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.s3)) {
                SecondaryButton("Rigenera", { regen() }, Modifier.weight(1f))
                PrimaryButton("Copia", { copy("Password generata", pw) }, Modifier.weight(1f))
            }
            SectionLabel("Lunghezza: $length", Modifier)
            Slider(length.toFloat(), { length = Math.round(it) }, valueRange = 8f..64f,
                colors = SliderDefaults.colors(thumbColor = T.accent, activeTrackColor = T.accent, inactiveTrackColor = T.surf3))
            Panel {
                SwitchRow("Lettere minuscole", lower) { lower = it }; Divider()
                SwitchRow("Lettere maiuscole", upper) { upper = it }; Divider()
                SwitchRow("Numeri", digits) { digits = it }; Divider()
                SwitchRow("Simboli", symbols) { symbols = it }; Divider()
                SwitchRow("Evita caratteri ambigui (O, 0, l, 1…)", amb) { amb = it }
            }
        }
    }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, enabled: Boolean = true, supporting: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .toggleable(checked, enabled = enabled, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
        .padding(horizontal = Sp.s4, vertical = Sp.s2), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, color = if (enabled) T.text else T.muted)
            if (supporting != null) Text(supporting, color = T.muted, fontSize = 13.sp)
        }
        Switch(checked, null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = T.accent, checkedThumbColor = T.onAccent,
            uncheckedTrackColor = T.surf3, uncheckedThumbColor = T.surf, uncheckedBorderColor = T.surf3))
    }
}
