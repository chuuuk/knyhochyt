package ua.knyhochyt.reader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette

/**
 * Renders one bookshelf row (3 columns in portrait, 5 in landscape) resting on a
 * modern minimalist matte bookshelf ledge matching the reference design.
 */
@Composable
fun <T> BookshelfRow(
    items: List<T>,
    columns: Int,
    modifier: Modifier = Modifier,
    itemContent: @Composable (item: T, modifier: Modifier) -> Unit,
) {
    val palette = LocalReaderPalette.current

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (index in 0 until columns) {
                val item = items.getOrNull(index)
                if (item != null) {
                    itemContent(item, Modifier.weight(1f))
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // Matte minimalist shelf ledge (top plane + front lip + subtle drop shadow)
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top horizontal plane
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    .background(palette.shelfTop),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.shelfBorder),
                )
            }

            // Front edge of shelf with soft shadow
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp),
                        ambientColor = palette.shelfShadow,
                        spotColor = palette.shelfShadow,
                    )
                    .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .background(palette.shelfFront),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.shelfBorder),
                )
            }
        }
    }
}
