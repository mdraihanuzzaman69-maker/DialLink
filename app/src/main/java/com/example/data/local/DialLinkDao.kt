package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DialLinkDao {
    // SIP Accounts
    @Query("SELECT * FROM sip_accounts ORDER BY isActive DESC, createdAt ASC")
    fun observeAccounts(): Flow<List<SipAccountEntity>>

    @Query("SELECT * FROM sip_accounts WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveAccount(): SipAccountEntity?

    @Query("SELECT * FROM sip_accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: Long): SipAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: SipAccountEntity): Long

    @Update
    suspend fun updateAccount(account: SipAccountEntity)

    @Delete
    suspend fun deleteAccount(account: SipAccountEntity)

    @Query("UPDATE sip_accounts SET isActive = 0")
    suspend fun clearAllActiveAccounts()

    @Query("UPDATE sip_accounts SET isActive = CASE WHEN id = :accountId THEN 1 ELSE 0 END")
    suspend fun setActiveAccount(accountId: Long)

    @Query(
        "UPDATE sip_accounts SET registrationStatus = :status, lastStatusMessage = :message, " +
            "lastLatencyMs = :latencyMs, lastRegisteredAt = :registeredAt WHERE id = :accountId"
    )
    suspend fun updateRegistrationStatus(
        accountId: Long,
        status: String,
        message: String,
        latencyMs: Long?,
        registeredAt: Long?
    )

    @Query("UPDATE sip_accounts SET balance = MAX(0.0, balance - :deduction) WHERE id = :accountId")
    suspend fun deductBalance(accountId: Long, deduction: Double)

    @Query("UPDATE sip_accounts SET balance = balance + :amount WHERE id = :accountId")
    suspend fun topUpBalance(accountId: Long, amount: Double)

    @Query("UPDATE sip_accounts SET balance = MAX(0.0, :newBalance) WHERE id = :accountId")
    suspend fun setBalance(accountId: Long, newBalance: Double)

    @Query("UPDATE sip_accounts SET balance = MAX(0.0, :newBalance), ratePerMinute = :newRate WHERE id = :accountId")
    suspend fun setBalanceAndRate(accountId: Long, newBalance: Double, newRate: Double)

    @Query("UPDATE sip_accounts SET balance = MAX(0.0, :newBalance), currencySymbol = :newCurrency WHERE id = :accountId")
    suspend fun setBalanceAndCurrency(accountId: Long, newBalance: Double, newCurrency: String)

    @Query(
        "UPDATE sip_accounts SET balance = MAX(0.0, :newBalance), ratePerMinute = :newRate, " +
            "currencySymbol = :newCurrency WHERE id = :accountId"
    )
    suspend fun setBalanceRateAndCurrency(accountId: Long, newBalance: Double, newRate: Double, newCurrency: String)

    // Call Logs
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeCallLogs(): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(callLog: CallLogEntity): Long

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteCallLogById(id: Long)

    @Query("DELETE FROM call_logs WHERE id IN (:ids)")
    suspend fun deleteCallLogsByIds(ids: List<Long>)

    @Query("DELETE FROM call_logs")
    suspend fun clearAllCallLogs()

    // Contacts
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE ASC")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isFavorite = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE normalizedNumber = :normalized LIMIT 1")
    suspend fun findContactByNormalizedNumber(normalized: String): ContactEntity?

    @Query("SELECT normalizedNumber FROM contacts")
    suspend fun getAllNormalizedNumbers(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: ContactEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertContactsIgnore(contacts: List<ContactEntity>)

    @Update
    suspend fun updateContact(contact: ContactEntity)

    @Delete
    suspend fun deleteContact(contact: ContactEntity)

    @Query("UPDATE contacts SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setContactFavorite(id: Long, isFavorite: Boolean)

    @Query(
        "UPDATE contacts SET callCount = callCount + 1, lastCalledAt = :timestamp " +
            "WHERE normalizedNumber = :normalized"
    )
    suspend fun recordContactCall(normalized: String, timestamp: Long)
}
