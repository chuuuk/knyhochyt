package ua.knyhochyt.reader.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.ReaderThemes
import ua.knyhochyt.reader.ui.theme.appLocale
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.roundToInt

/**
 * Shared redesigned Reader Appearance controls used in both [ReaderSettingsSheet]
 * and [AppSettingsScreen]:
 * - 5 equal-width 16dp rounded Page Color cards with top-right circular checkmark badge
 * - Continuous thin 6dp sliders (no tick dots, no vertical handle)
 * - Warm light ("Вимкнено" / "Off" at 0%), Text size flanked by circular A− / A+ buttons
 * - Line spacing (locale formatted, e.g. 1,70), Margins (clean integer, no units)
 * - Clean Font buttons (14dp corners, "✓ Із засічками" / "Без засічок")
 */
@Composable
fun ReaderAppearanceControls(
    style: GlobalReaderStyleEntity,
    onSelectTheme: (String) -> Unit,
    onSetWarmFilter: (Int) -> Unit,
    onSelectFontFamily: (ReaderFontFamily) -> Unit,
    onSetFontSize: (Int) -> Unit,
    onSetLineHeight: (Float) -> Unit,
    onSetSideMargin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val locale = appLocale()

    Column(modifier = modifier.fillMaxWidth()) {
        // 1. Page Color: 5 equal-width 16dp rounded cards with top-right check badge
        ControlSectionLabel(appString(R.string.settings_theme_label))
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ReaderThemes.all.forEach { themeOption ->
                val selected = themeOption.id == style.themeId
                val nameRes = when (themeOption.id) {
                    ReaderThemes.CREAM_ID -> R.string.theme_cream
                    ReaderThemes.WHITE_ID -> R.string.theme_white
                    ReaderThemes.SEPIA_ID -> R.string.theme_sepia
                    ReaderThemes.DARK_ID -> R.string.theme_dark
                    else -> R.string.theme_oled
                }
                val cardShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(themeOption.bg)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) palette.accent else palette.border,
                                shape = cardShape,
                            )
                            .clickable { onSelectTheme(themeOption.id) }
                            .padding(vertical = 10.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Aa",
                            color = themeOption.text,
                            fontFamily = ReaderFonts.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = appString(nameRes),
                            color = themeOption.text,
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 3.dp, y = (-3).dp)
                                .size(17.dp)
                                .clip(CircleShape)
                                .background(palette.accent)
                                .border(1.5.dp, palette.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = palette.fabContent,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Warm light ("Вимкнено" / "Off" at 0%, otherwise "X%")
        ControlValueHeader(
            label = appString(R.string.settings_warm_filter),
            valueText = if (style.warmFilterPercent <= 0) {
                appString(R.string.settings_warm_off)
            } else {
                "${style.warmFilterPercent}%"
            },
        )
        Spacer(modifier = Modifier.height(4.dp))
        SleekThinSlider(
            value = style.warmFilterPercent.toFloat(),
            valueRange = 0f..100f,
            onValueChange = { onSetWarmFilter(it.roundToInt().coerceIn(0, 100)) },
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Font: 2 equal-width 14dp rounded buttons (clean labels, no Serif/Sans suffixes)
        ControlSectionLabel(appString(R.string.settings_font_label))
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FontChoiceButton(
                label = appString(R.string.settings_font_serif),
                fontFamily = ReaderFonts.Serif,
                selected = style.fontFamily == ReaderFontFamily.SERIF,
                onClick = { onSelectFontFamily(ReaderFontFamily.SERIF) },
                modifier = Modifier.weight(1f),
            )
            FontChoiceButton(
                label = appString(R.string.settings_font_sans),
                fontFamily = ReaderFonts.Sans,
                selected = style.fontFamily == ReaderFontFamily.SANS_SERIF,
                onClick = { onSelectFontFamily(ReaderFontFamily.SANS_SERIF) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Text size (11..32, NO "sp" suffix, flanked by circular outlined A− and A+ buttons)
        val clampedFontSize = style.fontSizeSp.coerceIn(11, 32)
        ControlValueHeader(
            label = appString(R.string.settings_font_size),
            valueText = clampedFontSize.toString(),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val decDesc = appString(R.string.cd_decrease_font)
            CircularStepButton(
                label = "A−",
                enabled = clampedFontSize > 11,
                contentDesc = decDesc,
                onClick = { onSetFontSize((clampedFontSize - 1).coerceIn(11, 32)) },
            )

            SleekThinSlider(
                value = clampedFontSize.toFloat(),
                valueRange = 11f..32f,
                onValueChange = { onSetFontSize(it.roundToInt().coerceIn(11, 32)) },
                modifier = Modifier.weight(1f),
            )

            val incDesc = appString(R.string.cd_increase_font)
            CircularStepButton(
                label = "A+",
                enabled = clampedFontSize < 32,
                contentDesc = incDesc,
                onClick = { onSetFontSize((clampedFontSize + 1).coerceIn(11, 32)) },
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Line spacing (e.g., 1,70 in UK / 1.70 in EN)
        ControlValueHeader(
            label = appString(R.string.settings_line_height),
            valueText = String.format(locale, "%.2f", style.lineHeightMultiplier),
        )
        Spacer(modifier = Modifier.height(4.dp))
        SleekThinSlider(
            value = style.lineHeightMultiplier,
            valueRange = 1.30f..2.00f,
            onValueChange = { raw ->
                val stepped = ((raw * 20f).roundToInt() / 20f).coerceIn(1.30f, 2.00f)
                onSetLineHeight(stepped)
            },
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 6. Margins (12..36, clean integer, NO "dp" suffix)
        val clampedMargin = style.sideMarginDp.coerceIn(12, 36)
        ControlValueHeader(
            label = appString(R.string.settings_side_margins),
            valueText = clampedMargin.toString(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        SleekThinSlider(
            value = clampedMargin.toFloat(),
            valueRange = 12f..36f,
            onValueChange = { raw ->
                val even = ((raw / 2f).roundToInt() * 2).coerceIn(12, 36)
                onSetSideMargin(even)
            },
        )
    }
}

@Composable
private fun ControlSectionLabel(text: String) {
    val palette = LocalReaderPalette.current
    Text(
        text = text,
        color = palette.muted,
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
    )
}

@Composable
private fun ControlValueHeader(
    label: String,
    valueText: String,
) {
    val palette = LocalReaderPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = palette.muted,
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
        )
        Text(
            text = valueText,
            color = palette.text,
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
        )
    }
}

@Composable
private fun CircularStepButton(
    label: String,
    enabled: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(Color.Transparent)
            .border(
                width = 1.dp,
                color = if (enabled) palette.border else palette.border.copy(alpha = 0.4f),
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) palette.text else palette.muted.copy(alpha = 0.45f),
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun FontChoiceButton(
    label: String,
    fontFamily: FontFamily,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) palette.accentSoft else palette.surfaceElevated)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) palette.accent else palette.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            color = if (selected) palette.accent else palette.text,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Sleek continuous thin slider:
 * - 6dp rounded track height, subtle inactive outline, solid accent active fill
 * - 19dp circular thumb with crisp surface ring (no tick dots, no vertical handle)
 */
@Composable
fun SleekThinSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val latestOnChange by rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)

    fun mapXToValue(x: Float, thumbRadiusPx: Float): Float {
        val usable = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val norm = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
        return valueRange.start + norm * span
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                val thumbRadiusPx = 9.5.dp.toPx()
                detectTapGestures { offset ->
                    latestOnChange(mapXToValue(offset.x, thumbRadiusPx))
                }
            }
            .pointerInput(valueRange) {
                val thumbRadiusPx = 9.5.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        latestOnChange(mapXToValue(offset.x, thumbRadiusPx))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        latestOnChange(mapXToValue(change.position.x, thumbRadiusPx))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
        ) {
            val trackHeight = 6.dp.toPx()
            val thumbRadius = 9.5.dp.toPx()
            val centerY = size.height / 2f
            val trackStart = thumbRadius
            val trackWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
            val thumbX = trackStart + trackWidth * fraction
            val trackRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Inactive track fill
            drawRoundRect(
                color = palette.surfaceElevated,
                topLeft = Offset(trackStart, centerY - trackHeight / 2f),
                size = Size(trackWidth, trackHeight),
                cornerRadius = trackRadius,
            )
            // Subtle outline on inactive track
            drawRoundRect(
                color = palette.border,
                topLeft = Offset(trackStart, centerY - trackHeight / 2f),
                size = Size(trackWidth, trackHeight),
                cornerRadius = trackRadius,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Solid accent active track fill
            val activeWidth = (thumbX - trackStart).coerceAtLeast(0f)
            if (activeWidth > 0.5f) {
                drawRoundRect(
                    color = palette.accent,
                    topLeft = Offset(trackStart, centerY - trackHeight / 2f),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = trackRadius,
                )
            }

            // Soft thumb shadow + solid circular thumb + crisp surface ring
            drawCircle(
                color = palette.shelfShadow.copy(alpha = 0.25f),
                radius = thumbRadius + 1.5.dp.toPx(),
                center = Offset(thumbX, centerY + 1.dp.toPx()),
            )
            drawCircle(
                color = palette.accent,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = palette.surface,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}
