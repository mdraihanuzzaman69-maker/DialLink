package com.example.data.local

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Discovers real Gmail / Google accounts from Android ContactsProvider and saves
 * new contacts directly to the user's Google account so they sync across devices.
 */
object GoogleContactsHelper {
    const val GOOGLE_ACCOUNT_TYPE = "com.google"

    fun hasReadContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Reads distinct Google (Gmail) account names already syncing on this device via
     * ContactsContract.RawContacts (no extra GET_ACCOUNTS permission required).
     */
    fun findGoogleAccounts(context: Context): List<String> {
        if (!hasReadContactsPermission(context)) return emptyList()
        val accounts = LinkedHashSet<String>()
        runCatching {
            val uri = ContactsContract.RawContacts.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE
            )
            context.contentResolver.query(
                uri,
                projection,
                "${ContactsContract.RawContacts.ACCOUNT_TYPE} = ?",
                arrayOf(GOOGLE_ACCOUNT_TYPE),
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) {
                        val name = cursor.getString(nameIdx)?.trim().orEmpty()
                        if (name.isNotEmpty() && name.contains("@")) {
                            accounts.add(name)
                        }
                    }
                }
            }
        }
        return accounts.toList().sorted()
    }


    /**
     * Zero-permission fallback: opens the system Google Contacts "Create Contact" screen
     * pre-filled with name, number, and optional email.
     */
    fun openSystemInsertContact(
        context: Context,
        name: String,
        phoneNumber: String,
        email: String = ""
    ) {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            if (name.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NAME, name.trim())
            if (phoneNumber.isNotBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, phoneNumber.trim())
            if (email.isNotBlank()) putExtra(ContactsContract.Intents.Insert.EMAIL, email.trim())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
