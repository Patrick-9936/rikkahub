package me.rerere.rikkahub.service

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import me.rerere.rikkahub.R

/**
 * Tap target for [TelegramBotAttention]'s "bot stopped" notice. No UI, no layout — a
 * trampoline with one job.
 *
 * Why it exists: on Android 12+ `startForegroundService` is refused from a WorkManager
 * (background) context with `ForegroundServiceStartNotAllowedException`. A user action on a
 * notification is one of the platform's documented exemptions, and a translucent activity
 * that finishes in `onCreate` is enough to be "in the foreground" for the one call that
 * matters. Doing it here — instead of in a `PendingIntent.getForegroundService` — keeps the
 * failure observable: if the start is refused we can toast instead of dying silently.
 *
 * The activity deliberately does NOT check `enabled` before starting. If the user turned the
 * bot off in the meantime, the poll loop's own `cfg.isUsable` check stops the service
 * immediately after `startForeground`, so the worst case is a one-frame notification flash.
 */
class TelegramBotReviveActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Clear the notice up front — the tap consumed it — but leave the door open for the
        // health worker to post a fresh one: if this start is refused, the next tick must be
        // able to nudge again instead of seeing a stale "already shown" flag.
        TelegramBotAttention.clear(this)
        val started = runCatching { TelegramBotService.start(this) }
        val failure = started.exceptionOrNull()
        if (failure != null) {
            Log.w(TAG, "revive: foreground service start rejected", failure)
            runCatching {
                Toast.makeText(this, R.string.telegram_bot_revive_failed, Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }

    private companion object {
        const val TAG = "TelegramBotRevive"
    }
}
