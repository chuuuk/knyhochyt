package ua.knyhochyt.reader.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Global warm night filter (0%..100%) rendered across the entire app content.
 * Uses an offscreen compositing layer with Multiply blend mode so warm amber
 * softens bright surfaces while preserving true #000000 black on OLED screens.
 */
@Composable
fun WarmNightFilterContainer(
    warmFilterPercent: Int,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val clamped = warmFilterPercent.coerceIn(0, 100)
    val tintModifier = if (clamped > 0) {
        val alpha = (clamped / 100f) * 0.34f
        val warmAmber = Color(0xFFFFA83E)
        Modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                // Blend amber multiply onto content; interpolate white -> amber by alpha
                // Multiply with (1 - alpha) * 1 + alpha * warmAmber keeps pure black #000000 untouched.
                val r = 1f - alpha * (1f - warmAmber.red)
                val g = 1f - alpha * (1f - warmAmber.green)
                val b = 1f - alpha * (1f - warmAmber.blue)
                drawRect(
                    color = Color(red = r, green = g, blue = b, alpha = 1f),
                    blendMode = BlendMode.Multiply,
                )
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(tintModifier),
        content = content,
    )
}
