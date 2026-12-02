package ua.knyhochyt.reader.data.repository

import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity

enum class DefaultLibraryTab {
    READING,
    NEW,
    FINISHED;

    val key: String get() = "default_$name"
}

sealed interface LibraryShelfTab {
    val key: String

    data class Default(val tab: DefaultLibraryTab) : LibraryShelfTab {
        override val key: String get() = tab.key
    }

    data class Custom(val id: Long, val name: String) : LibraryShelfTab {
        override val key: String get() = customTabKey(id)
    }

    companion object {
        fun customTabKey(id: Long): String = "custom_$id"
    }
}

/**
 * Pure domain logic for library tab ordering, custom shelf name normalization/validation,
 * membership mapping, and per-tab book filtering.
 */
object LibraryShelfManager {

    const val MAX_TAB_NAME_LENGTH: Int = 32

    fun buildOrderedTabs(customTabs: List<CustomTabEntity>): List<LibraryShelfTab> {
        val defaults = listOf(
            LibraryShelfTab.Default(DefaultLibraryTab.READING),
            LibraryShelfTab.Default(DefaultLibraryTab.NEW),
            LibraryShelfTab.Default(DefaultLibraryTab.FINISHED),
        )
        val sortedCustom = customTabs
            .sortedWith(compareBy<CustomTabEntity> { it.sortOrder }.thenBy { it.id })
            .map { LibraryShelfTab.Custom(id = it.id, name = it.name) }
        return defaults + sortedCustom
    }

    fun sanitizeTabName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_TAB_NAME_LENGTH)

    fun isDuplicateTabName(
        candidateName: String,
        existingTabs: List<CustomTabEntity>,
        excludeTabId: Long? = null,
    ): Boolean {
        val clean = sanitizeTabName(candidateName)
        if (clean.isEmpty()) return false
        return existingTabs.any { tab ->
            tab.id != excludeTabId && tab.name.equals(clean, ignoreCase = true)
        }
    }

    fun groupMembershipsByTab(memberships: List<BookCustomTabCrossRef>): Map<Long, Set<Long>> {
        if (memberships.isEmpty()) return emptyMap()
        val map = LinkedHashMap<Long, MutableSet<Long>>()
        for (ref in memberships) {
            map.getOrPut(ref.tabId) { HashSet() }.add(ref.bookId)
        }
        return map
    }

    fun groupMembershipsByBook(memberships: List<BookCustomTabCrossRef>): Map<Long, Set<Long>> {
        if (memberships.isEmpty()) return emptyMap()
        val map = LinkedHashMap<Long, MutableSet<Long>>()
        for (ref in memberships) {
            map.getOrPut(ref.bookId) { HashSet() }.add(ref.tabId)
        }
        return map
    }

    /**
     * Global library search across all books regardless of tab or reading status.
     */
    fun searchAllBooks(
        books: List<BookEntity>,
        searchQuery: String,
    ): List<BookEntity> {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) return books
        return books.filter { book ->
            book.title.lowercase().contains(q) ||
                book.author.lowercase().contains(q) ||
                (book.seriesName?.lowercase()?.contains(q) == true)
        }
    }

    /**
     * Filters books for the given shelf tab. When [searchQuery] is non-blank, search is
     * performed globally across all books in the library regardless of the selected tab.
     */
    fun filterBooksForTab(
        books: List<BookEntity>,
        tab: LibraryShelfTab,
        searchQuery: String,
        bookIdsByCustomTab: Map<Long, Set<Long>>,
    ): List<BookEntity> {
        val q = searchQuery.trim()
        if (q.isNotEmpty()) {
            return searchAllBooks(books = books, searchQuery = q)
        }

        return books.filter { book ->
            when (tab) {
                is LibraryShelfTab.Default -> when (tab.tab) {
                    DefaultLibraryTab.READING -> book.status == BookStatus.READING
                    DefaultLibraryTab.NEW -> book.status == BookStatus.NEW
                    DefaultLibraryTab.FINISHED -> book.status == BookStatus.FINISHED
                }

                is LibraryShelfTab.Custom -> {
                    val memberIds = bookIdsByCustomTab[tab.id].orEmpty()
                    book.id in memberIds
                }
            }
        }
    }

    fun resolveValidTabKey(
        currentKey: String,
        tabs: List<LibraryShelfTab>,
    ): String {
        if (tabs.any { it.key == currentKey }) return currentKey
        return DefaultLibraryTab.READING.key
    }
}
