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
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import android.util.Log
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Emulates both OpenCom's proprietary ISO-DEP AID and a tiny NDEF Type 4 Tag over NFC so
 * another Android phone can read the OpenCom contact (account id + display name) by simply
 * holding the two phones together. The proprietary AID is answered in one APDU and avoids
 * vendor NFC stacks that intercept the standard NDEF AID (for example NXP T4T NFCEE).
 */
class SeniorNfcHceService : HostApduService() {
    private var selectedFile = FILE_NONE
    private var ndefFileCache: ByteArray? = null

    override fun onCreate() {
        super.onCreate()
        selectedFile = FILE_NONE
        SeniorSecureStore.migrate(applicationContext)
        Log.i(TAG, "HCE service created")
    }

    override fun processCommandApdu(apdu: ByteArray?, extras: Bundle?): ByteArray {
        if (apdu == null || apdu.size < 4) {
            Log.w(TAG, "Invalid APDU")
            return sw(0x6F00)
        }
        val cla = apdu[0].toInt() and 0xFF
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val p2 = apdu[3].toInt() and 0xFF
        if (cla != 0x00) return sw(0x6E00)
        return when (ins) {
            0xA4 -> handleSelect(apdu)
            0xB0 -> handleReadBinary(p1, p2, if (apdu.size > 4) (apdu[4].toInt() and 0xFF) else 0)
            else -> sw(0x6D00)
        }
    }

    private fun handleSelect(apdu: ByteArray): ByteArray {
        if (apdu.size < 5) return sw(0x6700)
        val lc = apdu[4].toInt() and 0xFF
        if (lc <= 0 || apdu.size < 5 + lc) return sw(0x6700)
        val data = apdu.copyOfRange(5, 5 + lc)
        return when {
            data.contentEquals(OPENCOM_AID) -> {
                Log.i(TAG, "Selected OpenCom AID")
                val payload = buildContactPayload() ?: return sw(0x6985)
                Log.i(TAG, "Returning OpenCom NFC contact payload: ${payload.size} bytes")
                selectedFile = FILE_NONE
                payload + sw(0x9000)
            }
            data.contentEquals(NDEF_APP_AID) -> {
                Log.i(TAG, "Selected NDEF AID")
                selectedFile = FILE_NONE
                sw(0x9000)
            }
            data.contentEquals(CC_FILE_ID) -> {
                Log.i(TAG, "Selected CC file")
                selectedFile = FILE_CC
                sw(0x9000)
            }
            data.contentEquals(NDEF_FILE_ID) -> {
                Log.i(TAG, "Selected NDEF file")
                selectedFile = FILE_NDEF
                ndefFileCache = buildNdefFile()
                sw(0x9000)
            }
            else -> sw(0x6A82)
        }
    }

    private fun handleReadBinary(p1: Int, p2: Int, le: Int): ByteArray {
        val file = when (selectedFile) {
            FILE_CC -> CC_FILE
            FILE_NDEF -> ndefFileCache ?: buildNdefFile().also { ndefFileCache = it }
            else -> return sw(0x6985)
        }
        val offset = ((p1 and 0xFF) shl 8) or (p2 and 0xFF)
        if (offset < 0 || offset > file.size) return sw(0x6B00)
        val maxLength = if (le == 0) 256 else le
        val end = min(file.size, offset + maxLength)
        val chunk = file.copyOfRange(offset, end)
        return chunk + sw(0x9000)
    }

    private fun buildContactPayload(): ByteArray? {
        val id = SeniorSecureStore.getString(applicationContext, PREFS_NFC_CONTACT, KEY_ACCOUNT_ID)?.trim()?.lowercase().orEmpty()
        if (!ID_REGEX.matches(id)) {
            Log.w(TAG, "No valid NFC account id stored (length=${id.length})")
            return null
        }
        val name = SeniorSecureStore.getString(applicationContext, PREFS_NFC_CONTACT, KEY_NAME)?.trim().orEmpty().take(60)
        val idBytes = "$id\n".toByteArray(Charsets.UTF_8)
        val nameBytes = truncateUtf8(name, MAX_CONTACT_PAYLOAD - idBytes.size)
        return idBytes + nameBytes
    }

    private fun truncateUtf8(value: String, maxBytes: Int): ByteArray {
        if (maxBytes <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream()
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            val bytes = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8)
            if (out.size() + bytes.size > maxBytes) break
            out.write(bytes)
            index += Character.charCount(codePoint)
        }
        return out.toByteArray()
    }

    private fun buildNdefFile(): ByteArray {
        val payload = buildContactPayload() ?: return ByteArray(2)
        return try {
            val record = NdefRecord.createExternal(NDEF_EXTERNAL_DOMAIN, NDEF_EXTERNAL_TYPE, payload)
            val message = NdefMessage(arrayOf(record)).toByteArray()
            if (message.size > MAX_NDEF_SIZE) {
                Log.w(TAG, "NFC contact payload too large: ${message.size}")
                return ByteArray(2)
            }
            Log.i(TAG, "Built NDEF contact message: ${message.size} bytes")
            ByteArray(message.size + 2).apply {
                this[0] = ((message.size shr 8) and 0xFF).toByte()
                this[1] = (message.size and 0xFF).toByte()
                System.arraycopy(message, 0, this, 2, message.size)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot build NFC NDEF message", e)
            ByteArray(2)
        }
    }

    override fun onDeactivated(reason: Int) {
        selectedFile = FILE_NONE
        ndefFileCache = null
    }

    private fun sw(status: Int): ByteArray =
        byteArrayOf(((status shr 8) and 0xFF).toByte(), (status and 0xFF).toByte())

    companion object {
        private const val TAG = "SeniorNfcHce"
        const val PREFS_NFC_CONTACT = "senior_nfc_contact"
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_NAME = "name"

        private const val FILE_NONE = 0
        private const val FILE_CC = 1
        private const val FILE_NDEF = 2
        private const val MAX_NDEF_SIZE = 1000
        private const val MAX_CONTACT_PAYLOAD = 240

        private const val NDEF_EXTERNAL_DOMAIN = "opencom.app"
        private const val NDEF_EXTERNAL_TYPE = "contact"
        private val OPENCOM_AID = byteArrayOf(
            0xF0.toByte(), 0x4F, 0x50, 0x43, 0x4F, 0x4D, 0x01
        )
        private val NDEF_APP_AID = byteArrayOf(
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01
        )
        private val CC_FILE_ID = byteArrayOf(0xE1.toByte(), 0x03)
        private val NDEF_FILE_ID = byteArrayOf(0xE1.toByte(), 0x04)

        // CCLEN=15, mapping version 2.0, MLe=255, MLc=255, NDEF File Control TLV
        // (file E104, max size 1024 bytes, read access free, write access denied)
        private val CC_FILE = byteArrayOf(
            0x00, 0x0F, 0x20, 0x00, 0xFF.toByte(), 0x00, 0xFF.toByte(),
            0x04, 0x06, 0xE1.toByte(), 0x04, 0x04, 0x00, 0x00, 0xFF.toByte()
        )
        private val ID_REGEX = Regex("^[0-9a-f]{40}$")
    }
}
