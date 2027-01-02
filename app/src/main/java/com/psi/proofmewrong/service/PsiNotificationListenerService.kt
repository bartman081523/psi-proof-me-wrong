package com.psi.proofmewrong.service

import android.app.Notification
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.data.ContactLookupHelper
import com.psi.proofmewrong.data.NotificationFilterConfig
import com.psi.proofmewrong.data.NotificationFilterPrefs
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.ui.OverlayPromptActivity
import java.util.UUID

/**
 * Intercepts ONLY incoming core communication notifications (incoming calls,
 * video/group calls, SMS, direct messages) while ignoring outgoing/active/missed
 * calls, background sync/status/backup notifications, group app summaries, and
 * social/feed noise.
 */
class PsiNotificationListenerService : NotificationListenerService() {

    companion object {
        private val callPackages = setOf(
            "com.samsung.android.incallui",
            "com.samsung.android.dialer",
            "com.android.incallui",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.server.telecom",
            "com.android.phone",
            "com.samsung.android.app.telephonyui"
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
            "org.thunderdog.challegram",         // Telegram X
            "ch.threema.app",                    // Threema
            "com.facebook.orca",                 // Facebook Messenger
            "com.discord",                       // Discord
            "com.viber.voip",                    // Viber
            "com.skype.raider",                  // Skype
            "com.microsoft.teams",               // Microsoft Teams
            "com.Slack",                         // Slack
            "com.snapchat.android",              // Snapchat
            "com.google.android.apps.dynamite",  // Google Chat
            "jp.naver.line.android",             // LINE
            "com.tencent.mm",                    // WeChat
            "com.kakao.talk"                     // KakaoTalk
        )

        private val socialPackages = setOf(
            "com.facebook.katana",               // Facebook
            "com.instagram.android",             // Instagram
            "com.twitter.android",               // X / Twitter
            "com.zhiliaoapp.musically",          // TikTok
            "com.reddit.frontpage",              // Reddit
            "com.linkedin.android"               // LinkedIn
        )

        private val ignoredCategories = setOf(
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_STATUS,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_ALARM,
            Notification.CATEGORY_EVENT,
            Notification.CATEGORY_REMINDER,
            Notification.CATEGORY_RECOMMENDATION,
            Notification.CATEGORY_EMAIL,
            Notification.CATEGORY_NAVIGATION,
            Notification.CATEGORY_STOPWATCH,
            Notification.CATEGORY_ERROR,
            Notification.CATEGORY_PROMO,
            "missed_call"
        )

        private val excludedChannelSubstrings = listOf(
            "backup",
            "status",
            "story",
            "stories",
            "background",
            "broadcast",
            "sync",
            "fetch_push",
            "media_playback",
            "sending_media",
            "group_join",
            "reminder",
            "other_notifications",
            "critical_app_alerts",
            "failure_notifications",
            "misc",
            "connected_to_web",
            "voicemail",
            "mailbox",
            "missed",
            "record_call",
            "call_record",
            "record",
            "call_foreground",
            "foreground_service",
            "ongoing",
            "web_channel"
        )

        private val backgroundChannelSubstrings = listOf(
            "backup",
            "status",
            "story",
            "stories",
            "background",
            "broadcast",
            "sync",
            "fetch_push",
            "media_playback",
            "sending_media",
            "misc",
            "web_channel",
            "connected_to_web"
        )

        private val outgoingOrActiveCallKeywords = listOf(
            "wählen",
            "wählt",
            "anrufen…",
            "anrufen...",
            "wird angerufen",
            "rufaufbau",
            "ausgehend",
            "aktiver anruf",
            "aktiver video",
            "aktiver sprach",
            "aktiver gruppen",
            "aktiver ",
            "laufender ",
            "laufende ",
            "laufenden ",
            "anruf aktiv",
            "anruf läuft",
            "verbindung wird hergestellt",
            "calling...",
            "calling…",
            "remote-anruf",
            "remote-wahl",
            "remote-call",
            "remote dialing",
            "gehalten",
            "anruf halten",
            "on hold",
            "call on hold",
            "dialing",
            "dialling",
            "outgoing",
            "ongoing",
            "active call",
            "active voice",
            "active video",
            "entgangen",
            "verpasst",
            "anruf in abwesenheit",
            "abgelehnt",
            "beendet",
            "beendeter",
            "anruf beendet",
            "call ended",
            "aufgenommen",
            "sprachnachricht",
            "mailbox",
            "missed call",
            "missed calls",
            "rejected",
            "declined",
            "konferenz",
            "conference call",
            "lautsprecher",
            "stumm",
            "auflegen",
            "beenden",
            "end call",
            "speaker",
            "mute"
        )

        private val incomingCallKeywords = listOf(
            "eingehender anruf",
            "eingehender videoanruf",
            "eingehender sprachanruf",
            "eingehender video",
            "eingehender sprach",
            "eingehender gruppen",
            "eingehender real",
            "eingehender rtt",
            "eingehender konferenz",
            "eingehender gruppenanruf",
            "eingehender gruppen-videoanruf",
            "incoming real",
            "incoming group",
            "incoming conference",
            "incoming rtt",
            "incoming call from",
            "incoming video call from",
            "incoming voice call from",
            "video call from",
            "voice call from",
            "audio call from",
            "is calling you",
            "calling you",
            "gruppenanruf",
            "gruppen-videoanruf",
            "incoming call",
            "incoming video",
            "incoming voice",
            "group call",
            "ruft an",
            "is calling",
            "klingelnder anruf",
            "anruf von"
        )

        private val genericAppTitles = setOf(
            "whatsapp",
            "whatsapp business",
            "signal",
            "telegram",
            "telegram x",
            "element",
            "element x",
            "element x nightly",
            "messages",
            "nachrichten",
            "sms",
            "messenger",
            "google messages",
            "telefon",
            "phone",
            "dialer",
            "threema",
            "discord"
        )

        private val genericCallTitles = setOf(
            "eingehender anruf",
            "incoming call",
            "videoanruf",
            "video call",
            "anruf",
            "call",
            "sprachanruf",
            "voice call",
            "gruppenanruf",
            "group call",
            "gruppen-videoanruf",
            "group video call"
        )

        private val activeCallDurationRegex = Regex("\\b\\d{1,2}:\\d{2}(:\\d{2})?\\b")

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
            usesChronometer: Boolean = false,
            isGroupSummary: Boolean = false,
            isForegroundService: Boolean = false,
            hasFullscreenIntent: Boolean = false,
            customText: String = ""
        ): ClassifiedCategory {
            if (pkg == "com.psi.proofmewrong" || pkg == "com.psi.proofmewrong.debug") {
                return ClassifiedCategory.IGNORE
            }

            val ch = channelId.orEmpty().lowercase()
            val cat = category?.lowercase()
            val lowerTitle = title.trim().lowercase()
            val lowerBody = body.trim().lowercase()
            val combinedText = listOf(title, body, customText)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .lowercase()

            // 0. Hard exclusions: non-call/non-message categories and background/sync/status channels
            if (cat != null && cat in ignoredCategories) {
                return if (cat == Notification.CATEGORY_STATUS ||
                    cat == Notification.CATEGORY_SERVICE ||
                    cat == Notification.CATEGORY_PROGRESS ||
                    cat == Notification.CATEGORY_SYSTEM
                ) {
                    ClassifiedCategory.STATUS_OR_BACKGROUND
                } else {
                    ClassifiedCategory.IGNORE
                }
            }

            if (excludedChannelSubstrings.any { ch.contains(it) }) {
                return if (backgroundChannelSubstrings.any { ch.contains(it) }) {
                    ClassifiedCategory.STATUS_OR_BACKGROUND
                } else {
                    ClassifiedCategory.IGNORE
                }
            }

            // 1. Outgoing, active, held, missed or recorded calls -> never trigger.
            // Scope call keywords strictly to call context so ordinary chat messages
            // containing words like "beendet", "wählen" or "mute" are not swallowed.
            val isCallContext = cat == Notification.CATEGORY_CALL ||
                cat == "calls" ||
                pkg in callPackages ||
                ch.contains("voip") ||
                ch.contains("ringing")

            if (isCallContext) {
                val hasActiveCallTimer = activeCallDurationRegex.containsMatchIn(combinedText)
                val isOutgoingOrActiveCall = usesChronometer ||
                    hasActiveCallTimer ||
                    outgoingOrActiveCallKeywords.any { combinedText.contains(it) } ||
                    (cat == Notification.CATEGORY_CALL && ch.contains("silent"))
                if (isOutgoingOrActiveCall) {
                    return ClassifiedCategory.IGNORE
                }
            }

            // Non-message notifications on a silent channel are background noise.
            if (ch.contains("silent") && cat != Notification.CATEGORY_MESSAGE) {
                return ClassifiedCategory.IGNORE
            }

            // 2. Incoming calls (telephony, video calls, group calls)
            val hasIncomingCallText = incomingCallKeywords.any { combinedText.contains(it) }
            val isKnownCallOrMessenger = pkg in callPackages || pkg in messagingPackages || pkg in socialPackages

            // Samsung InCallUI reuses CHANNEL_ID_INCOMING_CALL for active/outgoing
            // mini-controller notifications too, so never trust channel "incoming" alone.
            val isTelephonyCall = pkg in callPackages &&
                cat == Notification.CATEGORY_CALL &&
                (hasIncomingCallText ||
                    hasFullscreenIntent ||
                    ch.contains("ringing") ||
                    ch.contains("voip"))

            val isMessengerCall = (pkg in messagingPackages || pkg in socialPackages) &&
                cat == Notification.CATEGORY_CALL &&
                (hasIncomingCallText || ch.contains("ringing") || ch.contains("voip"))

            val isRingingChannel = isKnownCallOrMessenger &&
                ch.contains("ringing") &&
                (cat == Notification.CATEGORY_CALL || hasIncomingCallText)

            if (isTelephonyCall || isMessengerCall || isRingingChannel) {
                return ClassifiedCategory.CALL
            }

            // Any call-category notification that did not qualify as an incoming call
            // above is outgoing, active, missed, rejected or ended -> never a message.
            if (cat == Notification.CATEGORY_CALL || ch.contains("voip") || ch.contains("ringing")) {
                return ClassifiedCategory.IGNORE
            }

            // Any other notification from a dialer/call package (dialing, ongoing,
            // missed call, voicemail, call recording, quick controller) is not an event.
            if (pkg in callPackages) {
                return ClassifiedCategory.IGNORE
            }

            // 3. Messages must be explicit message categories/channels, never ongoing/foreground services
            if (isOngoing || isForegroundService) {
                return ClassifiedCategory.STATUS_OR_BACKGROUND
            }

            val isGenericSummaryTitle = lowerTitle.isBlank() ||
                lowerTitle in genericAppTitles ||
                lowerTitle in genericCallTitles
            val isSummaryNoiseBody = lowerBody.contains("neue nachricht") ||
                lowerBody.contains("neue nachrichten") ||
                lowerBody.contains("new message") ||
                lowerBody.contains("new messages")
            if (isGroupSummary && (isGenericSummaryTitle || isSummaryNoiseBody)) {
                return ClassifiedCategory.IGNORE
            }

            val isDmChannel = ch.contains("direct") ||
                ch.contains("_dm") ||
                ch.startsWith("dm") ||
                ch.contains("message") ||
                ch.contains("chat") ||
                ch.contains("individual_chat") ||
                ch.contains("group_chat") ||
                ch.contains("bugle_default") ||
                ch.contains("noisy")

            val isKnownMessagePackage = pkg in messagingPackages
            val isKnownSocialDm = pkg in socialPackages && isDmChannel

            // Explicit CATEGORY_MESSAGE from known messaging/social-DM apps only
            if (cat == Notification.CATEGORY_MESSAGE && (isKnownMessagePackage || isKnownSocialDm)) {
                return ClassifiedCategory.MESSAGE
            }

            // Fallback for messaging apps that omit category but use an explicit chat channel
            if (isKnownMessagePackage && isDmChannel) {
                return ClassifiedCategory.MESSAGE
            }

            // 4. Social comments / likes / feed updates
            if (cat == Notification.CATEGORY_SOCIAL && pkg in socialPackages) {
                return ClassifiedCategory.SOCIAL_COMMENT
            }

            // 5. Status / background / everything else -> ignore
            return if (isKnownMessagePackage && (cat == null || cat == Notification.CATEGORY_SERVICE)) {
                ClassifiedCategory.STATUS_OR_BACKGROUND
            } else {
                ClassifiedCategory.IGNORE
            }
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
        if (pkg == packageName || pkg == "com.psi.proofmewrong" || pkg == "com.psi.proofmewrong.debug") {
            return
        }

        val extras = notification.extras
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val customText = extractCustomViewText(notification)

        if (rawTitle.isEmpty() && body.isEmpty() && customText.isEmpty()) return

        val lowerTitle = rawTitle.lowercase()
        val lowerCombined = "$rawTitle $body $customText".lowercase()
        val isPostCallContext = pkg in callPackages ||
            notification.category == Notification.CATEGORY_CALL
        val isPostCallSummary = isPostCallContext && (
            "entgangener anruf" in lowerCombined ||
                "entgangene anrufe" in lowerCombined ||
                "verpasster anruf" in lowerCombined ||
                "verpasste anrufe" in lowerCombined ||
                "missed call" in lowerCombined ||
                "missed calls" in lowerCombined ||
                "anruf in abwesenheit" in lowerCombined ||
                "laufender anruf" in lowerCombined ||
                "ongoing call" in lowerCombined
            )
        if (isPostCallSummary) return

        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isForegroundService = (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val usesChronometer = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val hasFullscreenIntent = notification.fullScreenIntent != null

        val classified = classifyNotification(
            pkg = pkg,
            category = notification.category,
            channelId = notification.channelId,
            title = rawTitle,
            body = body,
            isOngoing = isOngoing,
            usesChronometer = usesChronometer,
            isGroupSummary = isGroupSummary,
            isForegroundService = isForegroundService,
            hasFullscreenIntent = hasFullscreenIntent,
            customText = customText
        )

        val config = NotificationFilterPrefs.load(this)
        val eventType = shouldIntercept(classified, config) ?: return

        // Resolve a human-readable sender only after the notification is accepted,
        // using custom RemoteViews text when apps (e.g. Samsung InCallUI) leave
        // EXTRA_TITLE generic ("Telefon") and EXTRA_TEXT empty.
        val isGenericTitle = rawTitle.isBlank() ||
            lowerTitle in genericAppTitles ||
            lowerTitle in genericCallTitles
        val lowerBody = body.lowercase()
        val isGenericBody = body.isBlank() ||
            lowerBody in genericCallTitles ||
            incomingCallKeywords.any { lowerBody == it } ||
            outgoingOrActiveCallKeywords.any { lowerBody == it }
        val customSender = extractSenderFromCustomText(customText)
        val rawSender = when {
            !isGenericTitle -> rawTitle
            !isGenericBody -> body
            customSender.isNotBlank() -> customSender
            customText.isNotBlank() -> customText
            else -> rawTitle.ifBlank { body }
        }.trim()
        if (rawSender.isEmpty()) return

        val senderName = ContactLookupHelper.resolveCallerName(this, rawSender)?.takeIf { it.isNotBlank() }
            ?: rawSender

        val now = System.currentTimeMillis()
        val dedupKey = "$pkg|$senderName|${eventType.name}"
        if (dedupKey == lastTriggerKey && (now - lastTriggerTimeMs) < 5_000L) {
            return
        }
        lastTriggerKey = dedupKey
        lastTriggerTimeMs = now

        // Keep notifications intact in the notification shade; the opaque fullscreen
        // overlay shield covers the screen until the user submits or skips.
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

    private fun extractCustomViewText(notification: Notification): String {
        val rv = notification.contentView ?: return ""
        return runCatching {
            val container = FrameLayout(applicationContext)
            val view = rv.apply(applicationContext, container)
            val texts = LinkedHashSet<String>()
            fun collect(v: View) {
                if (v.visibility != View.VISIBLE) return
                if (v is TextView) {
                    val txt = v.text?.toString()?.trim().orEmpty()
                    if (txt.isNotEmpty()) texts.add(txt)
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) {
                        collect(v.getChildAt(i))
                    }
                }
            }
            collect(view)
            texts.joinToString(" ")
        }.getOrDefault("")
    }

    private fun extractSenderFromCustomText(customText: String): String {
        if (customText.isBlank()) return ""
        var cleaned = customText.lowercase()
        val noisePhrases = (genericAppTitles +
            genericCallTitles +
            outgoingOrActiveCallKeywords +
            incomingCallKeywords +
            listOf("telefon", "phone", "anruf", "call", "videoanruf", "sprachanruf", "eingehend", "incoming"))
            .filter { it.isNotBlank() }
            .distinct()
            .sortedByDescending { it.length }
        for (phrase in noisePhrases) {
            cleaned = cleaned.replace(
                Regex("(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])"),
                " "
            )
        }
        return cleaned.replace(Regex("\\s+"), " ")
            .trim()
            .trim('·', '-', ',', ':', ';', '…', '.', '/')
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
