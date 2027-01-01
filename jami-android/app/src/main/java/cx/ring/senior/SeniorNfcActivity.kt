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
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import cx.ring.R
import cx.ring.databinding.ActivitySeniorNfcBinding
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/**
 * Reader side of the NFC contact exchange. The other phone simply has OpenCom open; its
 * SeniorNfcHceService answers directly to OpenCom's proprietary AID with an id + display
 * name payload. Older OpenCom versions are still supported through the Type 4 NDEF fallback.
 */
class SeniorNfcActivity : AppCompatActivity() {
    private var binding: ActivitySeniorNfcBinding? = null
    private var nfcAdapter: NfcAdapter? = null
    private var readerEnabled = false
    private var lastInvalidTime = 0L
    private val finishedResult = AtomicBoolean(false)

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        if (!finishedResult.get()) handleTag(tag)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SeniorFontScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySeniorNfcBinding.inflate(layoutInflater)
        setContentView(binding!!.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding!!.seniorNfcRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(
                left = bars.left + dp(16),
                top = bars.top + dp(12),
                right = bars.right + dp(16),
                bottom = bars.bottom + dp(16)
            )
            insets
        }
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        binding!!.seniorNfcCancel.setOnClickListener { finish() }
        binding!!.seniorNfcSettings.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                } catch (ignored: Exception) {
                    Log.w(TAG, "Cannot open NFC settings", e)
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        startReaderIfPossible()
    }

    override fun onPause() {
        stopReader()
        super.onPause()
    }

    private fun startReaderIfPossible() {
        val b = binding ?: return
        val adapter = nfcAdapter
        if (adapter == null) {
            showStatus(getString(R.string.senior_nfc_unavailable), showSettings = false)
            return
        }
        if (!adapter.isEnabled) {
            showStatus(getString(R.string.senior_nfc_disabled), showSettings = true)
            return
        }
        showStatus(getString(R.string.senior_nfc_waiting), showSettings = false)
        try {
            val options = Bundle().apply {
                putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
            }
            // Read the Type 4 NDEF tag ourselves over ISO-DEP. The platform NDEF
            // check can time out on HCE tags and then never invokes the reader
            // callback, which makes the NFC screen look completely dead.
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            adapter.enableReaderMode(this, readerCallback, flags, options)
            readerEnabled = true
        } catch (e: Exception) {
            Log.w(TAG, "Cannot enable NFC reader", e)
            b.seniorNfcStatus.text = getString(R.string.senior_nfc_error)
        }
    }

    private fun stopReader() {
        if (!readerEnabled) return
        readerEnabled = false
        try {
            nfcAdapter?.disableReaderMode(this)
        } catch (_: Exception) {
        }
    }

    private fun showStatus(text: String, showSettings: Boolean) {
        val b = binding ?: return
        b.seniorNfcStatus.text = text
        b.seniorNfcSettings.isVisible = showSettings
    }

    private fun handleTag(tag: Tag) {
        Log.i(TAG, "NFC tag detected: ${tag.techList.joinToString()}")
        val contact = readOpenComContact(tag) ?: parseContact(readNdefMessage(tag))
        if (contact != null) {
            Log.i(TAG, "NFC contact read: id=${contact.first.take(8)}...")
            if (finishedResult.compareAndSet(false, true)) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    stopReader()
                    setResult(
                        RESULT_OK,
                        Intent()
                            .putExtra(EXTRA_CONTACT_ID, contact.first)
                            .putExtra(EXTRA_CONTACT_NAME, contact.second)
                    )
                    finish()
                }
            }
        } else {
            Log.w(TAG, "NFC tag did not contain a valid OpenCom contact")
            val now = System.currentTimeMillis()
            if (now - lastInvalidTime > 2000L) {
                lastInvalidTime = now
                runOnUiThread {
                    showStatus(getString(R.string.senior_nfc_invalid), showSettings = false)
                    Toast.makeText(this, R.string.senior_nfc_invalid, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun readOpenComContact(tag: Tag): Pair<String, String>? {
        val iso = IsoDep.get(tag) ?: return null
        return try {
            iso.connect()
            iso.timeout = 3000
            val payload = transceive(iso, SELECT_OPENCOM_AID)
            parseContactText(String(payload, Charsets.UTF_8))
        } catch (e: Exception) {
            Log.d(TAG, "OpenCom AID read not available: ${e.message}")
            null
        } finally {
            try {
                iso.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readNdefMessage(tag: Tag): NdefMessage? {
        val manual = try {
            readType4Ndef(tag)
        } catch (e: Exception) {
            Log.w(TAG, "Manual NFC read failed: ${e.message}")
            null
        }
        if (manual != null) return manual
        val ndef = Ndef.get(tag) ?: return null
        ndef.cachedNdefMessage?.let { return it }
        return try {
            if (!ndef.isConnected) ndef.connect()
            ndef.ndefMessage
        } catch (e: Exception) {
            Log.d(TAG, "Cannot read NFC tag: ${e.message}")
            null
        } finally {
            try {
                ndef.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readType4Ndef(tag: Tag): NdefMessage? {
        val iso = IsoDep.get(tag) ?: return null
        try {
            iso.connect()
            iso.timeout = 3000
            transceive(iso, SELECT_NDEF_AID)
            transceive(iso, SELECT_CC_FILE)
            var cc = transceive(iso, readBinary(0, 0x0F))
            if (cc.size < 2) return null
            val ccLen = ((cc[0].toInt() and 0xFF) shl 8) or (cc[1].toInt() and 0xFF)
            if (ccLen < 7) return null
            if (ccLen > cc.size) {
                val rest = transceive(iso, readBinary(cc.size, min(0xFF, ccLen - cc.size)))
                cc += rest
            }
            if (cc.size < ccLen) return null
            var fileId: ByteArray? = null
            var offset = 7
            while (offset + 2 <= ccLen) {
                val tagByte = cc[offset].toInt() and 0xFF
                val length = cc[offset + 1].toInt() and 0xFF
                offset += 2
                if (offset + length > ccLen) break
                if (tagByte == 0x04 && length >= 6) {
                    fileId = cc.copyOfRange(offset, offset + 2)
                    break
                }
                offset += length
            }
            val ndefFileId = fileId ?: throw IOException("NDEF file TLV missing")
            transceive(iso, selectFile(ndefFileId[0], ndefFileId[1]))
            val lengthBytes = transceive(iso, readBinary(0, 2))
            if (lengthBytes.size < 2) return null
            val ndefLength = ((lengthBytes[0].toInt() and 0xFF) shl 8) or (lengthBytes[1].toInt() and 0xFF)
            if (ndefLength <= 0 || ndefLength > MAX_NDEF_SIZE) return null
            val data = ByteArray(ndefLength)
            var read = 0
            while (read < ndefLength) {
                val chunkLen = min(0xFF, ndefLength - read)
                val chunk = transceive(iso, readBinary(2 + read, chunkLen))
                if (chunk.isEmpty()) break
                val copyLen = min(chunk.size, ndefLength - read)
                System.arraycopy(chunk, 0, data, read, copyLen)
                read += copyLen
            }
            if (read != ndefLength) throw IOException("Short NDEF read: $read/$ndefLength")
            return NdefMessage(data)
        } finally {
            try {
                iso.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun transceive(iso: IsoDep, apdu: ByteArray): ByteArray {
        val response = iso.transceive(apdu)
        if (response.size < 2) throw IOException("Short APDU response")
        val sw = ((response[response.size - 2].toInt() and 0xFF) shl 8) or
            (response[response.size - 1].toInt() and 0xFF)
        if (sw != 0x9000) throw IOException(String.format(java.util.Locale.ROOT, "APDU status %04X", sw))
        return response.copyOfRange(0, response.size - 2)
    }

    private fun readBinary(offset: Int, length: Int): ByteArray = byteArrayOf(
        0x00,
        0xB0.toByte(),
        ((offset shr 8) and 0xFF).toByte(),
        (offset and 0xFF).toByte(),
        (if (length >= 256) 0 else length.coerceAtLeast(0)).toByte()
    )

    private fun selectFile(fileIdHi: Byte, fileIdLo: Byte): ByteArray = byteArrayOf(
        0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, fileIdHi, fileIdLo
    )

    private fun parseContact(message: NdefMessage?): Pair<String, String>? {
        if (message == null) return null
        for (record in message.records) {
            if (record.tnf != NdefRecord.TNF_EXTERNAL_TYPE) continue
            val type = String(record.type, Charsets.US_ASCII)
            if (!type.equals(NDEF_EXTERNAL_TYPE_FULL, ignoreCase = true)) continue
            val payload = try {
                String(record.payload, Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }
            parseContactText(payload)?.let { return it }
        }
        return null
    }

    private fun parseContactText(payload: String): Pair<String, String>? {
        val lines = payload.split('\n', limit = 2)
        val id = lines.firstOrNull()?.trim()?.lowercase().orEmpty()
        if (!ID_REGEX.matches(id)) return null
        val name = lines.getOrNull(1)?.trim().orEmpty().take(60)
        return id to name
    }

    override fun onDestroy() {
        stopReader()
        binding = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SeniorNfcActivity"
        const val EXTRA_CONTACT_ID = "senior_nfc_contact_id"
        const val EXTRA_CONTACT_NAME = "senior_nfc_contact_name"
        private const val NDEF_EXTERNAL_TYPE_FULL = "opencom.app:contact"
        private const val MAX_NDEF_SIZE = 4096
        private val ID_REGEX = Regex("^[0-9a-f]{40}$")
        private val SELECT_OPENCOM_AID = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xF0.toByte(), 0x4F, 0x50, 0x43, 0x4F, 0x4D, 0x01
        )
        private val SELECT_NDEF_AID = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01
        )
        private val SELECT_CC_FILE = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x03
        )
    }
}
