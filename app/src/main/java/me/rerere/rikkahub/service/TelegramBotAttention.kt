package me.rerere.rikkahub.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.telegram.TelegramBotRuntime

private const val TAG = "TelegramBotAttention"

/**
 * User-facing "the bot is down and only you can bring it back" notice.
 *
 * Before Android 12 the health worker could heal a killed bot by itself. On 12+ a
 * `startForegroundService` from a WorkManager (background) context throws
 * `ForegroundServiceStartNotAllowedException` — the platform simply doesn't allow it, and no
 * flag or API level dance changes that. The one path the platform *does* allow is a user
 * action, so the worker posts this notification instead and [TelegramBotReviveActivity] does
 * the start on the user's behalf.
 *
 * One notification per down-episode: [TelegramBotRuntime.noticeShown] gates it so a 30-min
 * WorkManager tick can't turn into a 30-min notification. A successful start
 * ([TelegramBotRuntime.markRunning]) clears the flag for the next episode.
 */
internal object TelegramBotAttention {

    const val CHANNEL_ID = "rikkahub_telegram_bot_attention"

    /** Distinct from [TelegramBotService.NOTIF_ID] and the token-invalid notice (101). */
    const val NOTIF_ID = 0xA1B3

    private const val REQ_CODE = 0xA1B3

    /**
     * Post the "tap to resume" notification. No-op when the current down-episode already
     * notified. Returns true when a notification was actually shown.
     */
    fun notifyStopped(context: Context): Boolean {
        val app = context.applicationContext
        if (TelegramBotRuntime.noticeShown(app)) {
            Log.i(TAG, "notifyStopped: already shown for this episode, skipping")
            return false
        }
        return try {
            val nm = app.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        app.getString(R.string.telegram_bot_notice_channel),
                        // DEFAULT, not LOW: the bot being dead means inbound messages are
                        // silently lost, which a user must see without opening the app.
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = app.getString(R.string.telegram_bot_notice_channel_desc)
                    }
                )
            }
            val body = app.getString(R.string.telegram_bot_notice_text)
            val tap = PendingIntent.getActivity(
                app,
                REQ_CODE,
                Intent(app, TelegramBotReviveActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = NotificationCompat.Builder(app, CHANNEL_ID)
                .setContentTitle(app.getString(R.string.telegram_bot_notice_title))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setSmallIcon(R.drawable.ic_notif_telegram)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(app).notify(NOTIF_ID, notif)
            TelegramBotRuntime.markNoticeShown(app)
            true
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS revoked — nothing to show, the settings page still tells
            // the truth about the runtime state.
            Log.w(TAG, "notifyStopped: notifications not permitted", e)
            false
        } catch (e: Throwable) {
            Log.w(TAG, "notifyStopped failed", e)
            false
        }
    }

    /** Drop the notice — the bot is running again (or nobody wants it running). */
    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching {
            NotificationManagerCompat.from(app).cancel(NOTIF_ID)
        }.onFailure { Log.w(TAG, "clear failed", it) }
        TelegramBotRuntime.clearNotice(app)
    }
}
