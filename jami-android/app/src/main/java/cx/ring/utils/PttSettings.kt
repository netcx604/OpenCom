package cx.ring.utils

import android.content.Context

object PttSettings {
    private const val PREFS_SETTINGS = "ring_settings"
    private const val KEY_PTT_ENABLED = "push_to_talk_enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PTT_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PTT_ENABLED, enabled)
            .apply()
    }
}
