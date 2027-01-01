/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.services

import android.content.Context

/** Shared preference helpers for the runtime push-vs-foreground-service decision. */
object PushSettings {
    const val PREFS_SETTINGS = SharedPreferencesServiceImpl.PREFS_SETTINGS
    const val PREF_PUSH_NOTIFICATIONS = "push_notifs"
    const val PREF_PERSISTENT_NOTIFICATION = "persistent_notif"

    private const val PREFS_PUSH = "opencom_push"
    private const val PREF_FCM_TOKEN = "fcm_token"

    /**
     * True only when push is actually selected as the connection mode. A device still in
     * the persistent foreground-service fallback keeps the keepalive safety net armed.
     */
    fun isPushModeEnabled(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        return prefs.getBoolean(PREF_PUSH_NOTIFICATIONS, false) &&
            !prefs.getBoolean(PREF_PERSISTENT_NOTIFICATION, false)
    }

    fun cachedToken(context: Context): String? =
        context.applicationContext
            .getSharedPreferences(PREFS_PUSH, Context.MODE_PRIVATE)
            .getString(PREF_FCM_TOKEN, null)

    fun saveToken(context: Context, token: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_PUSH, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_FCM_TOKEN, token)
            .apply()
    }
}
