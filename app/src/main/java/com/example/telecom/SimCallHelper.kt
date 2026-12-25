package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimSlotInfo(
    val slotIndex: Int,
    val subscriptionId: Int,
    val label: String,
    val carrierName: String,
    val phoneAccountHandle: PhoneAccountHandle?
)

object SimCallHelper {

    fun hasCallPhonePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasReadPhoneStatePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun getAvailableSims(context: Context): List<SimSlotInfo> {
        if (!hasReadPhoneStatePermission(context)) return emptyList()
        return runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val handles = runCatching { telecom?.callCapablePhoneAccounts.orEmpty() }.getOrDefault(emptyList())
            val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val subs = runCatching { subManager?.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
                .sortedBy { it.simSlotIndex }

            if (subs.isEmpty()) {
                return@runCatching handles.mapIndexed { idx, handle ->
                    val acct = runCatching { telecom?.getPhoneAccount(handle) }.getOrNull()
                    val label = acct?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${idx + 1}"
                    SimSlotInfo(
                        slotIndex = idx,
                        subscriptionId = -1,
                        label = "SIM ${idx + 1}",
                        carrierName = label,
                        phoneAccountHandle = handle
                    )
                }
            }

            subs.mapIndexed { idx, info ->
                val displayCarrier = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: info.carrierName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${info.simSlotIndex + 1}"
                val matchedHandle = handles.firstOrNull { handle ->
                    val idStr = handle.id.orEmpty()
                    idStr == info.subscriptionId.toString() ||
                        (info.iccId.isNotBlank() && idStr.contains(info.iccId, ignoreCase = true))
                } ?: handles.getOrNull(idx)
                SimSlotInfo(
                    slotIndex = info.simSlotIndex,
                    subscriptionId = info.subscriptionId,
                    label = "SIM ${info.simSlotIndex + 1}",
                    carrierName = displayCarrier,
                    phoneAccountHandle = matchedHandle
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Places a real carrier SIM call directly inside Android Telecom (routed into Dial Sip's
     * InCallService when set as Default Phone App). Falls back to ACTION_CALL and then ACTION_DIAL
     * if CALL_PHONE permission is denied or unavailable.
     *
     * @return true if placed directly (CALL_PHONE), false if opened system dialer fallback or failed.
     */
    @SuppressLint("MissingPermission")
    fun placeSimCall(
        context: Context,
        rawNumber: String,
        simSlot: SimSlotInfo? = null
    ): Boolean {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return false
        val telUri = Uri.parse("tel:${Uri.encode(clean)}")

        if (hasCallPhonePermission(context)) {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val handle = simSlot?.phoneAccountHandle
            if (telecom != null) {
                val placedViaTelecom = runCatching {
                    val extras = Bundle().apply {
                        if (handle != null) {
                            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                        }
                    }
                    telecom.placeCall(telUri, extras)
                    true
                }.getOrDefault(false)
                if (placedViaTelecom) return true
            }

            val placedViaIntent = runCatching {
                val intent = Intent(Intent.ACTION_CALL, telUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (handle != null) {
                        putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                    }
                    if (simSlot != null) {
                        putExtra("com.android.phone.extra.slot", simSlot.slotIndex)
                        putExtra("simSlot", simSlot.slotIndex)
                        if (simSlot.subscriptionId >= 0) {
                            putExtra("android.telephony.extra.SUBSCRIPTION_INDEX", simSlot.subscriptionId)
                        }
                    }
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (placedViaIntent) return true
        }

        // Graceful fallback when CALL_PHONE permission is not granted yet
        runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL, telUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && simSlot?.phoneAccountHandle != null) {
                    putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, simSlot.phoneAccountHandle)
                }
            }
            context.startActivity(dialIntent)
        }
        return false
    }
}
