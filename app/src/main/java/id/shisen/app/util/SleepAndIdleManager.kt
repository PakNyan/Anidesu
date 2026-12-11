package id.shisen.app.util

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class SleepTimerMode {
    OFF,
    DURATION,
    EPISODES
}

enum class SleepShutdownReason {
    DURATION_TIMER,
    EPISODE_TIMER,
    INACTIVITY_TIMEOUT
}

enum class EpisodeEndAction {
    NONE,
    ADVANCE_NEXT_EPISODE,
    TRIGGER_SLEEP_SHUTDOWN
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val targetEndElapsedMs: Long = 0L,
    val remainingDurationMs: Long = 0L,
    val episodesRemaining: Int = 0,
    val totalTargetEpisodes: Int = 0,
    val inactivityRemainingMs: Long = SleepAndIdleManager.INACTIVITY_TIMEOUT_MS,
    val shutdownReason: SleepShutdownReason? = null
) {
    val isActive: Boolean get() = mode != SleepTimerMode.OFF

    fun compactBadgeText(): String? = when (mode) {
        SleepTimerMode.OFF -> null
        SleepTimerMode.DURATION -> formatCountdown(remainingDurationMs)
        SleepTimerMode.EPISODES -> "$episodesRemaining Ep"
    }

    companion object {
        fun formatCountdown(ms: Long): String {
            val totalSec = ((ms + 999L) / 1000L).coerceAtLeast(0L)
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            else String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}

object SleepAndIdleManager {
    const val INACTIVITY_TIMEOUT_MS: Long = 15L * 60L * 1000L

    internal var elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() }

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    @Volatile
    private var lastInteractionElapsedMs: Long = elapsedClockMs()

    @Volatile
    private var activePlayerCleanup: (() -> Unit)? = null

    fun registerPlayerCleanup(cleanup: () -> Unit) {
        activePlayerCleanup = cleanup
    }

    fun unregisterPlayerCleanup(cleanup: () -> Unit) {
        if (activePlayerCleanup === cleanup) {
            activePlayerCleanup = null
        }
    }

    fun recordInteraction() {
        lastInteractionElapsedMs = elapsedClockMs()
        _state.update { it.copy(inactivityRemainingMs = INACTIVITY_TIMEOUT_MS) }
    }

    fun setDurationTimer(durationMs: Long) {
        recordInteraction()
        if (durationMs <= 0L) {
            cancelSleepTimer()
            return
        }
        val now = elapsedClockMs()
        _state.update {
            it.copy(
                mode = SleepTimerMode.DURATION,
                targetEndElapsedMs = now + durationMs,
                remainingDurationMs = durationMs,
                episodesRemaining = 0,
                totalTargetEpisodes = 0,
                shutdownReason = null
            )
        }
    }

    fun setEpisodeTimer(episodeCount: Int) {
        recordInteraction()
        if (episodeCount <= 0) {
            cancelSleepTimer()
            return
        }
        _state.update {
            it.copy(
                mode = SleepTimerMode.EPISODES,
                episodesRemaining = episodeCount,
                totalTargetEpisodes = episodeCount,
                targetEndElapsedMs = 0L,
                remainingDurationMs = 0L,
                shutdownReason = null
            )
        }
    }

    fun cancelSleepTimer() {
        _state.update {
            it.copy(
                mode = SleepTimerMode.OFF,
                targetEndElapsedMs = 0L,
                remainingDurationMs = 0L,
                episodesRemaining = 0,
                totalTargetEpisodes = 0
            )
        }
    }

    fun onEpisodeCompleted(): EpisodeEndAction {
        val current = _state.value
        if (current.mode != SleepTimerMode.EPISODES) {
            return EpisodeEndAction.NONE
        }
        val remaining = (current.episodesRemaining - 1).coerceAtLeast(0)
        return if (remaining == 0) {
            triggerShutdown(SleepShutdownReason.EPISODE_TIMER)
            EpisodeEndAction.TRIGGER_SLEEP_SHUTDOWN
        } else {
            _state.update { it.copy(episodesRemaining = remaining) }
            EpisodeEndAction.ADVANCE_NEXT_EPISODE
        }
    }

    fun tick() {
        val now = elapsedClockMs()
        val idleElapsed = (now - lastInteractionElapsedMs).coerceAtLeast(0L)
        if (idleElapsed > INACTIVITY_TIMEOUT_MS) {
            triggerShutdown(SleepShutdownReason.INACTIVITY_TIMEOUT)
            return
        }
        val remainingIdle = (INACTIVITY_TIMEOUT_MS - idleElapsed).coerceAtLeast(0L)
        val st = _state.value
        if (st.mode == SleepTimerMode.DURATION) {
            val remainingDuration = (st.targetEndElapsedMs - now).coerceAtLeast(0L)
            if (remainingDuration <= 0L) {
                triggerShutdown(SleepShutdownReason.DURATION_TIMER)
            } else {
                _state.update {
                    it.copy(
                        remainingDurationMs = remainingDuration,
                        inactivityRemainingMs = remainingIdle
                    )
                }
            }
        } else {
            _state.update { it.copy(inactivityRemainingMs = remainingIdle) }
        }
    }

    fun triggerShutdown(reason: SleepShutdownReason) {
        runCatching { activePlayerCleanup?.invoke() }
        _state.update {
            it.copy(
                mode = SleepTimerMode.OFF,
                targetEndElapsedMs = 0L,
                remainingDurationMs = 0L,
                episodesRemaining = 0,
                totalTargetEpisodes = 0,
                shutdownReason = reason
            )
        }
    }

    fun consumeShutdown() {
        lastInteractionElapsedMs = elapsedClockMs()
        _state.update {
            it.copy(
                shutdownReason = null,
                inactivityRemainingMs = INACTIVITY_TIMEOUT_MS
            )
        }
    }

    fun resetForTest() {
        activePlayerCleanup = null
        lastInteractionElapsedMs = elapsedClockMs()
        _state.value = SleepTimerState()
    }
}
