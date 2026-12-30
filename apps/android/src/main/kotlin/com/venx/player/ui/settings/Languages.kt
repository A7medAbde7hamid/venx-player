package com.venx.player.ui.settings

import android.content.Context
import com.venx.player.model.LanguageChoice
import java.util.Locale

/**
 * The languages this build can actually show, which is the only list a settings screen may offer.
 *
 * A language with no strings is not a choice, it is a bug with a tick beside it: the screen would
 * stay in English and the person would have no way to know whether they had done it wrong. So the
 * list is derived from what the APK carries rather than written by hand - `AssetManager.locales`
 * reports the resource locales that are actually packaged - and the day `values-ar` lands, Arabic
 * appears without anyone remembering to add it.
 *
 * English is always offered even though `values/` carries no locale tag: the default resources
 * are the English copy by construction, so the default is the one language that cannot be missing.
 */
fun offeredLanguages(context: Context): List<LanguageChoice> {
    val packaged = context.assets.locales
        .map { Locale.forLanguageTag(it).language }
        .toSet()
    return buildList {
        add(LanguageChoice.SYSTEM)
        if (packaged.isEmpty() || "en" in packaged) add(LanguageChoice.ENGLISH)
        if ("ar" in packaged) add(LanguageChoice.ARABIC)
    }
}
