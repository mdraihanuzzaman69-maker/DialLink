package com.example.data.local

import android.Manifest
import android.content.ContentProviderOperation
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

    fun hasWriteContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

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
     * Inserts a new contact directly into the chosen Gmail / Google account via ContentProviderOperation.
     * If [accountName] is blank, saves as a device-default contact.
     */
    fun insertContact(
        context: Context,
        name: String,
        phoneNumber: String,
        email: String = "",
        accountName: String? = null
    ): Result<Unit> = runCatching {
        check(hasWriteContactsPermission(context)) { "Contacts write permission required" }
        val cleanName = name.trim().ifBlank { phoneNumber.trim() }
        val cleanPhone = phoneNumber.trim()
        val cleanEmail = email.trim()
        require(cleanPhone.isNotBlank()) { "Phone number is required" }

        val ops = ArrayList<ContentProviderOperation>()
        val rawInsert = ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
        if (!accountName.isNullOrBlank()) {
            rawInsert.withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, GOOGLE_ACCOUNT_TYPE)
            rawInsert.withValue(ContactsContract.RawContacts.ACCOUNT_NAME, accountName.trim())
        } else {
            rawInsert.withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            rawInsert.withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
        }
        ops.add(rawInsert.build())

        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                .build()
        )

        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanPhone)
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                )
                .build()
        )

        if (cleanEmail.isNotBlank()) {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, cleanEmail)
                    .withValue(
                        ContactsContract.CommonDataKinds.Email.TYPE,
                        ContactsContract.CommonDataKinds.Email.TYPE_OTHER
                    )
                    .build()
            )
        }

        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        Unit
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
