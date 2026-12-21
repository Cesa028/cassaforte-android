package it.cesa028.cassaforte.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/*
 * «Liquid Glass» per Compose.
 *  - Superfici (schede, pulsanti piccoli, pillole): tinta traslucida, bagliore interno in alto e bordo di luce
 *    ad anello sottile con gradiente a 135° (riflessi sui due angoli opposti). Lo sfondo dell'app è una tinta unita.
 *  - Barra delle schede: sfocatura vera di ciò che scorre sotto (Android 12+) e, da Android 13, una leggera lente
 *    che curva l'immagine vicino ai bordi. Niente lente sulle schede grandi: costerebbe fotogrammi.
 *  - Spento (impostazione, Android < 12 o «testo ad alto contrasto» attivo): colori pieni come prima.
 */

/** true se l'effetto vetro è attivo in questa schermata. */
val LocalGlass = staticCompositionLocalOf { false }

/** Altezza della barra delle schede che copre il fondo della pagina (0 se non c'è): serve per il margine in fondo. */
val LocalBarInset = compositionLocalOf { 0.dp }

/** true dentro le azioni della barra superiore: lì i pulsanti icona diventano bottoni di vetro. */
val LocalInTopBar = staticCompositionLocalOf { false }

/** Superficie di vetro; spenta, è la superficie piena [fallback]. */
fun Modifier.glass(shape: Shape, t: Tokens, on: Boolean, tint: Color = t.glassTint, fallback: Color = t.surf, rim: Boolean = true): Modifier =
    if (!on) clip(shape).background(fallback)
    else clip(shape).background(tint).drawWithCache {
        val glow = Brush.verticalGradient(0f to t.glassGlow, .45f to Color.Transparent)
        // 135°: dall'angolo in alto a sinistra a quello in basso a destra, chiaro ai due capi e spento in mezzo
        val ring = Brush.linearGradient(0f to t.rimHi, .5f to t.rimLo, 1f to t.rimHi2, start = Offset.Zero, end = Offset(size.width, size.height))
        val outline = shape.createOutline(size, layoutDirection, this)
        val w = 1.dp.toPx() * 2           // metà resta fuori dal ritaglio: anello di 1 dp
        onDrawWithContent {
            drawRect(glow)
            drawContent()
            if (rim) drawOutline(outline, ring, style = Stroke(w))
        }
    }

@Composable
fun Modifier.glass(shape: Shape, tint: Color = T.glassTint, fallback: Color = T.surf, rim: Boolean = true): Modifier =
    glass(shape, T, LocalGlass.current, tint, fallback, rim)

/** Margine in fondo alle pagine: sopra la barra delle schede se c'è, altrimenti sopra la barra di navigazione. */
@Composable
fun Modifier.bottomInset(extra: Dp = 0.dp): Modifier {
    val bar = LocalBarInset.current
    return if (bar > 0.dp) this.then(Modifier.padding(bottom = bar + extra))
    else this.then(Modifier.navigationBarsPadding().padding(bottom = extra))
}

// Lente: vicino ai bordi i campioni vengono presi più verso il centro (ingrandimento curvo, come il bordo di un vetro spesso).
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float band;
half4 main(float2 p) {
    float2 c = size * 0.5;
    float ky = 1.0 - smoothstep(0.0, band, min(p.y, size.y - p.y));
    float kx = 1.0 - smoothstep(0.0, band * 2.0, min(p.x, size.x - p.x));
    float2 q = float2(c.x + (p.x - c.x) * (1.0 - 0.06 * kx), c.y + (p.y - c.y) * (1.0 - 0.30 * ky));
    return content.eval(q);
}
"""

/**
 * Sfondo di vetro sfocato per la barra: disegna [backdrop] (la pagina registrata sotto) spostato di [top],
 * sfocato e, da Android 13, passato nella lente. Va messo come primo figlio di un Box della barra.
 */
@Composable
fun BoxScope.Backdrop(backdrop: GraphicsLayer, top: Float, blur: Dp = 24.dp, lens: Boolean = true) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val effect: RenderEffect? = remember(size, blur) {
        if (Build.VERSION.SDK_INT < 31 || size == IntSize.Zero) null
        else {
            val r = blur.value * 2.75f
            val blurFx = android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP)
            if (lens && Build.VERSION.SDK_INT >= 33) {
                val sh = RuntimeShader(LENS).apply {
                    setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
                    setFloatUniform("band", size.height * .35f)
                }
                android.graphics.RenderEffect.createChainEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content"), blurFx)
                    .asComposeRenderEffect()
            } else BlurEffect(r, r, TileMode.Clamp)
        }
    }
    Box(Modifier.matchParentSize().onSizeChanged { size = it }
        .graphicsLayer { renderEffect = effect; clip = true }
        .drawBehind { translate(top = -top) { drawLayer(backdrop) } })
}

