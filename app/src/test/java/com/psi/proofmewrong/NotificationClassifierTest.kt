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

    @Test
    fun `sane defaults intercept calls, video calls, group calls, SMS and DMs`() {
        val call = PsiNotificationListenerService.classifyNotification(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "incoming_call",
            title = "Alex",
            body = "Eingehender Anruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, call)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(call, defaults))

        val waGroupVideoCall = PsiNotificationListenerService.classifyNotification(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_CALL,
            channelId = "voip_call",
            title = "Familiengruppe",
            body = "Gruppen-Videoanruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, waGroupVideoCall)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(waGroupVideoCall, defaults))

        val sms = PsiNotificationListenerService.classifyNotification(
            pkg = "com.google.android.apps.messaging",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "messages",
            title = "Mama",
            body = "Bist du schon da?",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, sms)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(sms, defaults))

        val instaDm = PsiNotificationListenerService.classifyNotification(
            pkg = "com.instagram.android",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "direct_v2",
            title = "Lena",
            body = "Hey!",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, instaDm)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(instaDm, defaults))

        val elementXCall = PsiNotificationListenerService.classifyNotification(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_CALL,
            channelId = "calls",
            title = "Alex",
            body = "Eingehender Videoanruf",
            isOngoing = true
        )
        assertEquals(ClassifiedCategory.CALL, elementXCall)
        assertEquals(EventType.CALL, PsiNotificationListenerService.shouldIntercept(elementXCall, defaults))

        val elementXMsg = PsiNotificationListenerService.classifyNotification(
            pkg = "io.element.android.x",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "messages",
            title = "Alex",
            body = "Matrix DM",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, elementXMsg)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(elementXMsg, defaults))
    }

    @Test
    fun `sane defaults ignore social comments and status or background noise unless enabled`() {
        val fbComment = PsiNotificationListenerService.classifyNotification(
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

        val waBackground = PsiNotificationListenerService.classifyNotification(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_SERVICE,
            channelId = "silent_notifications",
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
        val waActiveCall = PsiNotificationListenerService.classifyNotification(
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

        val samsungDialing = PsiNotificationListenerService.classifyNotification(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "incall_channel",
            title = "Alex",
            body = "Wählen…",
            isOngoing = true,
            usesChronometer = false
        )
        assertEquals(ClassifiedCategory.IGNORE, samsungDialing)

        val timerCall = PsiNotificationListenerService.classifyNotification(
            pkg = "com.samsung.android.incallui",
            category = Notification.CATEGORY_CALL,
            channelId = "incall_channel",
            title = "Alex",
            body = "00:12",
            isOngoing = true,
            usesChronometer = true
        )
        assertEquals(ClassifiedCategory.IGNORE, timerCall)

        val waMsg = PsiNotificationListenerService.classifyNotification(
            pkg = "com.whatsapp",
            category = Notification.CATEGORY_MESSAGE,
            channelId = "individual_chat_defaults_17",
            title = "Grischa Levin Lunow",
            body = "Hey, bist du da?",
            isOngoing = false
        )
        assertEquals(ClassifiedCategory.MESSAGE, waMsg)
        assertEquals(EventType.MESSAGE, PsiNotificationListenerService.shouldIntercept(waMsg, defaults))
    }
}
