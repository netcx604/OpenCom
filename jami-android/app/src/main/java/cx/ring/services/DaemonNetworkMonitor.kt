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
package cx.ring.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import net.jami.services.AccountService
import net.jami.services.CallService
import net.jami.services.HardwareService
import net.jami.services.PreferencesService
import java.net.InetAddress

internal class DaemonNetworkMonitor(
    private val context: Context,
    private val isDaemonReady: () -> Boolean,
    private val accounts: AccountService,
    private val calls: CallService,
    private val hardware: HardwareService,
    private val preferences: PreferencesService,
    private val onConnectivityChanged: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var networkCallbackRegistered = false
    private var networkDeactivationScheduled = false
    private var networkNotifyScheduled = false
    private var lastDefaultTransports: Int? = null
    private var proxyModeApplied: Boolean? = null
    private val connectivityChecker = Runnable { updateConnectivityState() }
    private val notifyNetworkInterfaceChanged = Runnable {
        networkNotifyScheduled = false
        if (receiverRegistered && isDaemonReady()) {
            Log.i(TAG, "Notify daemon: network interface changed")
            hardware.networkInterfaceChanged()
        }
    }
    private val deactivateAfterNetworkLoss: Runnable = object : Runnable {
        override fun run() {
            networkDeactivationScheduled = false
            if (!receiverRegistered || !isDaemonReady() || preferences.hasNetworkConnected()) return
            if (calls.hasActiveCalls()) {
                // Keep accounts alive while a call is still being recovered. The old 20 s
                // timeout raced with SIP/ICE recovery and dropped the call with 503.
                networkDeactivationScheduled = true
                handler.postDelayed(this, CALL_RECOVERY_TIMEOUT_MS)
                return
            }
            accounts.setAccountsActive(false)
        }
    }

    private val monitor = object : ConnectivityManager.NetworkCallback() {
        private var defaultNetwork: Network? = null
        private var defaultAddresses: Set<InetAddress> = emptySet()

        override fun onAvailable(network: Network) {
            if (!receiverRegistered) return
            if (defaultNetwork != network) {
                Log.i(TAG, "Default network changed to $network")
                defaultNetwork = network
                defaultAddresses = emptySet()
                lastDefaultTransports = null
            }
            cancelNetworkDeactivation()
            // Android may deliver link properties before/after onAvailable and sometimes skips
            // further callbacks on same-address handovers. Always notify the daemon after the
            // new route has settled so SIP/ICE recovery starts on Wi-Fi <-> mobile switches.
            handler.removeCallbacks(connectivityChecker)
            handler.postDelayed(connectivityChecker, 350L)
            scheduleNetworkInterfaceChanged(700L)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            if (!receiverRegistered || network != defaultNetwork) return
            val addresses = linkProperties.linkAddresses.map { it.address }.toSet()
            if (addresses.isEmpty()) return
            val changed = addresses != defaultAddresses
            defaultAddresses = addresses
            updateConnectivityState(true)
            if (changed) scheduleNetworkInterfaceChanged(350L)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (!receiverRegistered || network != defaultNetwork) return
            updateConnectivityState(true)
            var transports = 0
            if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transports = transports or 1
            if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) transports = transports or 2
            if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transports = transports or 4
            if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transports = transports or 8
            if (transports != lastDefaultTransports) {
                lastDefaultTransports = transports
                scheduleNetworkInterfaceChanged(500L)
            }
        }

        override fun onLost(network: Network) {
            if (!receiverRegistered || network != defaultNetwork) return
            Log.i(TAG, "Default network lost: $network")
            defaultNetwork = null
            defaultAddresses = emptySet()
            lastDefaultTransports = null
            cancelScheduledNetworkNotify()
            updateConnectivityState(false)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ConnectivityManager.CONNECTIVITY_ACTION -> updateConnectivityState()
                PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED -> {
                    connectivityChecker.run()
                    handler.postDelayed(connectivityChecker, 100)
                }
            }
        }
    }

    fun start() {
        if (receiverRegistered || !isDaemonReady()) return
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
        })
        receiverRegistered = true
        updateConnectivityState()
        try {
            context.getSystemService(ConnectivityManager::class.java)?.let {
                it.registerDefaultNetworkCallback(monitor, handler)
                networkCallbackRegistered = true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Can't register network callback", e)
        }
    }

    /**
     * Called by the periodic keepalive safety net. Re-checks connectivity, re-activates the
     * accounts if necessary and asks the daemon to refresh its DHT proxy listeners even when
     * Android did not deliver a network callback (common after Doze or OEM freezing).
     */
    fun refreshNow() {
        if (!receiverRegistered) return
        if (calls.hasActiveCalls()) {
            // Never trigger SIP/ICE/UPnP interface refreshes just because the periodic
            // watchdog fired while a call is active; the media watchdog handles real
            // network stalls during calls.
            Log.i(TAG, "Periodic connectivity refresh skipped during active call")
            return
        }
        Log.i(TAG, "Periodic connectivity refresh")
        updateConnectivityState()
    }

    fun stop() {
        if (receiverRegistered) {
            context.unregisterReceiver(receiver)
            receiverRegistered = false
        }
        if (networkCallbackRegistered) {
            try {
                context.getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(monitor)
            } catch (e: Exception) {
                Log.w(TAG, "Can't unregister network callback", e)
            } finally {
                networkCallbackRegistered = false
            }
        }
        cancelNetworkDeactivation()
        cancelScheduledNetworkNotify()
        handler.removeCallbacks(connectivityChecker)
    }

    private fun cancelNetworkDeactivation() {
        handler.removeCallbacks(deactivateAfterNetworkLoss)
        networkDeactivationScheduled = false
    }

    private fun scheduleNetworkInterfaceChanged(delayMs: Long) {
        if (!receiverRegistered || !isDaemonReady()) return
        handler.removeCallbacks(notifyNetworkInterfaceChanged)
        networkNotifyScheduled = true
        handler.postDelayed(notifyNetworkInterfaceChanged, delayMs)
    }

    private fun cancelScheduledNetworkNotify() {
        handler.removeCallbacks(notifyNetworkInterfaceChanged)
        networkNotifyScheduled = false
    }

    private fun hasValidatedInternet(): Boolean {
        return try {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot check validated internet", e)
            false
        }
    }

    private fun applyProxyMode(enabled: Boolean) {
        if (proxyModeApplied == enabled) return
        proxyModeApplied = enabled
        Log.i(TAG, "Switching accounts to ${if (enabled) "DHT proxy" else "local DHT node"} mode")
        accounts.setProxyEnabled(enabled)
    }

    private fun updateConnectivityState(isConnected: Boolean = preferences.hasNetworkConnected()) {
        if (!receiverRegistered || !isDaemonReady()) return
        val hasInternet = isConnected && hasValidatedInternet()
        if (hasInternet) {
            cancelNetworkDeactivation()
            applyProxyMode(true)
            accounts.setAccountsActive(true)
        } else if (isConnected) {
            // Local network without validated internet: run local DHT nodes for LAN/offline mode.
            if (calls.hasActiveCalls()) {
                if (!networkDeactivationScheduled) {
                    networkDeactivationScheduled = true
                    handler.postDelayed(deactivateAfterNetworkLoss, CALL_RECOVERY_TIMEOUT_MS)
                }
            } else {
                cancelNetworkDeactivation()
                applyProxyMode(false)
                accounts.setAccountsActive(true)
            }
        } else if (calls.hasActiveCalls()) {
            if (!networkDeactivationScheduled) {
                networkDeactivationScheduled = true
                handler.postDelayed(deactivateAfterNetworkLoss, CALL_RECOVERY_TIMEOUT_MS)
            }
        } else {
            cancelNetworkDeactivation()
            accounts.setAccountsActive(false)
        }
        hardware.connectivityChanged(isConnected)
        onConnectivityChanged()
    }

    companion object {
        private const val TAG = "DaemonNetworkMonitor"
        private const val CALL_RECOVERY_TIMEOUT_MS = 60_000L
    }
}
