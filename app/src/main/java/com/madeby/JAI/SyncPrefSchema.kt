package com.madeby.JAI

/**
 * Canonical SharedPreferences type schema shared by [CloudSyncManager] and [BackupManager]
 * so Int, String, and StringSet keys stay consistent across backup, merge, and restore.
 */
object SyncPrefSchema {
    val INT_PREF_KEYS = setOf(
        "customBg", "customPrimary", "customHue", "customSecondary", "customSecondaryHue",
        "current_streak", "selected_days_filter", "reminder_hour", "reminder_minute",
        "update_launch_count", "update_dismissed_version", "battery_opt_opens",
        "post_notif_rationale_shown", "pomo_completed_count", "pomodoro_study_minutes",
        "pomodoro_break_minutes", "daily_goal_minutes", "active_planner_goal_target_mins",
        "last_celebrated_streak", "pomo_long_break_interval"
    )

    val STRING_PREF_KEYS = setOf(
        "timerState", "pre_pause_state", "prePauseState", "timer_mode", "timerMode",
        "selected_theme_key", "time_format_pref", "custom_display_name", "auth_user_name",
        "auth_profile_image_uri", "profile_bio", "profile_study_target_grade",
        "profile_field_of_study", "profile_avatar_url", PyqSessionStore.KEY_SESSIONS_JSON
    )

    val STRING_SET_PREF_KEYS = setOf(
        "app_blocker_blocked_packages", "streak_frozen_dates", "hidden_subjects_set"
    )

    val FLOAT_PREF_KEYS = setOf(
        "wallpaper_dim_alpha", "sound_ambient_volume"
    )
}
