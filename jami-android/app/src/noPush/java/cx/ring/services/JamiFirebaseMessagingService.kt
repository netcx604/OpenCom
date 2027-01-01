@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

/*
 * Copyright (C) 2004-2025 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package cx.ring.services

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import cx.ring.application.JamiApplication
import cx.ring.application.JamiApplicationNoPush
import cx.ring.service.PushForegroundService
import java.util.Locale

class JamiFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        val app = application as? JamiApplicationNoPush ?: return
        if (!app.prepareRuntime()) return

        // Some OEMs block network wake-ups without a short partial wake lock. It is released
        // early for non-actionable messages and otherwise expires after 10 seconds.
        var wakeLock: PowerManager.WakeLock? = null
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "opencom:push").apply {
                setReferenceCounted(false)
                acquire(10_000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Can't acquire push wake lock", e)
        }

        // The proxy encodes priority: DHT values at priority 0 (calls, trust requests) go out
        // high; presence/CRL/expiration updates go out normal. Renewal requests ("timeout")
        // are normal too but still need the account back up to re-subscribe before expiry.
        val isRenewal = remoteMessage.data.containsKey("timeout")
        val isActionable = isRenewal || remoteMessage.originalPriority != RemoteMessage.PRIORITY_NORMAL
        val wakeup = if (isActionable) classifyWakeup(remoteMessage) else PushWakeup(false, false)

        val needsForegroundService = (wakeup.isCall || wakeup.isMessage) &&
            remoteMessage.priority == RemoteMessage.PRIORITY_HIGH && !app.isForeground
        if (needsForegroundService) {
            Handler(Looper.getMainLooper()).post {
                try {
                    startForegroundService(Intent(this, PushForegroundService::class.java))
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to start push foreground service", e)
                }
            }
        }

        Log.d(
            TAG,
            "push actionable=$isActionable renewal=$isRenewal call=${wakeup.isCall} " +
                "message=${wakeup.isMessage} foreground=${app.isForeground} " +
                "priority=${remoteMessage.priority}/${remoteMessage.originalPriority}"
        )
        app.onMessageReceived(remoteMessage, isActionable, wakeup.isCall, wakeup.isMessage)
        app.processPushDiagnostics(remoteMessage)

        if (!isActionable) {
            try {
                if (wakeLock?.isHeld == true) wakeLock.release()
            } catch (e: Exception) {
                Log.w(TAG, "Can't release push wake lock", e)
            }
        }
    }

    override fun onNewToken(token: String) {
        Log.i(TAG, "FCM token refreshed")
        val app = JamiApplication.instance as? JamiApplicationNoPush ?: return
        if (!app.isPushCapable) return
        app.pushToken = Pair(token, "")
    }

    private fun classifyWakeup(remoteMessage: RemoteMessage): PushWakeup {
        val pushTypes = remoteMessage.data["pt"] ?: return PushWakeup(false, false)
        val ids = remoteMessage.data["ids"]?.split(',') ?: emptyList()
        val scope = "${remoteMessage.data["to"] ?: ""}:${remoteMessage.data["key"] ?: ""}"
        var newCall = false
        var newMessage = false
        pushTypes.splitToSequence(',').forEachIndexed { i, rawType ->
            val type = rawType.trim().lowercase(Locale.ROOT)
            val isCall = type == "audiocall" || type == "videocall"
            val isMessage = type == "application/im-gitmessage-id" ||
                type.startsWith("application/im-gitmessage-id/") ||
                type == "application/invite" ||
                type.startsWith("application/invite+") ||
                type == "sync"
            if (!isCall && !isMessage) return@forEachIndexed
            val id = ids.getOrNull(i)?.trim()
            val isNew = if (id.isNullOrEmpty()) {
                true
            } else {
                val seen = if (isCall) seenCallIds else seenMessageIds
                synchronized(seen) { seen.put("$scope:$id", Unit) == null }
            }
            if (isNew) {
                if (isCall) newCall = true
                if (isMessage) newMessage = true
            }
        }
        return PushWakeup(newCall, newMessage)
    }

    private data class PushWakeup(val isCall: Boolean, val isMessage: Boolean)

    companion object {
        private const val TAG = "JamiFirebaseMessaging"
        private const val SEEN_CALL_IDS_MAX = 256
        private const val SEEN_MESSAGE_IDS_MAX = 2048
        private val seenCallIds = object : LinkedHashMap<String, Unit>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>) =
                size > SEEN_CALL_IDS_MAX
        }
        private val seenMessageIds = object : LinkedHashMap<String, Unit>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>) =
                size > SEEN_MESSAGE_IDS_MAX
        }
    }
}
