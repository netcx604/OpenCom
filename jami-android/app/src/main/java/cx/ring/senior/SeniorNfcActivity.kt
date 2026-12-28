/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reader side of the NFC contact exchange. The other phone simply has OpenCom open; its
 * SeniorNfcHceService answers with an NDEF external record containing id + display name.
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
            // Do not skip the platform NDEF check: it adds the Ndef technology to the tag,
            // which Ndef.get(tag) needs in order to read the HCE NDEF message.
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B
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
        val message = readNdefMessage(tag)
        val contact = parseContact(message)
        if (contact != null) {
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
            val now = System.currentTimeMillis()
            if (now - lastInvalidTime > 2000L) {
                lastInvalidTime = now
                runOnUiThread {
                    Toast.makeText(this, R.string.senior_nfc_invalid, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun readNdefMessage(tag: Tag): NdefMessage? {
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
            val lines = payload.split('\n', limit = 2)
            val id = lines.firstOrNull()?.trim()?.lowercase().orEmpty()
            if (!ID_REGEX.matches(id)) continue
            val name = lines.getOrNull(1)?.trim().orEmpty().take(60)
            return id to name
        }
        return null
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
        private val ID_REGEX = Regex("^[0-9a-f]{40}$")
    }
}
