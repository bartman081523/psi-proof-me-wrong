package com.psi.proofmewrong.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.psi.proofmewrong.domain.ContactPrior
import com.psi.proofmewrong.domain.PsiTrialRecord

object ContactLookupHelper {

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCallLogPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun normalizeContactId(nameOrNumber: String): String {
        return nameOrNumber.lowercase()
            .replace(Regex("[^a-z0-9äöüß+]"), "_")
            .trim('_')
            .ifEmpty { "unknown" }
    }

    fun resolveCallerName(context: Context, phoneNumber: String): String? {
        if (!hasContactsPermission(context) || phoneNumber.isBlank()) return null
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    /**
     * Loads ALL contacts from the phonebook (no small 250-item cap) and orders them
     * by who contacted us most recently across:
     * 1. App trial history (Room)
     * 2. System CallLog (incoming/missed calls)
     * 3. System SMS Inbox
     * 4. ContactsContract LAST_TIME_CONTACTED
     */
    fun loadContactsOrderedByRecency(
        context: Context,
        trialHistory: List<PsiTrialRecord> = emptyList(),
        priors: Map<String, ContactPrior> = emptyMap(),
        limit: Int = 2000
    ): List<ContactPrior> {
        val lastContactedMs = HashMap<String, Long>()
        val displayNames = HashMap<String, String>()

        fun recordTouch(id: String, name: String, timestamp: Long) {
            if (id.isBlank() || name.isBlank()) return
            val prev = lastContactedMs[id] ?: 0L
            if (timestamp > prev) {
                lastContactedMs[id] = timestamp
            }
            if (!displayNames.containsKey(id)) {
                displayNames[id] = name
            }
        }

        // 1. App's own trial history
        for (trial in trialHistory) {
            recordTouch(trial.actualSenderId, trial.actualSenderName, trial.timestampMillis)
        }

        // 2. System CallLog (who called us most recently)
        if (hasCallLogPermission(context)) {
            runCatching {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(
                        CallLog.Calls.NUMBER,
                        CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.DATE,
                        CallLog.Calls.TYPE
                    ),
                    "${CallLog.Calls.TYPE} IN (?, ?)",
                    arrayOf(
                        CallLog.Calls.INCOMING_TYPE.toString(),
                        CallLog.Calls.MISSED_TYPE.toString()
                    ),
                    "${CallLog.Calls.DATE} DESC"
                )?.use { cursor ->
                    val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                    var count = 0
                    while (cursor.moveToNext() && count < 100) {
                        val number = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                        val cachedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        val ts = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val resolvedName = cachedName.ifEmpty {
                            resolveCallerName(context, number).orEmpty()
                        }.ifEmpty { number }
                        if (resolvedName.isNotEmpty()) {
                            recordTouch(normalizeContactId(resolvedName), resolvedName, ts)
                        }
                        count++
                    }
                }
            }
        }

        // 3. System SMS Inbox (who messaged us most recently)
        if (hasSmsPermission(context)) {
            runCatching {
                context.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE),
                    null,
                    null,
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                    var count = 0
                    while (cursor.moveToNext() && count < 100) {
                        val address = if (addrIdx >= 0) cursor.getString(addrIdx)?.trim().orEmpty() else ""
                        val ts = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val resolvedName = resolveCallerName(context, address)?.takeIf { it.isNotBlank() } ?: address
                        if (resolvedName.isNotEmpty()) {
                            recordTouch(normalizeContactId(resolvedName), resolvedName, ts)
                        }
                        count++
                    }
                }
            }
        }

        // 4. All phonebook contacts (sorted by LAST_TIME_CONTACTED DESC, then name)
        if (hasContactsPermission(context)) {
            runCatching {
                context.contentResolver.query(
                    ContactsContract.Contacts.CONTENT_URI,
                    arrayOf(
                        ContactsContract.Contacts._ID,
                        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                        ContactsContract.Contacts.LAST_TIME_CONTACTED
                    ),
                    null,
                    null,
                    "${ContactsContract.Contacts.LAST_TIME_CONTACTED} DESC, ${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    val lastIdx = cursor.getColumnIndex(ContactsContract.Contacts.LAST_TIME_CONTACTED)
                    while (cursor.moveToNext() && displayNames.size < limit) {
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        val lastTs = if (lastIdx >= 0) cursor.getLong(lastIdx) else 0L
                        if (name.isNotEmpty()) {
                            recordTouch(normalizeContactId(name), name, lastTs)
                        }
                    }
                }
            }
        }

        return displayNames.entries
            .map { (id, name) ->
                val prior = priors[id]
                ContactPrior(
                    contactId = id,
                    displayName = name,
                    eventCount = prior?.eventCount ?: 0,
                    priorProbability = prior?.priorProbability ?: 0.01
                )
            }
            .sortedWith(
                compareByDescending<ContactPrior> { lastContactedMs[it.contactId] ?: 0L }
                    .thenByDescending { it.eventCount }
                    .thenBy { it.displayName.lowercase() }
            )
    }
}
