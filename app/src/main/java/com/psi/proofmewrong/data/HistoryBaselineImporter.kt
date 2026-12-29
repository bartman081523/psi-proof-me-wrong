package com.psi.proofmewrong.data

import android.content.Context
import android.provider.CallLog
import android.provider.Telephony
import com.psi.proofmewrong.domain.ConfidenceLevel
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PsiTrialRecord

/**
 * Imports past incoming/missed calls and SMS messages from the local device
 * as BASELINE_HISTORY records so P(c) priors and repeat/burst correction
 * are calibrated immediately without affecting Psi hit-rate or Z-score.
 */
object HistoryBaselineImporter {

    fun collectDeviceHistory(context: Context, maxPerSource: Int = 250): List<PsiTrialRecord> {
        val collected = ArrayList<PsiTrialRecord>()

        if (ContactLookupHelper.hasCallLogPermission(context)) {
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
                    while (cursor.moveToNext() && count < maxPerSource) {
                        val number = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                        val cachedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                        val ts = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val displayName = cachedName.ifEmpty {
                            ContactLookupHelper.resolveCallerName(context, number).orEmpty()
                        }.ifEmpty { number }
                        if (displayName.isNotEmpty() && ts > 0L) {
                            collected.add(
                                makeBaselineRecord(
                                    timestampMillis = ts,
                                    eventType = EventType.CALL,
                                    sourcePackage = "android.call_log",
                                    senderName = displayName
                                )
                            )
                        }
                        count++
                    }
                }
            }
        }

        if (ContactLookupHelper.hasSmsPermission(context)) {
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
                    while (cursor.moveToNext() && count < maxPerSource) {
                        val address = if (addrIdx >= 0) cursor.getString(addrIdx)?.trim().orEmpty() else ""
                        val ts = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                        val displayName = ContactLookupHelper.resolveCallerName(context, address)
                            ?.takeIf { it.isNotBlank() } ?: address
                        if (displayName.isNotEmpty() && ts > 0L) {
                            collected.add(
                                makeBaselineRecord(
                                    timestampMillis = ts,
                                    eventType = EventType.MESSAGE,
                                    sourcePackage = "android.sms_inbox",
                                    senderName = displayName
                                )
                            )
                        }
                        count++
                    }
                }
            }
        }

        return collected.sortedBy { it.timestampMillis }
    }

    private fun makeBaselineRecord(
        timestampMillis: Long,
        eventType: EventType,
        sourcePackage: String,
        senderName: String
    ): PsiTrialRecord {
        return PsiTrialRecord(
            timestampMillis = timestampMillis,
            eventType = eventType,
            sourcePackage = sourcePackage,
            actualSenderId = ContactLookupHelper.normalizeContactId(senderName),
            actualSenderName = senderName,
            predictedContactIds = emptyList(),
            isOtherSelected = false,
            freeTextGuess = "",
            confidence = ConfidenceLevel.LOW_GUESS,
            status = EventStatus.BASELINE_HISTORY,
            isBinaryHit = false,
            weightedScore = 0.0,
            actualPrior = 0.0,
            nullHitProbability = 0.0,
            surprisalBits = 0.0,
            brierScore = 0.0,
            frequencyBaselineHit = false
        )
    }
}
