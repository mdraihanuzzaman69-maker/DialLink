package com.example.data

import android.content.Context
import android.provider.ContactsContract
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.DialLinkDao
import com.example.data.local.SipAccountEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class DialLinkRepository(private val dao: DialLinkDao) {
    val accounts: Flow<List<SipAccountEntity>> = dao.observeAccounts()
    val callLogs: Flow<List<CallLogEntity>> = dao.observeCallLogs()
    val contacts: Flow<List<ContactEntity>> = dao.observeContacts()
    val favorites: Flow<List<ContactEntity>> = dao.observeFavorites()

    suspend fun saveAccount(account: SipAccountEntity, setActive: Boolean): Long {
        if (setActive) {
            dao.clearAllActiveAccounts()
        }
        val id = dao.insertAccount(account.copy(isActive = setActive || account.isActive))
        if (setActive) {
            dao.setActiveAccount(if (account.id == 0L) id else account.id)
        }
        return id
    }

    suspend fun setActiveAccount(accountId: Long) {
        dao.setActiveAccount(accountId)
    }

    suspend fun deleteAccount(account: SipAccountEntity) {
        dao.deleteAccount(account)
    }

    suspend fun updateRegistrationStatus(
        accountId: Long,
        status: String,
        message: String,
        latencyMs: Long? = null,
        registeredAt: Long? = null
    ) {
        dao.updateRegistrationStatus(accountId, status, message, latencyMs, registeredAt)
    }

    suspend fun topUpBalance(accountId: Long, amount: Double) {
        if (amount > 0.0) {
            dao.topUpBalance(accountId, amount)
        }
    }

    suspend fun setBalance(accountId: Long, newBalance: Double) {
        dao.setBalance(accountId, newBalance.coerceAtLeast(0.0))
    }

    suspend fun setBalanceAndRate(accountId: Long, newBalance: Double, newRate: Double) {
        dao.setBalanceAndRate(accountId, newBalance.coerceAtLeast(0.0), newRate.coerceIn(0.001, 100.0))
    }

    suspend fun setBalanceAndCurrency(accountId: Long, newBalance: Double, newCurrency: String) {
        val cleanCurrency = newCurrency.trim()
        if (cleanCurrency.isNotBlank()) {
            dao.setBalanceAndCurrency(accountId, newBalance.coerceAtLeast(0.0), cleanCurrency)
        } else {
            dao.setBalance(accountId, newBalance.coerceAtLeast(0.0))
        }
    }

    suspend fun setBalanceRateAndCurrency(accountId: Long, newBalance: Double, newRate: Double, newCurrency: String) {
        val cleanCurrency = newCurrency.trim()
        val safeBalance = newBalance.coerceAtLeast(0.0)
        val safeRate = newRate.coerceIn(0.001, 100.0)
        if (cleanCurrency.isNotBlank()) {
            dao.setBalanceRateAndCurrency(accountId, safeBalance, safeRate, cleanCurrency)
        } else {
            dao.setBalanceAndRate(accountId, safeBalance, safeRate)
        }
    }

    suspend fun deductBalance(accountId: Long, amount: Double) {
        if (amount > 0.0) {
            dao.deductBalance(accountId, amount)
        }
    }

    suspend fun getAccountById(id: Long): SipAccountEntity? = dao.getAccountById(id)

    suspend fun insertCallLog(log: CallLogEntity): Long {
        val normalized = normalizePhoneNumber(log.phoneNumber)
        if (normalized.isNotBlank()) {
            dao.recordContactCall(normalized, log.timestamp)
        }
        return dao.insertCallLog(log)
    }

    suspend fun deleteCallLogById(id: Long) = dao.deleteCallLogById(id)

    suspend fun deleteCallLogsByIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        ids.distinct().chunked(500).forEach { batch ->
            dao.deleteCallLogsByIds(batch)
        }
    }

    suspend fun clearAllCallLogs() = dao.clearAllCallLogs()

    suspend fun addOrUpdateContact(name: String, phoneNumber: String, isFavorite: Boolean): Long {
        val normalized = normalizePhoneNumber(phoneNumber)
        val existing = dao.findContactByNormalizedNumber(normalized)
        return if (existing != null) {
            dao.updateContact(
                existing.copy(
                    name = name.trim().ifEmpty { existing.name },
                    phoneNumber = phoneNumber.trim(),
                    isFavorite = isFavorite
                )
            )
            existing.id
        } else {
            dao.insertContact(
                ContactEntity(
                    name = name.trim().ifEmpty { phoneNumber.trim() },
                    phoneNumber = phoneNumber.trim(),
                    normalizedNumber = normalized,
                    isFavorite = isFavorite,
                    isFromDevice = false
                )
            )
        }
    }

    suspend fun updateContact(
        contact: ContactEntity,
        newName: String,
        newPhoneNumber: String,
        isFavorite: Boolean
    ) {
        val cleanPhone = newPhoneNumber.trim().ifEmpty { contact.phoneNumber }
        dao.updateContact(
            contact.copy(
                name = newName.trim().ifEmpty { cleanPhone },
                phoneNumber = cleanPhone,
                normalizedNumber = normalizePhoneNumber(cleanPhone),
                isFavorite = isFavorite
            )
        )
    }

    suspend fun toggleFavorite(contact: ContactEntity) {
        dao.setContactFavorite(contact.id, !contact.isFavorite)
    }

    suspend fun toggleFavoriteByNumber(phoneNumber: String, displayName: String) {
        val normalized = normalizePhoneNumber(phoneNumber)
        val existing = dao.findContactByNormalizedNumber(normalized)
        if (existing != null) {
            dao.setContactFavorite(existing.id, !existing.isFavorite)
        } else {
            dao.insertContact(
                ContactEntity(
                    name = displayName.ifBlank { phoneNumber },
                    phoneNumber = phoneNumber,
                    normalizedNumber = normalized,
                    isFavorite = true,
                    isFromDevice = false
                )
            )
        }
    }

    suspend fun deleteContact(contact: ContactEntity) {
        dao.deleteContact(contact)
    }

    suspend fun findContactByNumber(phoneNumber: String): ContactEntity? {
        return dao.findContactByNormalizedNumber(normalizePhoneNumber(phoneNumber))
    }

    /**
     * Reads contacts strictly read-only from the device phone book.
     * Local favorites in NxtSip never modify device contacts.
     */
    suspend fun syncDeviceContacts(context: Context): Int = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val newContacts = ArrayList<ContactEntity>(128)
        runCatching {
            val existingSet = HashSet(dao.getAllNormalizedNumbers())
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty().trim() else ""
                    val rawNumber = if (numberIndex >= 0) cursor.getString(numberIndex).orEmpty().trim() else ""
                    val normalized = normalizePhoneNumber(rawNumber)
                    if (normalized.length < 3 || !existingSet.add(normalized)) continue
                    newContacts.add(
                        ContactEntity(
                            name = name.ifEmpty { rawNumber },
                            phoneNumber = rawNumber,
                            normalizedNumber = normalized,
                            isFavorite = false,
                            isFromDevice = true
                        )
                    )
                }
            }
            if (newContacts.isNotEmpty()) {
                dao.insertContactsIgnore(newContacts)
            }
        }
        newContacts.size
    }

    companion object {
        fun normalizePhoneNumber(raw: String): String {
            return raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        }
    }
}
