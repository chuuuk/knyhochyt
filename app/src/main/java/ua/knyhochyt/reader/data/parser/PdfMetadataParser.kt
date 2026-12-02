package ua.knyhochyt.reader.data.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import ua.knyhochyt.reader.data.local.BookFormat
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * PDF metadata and cover thumbnail extractor powered by Android's native PdfRenderer.
 * Renders onto an eye-care Cream background (#F4EFE6) rather than pure #FFFFFF.
 */
object PdfMetadataParser {

    private const val EYE_CARE_CREAM_BG: Int = 0xFFF4EFE6.toInt()
    private const val COVER_TARGET_WIDTH: Int = 420

    fun parse(context: Context, uri: Uri, fallbackFileName: String): BookMetadata {
        val pfd = openParcelFileDescriptor(context, uri)
            ?: return BookMetadata(
                title = cleanTitleFromFilename(fallbackFileName),
                author = "PDF-документ",
                format = BookFormat.PDF,
                estimatedTotalPages = 1,
            )

        return pfd.use { descriptor ->
            try {
                PdfRenderer(descriptor).use { renderer ->
                    val pageCount = renderer.pageCount.coerceAtLeast(1)
                    val coverBytes = if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page ->
                            val scale = COVER_TARGET_WIDTH.toFloat() / page.width.coerceAtLeast(1)
                            val width = COVER_TARGET_WIDTH
                            val height = (page.height * scale).toInt().coerceIn(200, 760)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bitmap).drawColor(EYE_CARE_CREAM_BG)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                )
                                ByteArrayOutputStream().use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
                                    out.toByteArray()
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    } else {
                        null
                    }

                    BookMetadata(
                        title = cleanTitleFromFilename(fallbackFileName),
                        author = "PDF • $pageCount стор.",
                        format = BookFormat.PDF,
                        coverBytes = coverBytes,
                        coverExtension = "jpg",
                        estimatedTotalPages = pageCount,
                    )
                }
            } catch (_: Exception) {
                BookMetadata(
                    title = cleanTitleFromFilename(fallbackFileName),
                    author = "PDF-документ",
                    format = BookFormat.PDF,
                    estimatedTotalPages = 1,
                )
            }
        }
    }

    fun renderPageBitmap(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        targetWidthPx: Int,
    ): Bitmap? {
        val pfd = openParcelFileDescriptor(context, uri) ?: return null
        return pfd.use { descriptor ->
            try {
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val width = targetWidthPx.coerceIn(320, 1600)
                        val scale = width.toFloat() / page.width.coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceIn(240, 2600)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(EYE_CARE_CREAM_BG)
                        page.render(
                            bitmap,
                            null,
                            null,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                        )
                        bitmap
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun openParcelFileDescriptor(context: Context, uri: Uri): ParcelFileDescriptor? {
        return try {
            if (uri.scheme == "file") {
                val file = File(uri.path ?: return null)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } catch (_: Exception) {
            null
        }
    }
}
