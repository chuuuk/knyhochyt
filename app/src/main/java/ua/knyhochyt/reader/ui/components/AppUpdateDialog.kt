package ua.knyhochyt.reader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.ui.state.AppUpdateUiState
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString

/**
 * Modal OTA update dialog styled with [LocalReaderPalette] and harmonized rounded-rectangle buttons.
 */
@Composable
fun AppUpdateDialog(
    updateState: AppUpdateUiState,
    onDismiss: () -> Unit,
    onDownloadAndUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val release = updateState.availableRelease ?: return
    val palette = LocalReaderPalette.current
    val dialogShape = RoundedCornerShape(22.dp)
    val buttonShape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (!updateState.isDownloading) onDismiss()
                },
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp)
                .shadow(14.dp, dialogShape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(dialogShape)
                .background(palette.surface)
                .border(1.dp, palette.border, dialogShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdateAlt,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = appString(R.string.update_dialog_title),
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = appString(R.string.update_dialog_version_fmt, release.tagName),
                color = palette.accent,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )

            if (release.releaseNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                val notesShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .clip(notesShape)
                        .background(palette.bg)
                        .border(1.dp, palette.border, notesShape)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = release.releaseNotes,
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                }
            }

            if (updateState.isDownloading) {
                Spacer(modifier = Modifier.height(14.dp))
                val progress = updateState.downloadProgress
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        color = palette.accent,
                        trackColor = palette.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = appString(
                            R.string.update_dialog_downloading_pct_fmt,
                            (progress * 100f).toInt().coerceIn(0, 100),
                        ),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 12.sp,
                    )
                } else {
                    LinearProgressIndicator(
                        color = palette.accent,
                        trackColor = palette.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = appString(R.string.update_dialog_downloading),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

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
                        .clickable(enabled = !updateState.isDownloading, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.update_dialog_later),
                        color = if (updateState.isDownloading) palette.muted else palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(44.dp)
                        .clip(buttonShape)
                        .background(
                            if (updateState.isDownloading) palette.accent.copy(alpha = 0.55f) else palette.accent,
                        )
                        .clickable(enabled = !updateState.isDownloading, onClick = onDownloadAndUpdate)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.update_dialog_download),
                        color = palette.fabContent,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
