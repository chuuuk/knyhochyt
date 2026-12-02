package ua.knyhochyt.reader.data.repository

import ua.knyhochyt.reader.data.local.BookEntity
import java.net.URLDecoder

enum class BookStorageScope {
    APP_INTERNAL,
    EXTERNAL_STORAGE,
    SAF_TREE,
    SAF_SINGLE_DOC,
    UNKNOWN,
}

enum class FileExistenceStatus {
    EXISTS,
    MISSING,
    INACCESSIBLE,
}

/**
 * Snapshot of storage scopes for which the app currently holds verified active access/permission.
 * Pruning only checks books belonging to active scopes so revoked or temporarily unavailable
 * permissions never wipe the user's library.
 */
data class ActiveStorageScopes(
    val internalStorageAccessible: Boolean = true,
    val externalStorageAccessible: Boolean = false,
    val accessibleSafTreeUris: Set<String> = emptySet(),
    val accessibleSingleDocUris: Set<String> = emptySet(),
)

/**
 * Pure domain logic for two-way library synchronization & stale file pruning with strict
 * permission safety guards.
 */
object LibrarySyncPruner {

    fun classifyScope(
        uriString: String,
        internalBooksDirPath: String?,
    ): BookStorageScope {
        val trimmed = uriString.trim()
        if (trimmed.startsWith("file://", ignoreCase = true)) {
            val decodedPath = decodePercentSafe(trimmed.removePrefix("file://")).replace('\\', '/')
            if (!internalBooksDirPath.isNullOrBlank()) {
                val normInternal = internalBooksDirPath.replace('\\', '/').trimEnd('/')
                if (decodedPath.startsWith("$normInternal/", ignoreCase = true) ||
                    decodedPath.equals(normInternal, ignoreCase = true)
                ) {
                    return BookStorageScope.APP_INTERNAL
                }
            }
            return BookStorageScope.EXTERNAL_STORAGE
        }

        if (trimmed.startsWith("content://", ignoreCase = true)) {
            return if (trimmed.contains("/tree/", ignoreCase = true)) {
                BookStorageScope.SAF_TREE
            } else {
                BookStorageScope.SAF_SINGLE_DOC
            }
        }

        return BookStorageScope.UNKNOWN
    }

    fun isScopePermittedForPruning(
        uriString: String,
        internalBooksDirPath: String?,
        activeScopes: ActiveStorageScopes,
    ): Boolean {
        return when (classifyScope(uriString, internalBooksDirPath)) {
            BookStorageScope.APP_INTERNAL -> activeScopes.internalStorageAccessible
            BookStorageScope.EXTERNAL_STORAGE -> activeScopes.externalStorageAccessible
            BookStorageScope.SAF_TREE -> {
                activeScopes.accessibleSafTreeUris.any { treeUri ->
                    belongsToSafTree(bookUri = uriString, treeUri = treeUri)
                }
            }

            BookStorageScope.SAF_SINGLE_DOC -> {
                uriString in activeScopes.accessibleSingleDocUris
            }

            BookStorageScope.UNKNOWN -> false
        }
    }

    fun belongsToSafTree(bookUri: String, treeUri: String): Boolean {
        val normTree = treeUri.trim().trimEnd('/')
        if (normTree.isEmpty()) return false
        if (bookUri.startsWith("$normTree/", ignoreCase = true)) return true
        val decodedBook = decodePercentSafe(bookUri)
        val decodedTree = decodePercentSafe(normTree)
        return decodedBook.startsWith("$decodedTree/", ignoreCase = true)
    }

    /**
     * Returns only books whose physical file is confirmed [FileExistenceStatus.MISSING]
     * inside a storage scope where the app currently holds verified active access.
     */
    fun findStaleBooks(
        books: List<BookEntity>,
        internalBooksDirPath: String?,
        activeScopes: ActiveStorageScopes,
        checkExists: (BookEntity) -> FileExistenceStatus,
    ): List<BookEntity> {
        if (books.isEmpty()) return emptyList()
        return books.filter { book ->
            if (!isScopePermittedForPruning(book.uriString, internalBooksDirPath, activeScopes)) {
                return@filter false
            }
            checkExists(book) == FileExistenceStatus.MISSING
        }
    }

    private fun decodePercentSafe(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        value
    }
}
