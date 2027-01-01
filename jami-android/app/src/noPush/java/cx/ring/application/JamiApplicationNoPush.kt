/*
 *  Copyright (C) 2004-2025 Savoir-faire Linux Inc.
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
package cx.ring.application

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.RemoteMessage
import cx.ring.BuildConfig
import cx.ring.service.ActiveServiceMonitor
import cx.ring.service.DaemonKeepAlive
import cx.ring.services.PushSettings
import dagger.hilt.android.HiltAndroidApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * OpenCom application entry point.
 *
 * The push strategy depends only on the device's Google Play services availability and a valid
 * Firebase configuration, never on the manufacturer: devices with working Google Play services
 * and google-services.json use FCM; all other devices (for example Huawei/Xiaomi without Google
 * services, or builds without google-services.json) keep the persistent foreground-service
 * connection. If FCM cannot provide a token, the app automatically falls back to the persistent
 * foreground service and retries the token.
 */
@HiltAndroidApp
class JamiApplicationNoPush : JamiApplication() {
    override val pushPlatform: String = PUSH_PLATFORM

    @Volatile
    private var pushCapable = false
    override val isPushCapable: Boolean
        get() = pushCapable

    /** True once FCM is usable and a device token is available (also from the local cache). */
    @Volatile
    override var isPushAvailable: Boolean = false
        private set

    override var pushToken: Pair<String, String>? = null
        set(value) {
            if (field == value) return
            field = value
            if (value != null) {
                PushSettings.saveToken(this, value.first)
                backgroundHandler.post { onTokenAvailable(value) }
            } else {
                backgroundHandler.post { onTokenCleared() }
            }
        }

    @Volatile
    private var tokenRequestInFlight = false
    private var tokenFailureCount = 0
    private var tokenRetryScheduled = false
    private var lastTokenAttemptAt = 0L

    private val backgroundHandler = Handler(Looper.getMainLooper())

    private val tokenRetryRunnable = Runnable {
        tokenRetryScheduled = false
        if (pushCapable) requestPushToken()
    }

    // Process-wide foreground state for push handling (set on the main thread).
    @Volatile
    var isForeground: Boolean = false
        private set

    private val lastPushTime = AtomicLong(0L)
    private val lastCallPushTime = AtomicLong(0L)
    private val lastMessagePushTime = AtomicLong(0L)
    private val backgroundActiveSince = AtomicLong(0L)

    private val deactivateRunnable = Runnable {
        if (!isRuntimeReady) return@Runnable
        if (isForeground) return@Runnable
        // Push not ready/disabled: restore accounts and keep the always-connected fallback.
        if (!isPushAvailable || !mPreferencesService.settings.enablePushNotifications) {
            Log.d(TAG, "Push unavailable while backgrounded — restoring accounts")
            backgroundActiveSince.set(0L)
            mAccountService.restoreProxyAccountsAfterBackground()
            return@Runnable
        }
        val now = SystemClock.elapsedRealtime()
        val callGraceRemaining = lastCallPushTime.get() + CALL_PUSH_GRACE_MS - now
        val messageGraceRemaining = lastMessagePushTime.get() + PUSH_GRACE_MS - now
        val graceRemaining = maxOf(
            callGraceRemaining,
            messageGraceRemaining,
            lastPushTime.get() + PUSH_GRACE_MS - now
        )
        val episodeStart = backgroundActiveSince.get()
        val capReached = episodeStart != 0L && now - episodeStart >= MAX_BACKGROUND_ACTIVE_MS
        when {
            mCallService.hasActiveCalls() || ActiveServiceMonitor.hasActiveServices() ->
                scheduleBackgroundDeactivation(CALL_ACTIVE_RECHECK_MS)

            callGraceRemaining > 0 -> scheduleBackgroundDeactivation(callGraceRemaining)
            messageGraceRemaining > 0 -> scheduleBackgroundDeactivation(messageGraceRemaining)
            graceRemaining > 0 && !capReached -> scheduleBackgroundDeactivation(graceRemaining)
            else -> {
                Log.d(
                    TAG,
                    "App went to background with push enabled — deactivating accounts" +
                        if (capReached) " (background-active cap reached)" else ""
                )
                backgroundActiveSince.set(0L)
                mAccountService.deactivateProxyAccountsForBackground()
            }
        }
    }

    private var lifecycleObserverRegistered = false
    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            isForeground = true
            backgroundHandler.removeCallbacks(deactivateRunnable)
            backgroundActiveSince.set(0L)
            Log.d(TAG, "App came to foreground — restoring accounts if needed")
            if (isRuntimeReady) mAccountService.restoreProxyAccountsAfterBackground()
            syncSeniorPushPreferences()
            if (pushCapable && (pushToken == null || tokenFailureCount > 0)) {
                retryTokenNow()
            }
        }

        override fun onStop(owner: LifecycleOwner) {
            isForeground = false
            backgroundActiveSince.compareAndSet(0L, SystemClock.elapsedRealtime())
            scheduleBackgroundDeactivation()
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!lifecycleObserverRegistered) {
            lifecycleObserverRegistered = true
            ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
        }
        initPush()
    }

    /**
     * True when Google Play services are actually available (not based on device brand).
     */
    private fun hasGoogleServices(): Boolean = try {
        val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
        if (status != ConnectionResult.SUCCESS) {
            Log.i(TAG, "Google Play services unavailable (status=$status) -> foreground service fallback")
        }
        status == ConnectionResult.SUCCESS
    } catch (e: Exception) {
        Log.w(TAG, "Cannot check Google Play services -> foreground service fallback", e)
        false
    }

    private fun initPush() {
        val gmsAvailable = hasGoogleServices()
        val firebaseApp = if (gmsAvailable) {
            try {
                FirebaseApp.initializeApp(this)
            } catch (e: Exception) {
                Log.w(TAG, "Firebase initialization failed", e)
                null
            }
        } else {
            null
        }
        pushCapable = gmsAvailable && firebaseApp != null
        if (!pushCapable) {
            isPushAvailable = false
            Log.i(
                TAG,
                if (!gmsAvailable) "No Google Play services -> foreground service fallback"
                else "Firebase not configured (missing google-services.json) -> foreground service fallback"
            )
            syncSeniorPushPreferences()
            return
        }

        Log.i(TAG, "Google Play services + Firebase available -> using FCM push")
        // A cached token lets the app start directly in push mode without a foreground-service
        // flicker; FirebaseMessaging is still asked for the current token below.
        val cached = PushSettings.cachedToken(this)
        if (!cached.isNullOrBlank()) {
            pushToken = Pair(cached, "")
            isPushAvailable = true
        }
        syncSeniorPushPreferences()
        requestPushToken()
    }

    @Suppress("DEPRECATION")
    private fun requestPushToken() {
        if (!pushCapable || tokenRequestInFlight) return
        tokenRequestInFlight = true
        lastTokenAttemptAt = SystemClock.elapsedRealtime()
        try {
            // Legacy FCM registration token is what the Jami DHT proxy expects.
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                tokenRequestInFlight = false
                val token = if (task.isSuccessful) task.result else null
                if (!token.isNullOrBlank()) {
                    Log.i(TAG, "FCM token received")
                    pushToken = Pair(token, "")
                } else {
                    Log.w(TAG, "FCM token unavailable", task.exception)
                    backgroundHandler.post { onTokenRequestFailed() }
                }
            }
        } catch (e: Exception) {
            tokenRequestInFlight = false
            Log.w(TAG, "Cannot request FCM token", e)
            backgroundHandler.post { onTokenRequestFailed() }
        }
    }

    private fun retryTokenNow() {
        if (!pushCapable) return
        backgroundHandler.removeCallbacks(tokenRetryRunnable)
        tokenRetryScheduled = false
        tokenFailureCount = 0
        requestPushToken()
    }

    /** Runs on the main thread. */
    private fun onTokenRequestFailed() {
        if (!pushCapable) return
        tokenFailureCount++
        if (pushToken != null) {
            // A previously issued token is still valid for receiving pushes; keep push mode.
            Log.w(TAG, "FCM token refresh failed; keeping existing token")
            scheduleTokenRetry()
            return
        }
        Log.w(TAG, "No FCM token available -> foreground service fallback while retrying")
        isPushAvailable = false
        syncSeniorPushPreferences()
        if (isRuntimeReady) {
            try {
                mAccountService.setPushNotificationToken("")
            } catch (e: Exception) {
                Log.w(TAG, "Cannot clear push token", e)
            }
        }
        scheduleTokenRetry()
    }

    private fun scheduleTokenRetry() {
        if (!pushCapable || tokenRetryScheduled) return
        if (tokenFailureCount > MAX_TOKEN_RETRIES) return
        val delay = minOf(60_000L * tokenFailureCount, MAX_TOKEN_RETRY_DELAY_MS)
        tokenRetryScheduled = true
        backgroundHandler.postDelayed(tokenRetryRunnable, delay)
    }

    /** Runs on the main thread. */
    private fun onTokenAvailable(token: Pair<String, String>) {
        if (!pushCapable) return
        isPushAvailable = true
        tokenFailureCount = 0
        syncSeniorPushPreferences()
        if (!isRuntimeReady) return
        mAccountService.setPushNotificationConfig(token.first, token.second, PUSH_PLATFORM)
        // Keep the account online long enough to announce the token/refresh proxy state.
        lastPushTime.set(SystemClock.elapsedRealtime())
        backgroundHandler.post {
            if (!isRuntimeReady) return@post
            mAccountService.restoreProxyAccountsAfterBackground()
            if (!isForeground) {
                hardwareService.connectivityChanged(true)
                scheduleBackgroundDeactivation(PUSH_GRACE_MS)
            }
        }
    }

    /** Runs on the main thread. */
    private fun onTokenCleared() {
        isPushAvailable = false
        if (isRuntimeReady) {
            try {
                mAccountService.setPushNotificationToken("")
                mAccountService.restoreProxyAccountsAfterBackground()
            } catch (e: Exception) {
                Log.w(TAG, "Cannot clear push token", e)
            }
        }
        syncSeniorPushPreferences()
    }

    /**
     * Keeps the persisted connection mode aligned with the runtime push decision. Only the
     * senior app forces a mode (normal builds keep their user-facing settings screen).
     */
    private fun syncSeniorPushPreferences() {
        if (!BuildConfig.SENIOR_MODE) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            backgroundHandler.post { syncSeniorPushPreferences() }
            return
        }
        // While a token is still loading right after start, stay optimistic (push) so the
        // user does not see a persistent notification flicker. After a failed attempt with
        // no cached token, switch to the persistent foreground-service fallback.
        val usePush = pushCapable && (pushToken != null || tokenFailureCount == 0)
        val changed: Boolean
        try {
            val settings = mPreferencesService.settings
            changed = settings.enablePushNotifications != usePush ||
                settings.enablePermanentService == usePush ||
                !settings.runOnStartup
            if (changed) {
                mPreferencesService.settings = settings.copy(
                    enablePushNotifications = usePush,
                    enablePermanentService = !usePush,
                    runOnStartup = true
                )
                Log.i(
                    TAG,
                    if (usePush) "Connection mode: FCM push"
                    else "Connection mode: persistent foreground service"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot update push preferences", e)
            return
        }
        if (usePush) {
            DaemonKeepAlive.cancel(this)
        } else if (changed && isRuntimeReady && !isForeground) {
            // Switched to the fallback while in the background: bring the persistent service up.
            DaemonKeepAlive.schedule(this)
            ensureBackgroundRuntime("push-fallback")
        }
    }

    /**
     * Called by [cx.ring.services.JamiFirebaseMessagingService] when an FCM message arrives.
     */
    fun onMessageReceived(
        remoteMessage: RemoteMessage,
        isActionable: Boolean,
        isCallPush: Boolean,
        isMessagePush: Boolean
    ) {
        if (!bootstrapDaemon(deferUntilAfterBackup = false)) return
        val backgroundPush = !isForeground && isActionable
        if (backgroundPush) {
            val now = SystemClock.elapsedRealtime()
            lastPushTime.set(now)
            if (isCallPush) lastCallPushTime.set(now)
            if (isMessagePush) lastMessagePushTime.set(now)
            backgroundActiveSince.compareAndSet(0L, now)
            backgroundHandler.removeCallbacks(deactivateRunnable)
        }
        backgroundHandler.post {
            if (!isRuntimeReady) return@post
            try {
                if (backgroundPush) {
                    mAccountService.restoreProxyAccountsAfterBackground()
                    if (isCallPush || isMessagePush) hardwareService.connectivityChanged(true)
                }
                mAccountService.pushNotificationReceived(remoteMessage.from ?: "", remoteMessage.data)
            } catch (e: Exception) {
                Log.e(TAG, "Error in processing push message", e)
            } finally {
                if (!isForeground) scheduleBackgroundDeactivation()
            }
        }
    }

    private fun scheduleBackgroundDeactivation(delayMs: Long = BACKGROUND_DEACTIVATION_DELAY_MS) {
        if (!isRuntimeReady) return
        backgroundHandler.post {
            if (!isRuntimeReady) return@post
            backgroundHandler.removeCallbacks(deactivateRunnable)
            backgroundHandler.postDelayed(deactivateRunnable, delayMs)
        }
    }

    override fun onNetworkConnectivityChanged() {
        super.onNetworkConnectivityChanged()
        // DaemonNetworkMonitor also calls this periodically while the connection settles.
        // Retry a failed token fetch only after a quiet period; the scheduled retry runnable
        // already covers the first few attempts.
        if (pushCapable && (pushToken == null || tokenFailureCount > 0) &&
            SystemClock.elapsedRealtime() - lastTokenAttemptAt >= NETWORK_TOKEN_RETRY_MIN_MS
        ) {
            retryTokenNow()
        }
        if (!isForeground) scheduleBackgroundDeactivation()
    }

    override fun onRuntimeReady() {
        super.onRuntimeReady()
        hardwareService.startTime = getCurrentTimestamp()
        hardwareService.highPriorityPushCount = 0
        hardwareService.normalPriorityPushCount = 0
        hardwareService.unknownPriorityPushCount = 0
        if (pushCapable) {
            val token = pushToken
            if (token != null) {
                onTokenAvailable(token)
            } else if (tokenFailureCount == 0) {
                requestPushToken()
            }
        } else {
            syncSeniorPushPreferences()
        }
    }

    internal fun processPushDiagnostics(remoteMessage: RemoteMessage) {
        if (!isRuntimeReady) return
        Log.d(TAG, "push message from=${remoteMessage.from} priority=${remoteMessage.priority}/${remoteMessage.originalPriority}")
        try {
            mNotificationService.processPush()
            when (remoteMessage.priority) {
                RemoteMessage.PRIORITY_HIGH -> hardwareService.highPriorityPushCount++
                RemoteMessage.PRIORITY_NORMAL -> hardwareService.normalPriorityPushCount++
                RemoteMessage.PRIORITY_UNKNOWN -> hardwareService.unknownPriorityPushCount++
            }
            val timestamp = getCurrentTimestamp(withMilliseconds = true)
            hardwareService.pushLogMessage("[$timestamp] Received message from: ${remoteMessage.from}, data: ${remoteMessage.data}")
        } catch (e: Exception) {
            Log.w(TAG, "Push diagnostics failed", e)
        }
    }

    private fun getCurrentTimestamp(withMilliseconds: Boolean = false): String {
        val pattern = if (withMilliseconds) "yyyy-MM-dd HH:mm:ss.SSS" else "yyyy-MM-dd HH:mm:ss"
        val formatter = SimpleDateFormat(pattern, Locale.getDefault())
        return formatter.format(Date())
    }

    companion object {
        private const val PUSH_PLATFORM = "android"
        private const val BACKGROUND_DEACTIVATION_DELAY_MS = 5_000L
        private const val CALL_ACTIVE_RECHECK_MS = 30_000L
        private const val PUSH_GRACE_MS = 30_000L
        private const val CALL_PUSH_GRACE_MS = 60_000L
        private const val MAX_BACKGROUND_ACTIVE_MS = 10 * 60_000L
        private const val MAX_TOKEN_RETRIES = 5
        private const val MAX_TOKEN_RETRY_DELAY_MS = 5 * 60_000L
        private const val NETWORK_TOKEN_RETRY_MIN_MS = 5 * 60_000L
        private val TAG = JamiApplicationNoPush::class.java.simpleName
    }
}
