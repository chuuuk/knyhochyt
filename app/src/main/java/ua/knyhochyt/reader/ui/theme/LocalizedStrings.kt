package ua.knyhochyt.reader.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

val LocalAppStringsContext = staticCompositionLocalOf<Context> {
    error("LocalAppStringsContext not provided")
}

@Composable
fun rememberLocalizedContext(languageCode: String): Context {
    val baseContext = LocalContext.current
    return remember(baseContext, languageCode) {
        val locale = Locale(languageCode)
        val config = Configuration(baseContext.resources.configuration)
        config.setLocale(locale)
        baseContext.createConfigurationContext(config)
    }
}

@Composable
fun appString(@StringRes resId: Int, vararg formatArgs: Any): String {
    val ctx = LocalAppStringsContext.current
    return if (formatArgs.isEmpty()) {
        ctx.getString(resId)
    } else {
        ctx.getString(resId, *formatArgs)
    }
}

@Composable
fun appPlural(@PluralsRes resId: Int, quantity: Int, vararg formatArgs: Any): String {
    val ctx = LocalAppStringsContext.current
    return if (formatArgs.isEmpty()) {
        ctx.resources.getQuantityString(resId, quantity, quantity)
    } else {
        ctx.resources.getQuantityString(resId, quantity, *formatArgs)
    }
}

@Composable
fun appLocale(): Locale {
    val ctx = LocalAppStringsContext.current
    return ctx.resources.configuration.locales[0] ?: Locale.getDefault()
}
