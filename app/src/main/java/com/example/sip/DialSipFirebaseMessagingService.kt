package com.example.sip

import android.content.Context
import android.os.PowerManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives high-priority data-only FCM messages from the SIP Push Proxy so incoming calls wake
 * Dial Sip even when the OS stopped background processes or Doze is active.
 */
class DialSipFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        SipPushManager.onNewToken(applicationContext, token)
        SipCallManager.getInstance(applicationContext).onFcmTokenUpdated(token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        if (data.isEmpty()) return

        val type = data["type"]?.trim()?.lowercase().orEmpty()
        val callId = data["call_id"]?.trim().orEmpty()
        val callerNumber = data["caller_number"]?.trim().orEmpty()
        val callerName = data["caller_name"]?.trim().orEmpty()
        val accountLabel = data["account_label"]?.trim().orEmpty()

        when (type) {
            "incoming_call", "invite", "call" -> {
                acquireBriefWakeLock()
                SipCallManager.getInstance(applicationContext).handleIncomingPushWake(
                    callId = callId,
                    callerNumber = callerNumber,
                    callerName = callerName,
                    accountLabel = accountLabel
                )
            }
            "call_cancel", "cancel", "missed_call", "bye" -> {
                SipCallManager.getInstance(applicationContext).handleIncomingPushCancel(
                    callId = callId,
                    callerNumber = callerNumber,
                    callerName = callerName
                )
            }
        }
    }

    private fun acquireBriefWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DialSip:FcmCallWake").apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
        }
    }
}
