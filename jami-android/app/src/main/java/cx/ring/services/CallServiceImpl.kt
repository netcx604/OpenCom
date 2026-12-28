/*
 *  Copyright (C) 2004-2025 Savoir-faire Linux Inc.
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
package cx.ring.services

import android.content.Context
import android.os.Build
import android.os.Bundle
import cx.ring.service.CallConnection
import cx.ring.service.CallRequestResult
import io.reactivex.rxjava3.core.Single
import net.jami.model.Call
import net.jami.model.Uri
import net.jami.services.AccountService
import net.jami.services.CallService
import net.jami.services.ContactService
import net.jami.services.DeviceRuntimeService
import java.util.concurrent.ScheduledExecutorService

class CallServiceImpl(val mContext: Context, executor: ScheduledExecutorService,
                      contactService: ContactService,
                      accountService: AccountService,
                      deviceRuntimeService: DeviceRuntimeService
): CallService(executor, contactService, accountService, deviceRuntimeService) {

    // Kept only so existing typed null checks compile; never instantiated now that Telecom is disabled.
    class AndroidCall(val connection: CallConnection?) : SystemCall(connection != null) {
        override fun setCall(call: Call?) {
            call?.setSystemConnection(null)
        }
    }

    override fun requestPlaceCall(
        accountId: String, conversationUri: Uri?, contactUri: Uri, hasVideo: Boolean
    ): Single<SystemCall> {
        // Do not call TelecomManager.placeCall: OpenCom calls stay private to OpenCom and are
        // never exposed to Android Auto / system call routing.
        return CALL_ALLOWED
    }

    override fun requestIncomingCall(call: Call): Single<SystemCall> {
        // Do not call TelecomManager.addNewIncomingCall (same reason).
        return CALL_ALLOWED
    }

    // Legacy ConnectionService entry points; not called because the service is not declared.
    fun onPlaceCallResult(uri: android.net.Uri, extras: Bundle, result: CallConnection?) {
        result?.dispose()
    }

    fun onIncomingCallResult(extras: Bundle, connection: CallConnection?, result: CallRequestResult = CallRequestResult.REJECTED) {
        connection?.dispose()
    }

    companion object {
        const val CONNECTION_SERVICE_TELECOM_API_SDK_COMPATIBILITY : Int = Build.VERSION_CODES.P
    }
}
