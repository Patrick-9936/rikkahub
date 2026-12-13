package me.rerere.rikkahub.data.telegram

import android.content.Context

/**
 * Honest, process-death-proof record of what the bot is ACTUALLY doing.
 *
 * `TelegramBotConfig.enabled` is the user's intent. It survives a service kill, a crash and
 * an OEM freeze — which is exactly what makes "enabled" alone a lie: the settings page says
 * "on" while nothing is polling. This store is the missing half of that pair. The service
 * writes [State.RUNNING] only after `startForeground` actually succeeded, writes
 * [State.STOPPED] / [State.FAILED] when it goes away, and the health worker + settings page
 * read it back.
 *
 * SharedPreferences rather than the DataStore in [TelegramBotPreferences] on purpose: this
 * is written from `onDestroy`, from `onStartCommand`'s failure path and from a WorkManager
 * worker — all synchronous contexts where a suspend write is awkward and a lost write would
 * leave a wrong status on screen.
 */
object TelegramBotRuntime {

    enum class State {
        /** No record yet — fresh install, or nothing has touched the bot on this device. */
        UNKNOWN,

        /** FGS is up: `startForeground` returned and the long-poll loop is alive. */
        RUNNING,

        /** FGS went away while `enabled` was still true (kill, crash, poll-stall escalation). */
        STOPPED,

        /** An explicit start attempt was refused or blew up before the FGS came up. */
        FAILED,
    }

    private const val FILE = "telegram_bot_runtime"
    private const val K_STATE = "state"
    private const val K_REASON = "reason"
    private const val K_CHANGED_AT = "changed_at"
    private const val K_NOTICE_SHOWN = "stopped_notice_shown"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun state(context: Context): State {
        val raw = prefs(context).getString(K_STATE, null) ?: return State.UNKNOWN
        return runCatching { State.valueOf(raw) }.getOrDefault(State.UNKNOWN)
    }

    /** Free-form, log-friendly why. Empty when nothing was recorded. */
    fun reason(context: Context): String = prefs(context).getString(K_REASON, "").orEmpty()

    /** Wall-clock of the last state change — lets the UI say "stopped since 12:40". */
    fun changedAt(context: Context): Long = prefs(context).getLong(K_CHANGED_AT, 0L)

    fun markRunning(context: Context) {
        record(context, State.RUNNING, "")
        // A fresh healthy start invalidates the "tap to resume" nudge: the next down-episode
        // is a new episode and is allowed to notify again.
        clearNotice(context)
    }

    fun markStopped(context: Context, reason: String) = record(context, State.STOPPED, reason)

    fun markFailed(context: Context, reason: String) = record(context, State.FAILED, reason)

    private fun record(context: Context, state: State, reason: String) {
        prefs(context).edit()
            .putString(K_STATE, state.name)
            .putString(K_REASON, reason)
            .putLong(K_CHANGED_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * True when the "bot stopped, tap to resume" notification was already posted for the
     * current down-episode. One notification per episode: WorkManager ticks every 30 min and
     * must not turn into a notification every 30 min.
     */
    fun noticeShown(context: Context): Boolean = prefs(context).getBoolean(K_NOTICE_SHOWN, false)

    fun markNoticeShown(context: Context) {
        prefs(context).edit().putBoolean(K_NOTICE_SHOWN, true).apply()
    }

    fun clearNotice(context: Context) {
        prefs(context).edit().putBoolean(K_NOTICE_SHOWN, false).apply()
    }
}
