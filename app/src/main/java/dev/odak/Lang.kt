package dev.odak

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/** Text in the selected language (values: English, values-tr: Turkish). Also usable outside Compose. */
fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) OdakApp.instance.getString(id) else OdakApp.instance.getString(id, *args)

/** Singular or plural text, depending on the number. */
fun trn(@PluralsRes id: Int, count: Number, vararg args: Any?): String =
    OdakApp.instance.resources.getQuantityString(id, count.toInt(), count, *args)

val appLocale: Locale get() = OdakApp.instance.resources.configuration.locales[0]
