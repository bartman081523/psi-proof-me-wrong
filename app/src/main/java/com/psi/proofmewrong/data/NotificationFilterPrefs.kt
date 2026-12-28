package com.psi.proofmewrong.data

import android.content.Context

data class NotificationFilterConfig(
    val interceptCalls: Boolean = true,           // Anrufe, Videoanrufe, Gruppenanrufe
    val interceptMessages: Boolean = true,        // SMS & Direktnachrichten (WhatsApp, Signal, Telegram, DM...)
    val interceptSocialComments: Boolean = false, // Facebook-Kommentare, Likes, Social-Feed
    val interceptStatusUpdates: Boolean = false   // Status-Meldungen, Stories, Hintergrund-Sync
)

object NotificationFilterPrefs {
    private const val PREFS_NAME = "psi_notification_filter_prefs"
    private const val KEY_CALLS = "intercept_calls"
    private const val KEY_MESSAGES = "intercept_messages"
    private const val KEY_SOCIAL = "intercept_social_comments"
    private const val KEY_STATUS = "intercept_status_updates"

    fun load(context: Context): NotificationFilterConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return NotificationFilterConfig(
            interceptCalls = prefs.getBoolean(KEY_CALLS, true),
            interceptMessages = prefs.getBoolean(KEY_MESSAGES, true),
            interceptSocialComments = prefs.getBoolean(KEY_SOCIAL, false),
            interceptStatusUpdates = prefs.getBoolean(KEY_STATUS, false)
        )
    }

    fun save(context: Context, config: NotificationFilterConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CALLS, config.interceptCalls)
            .putBoolean(KEY_MESSAGES, config.interceptMessages)
            .putBoolean(KEY_SOCIAL, config.interceptSocialComments)
            .putBoolean(KEY_STATUS, config.interceptStatusUpdates)
            .apply()
    }
}
