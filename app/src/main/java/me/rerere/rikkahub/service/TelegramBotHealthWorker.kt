package me.rerere.rikkahub.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import me.rerere.rikkahub.data.telegram.TelegramBotPreferences
import me.rerere.rikkahub.data.telegram.TelegramBotRuntime
import me.rerere.rikkahub.data.telegram.TelegramPollStallTracker
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TAG = "TelegramBotHealth"
private const val HEALTH_WORK_NAME = "telegram_bot_health"
private const val HEALTH_INTERVAL_MIN = 30L

/** How long to wait for a dispatched start to actually reach `onStartCommand`. */
private const val START_VERIFY_DELAY_MS = 400L

/** …and how many times to look. 5 × 400 ms = 2 s, plenty for a same-process service start. */
private const val START_VERIFY_ATTEMPTS = 5

/**
 * Periodic health probe for [TelegramBotService]. If the bot is configured + enabled but its
 * heartbeat is missing (OEM aggressive task-killing on Xiaomi / Samsung / Honor / etc., a
 * crash that wasn't auto-revived, or a poll loop that went silent inside a live FGS), bring
 * it back — or, when Android refuses to let us, tell the user how.
 *
 * Runs every [HEALTH_INTERVAL_MIN] minutes via WorkManager. Self-cancels if the user disables
 * the bot from Settings (the worker reads `current()` fresh each invocation).
 *
 * ## Why recovery from here is usually a notification, not a start
 *
 * Android 12 banned `startForegroundService` from background contexts. A WorkManager worker
 * IS a background context, so on a device where the app was killed the start throws
 * `ForegroundServiceStartNotAllowedException` — deterministically, every tick, forever. The
 * old code wrapped that in `runCatching` and logged it, which made the "self-healing" probe
 * silently useless on exactly the ROMs it was written for.
 *
 * So the order is:
 *  1. If the app happens to be in the foreground (worker fires while the user has the app
 *     open, or right after a boot broadcast) the start is legal — try it, verify it, done.
 *  2. Otherwise post [TelegramBotAttention]'s "bot stopped, tap to resume" notification. The
 *     tap is a user action, which IS an exemption, and [TelegramBotReviveActivity] performs
 *     the start from a foreground activity. This is the only path the platform allows.
 *
 * Either way [TelegramBotRuntime] ends up describing what actually happened, so "enabled" in
 * Settings can no longer disagree with reality without the user being able to see it.
 */
class TelegramBotHealthWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val telegramPrefs: TelegramBotPreferences by inject()
    private val stallTracker: TelegramPollStallTracker by inject()

    override suspend fun doWork(): Result {
        val cfg = runCatching { telegramPrefs.current() }.getOrNull()
        if (cfg == null || !cfg.isUsable) {
            Log.i(TAG, "doWork: bot disabled or unconfigured, no-op")
            // Keep the record honest for the settings page: "off" is a state, not silence.
            // Written only on a transition — a 30-min tick must not keep rewriting the
            // "stopped since" timestamp.
            if (TelegramBotRuntime.state(applicationContext) != TelegramBotRuntime.State.STOPPED) {
                TelegramBotRuntime.markStopped(applicationContext, "disabled by user")
            }
            TelegramBotAttention.clear(applicationContext)
            return Result.success()
        }
        if (hasHeartbeat()) {
            // Reconcile: the service stamps RUNNING itself, but a revive path that skipped
            // the bookkeeping (or a stale FAILED from a previous bad start) would otherwise
            // keep claiming trouble while the poll loop is demonstrably alive.
            TelegramBotRuntime.markRunning(applicationContext)
            TelegramBotAttention.clear(applicationContext)
            return Result.success()
        }
        Log.w(
            TAG,
            "doWork: no heartbeat (running=${TelegramBotService.isRunning}, " +
                "silentFor=${stallTracker.millisSinceLastUpdate()}ms) — restarting"
        )
        val dispatched = runCatching { TelegramBotService.start(applicationContext) }
        if (dispatched.isSuccess) {
            // startForegroundService() only proves the start was ACCEPTED. Whether the
            // service survives to onStartCommand (startForeground can still throw there) is
            // decided asynchronously, so believe the heartbeat, not the call result.
            repeat(START_VERIFY_ATTEMPTS) {
                delay(START_VERIFY_DELAY_MS)
                if (TelegramBotService.isRunning) {
                    Log.i(TAG, "doWork: restart accepted, service is live again")
                    TelegramBotRuntime.markRunning(applicationContext)
                    TelegramBotAttention.clear(applicationContext)
                    return Result.success()
                }
            }
        }
        val failure = dispatched.exceptionOrNull()
        val reason = if (failure != null) {
            "${failure::class.simpleName}: ${failure.message ?: "no message"}"
        } else {
            "service did not reach onStartCommand"
        }
        Log.e(TAG, "doWork: could not revive the bot — $reason")
        TelegramBotRuntime.markFailed(applicationContext, reason)
        // The platform's only remaining door. Idempotent: one notice per down-episode.
        TelegramBotAttention.notifyStopped(applicationContext)
        return Result.success()
    }

    /**
     * Liveness from the service's own heartbeat instead of `ActivityManager.getRunningServices`
     * (deprecated, incomplete on modern Android). The service sets [TelegramBotService.isRunning]
     * while alive and stamps [TelegramPollStallTracker] on every `getUpdates` round-trip, so
     * "running but the poll loop went silent" also counts as no heartbeat. An intentional
     * flood-wait (429 `retry_after`) is NOT silence — [TelegramPollStallTracker.isStalled]
     * ignores it.
     */
    private fun hasHeartbeat(): Boolean =
        TelegramBotService.isRunning &&
            !stallTracker.isStalled(TelegramPollStallTracker.DEFAULT_STALL_THRESHOLD_MS)

    companion object {
        /**
         * Schedule (or no-op-replace) the periodic health probe. Idempotent — calls from
         * `RikkaHubApp.onCreate` and `CronBootReceiver` both end up with a single registered
         * worker thanks to `ExistingPeriodicWorkPolicy.KEEP`.
         */
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<TelegramBotHealthWorker>(
                HEALTH_INTERVAL_MIN, TimeUnit.MINUTES
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                HEALTH_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        /** Cancel the probe, e.g. when the user disables the bot from Settings. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(HEALTH_WORK_NAME)
        }
    }
}
