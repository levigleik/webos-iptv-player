package com.lennylxx.iptv.tv.core.model

/**
 * Shared constants mirroring `src/config.ts`.
 */
object AppConfig {
    const val APP_NAME = "IPTV Player"
    const val CHANNEL_CUSTOMIZATION_VERSION = 1
    const val PARENTAL_CONTROL_VERSION = 1
    const val PARENTAL_PIN_LENGTH = 4
    const val PARENTAL_PIN_MAX_FAILURES = 5
    const val PARENTAL_PIN_RETRY_DELAY_MS = 30_000L
    const val PARENTAL_PIN_MAX_RETRY_DELAY_MS = 15 * 60 * 1000L

    const val DEFAULT_PLAYLIST_REFRESH_INTERVAL_HOURS = 6
    const val DEFAULT_EPG_REFRESH_INTERVAL_HOURS = 6
    const val DEFAULT_XTREAM_CATALOG_REFRESH_INTERVAL_HOURS = 6
    const val REMINDER_SCAN_INTERVAL_MS = 30_000L

    object Navigation {
        const val SECTION_SWITCH_DELAY_MS = 1000L
        const val DOUBLE_BACK_EXIT_WINDOW_MS = 2500L
    }

    object Player {
        const val LIVE_PREVIEW_UPCOMING_COUNT = 4
        const val LIVE_PREVIEW_REFRESH_MS = 1000L
        const val DEFAULT_OSD_TIMEOUT_MS = 5000L
        const val DEFAULT_NUMBER_ENTRY_TIMEOUT_MS = 1200L
        const val CHANNEL_NUMBER_MAX_DIGITS = 4
        const val VOD_PROGRESS_SAVE_MS = 15_000L
        const val BUFFER_LENGTH_SECS = 30
        const val MANIFEST_TIMEOUT_MS = 5000L
        const val STARTUP_TIMEOUT_MS = 15_000L
        const val STARTUP_POLL_MS = 500L
        const val STALL_POLL_MS = 2000L
        const val STALL_FREEZE_TICKS = 5 // ~10s frozen before reload
        const val DEFAULT_LIVE_RECONNECT_ATTEMPTS = 3

        val SEEK_STEPS_SECS: List<Int> = listOf(10, 30, 60, 120, 300)
        const val SEEK_STEP_HOLD_MS = 500L
        const val SEEK_MAX_STEP_FRACTION = 0.05
        const val SEEK_COMMIT_DELAY_MS = 800L
        const val SEEK_END_PAD_SECS = 2.0
        const val SEEK_PREVIEW_WIDTH = 320
        const val SEEK_PREVIEW_DEBOUNCE_MS = 150L
        const val SEEK_PREVIEW_FETCH_TIMEOUT_MS = 8000L

        const val DVR_MIN_WINDOW_SECS = 10.0
        const val DVR_LIVE_EDGE_SECS = 10.0
        const val DVR_GO_LIVE_PAD_SECS = 3.0
        const val DVR_OLDEST_PAD_SECS = 3.0
        const val RESYNC_SEEK_BACK_MS = 500L
        const val RESYNC_TIMEOUT_MS = 8000L

        const val SUBTITLE_OFFSET_STEP_SECS = 0.25
        const val SUBTITLE_OFFSET_MAX_SECS = 60.0
        const val SUBTITLE_SEARCH_TIMEOUT_MS = 8000L
        const val UP_NEXT_COUNTDOWN_SECS = 10
        // Before its end an episode offers the next one; leaving then finishes it.
        const val NEXT_EPISODE_LEAD_SECS = 45.0
        const val NEXT_EPISODE_PEEK_MS = 7000L
        const val EPISODE_SKIP_SETTLE_MS = 600L

        val PLAYBACK_RATES: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val SKIP_INTRO_OPTIONS_SECS: List<Int> = listOf(15, 30, 45, 60, 85, 90, 120)
        const val SKIP_INTRO_DEFAULT_SECS = 90
    }

    object Epg {
        const val VISIBLE_HOURS = 6
        const val TIME_SLOT_MINUTES = 30
        const val OFFSET_STEP_MINUTES = 15
        const val OFFSET_MAX_MINUTES = 12 * 60
        const val MAX_RETAINED_PROGRAMMES = 120_000
    }

    object Xtream {
        const val SEARCH_CATALOG_PRELOAD_DELAY_MS = 10_000L
        const val WHOLE_CATALOG_RETRY_MS = 60 * 60 * 1000L // 1 hour cooldown on refusal
        const val WHOLE_CATALOG_TIMEOUT_MS = 5 * 60 * 1000L
        const val MP4_TRACK_GAP_MS = 300
        const val RESUME_MIN_SECS = 15.0
        const val RESUME_FINISH_PAD_SECS = 30.0
        const val RESUME_MAX_ITEMS = 50
        const val ARCHIVE_TTL_MS = 10 * 60 * 1000L
        const val WATCHLIST_MAX_ITEMS = 200
        const val RAIL_CATEGORIES = 6
        const val RAIL_ITEMS = 20
    }

    object Catchup {
        const val RESUME_MIN_SECS = 15.0
        const val FINISH_PAD_SECS = 30.0
        const val FALLBACK_RETENTION_DAYS = 7
        const val CHECKPOINT_INTERVAL_MS = 30_000L
    }

    object RecentlyWatched {
        const val LIVE_CONFIRM_MS = 5000L
        const val MAX_LIVE_ENTRIES = 30
        const val MAX_VISIBLE_ITEMS = 50
    }

    object Search {
        const val INITIAL_RESULTS = 200
        const val HISTORY_MAX_ENTRIES = 10
    }

    object ChannelHealth {
        const val CONCURRENCY = 4
        const val TIMEOUT_MS = 8000L
        const val FAILURES_UNTIL_UNAVAILABLE = 2
    }

    object Reminder {
        const val TITLE_MAX = 40
        const val CHANNEL_MAX = 24
    }
}
