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
package net.jami.services

/**
 * Small, human-readable marker carried in a normal encrypted Jami message. OpenCom has no
 * push backend (no FCM/Huawei/UnifiedPush), so the help request travels over the existing
 * Jami conversation/DHT path and the receiving device turns it into a high-priority local
 * notification. Older app versions still display it as a readable text notification.
 */
object HelpRequest {
    const val MESSAGE_PREFIX = "[OpenCom Hilfe] "
    private const val MESSAGE_SUFFIX = " braucht Hilfe!"

    fun encode(requesterName: String): String {
        val safe = requesterName
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .trim()
            .take(60)
            .ifBlank { "OpenCom" }
        return MESSAGE_PREFIX + safe + MESSAGE_SUFFIX
    }

    fun requesterName(body: String?): String? {
        if (body == null || !body.startsWith(MESSAGE_PREFIX)) return null
        val rest = body.removePrefix(MESSAGE_PREFIX).trim()
        return rest.removeSuffix(MESSAGE_SUFFIX).trim().takeIf { it.isNotEmpty() }
    }
}
