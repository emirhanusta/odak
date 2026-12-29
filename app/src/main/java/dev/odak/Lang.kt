package dev.odak

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/** Seçili dildeki metin (values: İngilizce, values-tr: Türkçe). Compose dışındaki kodda da kullanılabilir. */
fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) OdakApp.instance.getString(id) else OdakApp.instance.getString(id, *args)

/** Sayıya göre tekil ya da çoğul metin. */
fun trn(@PluralsRes id: Int, count: Number, vararg args: Any?): String =
    OdakApp.instance.resources.getQuantityString(id, count.toInt(), count, *args)

val appLocale: Locale get() = OdakApp.instance.resources.configuration.locales[0]
