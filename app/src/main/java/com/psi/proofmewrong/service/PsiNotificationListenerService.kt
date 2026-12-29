package com.psi.proofmewrong.service

import android.app.Notification
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.data.ContactLookupHelper
import com.psi.proofmewrong.data.NotificationFilterConfig
import com.psi.proofmewrong.data.NotificationFilterPrefs
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.ui.OverlayPromptActivity
import java.util.UUID

/**
 * Intercepts incoming core communication notifications (incoming calls, video calls,
 * group calls, SMS, DMs) while filtering out outgoing/active calls and social/status noise.
 */
class PsiNotificationListenerService : NotificationListenerService() {

    companion object {
        private val callPackages = setOf(
            "com.samsung.android.incallui",
            "com.samsung.android.dialer",
            "com.android.incallui",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.server.telecom"
        )

        private val messagingPackages = setOf(
            "org.thoughtcrime.securesms",        // Signal
            "com.whatsapp",                      // WhatsApp
            "com.whatsapp.w4b",                  // WhatsApp Business
            "com.google.android.apps.messaging", // Google Messages
            "com.samsung.android.messaging",     // Samsung Messages
            "com.android.mms",                   // AOSP SMS/MMS
            "im.vector.app",                     // Element (classic) / Matrix
            "io.element.android.x",              // Element X / Matrix
            "io.element.android.x.nightly",      // Element X Nightly
            "org.telegram.messenger",            // Telegram
            "org.telegram.plus",                 // Telegram Plus
            "ch.threema.app",                    // Threema
            "com.facebook.orca",                 // Facebook Messenger
            "com.discord",                       // Discord
            "com.viber.voip",                    // Viber
            "com.skype.raider",                  // Skype
            "com.microsoft.teams",               // Microsoft Teams
            "com.Slack",                         // Slack
            "com.snapchat.android"               // Snapchat
        )

        private val socialPackages = setOf(
            "com.facebook.katana",               // Facebook
            "com.instagram.android",             // Instagram
            "com.twitter.android",               // X / Twitter
            "com.zhiliaoapp.musically",          // TikTok
            "com.reddit.frontpage",              // Reddit
            "com.linkedin.android"               // LinkedIn
        )

        private val outgoingOrActiveCallKeywords = listOf(
            "wählen",
            "wählt",
            "rufaufbau",
            "wird angerufen",
            "ausgehend",
            "aktiver ",
            "laufender ",
            "anruf aktiv",
            "halten",
            "dialing",
            "dialling",
            "calling",
            "ringing",
            "outgoing",
            "ongoing",
            "active call",
            "active voice",
            "active video",
            "on hold"
        )

        private val genericAppTitles = setOf(
            "whatsapp",
            "signal",
            "telegram",
            "element",
            "element x",
            "messages",
            "nachrichten"
        )

        internal enum class ClassifiedCategory {
            CALL,
            MESSAGE,
            SOCIAL_COMMENT,
            STATUS_OR_BACKGROUND,
            IGNORE
        }

        internal fun classifyNotification(
            pkg: String,
            category: String?,
            channelId: String?,
            title: String,
            body: String,
            isOngoing: Boolean,
            usesChronometer: Boolean = false
        ): ClassifiedCategory {
            val ch = channelId.orEmpty().lowercase()
            val combinedText = "$title $body".lowercase()

            // 0. Never trigger on outgoing or already-active/ongoing calls
            val isOutgoingOrActiveCall = usesChronometer ||
                outgoingOrActiveCallKeywords.any { combinedText.contains(it) } ||
                (category == Notification.CATEGORY_CALL && ch.contains("silent"))
            if (isOutgoingOrActiveCall) {
                return ClassifiedCategory.IGNORE
            }

            // 1. Incoming calls, video calls, group calls
            val hasIncomingCallKeywords = combinedText.contains("eingehender anruf") ||
                combinedText.contains("eingehender videoanruf") ||
                combinedText.contains("eingehender sprachanruf") ||
                combinedText.contains("gruppenanruf") ||
                combinedText.contains("gruppen-videoanruf") ||
                combinedText.contains("incoming call") ||
                combinedText.contains("incoming video") ||
                combinedText.contains("incoming voice") ||
                combinedText.contains("group call") ||
                combinedText.contains("ruft an") ||
                combinedText.contains("is calling")

            if (category == Notification.CATEGORY_CALL ||
                pkg in callPackages ||
                ch.contains("call") ||
                ch.contains("voip") ||
                ((pkg in messagingPackages || pkg in socialPackages) && hasIncomingCallKeywords)
            ) {
                return ClassifiedCategory.CALL
            }

            // 2. Status, stories, silent sync, foreground service notifications
            val isBackgroundText = combinedText.contains("nachrichten werden abgerufen") ||
                combinedText.contains("checking for new messages") ||
                combinedText.contains("whatsapp web") ||
                combinedText.contains("backup")

            if (category == Notification.CATEGORY_SERVICE ||
                category == Notification.CATEGORY_PROGRESS ||
                category == Notification.CATEGORY_STATUS ||
                category == Notification.CATEGORY_TRANSPORT ||
                category == Notification.CATEGORY_SYSTEM ||
                ch.contains("status") ||
                ch.contains("story") ||
                ch.contains("stories") ||
                ch.contains("background") ||
                (ch.contains("silent") && category != Notification.CATEGORY_MESSAGE) ||
                isBackgroundText ||
                (isOngoing && category != Notification.CATEGORY_MESSAGE)
            ) {
                return ClassifiedCategory.STATUS_OR_BACKGROUND
            }

            // 3. Direct messages & SMS
            val isDmChannel = ch.contains("direct") || ch.contains("dm") || ch.contains("message") || ch.contains("chat")
            if (category == Notification.CATEGORY_MESSAGE ||
                pkg in messagingPackages ||
                (pkg in socialPackages && isDmChannel)
            ) {
                return ClassifiedCategory.MESSAGE
            }

            // 4. Social comments / likes / feed updates
            if (category == Notification.CATEGORY_SOCIAL ||
                category == Notification.CATEGORY_RECOMMENDATION ||
                pkg in socialPackages
            ) {
                return ClassifiedCategory.SOCIAL_COMMENT
            }

            return ClassifiedCategory.IGNORE
        }

        internal fun shouldIntercept(
            classified: ClassifiedCategory,
            config: NotificationFilterConfig
        ): EventType? = when (classified) {
            ClassifiedCategory.CALL -> if (config.interceptCalls) EventType.CALL else null
            ClassifiedCategory.MESSAGE -> if (config.interceptMessages) EventType.MESSAGE else null
            ClassifiedCategory.SOCIAL_COMMENT -> if (config.interceptSocialComments) EventType.MESSAGE else null
            ClassifiedCategory.STATUS_OR_BACKGROUND -> if (config.interceptStatusUpdates) EventType.MESSAGE else null
            ClassifiedCategory.IGNORE -> null
        }
    }

    @Volatile
    private var lastTriggerKey: String? = null

    @Volatile
    private var lastTriggerTimeMs: Long = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val extras = notification.extras
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (rawTitle.isEmpty()) return

        val lowerTitle = rawTitle.lowercase()
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        // Only skip group summaries when they carry a generic app title (e.g. "WhatsApp");
        // WhatsApp often posts single incoming messages with FLAG_GROUP_SUMMARY + contact title.
        if (isGroupSummary && (notification.category != Notification.CATEGORY_MESSAGE || lowerTitle in genericAppTitles)) {
            return
        }

        // Ignore post-call missed/ongoing summary notifications
        val ignoredPostCallTitles = setOf(
            "entgangener anruf",
            "entgangene anrufe",
            "missed call",
            "missed calls",
            "anruf in abwesenheit",
            "laufender anruf",
            "ongoing call"
        )
        if (ignoredPostCallTitles.any { lowerTitle.contains(it) }) return

        val genericCallTitles = setOf("eingehender anruf", "incoming call", "videoanruf", "video call")
        val rawSender = if (genericCallTitles.any { lowerTitle == it } && body.isNotEmpty()) body else rawTitle
        val senderName = ContactLookupHelper.resolveCallerName(this, rawSender)?.takeIf { it.isNotBlank() }
            ?: rawSender

        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val usesChronometer = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val classified = classifyNotification(
            pkg = pkg,
            category = notification.category,
            channelId = notification.channelId,
            title = senderName,
            body = body,
            isOngoing = isOngoing,
            usesChronometer = usesChronometer
        )

        val config = NotificationFilterPrefs.load(this)
        val eventType = shouldIntercept(classified, config) ?: return

        val now = System.currentTimeMillis()
        val dedupKey = "$pkg|$senderName|${eventType.name}"
        if (dedupKey == lastTriggerKey && (now - lastTriggerTimeMs) < 5_000L) {
            return
        }
        lastTriggerKey = dedupKey
        lastTriggerTimeMs = now

        // Suppress message notifications immediately to prevent sensory leakage;
        // keep ongoing system call notifications intact so the user can answer.
        if (eventType == EventType.MESSAGE) {
            runCatching { cancelNotification(sbn.key) }
        }

        val app = application as PsiApplication
        val trigger = PendingTrigger(
            triggerId = UUID.randomUUID().toString(),
            eventType = eventType,
            sourcePackage = pkg,
            actualSenderId = ContactLookupHelper.normalizeContactId(senderName),
            actualSenderName = senderName,
            timestampMillis = sbn.postTime.takeIf { it > 0L } ?: now
        )
        app.repository.postTrigger(trigger)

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
