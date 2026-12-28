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
import org.json.JSONArray
import org.json.JSONObject

/** One entry of the simple, device-local call history shown on the senior home screen. */
data class SeniorCallRecord(
    val accountId: String,
    val contactId: String?,
    val contactUri: String?,
    val name: String,
    val kind: String,
    val timestamp: Long
)

/**
 * Stores the last few calls in SharedPreferences only. This is deliberately independent from the
 * Jami conversation history so the senior screen can show a large, simple list without loading
 * chat conversations.
 */
object SeniorCallLog {
    const val KIND_MISSED = "missed"
    const val KIND_INCOMING = "incoming"
    const val KIND_OUTGOING = "outgoing"
    const val KIND_DECLINED = "declined"
    const val KIND_NO_ANSWER = "no_answer"
    const val KIND_CANCELED = "canceled"
    const val KIND_REJECTED = "rejected"
    const val KIND_FAILED = "failed"

    private const val PREFS = "senior_call_log"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 40

    @Synchronized
    fun add(context: Context, record: SeniorCallRecord) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = readArray(SeniorSecureStore.getString(context, PREFS, KEY_ENTRIES))
        val out = JSONArray()
        out.put(record.toJson())
        var count = 1
        for (i in 0 until entries.length()) {
            if (count >= MAX_ENTRIES) break
            val item = entries.optJSONObject(i) ?: continue
            out.put(item)
            count++
        }
        SeniorSecureStore.putString(context, PREFS, KEY_ENTRIES, out.toString())
    }

    @Synchronized
    fun list(context: Context, accountId: String): List<SeniorCallRecord> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = readArray(SeniorSecureStore.getString(context, PREFS, KEY_ENTRIES))
        val result = ArrayList<SeniorCallRecord>()
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            val record = try {
                SeniorCallRecord(
                    accountId = item.optString("accountId"),
                    contactId = item.optString("contactId").takeIf { it.isNotBlank() },
                    contactUri = item.optString("contactUri").takeIf { it.isNotBlank() },
                    name = item.optString("name"),
                    kind = item.optString("kind"),
                    timestamp = item.optLong("timestamp", 0L)
                )
            } catch (_: Exception) {
                continue
            }
            if (record.accountId == accountId && record.timestamp > 0L) result.add(record)
        }
        return result.sortedByDescending { it.timestamp }
    }

    @Synchronized
    fun clear(context: Context, accountId: String? = null) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (accountId == null) {
            SeniorSecureStore.remove(context, PREFS, KEY_ENTRIES)
            return
        }
        val entries = readArray(SeniorSecureStore.getString(context, PREFS, KEY_ENTRIES))
        val out = JSONArray()
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            if (item.optString("accountId") != accountId) out.put(item)
        }
        SeniorSecureStore.putString(context, PREFS, KEY_ENTRIES, out.toString())
    }

    private fun readArray(raw: String?): JSONArray = try {
        if (raw.isNullOrBlank()) JSONArray() else JSONArray(raw)
    } catch (_: Exception) {
        JSONArray()
    }

    private fun SeniorCallRecord.toJson(): JSONObject = JSONObject().apply {
        put("accountId", accountId)
        put("contactId", contactId.orEmpty())
        put("contactUri", contactUri.orEmpty())
        put("name", name)
        put("kind", kind)
        put("timestamp", timestamp)
    }
}
