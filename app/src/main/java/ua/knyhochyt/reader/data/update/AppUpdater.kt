package ua.knyhochyt.reader.data.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.knyhochyt.reader.data.backup.SimpleJsonCodec
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pure semantic version comparator (`major.minor.patch`) supporting optional leading `v`
 * and pre-release suffixes (e.g., `v1.0.1`, `1.2.0-beta`).
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    companion object {
        fun parse(raw: String): SemanticVersion? {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .trim()
            if (cleaned.isEmpty()) return null
            val parts = cleaned.split('.')
            if (parts.isEmpty() || parts.size > 3) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
            if (major < 0 || minor < 0 || patch < 0) return null
            return SemanticVersion(major = major, minor = minor, patch = patch)
        }

        fun isNewerThan(latestTag: String, currentVersion: String): Boolean {
            val latest = parse(latestTag) ?: return false
            val current = parse(currentVersion) ?: return false
            return latest > current
        }
    }
}

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
)

sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult
    data object Failed : UpdateCheckResult
}

object GitHubReleaseParser {

    fun parseLatestRelease(json: String): GitHubReleaseInfo? {
        return try {
            val root = SimpleJsonCodec.parseObject(json)
            if (root["draft"] == true || root["prerelease"] == true) return null
            val tagName = (root["tag_name"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: return null
            val title = (root["name"] as? String)?.trim().orEmpty().ifEmpty { tagName }
            val body = (root["body"] as? String)?.trim().orEmpty()
            val htmlUrl = (root["html_url"] as? String)?.trim().orEmpty()

            val assets = (root["assets"] as? List<*>)
                ?.mapNotNull { it as? Map<*, *> }
                .orEmpty()

            val apkAssets = assets.filter { asset ->
                val name = (asset["name"] as? String)?.lowercase().orEmpty()
                val url = (asset["browser_download_url"] as? String)?.trim().orEmpty()
                name.endsWith(".apk") && url.startsWith("https://", ignoreCase = true)
            }
            if (apkAssets.isEmpty()) return null

            // Prefer official release APK over any debug/migration APK if both are ever present
            val preferredAsset = apkAssets.firstOrNull { asset ->
                val name = (asset["name"] as? String)?.lowercase().orEmpty()
                !name.contains("debug") && !name.contains("migration")
            } ?: apkAssets.first()

            val apkName = (preferredAsset["name"] as? String)?.trim().orEmpty()
            val apkUrl = (preferredAsset["browser_download_url"] as? String)?.trim().orEmpty()
            val apkSize = (preferredAsset["size"] as? Number)?.toLong() ?: -1L
            if (apkName.isEmpty() || apkUrl.isEmpty()) return null

            GitHubReleaseInfo(
                tagName = tagName,
                title = title,
                releaseNotes = body,
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                apkSizeBytes = apkSize,
                htmlUrl = htmlUrl,
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Lightweight GitHub Releases OTA updater for Knyhochyt (`chuuuk/knyhochyt`).
 * Reading and library remain 100% offline-first; network is only used on update checks/downloads.
 */
object AppUpdater {

    const val LATEST_RELEASE_API_URL: String =
        "https://api.github.com/repos/chuuuk/knyhochyt/releases/latest"

    private const val USER_AGENT = "Knyhochyt-Android-Updater"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    suspend fun checkForUpdate(
        currentVersionName: String,
        apiUrl: String = LATEST_RELEASE_API_URL,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.UpToDate
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Failed
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = GitHubReleaseParser.parseLatestRelease(body)
                ?: return@withContext UpdateCheckResult.UpToDate

            if (SemanticVersion.isNewerThan(release.tagName, currentVersionName)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (_: Exception) {
            UpdateCheckResult.Failed
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (Float?) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean previous cached update APKs before downloading
        updatesDir.listFiles()?.forEach { old ->
            try {
                old.delete()
            } catch (_: Exception) {
            }
        }

        val safeName = release.apkFileName
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .ifBlank { "knyhochyt-update.apk" }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode !in 200..299) {
                return@withContext null
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                ?: release.apkSizeBytes.takeIf { it > 0L }
                ?: -1L

            var downloadedBytes = 0L
            onProgress(if (totalBytes > 0L) 0f else null)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(1f)
            targetFile
        } catch (_: Exception) {
            try {
                tempFile.delete()
                targetFile.delete()
            } catch (_: Exception) {
            }
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
