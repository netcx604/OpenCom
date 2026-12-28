/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * Serverless Bluetooth Low Energy discovery for the senior UI.
 *
 * While the home screen is visible, OpenCom advertises a tiny service-data packet containing the
 * 20-byte account id (40 hex characters). The display name is carried in the scan response.
 * Other OpenCom devices within Bluetooth range receive the advertisement, show a large
 * "NAME ist in der Nähe" card and can send a normal contact request. No pairing, no server,
 * no Wi-Fi and no QR code are required.
 */
class SeniorNearbyDiscovery(
    context: Context,
    private val ownIdProvider: () -> String?,
    private val ownNameProvider: () -> String
) {
    enum class State {
        UNSUPPORTED,
        PERMISSION_REQUIRED,
        BLUETOOTH_OFF,
        ACTIVE
    }

    data class Peer(val id: String, val name: String, val lastSeen: Long)

    private val appContext = context.applicationContext
    private val peers = ConcurrentHashMap<String, Peer>()
    @Volatile private var running = false
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var advertiser: android.bluetooth.le.BluetoothLeAdvertiser? = null

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.d(TAG, "BLE advertising started")
        }

        override fun onStartFailure(errorCode: Int) {
            Log.w(TAG, "BLE advertising failed: $errorCode")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (result in results) handleScanResult(result)
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "BLE scan failed: $errorCode")
        }
    }

    fun state(): State {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter ?: return State.UNSUPPORTED
        if (!hasRequiredPermissions(appContext)) return State.PERMISSION_REQUIRED
        return try {
            if (adapter.isEnabled) State.ACTIVE else State.BLUETOOTH_OFF
        } catch (e: SecurityException) {
            State.PERMISSION_REQUIRED
        }
    }

    @Synchronized
    fun start() {
        if (running) return
        if (state() != State.ACTIVE) return
        val id = ownIdProvider()?.trim()?.lowercase()?.takeIf { ID_REGEX.matches(it) } ?: return
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = manager.adapter ?: return
        val idBytes = idToBytes(id) ?: return
        try {
            val bleScanner = adapter.bluetoothLeScanner ?: return
            val bleAdvertiser = adapter.bluetoothLeAdvertiser ?: return
            bleScanner.startScan(
                null,
                ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    .setReportDelay(0)
                    .build(),
                scanCallback
            )
            scanner = bleScanner
            bleAdvertiser.startAdvertising(
                AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                    .setConnectable(true)
                    .setTimeout(0)
                    .build(),
                advertiseData(idBytes),
                scanResponseData(ownNameProvider()),
                advertiseCallback
            )
            advertiser = bleAdvertiser
            running = true
            Log.d(TAG, "BLE nearby discovery started")
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing Bluetooth permission", e)
            stopInternal()
        } catch (e: Exception) {
            Log.w(TAG, "Cannot start BLE nearby discovery", e)
            stopInternal()
        }
    }

    @Synchronized
    fun ensureRunning() {
        if (!running && state() == State.ACTIVE) start()
    }

    @Synchronized
    fun stop() {
        stopInternal()
        peers.clear()
    }

    private fun stopInternal() {
        running = false
        val oldAdvertiser = advertiser
        advertiser = null
        try {
            oldAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (e: Exception) {
            Log.d(TAG, "Cannot stop BLE advertising: ${e.message}")
        }
        val oldScanner = scanner
        scanner = null
        try {
            oldScanner?.stopScan(scanCallback)
        } catch (e: Exception) {
            Log.d(TAG, "Cannot stop BLE scan: ${e.message}")
        }
    }

    fun peers(): List<Peer> {
        val now = SystemClock.elapsedRealtime()
        val ownId = ownIdProvider()?.trim()?.lowercase()
        val iterator = peers.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value.lastSeen > PEER_TIMEOUT_MS) {
                iterator.remove()
            }
        }
        return peers.values
            .filter { it.id != ownId && now - it.lastSeen <= PEER_TIMEOUT_MS }
            .sortedBy { it.name.lowercase() }
            .take(MAX_PEERS)
    }

    private fun handleScanResult(result: ScanResult) {
        val record = result.scanRecord ?: return
        val idBytes = record.getServiceData(SERVICE_UUID_ID) ?: return
        val id = bytesToId(idBytes) ?: return
        if (id == ownIdProvider()?.trim()?.lowercase()) return
        val nameBytes = record.getServiceData(SERVICE_UUID_NAME)
        val name = nameBytes?.let {
            try {
                String(it, Charsets.UTF_8).trim().take(60)
            } catch (_: Exception) {
                ""
            }
        }.orEmpty()
        if (peers.size >= MAX_PEERS && !peers.containsKey(id)) return
        val previous = peers[id]
        val effectiveName = if (name.isNotBlank()) name else previous?.name.orEmpty()
        peers[id] = Peer(id, effectiveName, SystemClock.elapsedRealtime())
    }

    private fun advertiseData(idBytes: ByteArray): AdvertiseData =
        AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            // Service data 16-bit UUID (2 bytes) + 20-byte account id. With the flags added by
            // the stack this stays below the 31-byte legacy advertisement limit.
            .addServiceData(SERVICE_UUID_ID, idBytes)
            .build()

    private fun scanResponseData(name: String): AdvertiseData =
        AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceData(SERVICE_UUID_NAME, truncateUtf8(name, MAX_NAME_BYTES))
            .build()

    companion object {
        private const val TAG = "SeniorNearby"
        private const val PEER_TIMEOUT_MS = 7000L
        private const val MAX_NAME_BYTES = 27
        private const val MAX_PEERS = 32

        // 16-bit UUIDs in the Bluetooth base UUID range, used only inside service data.
        private val SERVICE_UUID_ID = ParcelUuid.fromString("0000f0c0-0000-1000-8000-00805f9b34fb")
        private val SERVICE_UUID_NAME = ParcelUuid.fromString("0000f0c1-0000-1000-8000-00805f9b34fb")
        private val ID_REGEX = Regex("^[0-9a-f]{40}$")

        fun hasBluetooth(context: Context): Boolean =
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null

        fun hasRequiredPermissions(context: Context): Boolean {
            if (!hasBluetooth(context)) return true
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val permissions = arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                )
                permissions.all {
                    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                }
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }

        fun idToBytes(id: String): ByteArray? {
            if (!ID_REGEX.matches(id)) return null
            return ByteArray(20) { index ->
                id.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        }

        fun bytesToId(bytes: ByteArray): String? {
            if (bytes.size != 20) return null
            return buildString(40) {
                for (byte in bytes) {
                    append(String.format("%02x", byte.toInt() and 0xFF))
                }
            }
        }

        fun truncateUtf8(value: String, maxBytes: Int): ByteArray {
            val bytes = value.toByteArray(Charsets.UTF_8)
            if (bytes.size <= maxBytes) return bytes
            var end = maxBytes.coerceAtLeast(0)
            while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
            return bytes.copyOfRange(0, end)
        }
    }
}
