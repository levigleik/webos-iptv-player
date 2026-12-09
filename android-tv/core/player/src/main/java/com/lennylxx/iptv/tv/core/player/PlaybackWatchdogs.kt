package com.lennylxx.iptv.tv.core.player

import com.lennylxx.iptv.tv.core.model.AppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RecoveryAction {
    RETRY_IN_PLACE,
    ADVANCE_NEXT_CHANNEL,
    REPORT_ERROR,
}

/**
 * Bounded live-stream reconnect policy mirroring `src/components/player.ts`.
 */
class PlaybackRecoveryController(
    private val maxReconnectAttempts: Int = AppConfig.Player.DEFAULT_LIVE_RECONNECT_ATTEMPTS,
) {
    var attempts: Int = 0
        private set

    fun onPlaybackHealthy() {
        attempts = 0
    }

    fun onFailure(isLive: Boolean): RecoveryAction {
        if (!isLive) return RecoveryAction.REPORT_ERROR
        return if (attempts < maxReconnectAttempts) {
            attempts += 1
            RecoveryAction.RETRY_IN_PLACE
        } else {
            attempts = 0
            RecoveryAction.ADVANCE_NEXT_CHANNEL
        }
    }
}

/**
 * Startup watchdog mirroring `src/utils/startup-watchdog.ts`.
 * Fires [onTimeout] if playback does not deliver its first frame within [timeoutMs].
 */
class StartupWatchdog(
    private val scope: CoroutineScope,
    private val timeoutMs: Long = AppConfig.Player.STARTUP_TIMEOUT_MS,
) {
    private var job: Job? = null

    fun start(onTimeout: () -> Unit) {
        cancel()
        job = scope.launch {
            delay(timeoutMs)
            onTimeout()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}

/**
 * Stall watchdog mirroring `src/utils/stall-watchdog.ts`.
 * Polls playback position every [pollMs]; fires [onStall] after [freezeTicks]
 * consecutive unchanged samples while not paused.
 */
class StallWatchdog(
    private val scope: CoroutineScope,
    private val pollMs: Long = AppConfig.Player.STALL_POLL_MS,
    private val freezeTicks: Int = AppConfig.Player.STALL_FREEZE_TICKS,
) {
    private var job: Job? = null

    fun start(
        isPlayingProvider: () -> Boolean,
        positionMsProvider: () -> Long,
        onStall: () -> Unit,
    ) {
        cancel()
        job = scope.launch {
            var lastPos = Long.MIN_VALUE
            var frozen = 0
            while (isActive) {
                delay(pollMs)
                if (!isPlayingProvider()) {
                    frozen = 0
                    lastPos = Long.MIN_VALUE
                    continue
                }
                val pos = positionMsProvider()
                if (pos == lastPos) {
                    frozen += 1
                    if (frozen >= freezeTicks) {
                        frozen = 0
                        onStall()
                    }
                } else {
                    lastPos = pos
                    frozen = 0
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
