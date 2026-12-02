package ua.knyhochyt.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.repository.ActiveStorageScopes
import ua.knyhochyt.reader.data.repository.BookStorageScope
import ua.knyhochyt.reader.data.repository.FileExistenceStatus
import ua.knyhochyt.reader.data.repository.LibrarySyncPruner

class LibrarySyncPrunerTest {

    private val internalDir = "/data/user/0/ua.knyhochyt.reader/files/books"

    private fun book(id: Long, uri: String): BookEntity = BookEntity(
        id = id,
        title = "Book $id",
        author = "Author $id",
        uriString = uri,
        format = BookFormat.EPUB,
    )

    @Test
    fun classifiesStorageScopesCorrectly() {
        assertEquals(
            BookStorageScope.APP_INTERNAL,
            LibrarySyncPruner.classifyScope(
                "file:///data/user/0/ua.knyhochyt.reader/files/books/abc_misto.epub",
                internalDir,
            ),
        )
        assertEquals(
            BookStorageScope.EXTERNAL_STORAGE,
            LibrarySyncPruner.classifyScope(
                "file:///storage/emulated/0/Books/misto.epub",
                internalDir,
            ),
        )
        assertEquals(
            BookStorageScope.SAF_TREE,
            LibrarySyncPruner.classifyScope(
                "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fmisto.epub",
                internalDir,
            ),
        )
        assertEquals(
            BookStorageScope.SAF_SINGLE_DOC,
            LibrarySyncPruner.classifyScope(
                "content://com.android.providers.downloads.documents/document/42",
                internalDir,
            ),
        )
    }

    @Test
    fun prunesMissingExternalFilesOnlyWhenFullStoragePermissionIsActive() {
        val existingExternal = book(1L, "file:///storage/emulated/0/Books/existing.epub")
        val deletedExternal = book(2L, "file:///storage/emulated/0/Books/deleted.epub")
        val allBooks = listOf(existingExternal, deletedExternal)

        // Safety guard: permission revoked / storage unavailable -> NEVER prune external books
        val revokedScopes = ActiveStorageScopes(
            internalStorageAccessible = true,
            externalStorageAccessible = false,
        )
        val staleWhenRevoked = LibrarySyncPruner.findStaleBooks(
            books = allBooks,
            internalBooksDirPath = internalDir,
            activeScopes = revokedScopes,
            checkExists = { if (it.id == 2L) FileExistenceStatus.MISSING else FileExistenceStatus.EXISTS },
        )
        assertTrue(staleWhenRevoked.isEmpty())

        // Permission active -> deleted external book IS pruned while existing book stays
        val activeScopes = ActiveStorageScopes(
            internalStorageAccessible = true,
            externalStorageAccessible = true,
        )
        val staleWhenActive = LibrarySyncPruner.findStaleBooks(
            books = allBooks,
            internalBooksDirPath = internalDir,
            activeScopes = activeScopes,
            checkExists = { if (it.id == 2L) FileExistenceStatus.MISSING else FileExistenceStatus.EXISTS },
        )
        assertEquals(listOf(deletedExternal), staleWhenActive)
    }

    @Test
    fun prunesMissingSafBooksOnlyForGrantedAccessibleTreesWithoutPrefixCollision() {
        val grantedTree = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
        val deletedInGranted = book(
            1L,
            "$grantedTree/document/primary%3ABooks%2Fdeleted.fb2",
        )
        val existingInGranted = book(
            2L,
            "$grantedTree/document/primary%3ABooks%2Fkept.fb2",
        )
        // Different tree whose name starts with "Books" ("Books2") must NOT match grantedTree
        val deletedInOtherTree = book(
            3L,
            "content://com.android.externalstorage.documents/tree/primary%3ABooks2/document/primary%3ABooks2%2Fother.fb2",
        )

        assertTrue(LibrarySyncPruner.belongsToSafTree(deletedInGranted.uriString, grantedTree))
        assertFalse(LibrarySyncPruner.belongsToSafTree(deletedInOtherTree.uriString, grantedTree))

        val scopes = ActiveStorageScopes(
            internalStorageAccessible = true,
            externalStorageAccessible = false,
            accessibleSafTreeUris = setOf(grantedTree),
        )

        val stale = LibrarySyncPruner.findStaleBooks(
            books = listOf(deletedInGranted, existingInGranted, deletedInOtherTree),
            internalBooksDirPath = internalDir,
            activeScopes = scopes,
            checkExists = {
                if (it.id == 2L) FileExistenceStatus.EXISTS else FileExistenceStatus.MISSING
            },
        )
        assertEquals(listOf(deletedInGranted), stale)
    }

    @Test
    fun neverPrunesBooksWhoseExistenceCheckReturnsInaccessible() {
        val transientErrorBook = book(1L, "file:///storage/emulated/0/Books/locked.epub")
        val missingInternalBook = book(2L, "file://$internalDir/deleted_copy.epub")

        val scopes = ActiveStorageScopes(
            internalStorageAccessible = true,
            externalStorageAccessible = true,
        )

        val stale = LibrarySyncPruner.findStaleBooks(
            books = listOf(transientErrorBook, missingInternalBook),
            internalBooksDirPath = internalDir,
            activeScopes = scopes,
            checkExists = {
                if (it.id == 1L) FileExistenceStatus.INACCESSIBLE else FileExistenceStatus.MISSING
            },
        )
        assertEquals(listOf(missingInternalBook), stale)
    }
}
