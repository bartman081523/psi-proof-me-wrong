package com.psi.proofmewrong

import android.app.Notification
import com.psi.proofmewrong.data.NotificationFilterConfig
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.service.PsiNotificationListenerService
import com.psi.proofmewrong.service.PsiNotificationListenerService.Companion.ClassifiedCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationClassifierTest {

    private val defaults = NotificationFilterConfig()

    private fun classify(
        pkg: String,
        category: String?,
        channelId: String?,
        title: String,
        body: String,
        isOngoing: Boolean = false,
        usesChronometer: Boolean = false,
        isGroupSummary: Boolean = false,
        isForegroundService: Boolean = false,
        hasFullscreenIntent: Boolean = false,
        customText: String = ""
    ): ClassifiedCategory = PsiNotificationListenerService.classifyNotification(
        pkg = pkg,
        category = category,
        channelId = channelId,
        title = title,
        body = body,
        isOngoing = isOngoing,
        usesChronometer = usesChronometer,
        isGroupSummary = isGroupSummary,
        isForegroundService = isForegroundService,
        hasFullscreenIntent = hasFullscreenIntent,
        customText = customText
    )

    @Test
    fun `sane defaults intercept calls, video calls, group calls, SMS and DMs`() {
        val call = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Telefon",
            body = "Alex",
            isOngoing = true,
            customText = "Alex · Eingehender Anruf"
        )
        assertEquals(ClassifiedCategory.CALL, call)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(call, defaults))

        val waGroupVideoCall = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_call",
            title = "Familiengruppe",
            body = "Gruppen-Videoanruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, waGroupVideoCall)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(waGroupVideoCall, defaults))

        val waIncomingVoip = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_notification_21",
            title = "Grischa Levin Lunow",
            body = "Eingehender Videoanruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, waIncomingVoip)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(waIncomingVoip, defaults))

        val sms = classify(
            pkg = "com.google.android.apps.messaging",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "bugle_default_channel",
            title = "Mama",
            body = "Bist du schon da?",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, sms)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(sms, defaults))

        val instaDm = classify(
            pkg = "com.instagram.android",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "direct_v2",
            title = "Lena",
            body = "Hey!",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, instaDm)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(instaDm, defaults))

        val elementXCall = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "RINGING_CALL_NOTIFICATION_CHANNEL_ID",
            title = "Alex",
            body = "Eingehender Videoanruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, elementXCall)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(elementXCall, defaults))

        val elementXMsg = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID_V2_v1",
            title = "Alex",
            body = "Matrix DM",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, elementXMsg)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(elementXMsg, defaults))
    }

    @Test
    fun `telephony incoming call requires ringing signal and never treats ongoing controller as incoming`() {
        // Samsung ringing call: fullscreen pending intent wired or incoming text present.
        val ringingWithText = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Telefon",
            body = "Eingehender Anruf",
            isOngoing = true,
            customText = "Alex Eingehender Anruf / Annahme Ablehnen"
        )
        assertEquals(ClassifiedCategory.CALL, ringingWithText)

        val ringingFullscreen = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Telefon",
            body = "",
            isOngoing = true,
            hasFullscreenIntent = true,
            customText = "Alex"
        )
        assertEquals(ClassifiedCategory.CALL, ringingFullscreen)

        // Samsung active/outgoing mini-controller reuses CHANNEL_ID_INCOMING_CALL + category=call + ongoing.
        val samsungActiveController = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Telefon",
            body = "",
            isOngoing = true,
            customText = "Telefon Alex Stumm Lautsprecher Beenden"
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungActiveController)
        assertNull(PsiNotificationListenerService.shouldIntercept(samsungActiveController, defaults))

        val samsungOutgoing = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Alex",
            body = "Wird angerufen…",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungOutgoing)

        val samsungQuickForeground = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Telefon",
            body = "Alex",
            isOngoing = true,
            isForegroundService = true,
            customText = "Alex"
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungQuickForeground)

        val samsungTimer = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Alex",
            body = "00:42",
            isOngoing = true,
            usesChronometer = true
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungTimer)
    }

    @Test
    fun `sane defaults ignore social comments and status or background noise unless enabled`() {
        val fbComment = classify(
            pkg = "com.facebook.katana",
            category = Notification.CATEGORY_SOCIAL,
            channelId = "comments",
            title = "Max hat deinen Beitrag kommentiert",
            body = "Cooles Foto!",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.SOCIAL_COMMENT, fbComment)
        assertNull(PsiNotificationListenerService.shouldIntercept(fbComment, defaults))
        assertEquals(
            EventType.MESSAGE,
            PsiNotificationListenerService.shouldIntercept(fbComment, defaults.copy(interceptSocialComments = true))
        )

        val waBackground = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_SERVICE,
            channelId = "silent_notifications_20",
            title = "WhatsApp",
            body = "Nachrichten werden abgerufen",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, waBackground)
        assertNull(PsiNotificationListenerService.shouldIntercept(waBackground, defaults))
        assertEquals(
            EventType.MESSAGE,
            PsiNotificationListenerService.shouldIntercept(waBackground, defaults.copy(interceptStatusUpdates = true))
        )
    }

    @Test
    fun `outgoing and active calls are ignored while incoming calls and WhatsApp msg summaries trigger`() {
        val waActiveCall = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "silent_notifications_20",
            title = "Grischa Levin Lunow",
            body = "Aktiver Videoanruf",
            isOngoing = true,
            usesChronometer = false
        )
        assertEquals(ClassifiedCategory.IGNORE, waActiveCall)
        assertNull(PsiNotificationListenerService.shouldIntercept(waActiveCall, defaults))

        val waDialing = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_notification_21",
            title = "Grischa Levin Lunow",
            body = "Anrufen…",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, waDialing)

        val waRingingOutgoing = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_notification_21",
            title = "Grischa Levin Lunow",
            body = "Wird angerufen…",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, waRingingOutgoing)

        val waIncomingEnglish = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_notification_21",
            title = "Grischa Levin Lunow",
            body = "Incoming video call from Grischa",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, waIncomingEnglish)

        val samsungDialing = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Alex",
            body = "Wählen…",
            isOngoing = true,
            usesChronometer = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungDialing)

        val timerCall = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_INCOMING_CALL",
            title = "Alex",
            body = "00:12",
            isOngoing = true,
            usesChronometer = true
        )
        assertEquals(ClassifiedCategory.IGNORE, timerCall)

        val waMsg = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "Grischa Levin Lunow",
            body = "Hey, bist du da?",
            isOngoing = false,
            isGroupSummary = true // WhatsApp posts single incoming messages with FLAG_GROUP_SUMMARY
        )
        assertEquals(ClassifiedCategory.MESSAGE, waMsg)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(waMsg, defaults))

        val waMissedVideoCall = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "individual_chat_defaults_17",
            title = "Grischa Levin Lunow",
            body = "Verpasster Videoanruf",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, waMissedVideoCall)
        assertNull(PsiNotificationListenerService.shouldIntercept(waMissedVideoCall, defaults))
    }

    @Test
    fun `non message notifications from messaging apps are ignored`() {
        val waBackup = classify(
            pkg = "com.whatsapp",
            category = null,
            channelId = "chat_history_backup@1",
            title = "Chat-Backup",
            body = "Backup wird erstellt…",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, waBackup)
        assertNull(PsiNotificationListenerService.shouldIntercept(waBackup, defaults))

        val waStatus = classify(
            pkg = "com.whatsapp",
            category = null,
            channelId = "status_framework_notification_channel_12",
            title = "Status",
            body = "Neuer Status",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, waStatus)

        val waSilentUpdate = classify(
            pkg = "com.whatsapp",
            category = null,
            channelId = "silent_notifications_20",
            title = "WhatsApp",
            body = "Nachrichten werden abgerufen",
            isOngoing = false,
            isForegroundService = true
        )
        assertEquals(ClassifiedCategory.IGNORE, waSilentUpdate)

        val waSendingMedia = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_PROGRESS,
            channelId = "sending_media@1",
            title = "Medium wird gesendet",
            body = "50 %",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, waSendingMedia)

        val waMediaPlayback = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_TRANSPORT,
            channelId = "media_playback@1",
            title = "Sprachmitteilung",
            body = "",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, waMediaPlayback)

        val waGroupJoin = classify(
            pkg = "com.whatsapp",
            category = null,
            channelId = "group_join_requests@1",
            title = "Gruppenbeitritt",
            body = "Jemand möchte beitreten",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, waGroupJoin)

        val waOther = classify(
            pkg = "com.whatsapp",
            category = null,
            channelId = "other_notifications@1",
            title = "Hinweis",
            body = "Etwas ist passiert",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, waOther)

        val waGenericSummary = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "WhatsApp",
            body = "3 neue Nachrichten",
            isOngoing = false,
            isGroupSummary = true
        )
        assertEquals(ClassifiedCategory.IGNORE, waGenericSummary)

        val waOngoingMessage = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "Lena",
            body = "Moment",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, waOngoingMessage)
        assertNull(PsiNotificationListenerService.shouldIntercept(waOngoingMessage, defaults))

        // Ordinary chat text that happens to contain call-related words must still trigger.
        val waChatWithKeyword = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "Lena",
            body = "Der Anruf ist beendet, wählen wir morgen?",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, waChatWithKeyword)
    }

    @Test
    fun `Element X sync and foreground call service notifications are ignored`() {
        val sync = classify(
            pkg = "io.element.android.x",
            category = null,
            channelId = "fetch_push_notification_channel",
            title = "Element X",
            body = "Benachrichtigungen werden synchronisiert …",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, sync)
        assertNull(PsiNotificationListenerService.shouldIntercept(sync, defaults))

        val callFgs = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "call_foreground_service_channel",
            title = "Laufender Anruf",
            body = "",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, callFgs)

        val callV3 = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "CALL_NOTIFICATION_CHANNEL_ID_V3",
            title = "Alex",
            body = "Eingehender Anruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, callV3)

        val ongoingCallV3 = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "CALL_NOTIFICATION_CHANNEL_ID_V3",
            title = "Alex",
            body = "Anruf läuft",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, ongoingCallV3)

        val silent = classify(
            pkg = "io.element.android.x",
            category = null,
            channelId = "DEFAULT_SILENT_NOTIFICATION_CHANNEL_ID_V2",
            title = "Element X",
            body = "Stumme Benachrichtigung",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, silent)

        val ringing = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "RINGING_CALL_NOTIFICATION_CHANNEL_ID",
            title = "Alex",
            body = "Anruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, ringing)

        val noisyMessage = classify(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID_V2_v1",
            title = "Alex",
            body = "Hallo",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, noisyMessage)
    }

    @Test
    fun `dialer missed calls, voicemail, recordings and other apps are ignored`() {
        val samsungMissed = classify(
            pkg = "com.samsung.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "missedCall",
            title = "Anruf in Abwesenheit",
            body = "Alex",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungMissed)

        val samsungMissedGeneric = classify(
            pkg = "com.samsung.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "incall_channel",
            title = "Alex",
            body = "Entgangener Anruf",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungMissedGeneric)

        val samsungVoicemail = classify(
            pkg = "com.samsung.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "voicemail",
            title = "Mailbox",
            body = "Neue Sprachnachricht",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungVoicemail)

        val samsungRecord = classify(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "CHANNEL_ID_RECORD_CALL",
            title = "Anruf aufgenommen",
            body = "Aufnahme gespeichert",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungRecord)

        val googleOngoing = classify(
            pkg = "com.google.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "phone_ongoing_call",
            title = "Laufender Anruf",
            body = "Alex",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, googleOngoing)

        val googleMissed = classify(
            pkg = "com.google.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "phone_missed_call",
            title = "Anruf in Abwesenheit",
            body = "Alex",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, googleMissed)

        val googleVoicemail = classify(
            pkg = "com.google.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "phone_voicemail",
            title = "Mailbox",
            body = "Neue Nachricht",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, googleVoicemail)

        val googleIncoming = classify(
            pkg = "com.google.android.dialer",
            category = Notification.CATEGORY_CALL,
            channelId = "phone_incoming_call",
            title = "Alex",
            body = "Eingehender Anruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, googleIncoming)

        val firefoxDownload = classify(
            pkg = "org.mozilla.firefox",
            category = Notification.CATEGORY_PROGRESS,
            channelId = "downloads",
            title = "Download abgeschlossen",
            body = "Datei.pdf",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, firefoxDownload)
        assertNull(PsiNotificationListenerService.shouldIntercept(firefoxDownload, defaults))

        val fdroidUpdate = classify(
            pkg = "org.fdroid.fdroid",
            category = Notification.CATEGORY_SERVICE,
            channelId = "update-channel",
            title = "Paketquellenaktualisierung",
            body = "Verbindung zu F-Droid wird hergestellt …",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, fdroidUpdate)

        val systemBattery = classify(
            pkg = "com.android.systemui",
            category = Notification.CATEGORY_SYSTEM,
            channelId = "FBT",
            title = "Info",
            body = "Akku vollständig geladen",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.STATUS_OR_BACKGROUND, systemBattery)

        val alarm = classify(
            pkg = "com.unknown.alarm",
            category = Notification.CATEGORY_ALARM,
            channelId = "alarm_channel",
            title = "Wecker",
            body = "Klingelt",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.IGNORE, alarm)

        val email = classify(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_EMAIL,
            channelId = "email_channel",
            title = "E-Mail",
            body = "Newsletter",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, email)

        val ownPackage = classify(
            pkg = "com.psi.proofmewrong",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "Lena",
            body = "Test",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.IGNORE, ownPackage)
    }
}
