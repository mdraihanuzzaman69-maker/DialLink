package com.example.telecom

import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.example.MainActivity
import com.example.sip.CallNotificationHelper
import com.example.sip.SipCallManager

/**
 * Registers Dial Sip as a full Android Default Phone App (ROLE_DIALER) InCallService
 * so Android Settings -> Default apps -> Phone app lists Dial Sip and routes incoming/outgoing
 * carrier SIM calls seamlessly through Dial Sip's call screens.
 */
class DialSipInCallService : InCallService() {
    private var trackedCall: Call? = null
    private lateinit var callManager: SipCallManager

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            callManager.updateTelecomCallState(call, state)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            callManager.updateTelecomCallDetails(call)
        }
    }

    override fun onCreate() {
        super.onCreate()
        callManager = SipCallManager.getInstance(applicationContext)
        callManager.bindTelecomService(this)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        trackedCall?.unregisterCallback(callCallback)
        trackedCall = call
        call.registerCallback(callCallback)
        callManager.attachTelecomCall(this, call)

        val isIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details?.callDirection == Call.Details.DIRECTION_INCOMING || call.state == Call.STATE_RINGING
        } else {
            @Suppress("DEPRECATION")
            call.state == Call.STATE_RINGING
        }

        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
                putExtra(CallNotificationHelper.EXTRA_LAUNCHED_FOR_CALL, true)
                if (isIncoming) {
                    putExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, true)
                }
            }
            startActivity(intent)
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        if (trackedCall === call) {
            trackedCall = null
        }
        callManager.detachTelecomCall(call)
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            callManager.updateTelecomAudioState(
                isMuted = audioState.isMuted,
                isSpeaker = audioState.route == CallAudioState.ROUTE_SPEAKER,
                isBluetooth = audioState.route == CallAudioState.ROUTE_BLUETOOTH
            )
        }
    }

    override fun onDestroy() {
        trackedCall?.unregisterCallback(callCallback)
        trackedCall = null
        if (::callManager.isInitialized) {
            callManager.bindTelecomService(null)
        }
        super.onDestroy()
    }
}
