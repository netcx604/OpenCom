/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/** Stores and applies the senior UI language (German or English). */
object SeniorLanguage {
    const val GERMAN = "de"
    const val ENGLISH = "en"
    private const val PREFS = "ring_settings"
    private const val KEY = "senior_language"

    fun saved(context: Context): String? {
        val value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return value?.takeIf { it == GERMAN || it == ENGLISH }
    }

    fun apply(context: Context) {
        val language = saved(context) ?: return
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != language) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
        }
    }

    fun set(context: Context, language: String) {
        val safe = if (language == ENGLISH) ENGLISH else GERMAN
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, safe)
            .apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(safe))
    }
}
