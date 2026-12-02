package ua.knyhochyt.reader

import android.app.Application
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.KnyhochytDatabase
import ua.knyhochyt.reader.data.repository.BookRepository

class KnyhochytApp : Application() {
    val database: KnyhochytDatabase by lazy {
        KnyhochytDatabase.getInstance(this)
    }

    val preferences: AppPreferences by lazy {
        AppPreferences(this)
    }

    val repository: BookRepository by lazy {
        BookRepository(
            context = this,
            bookDao = database.bookDao(),
            readerStyleDao = database.readerStyleDao(),
            customTabDao = database.customTabDao(),
            preferences = preferences,
        )
    }

    override fun onCreate() {
        super.onCreate()
        preferences.incrementAppLaunchCount()
    }
}
