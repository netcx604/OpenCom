/*
 *  Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package cx.ring.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import cx.ring.BuildConfig
import cx.ring.application.JamiApplication
import cx.ring.services.SharedPreferencesServiceImpl

/**
 * OpenCom intentionally has no push service: incoming calls and contact requests depend on
 * the daemon keeping its DHT proxy stream alive. OEM power management (MIUI/EMUI) and Doze can
 * silently freeze the process or break long-lived sockets after hours in the background.
 *
 * This alarm wakes the app periodically, verifies that the foreground service/daemon are alive
 * and asks the network monitor to refresh the DHT proxy connection. It is a safety net in
 * addition to requesting battery-optimization exemption and OEM autostart settings in the UI.
 */
object DaemonKeepAlive {
    private const val TAG = "DaemonKeepAlive"
    const val ACTION_KEEPALIVE = "cx.ring.action.DAEMON_KEEPALIVE"
    const val INTERVAL_MS = 15 * 60 * 1000L
    private const val REQUEST_CODE = 0x0C0C

    fun isEnabled(context: Context): Boolean {
        // Push mode (Google Play services + FCM) does not keep a permanent connection;
        // the keepalive safety net is only for the foreground-service fallback.
        if (cx.ring.services.PushSettings.isPushModeEnabled(context)) return false
        if (BuildConfig.SENIOR_MODE) return true
        return context.getSharedPreferences(SharedPreferencesServiceImpl.PREFS_SETTINGS, Context.MODE_PRIVATE)
            .getBoolean("persistent_notif", false)
    }

    fun schedule(context: Context, delayMs: Long = INTERVAL_MS) {
        if (!isEnabled(context)) return
        try {
            val app = context.applicationContext
            val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_000L)
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent(app))
        } catch (e: Exception) {
            Log.w(TAG, "Cannot schedule keepalive alarm", e)
        }
    }

    fun cancel(context: Context) {
        try {
            val app = context.applicationContext
            app.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(app))
        } catch (e: Exception) {
            Log.w(TAG, "Cannot cancel keepalive alarm", e)
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DaemonKeepAliveReceiver::class.java).setAction(ACTION_KEEPALIVE)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class DaemonKeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DaemonKeepAlive.ACTION_KEEPALIVE) return
        // Always arm the next check first, even if this wake-up fails.
        DaemonKeepAlive.schedule(context)
        if (!DaemonKeepAlive.isEnabled(context)) return
        val app = JamiApplication.from(context) ?: return
        val powerManager = context.getSystemService(PowerManager::class.java)
        val wakeLock = try {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "opencom:keepalive")?.apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot acquire keepalive wake lock", e)
            null
        }
        val handler = Handler(Looper.getMainLooper())
        handler.post {
            try {
                app.ensureBackgroundRuntime("keepalive")
            } catch (e: Exception) {
                Log.w(TAG, "Background runtime check failed", e)
            } finally {
                handler.postDelayed({
                    try {
                        if (wakeLock?.isHeld == true) wakeLock.release()
                    } catch (_: Exception) {
                    }
                }, 8_000L)
            }
        }
    }

    private companion object {
        const val TAG = "DaemonKeepAliveReceiver"
    }
}
