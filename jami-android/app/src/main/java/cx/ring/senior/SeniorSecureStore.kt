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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM encryption for the device-local senior metadata in SharedPreferences.
 * The key lives in Android Keystore and never leaves the app/device. Legacy plaintext
 * values are migrated lazily and on startup. If Keystore is unavailable (e.g. unit tests),
 * values fall back to plaintext so the app remains usable instead of losing contacts.
 */
object SeniorSecureStore {
    private const val TAG = "SeniorSecureStore"
    private const val KEY_ALIAS = "opencom_senior_local_aes256_v1"
    private const val PREFIX = "enc1:"
    private const val GCM_TAG_BITS = 128
    private val PREF_NAMES = listOf(
        "senior_contact_names",
        "senior_call_log",
        "senior_missed_call",
        "senior_outgoing_requests",
        "senior_nfc_contact"
    )
    private val cache = ConcurrentHashMap<String, String>()

    @Synchronized
    fun migrate(context: Context) {
        cache.clear()
        for (name in PREF_NAMES) migratePrefs(context, name, null)
        // ring_settings is shared with Jami; only protect the senior-owned name key.
        migratePrefs(context, "ring_settings", "senior_own_name")
    }

    private fun migratePrefs(context: Context, name: String, onlyKey: String?) {
        val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var changed = false
        for ((key, value) in prefs.all) {
            if (onlyKey != null && key != onlyKey) continue
            if (value !is String || value.startsWith(PREFIX)) continue
            val encrypted = encrypt(value)
            if (encrypted.startsWith(PREFIX)) {
                editor.putString(key, encrypted)
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    @Synchronized
    fun getString(context: Context, prefsName: String, key: String, default: String? = null): String? {
        val cacheKey = "$prefsName\u0000$key"
        cache[cacheKey]?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val raw = prefs.getString(key, null) ?: return default
        val value = if (raw.startsWith(PREFIX)) decrypt(raw) else raw
        if (value != null) {
            cache[cacheKey] = value
            if (!raw.startsWith(PREFIX)) putString(context, prefsName, key, value)
            return value
        }
        return default
    }

    @Synchronized
    fun putString(context: Context, prefsName: String, key: String, value: String) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val encrypted = encrypt(value)
        prefs.edit().putString(key, encrypted).apply()
        cache["$prefsName\u0000$key"] = value
    }

    @Synchronized
    fun remove(context: Context, prefsName: String, key: String) {
        val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().remove(key).apply()
        cache.remove("$prefsName\u0000$key")
    }

    @Synchronized
    fun clear(context: Context, prefsName: String) {
        val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        cache.keys.removeIf { it.startsWith("$prefsName\u0000") }
    }

    private fun encrypt(value: String): String {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val bundle = ByteArray(1 + iv.size + ciphertext.size)
            bundle[0] = iv.size.toByte()
            System.arraycopy(iv, 0, bundle, 1, iv.size)
            System.arraycopy(ciphertext, 0, bundle, 1 + iv.size, ciphertext.size)
            PREFIX + Base64.encodeToString(bundle, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot encrypt local senior value; keeping plaintext", e)
            value
        }
    }

    private fun decrypt(encoded: String): String? {
        return try {
            val bundle = Base64.decode(encoded.removePrefix(PREFIX), Base64.NO_WRAP)
            if (bundle.size < 2) return null
            val ivLen = bundle[0].toInt() and 0xFF
            if (ivLen <= 0 || bundle.size <= 1 + ivLen) return null
            val iv = bundle.copyOfRange(1, 1 + ivLen)
            val ciphertext = bundle.copyOfRange(1 + ivLen, bundle.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot decrypt local senior value", e)
            null
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
