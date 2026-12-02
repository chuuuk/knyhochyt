package ua.knyhochyt.reader.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.ui.theme.CustomThemePaletteGenerator
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Clean native Compose HSV color wheel dialog for selecting a custom theme color
 * and toggling "Застосувати усюди" ("Apply everywhere").
 */
@Composable
internal fun CustomColorPickerDialog(
    initialColorArgb: Int,
    initialApplyEverywhere: Boolean,
    onDismiss: () -> Unit,
    onApply: (colorArgb: Int, applyEverywhere: Boolean) -> Unit,
) {
    val palette = LocalReaderPalette.current
    val initialHsv = remember(initialColorArgb) {
        CustomThemePaletteGenerator.colorToHsv(Color(initialColorArgb or 0xFF000000.toInt()))
    }

    var hue by remember(initialColorArgb) { mutableFloatStateOf(initialHsv.first) }
    var saturation by remember(initialColorArgb) { mutableFloatStateOf(initialHsv.second) }
    var value by remember(initialColorArgb) { mutableFloatStateOf(initialHsv.third.coerceAtLeast(0.15f)) }
    var applyEverywhere by remember(initialApplyEverywhere) { mutableStateOf(initialApplyEverywhere) }

    val selectedColor = CustomThemePaletteGenerator.hsvToColor(hue, saturation, value)
    val selectedArgb = CustomThemePaletteGenerator.colorToOpaqueArgb(selectedColor)
    val onSelectedColor = CustomThemePaletteGenerator.readableOnColor(selectedColor)
    val hexLabel = CustomThemePaletteGenerator.formatHexRgb(selectedArgb)
    val dialogShape = RoundedCornerShape(22.dp)
    val buttonShape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 390.dp)
                .shadow(14.dp, dialogShape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(dialogShape)
                .background(palette.surface)
                .border(1.dp, palette.border, dialogShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = appString(R.string.custom_color_dialog_title),
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Native Jetpack Compose HSV Color Wheel
            HsvColorWheel(
                hue = hue,
                saturation = saturation,
                value = value,
                borderColor = palette.border,
                onHueSaturationChange = { nextHue, nextSat ->
                    hue = nextHue
                    saturation = nextSat
                },
                modifier = Modifier.size(204.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Brightness / Value slider label
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = appString(R.string.custom_color_brightness),
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                )
                Text(
                    text = "${(value * 100f).toInt()}%",
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            HsvValueSlider(
                hue = hue,
                saturation = saturation,
                value = value,
                borderColor = palette.border,
                thumbRingColor = palette.surface,
                onValueChange = { value = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Live color preview swatch with automatic contrast demonstration
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bg)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(selectedColor)
                            .border(1.dp, palette.border, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Аа",
                            color = onSelectedColor,
                            fontFamily = ReaderFonts.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                    Column {
                        Text(
                            text = appString(R.string.custom_color_preview_label),
                            color = palette.muted,
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = hexLabel,
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // "Застосувати усюди" / "Apply everywhere" toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { applyEverywhere = !applyEverywhere }
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = appString(R.string.custom_color_apply_everywhere),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = appString(R.string.custom_color_apply_everywhere_desc),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }

                Switch(
                    checked = applyEverywhere,
                    onCheckedChange = { applyEverywhere = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.fabContent,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.muted,
                        uncheckedTrackColor = palette.surfaceElevated,
                        uncheckedBorderColor = palette.border,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Harmonized rounded-rectangle action buttons: "Скасувати" / "Застосувати"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(buttonShape)
                        .background(palette.bg)
                        .border(1.dp, palette.border, buttonShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.settings_cancel),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(buttonShape)
                        .background(selectedColor)
                        .border(1.dp, palette.border.copy(alpha = 0.5f), buttonShape)
                        .clickable { onApply(selectedArgb, applyEverywhere) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.custom_color_apply),
                        color = onSelectedColor,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HsvColorWheel(
    hue: Float,
    saturation: Float,
    value: Float,
    borderColor: Color,
    onHueSaturationChange: (hue: Float, saturation: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hueSweepColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000),
        )
    }

    var wheelDiameterPx by remember { mutableFloatStateOf(1f) }

    fun updateFromPoint(point: Offset) {
        val radius = (wheelDiameterPx / 2f).coerceAtLeast(1f)
        val dx = point.x - radius
        val dy = point.y - radius
        val dist = hypot(dx, dy).coerceAtMost(radius)
        var angleDeg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (angleDeg < 0f) angleDeg += 360f
        val nextSat = (dist / radius).coerceIn(0f, 1f)
        onHueSaturationChange(angleDeg, nextSat)
    }

    val selectedColor = CustomThemePaletteGenerator.hsvToColor(hue, saturation, value)

    Box(
        modifier = modifier
            .onSizeChanged { size ->
                wheelDiameterPx = minOf(size.width, size.height).toFloat().coerceAtLeast(1f)
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    updateFromPoint(offset)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset -> updateFromPoint(offset) },
                    onDrag = { change, _ ->
                        change.consume()
                        updateFromPoint(change.position)
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = (minOf(size.width, size.height) / 2f) - 2.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)

            // 1. Hue sweep wheel
            drawCircle(
                brush = Brush.sweepGradient(colors = hueSweepColors, center = center),
                radius = radius,
                center = center,
            )

            // 2. Radial white->transparent overlay for saturation
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // 3. Brightness/value dimming overlay
            val dimAlpha = (1f - value).coerceIn(0f, 1f)
            if (dimAlpha > 0.001f) {
                drawCircle(
                    color = Color.Black.copy(alpha = dimAlpha),
                    radius = radius,
                    center = center,
                )
            }

            // 4. Crisp outer border
            drawCircle(
                color = borderColor,
                radius = radius,
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )

            // 5. Draggable selector ring
            val angleRad = hue * (PI / 180.0)
            val selectorDist = saturation.coerceIn(0f, 1f) * radius
            val selectorCenter = Offset(
                x = center.x + (cos(angleRad) * selectorDist).toFloat(),
                y = center.y + (sin(angleRad) * selectorDist).toFloat(),
            )
            val indicatorRadius = 10.dp.toPx()
            drawCircle(
                color = selectedColor,
                radius = indicatorRadius,
                center = selectorCenter,
            )
            drawCircle(
                color = Color(0xCC000000),
                radius = indicatorRadius + 1.5.dp.toPx(),
                center = selectorCenter,
                style = Stroke(width = 2.dp.toPx()),
            )
            drawCircle(
                color = Color.White,
                radius = indicatorRadius,
                center = selectorCenter,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun HsvValueSlider(
    hue: Float,
    saturation: Float,
    value: Float,
    borderColor: Color,
    thumbRingColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val fullBrightColor = CustomThemePaletteGenerator.hsvToColor(hue, saturation, 1f)
    val currentColor = CustomThemePaletteGenerator.hsvToColor(hue, saturation, value)

    fun updateForX(x: Float) {
        val next = (x / trackWidthPx.coerceAtLeast(1f)).coerceIn(0.08f, 1f)
        onValueChange(next)
    }

    Box(
        modifier = modifier
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset -> updateForX(offset.x) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> updateForX(offset.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateForX(change.position.x)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackHeight = 12.dp.toPx()
            val thumbRadius = 10.dp.toPx()
            val centerY = size.height / 2f
            val usableWidth = (size.width - thumbRadius * 2).coerceAtLeast(1f)
            val fraction = ((value - 0.08f) / 0.92f).coerceIn(0f, 1f)
            val thumbX = thumbRadius + usableWidth * fraction
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF141414), fullBrightColor),
                    startX = thumbRadius,
                    endX = thumbRadius + usableWidth,
                ),
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )

            drawCircle(
                color = currentColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = thumbRingColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
                style = Stroke(width = 2.2.dp.toPx()),
            )
            drawCircle(
                color = borderColor,
                radius = thumbRadius + 1.dp.toPx(),
                center = Offset(thumbX, centerY),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}
