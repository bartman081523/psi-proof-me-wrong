package com.psi.proofmewrong.service

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallScreeningService
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.ui.OverlayPromptActivity
import java.util.UUID

/**
 * Intercepts incoming calls via Android's CallScreeningService
 * before the native dialer displays caller information.
 */
class PsiCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val handle = callDetails.handle?.schemeSpecificPart ?: "Unbekannte Nummer"
        val resolvedFromBook = com.psi.proofmewrong.data.ContactLookupHelper.resolveCallerName(this, handle)
        val displayName = resolvedFromBook
            ?: callDetails.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: handle

        val app = application as PsiApplication
        val trigger = PendingTrigger(
            triggerId = UUID.randomUUID().toString(),
            eventType = EventType.CALL,
            sourcePackage = "android.telecom",
            actualSenderId = if (resolvedFromBook != null) {
                com.psi.proofmewrong.data.ContactLookupHelper.normalizeContactId(resolvedFromBook)
            } else {
                handle.filter { it.isDigit() || it == '+' }.ifEmpty { "unknown_call" }
            },
            actualSenderName = displayName,
            timestampMillis = System.currentTimeMillis()
        )
        app.repository.postTrigger(trigger)

        // Allow call through while presenting the prediction overlay
        respondToCall(callDetails, CallResponse.Builder().build())
        launchOverlay()
    }

    private fun launchOverlay() {
        if (Settings.canDrawOverlays(this)) {
            val intent = Intent(this, OverlayWindowService::class.java)
            startForegroundService(intent)
        } else {
            val intent = Intent(this, OverlayPromptActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        }
    }
}
