package com.madeby.JAI

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.util.Log

data class ChimeToneItem(
    val id: String,
    val displayName: String,
    val description: String,
    val rawResId: Int
)

data class AmbientSoundItem(
    val id: String,
    val displayName: String,
    val iconEmoji: String,
    val description: String,
    val rawResId: Int
)

/**
 * Clean, centralized audio controller for:
 * 1. Timer Completion Chimes (gentle bells when focus/break ends)
 * 2. Ambient Focus Sounds (calming background loops: rain, fire, ocean, etc.)
 *
 * Designed with simple, clear wording and zero jargon.
 */
object StudyAudioManager {

    private const val TAG = "StudyAudioManager"
    private const val PREFS_NAME = "StudyTimerPrefs"

    // Preference Keys
    private const val KEY_CHIME_ENABLED = "sound_chime_enabled"
    private const val KEY_VIBRATE_ENABLED = "sound_vibrate_enabled"
    private const val KEY_CHIME_CHOICE = "sound_chime_choice"
    private const val KEY_AMBIENT_ENABLED = "sound_ambient_enabled"
    private const val KEY_AMBIENT_CHOICE = "sound_ambient_choice"
    private const val KEY_AMBIENT_VOLUME = "sound_ambient_volume"

    // Available Completion Chimes
    val CHIME_OPTIONS = listOf(
        ChimeToneItem("zen", "Gentle Zen", "Calm meditation bell", R.raw.timer_bell_zen),
        ChimeToneItem("soft", "Soft Bell", "Light acoustic pulse", R.raw.timer_bell_soft),
        ChimeToneItem("classic", "Classic Chime", "Clear study chime", R.raw.timer_bell_classic),
        ChimeToneItem("harmony", "Marimba Harmony", "Uplifting notes", R.raw.timer_bell_harmony),
        ChimeToneItem("pulse", "Digital Pulse", "Modern double chime", R.raw.timer_bell_pulse)
    )

    // Available Ambient Focus Sounds
    val AMBIENT_OPTIONS = listOf(
        AmbientSoundItem("rain", "Gentle Rain", "🌧️", "Raindrops on window", R.raw.ambient_gentle_rain),
        AmbientSoundItem("fire", "Cozy Fireplace", "🔥", "Warm crackling embers", R.raw.ambient_cozy_fire),
        AmbientSoundItem("ocean", "Ocean Waves", "🌊", "Rhythmic sea waves", R.raw.ambient_ocean_waves),
        AmbientSoundItem("forest", "Forest Breeze", "🌲", "Woodland air & birds", R.raw.ambient_forest_breeze),
        AmbientSoundItem("stream", "Mountain Stream", "💧", "Flowing clear water", R.raw.ambient_mountain_stream),
        AmbientSoundItem("clock", "Clock Ticking", "⏱️", "Steady focus tempo", R.raw.ambient_clock_tick),
        AmbientSoundItem("pencil", "Pencil on Paper", "✏️", "Quiet study room writing", R.raw.ambient_pencil_scratch)
    )

    // Media players
    @Volatile
    private var ambientPlayer: MediaPlayer? = null
    @Volatile
    private var previewPlayer: MediaPlayer? = null
    @Volatile
    private var chimePlayer: MediaPlayer? = null

    // =========================================================================
    // Preference Helpers
    // =========================================================================

    fun isChimeEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_CHIME_ENABLED, false)
    }

    fun setChimeEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_CHIME_ENABLED, enabled).apply()
    }

    fun isVibrateEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VIBRATE_ENABLED, true)
    }

    fun setVibrateEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_VIBRATE_ENABLED, enabled).apply()
    }

    fun getSelectedChime(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CHIME_CHOICE, "zen") ?: "zen"
    }

    fun setSelectedChime(context: Context, chimeId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CHIME_CHOICE, chimeId).apply()
    }

    fun isAmbientEnabled(context: Context): Boolean = false

    fun setAmbientEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_AMBIENT_ENABLED, false).apply()
    }

    fun getSelectedAmbient(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_AMBIENT_CHOICE, "rain") ?: "rain"
    }

    fun setSelectedAmbient(context: Context, soundId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_AMBIENT_CHOICE, soundId).apply()
    }

    fun getAmbientVolume(context: Context): Float {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return try {
            prefs.getFloat(KEY_AMBIENT_VOLUME, 0.65f).coerceIn(0.05f, 1.0f)
        } catch (_: ClassCastException) {
            try {
                val raw = prefs.all[KEY_AMBIENT_VOLUME]
                val v = when (raw) {
                    is Number -> raw.toFloat()
                    is String -> raw.toFloatOrNull() ?: 0.65f
                    else -> 0.65f
                }
                prefs.edit().putFloat(KEY_AMBIENT_VOLUME, v).apply()
                v.coerceIn(0.05f, 1.0f)
            } catch (_: Exception) {
                0.65f
            }
        }
    }

    fun setAmbientVolume(context: Context, volume: Float) {
        val clamped = volume.coerceIn(0.05f, 1.0f)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putFloat(KEY_AMBIENT_VOLUME, clamped).apply()
        try {
            ambientPlayer?.setVolume(clamped, clamped)
        } catch (_: Exception) {}
    }

    // =========================================================================
    // Completion Chime Playback
    // =========================================================================

    /**
     * Plays the completion chime if enabled by the user.
     */
    private var audioManagerRef: AudioManager? = null
    private var ambientFocusRequest: AudioFocusRequest? = null
    private var pausedByAudioFocus = false
    private var lastAmbientContext: Context? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByAudioFocus = false
                stopAmbient()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlayingAmbient()) {
                    pausedByAudioFocus = true
                    pauseAmbient()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                try {
                    val vol = (lastAmbientContext?.let { getAmbientVolume(it) } ?: 0.5f) * 0.25f
                    ambientPlayer?.setVolume(vol, vol)
                } catch (_: Exception) {}
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val ctx = lastAmbientContext
                if (pausedByAudioFocus && ctx != null) {
                    pausedByAudioFocus = false
                    resumeAmbient(ctx)
                } else if (ctx != null) {
                    try {
                        val vol = getAmbientVolume(ctx)
                        ambientPlayer?.setVolume(vol, vol)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun requestAmbientAudioFocus(context: Context, attrs: AudioAttributes): Boolean {
        val am = (context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager) ?: return true
        audioManagerRef = am
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            ambientFocusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusChangeListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAmbientAudioFocus() {
        val am = audioManagerRef ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ambientFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            ambientFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusChangeListener)
        }
    }

    private fun createPreparedPlayer(context: Context, rawResId: Int, attrs: AudioAttributes): MediaPlayer? {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(attrs)
            context.applicationContext.resources.openRawResourceFd(rawResId).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.prepare()
            mp
        } catch (e: Exception) {
            try { mp.release() } catch (_: Exception) {}
            Log.e(TAG, "Failed to prepare MediaPlayer", e)
            null
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var chimeTimeoutRunnable: Runnable? = null
    private var previewTimeoutRunnable: Runnable? = null

    fun playCompletionChime(context: Context) {
        if (!isChimeEnabled(context)) return

        val chimeId = getSelectedChime(context)
        val item = CHIME_OPTIONS.find { it.id == chimeId } ?: CHIME_OPTIONS[0]

        var mp: MediaPlayer? = null
        try {
            chimeTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            chimePlayer?.release()
            chimePlayer = null

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            mp = createPreparedPlayer(context, item.rawResId, attrs) ?: return
            mp.setOnErrorListener { player, _, _ ->
                chimeTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                try { player.release() } catch (_: Exception) {}
                if (chimePlayer == player) chimePlayer = null
                true
            }
            mp.setOnCompletionListener {
                chimeTimeoutRunnable?.let { r -> mainHandler.removeCallbacks(r) }
                try { it.release() } catch (_: Exception) {}
                if (chimePlayer == it) chimePlayer = null
            }
            chimePlayer = mp
            mp.start()
            val stopTask = Runnable {
                try {
                    if (chimePlayer === mp) {
                        if (mp.isPlaying) mp.stop()
                        mp.release()
                        chimePlayer = null
                    }
                } catch (_: Exception) {
                    chimePlayer = null
                }
            }
            chimeTimeoutRunnable = stopTask
            mainHandler.postDelayed(stopTask, 2000L)
        } catch (e: Exception) {
            try { mp?.release() } catch (_: Exception) {}
            if (chimePlayer == mp) chimePlayer = null
            Log.e(TAG, "Failed to play completion chime", e)
        }
    }

    /**
     * Plays a brief audio preview when user selects a chime in settings (max 2 seconds).
     */
    fun playChimePreview(context: Context, chimeId: String) {
        val item = CHIME_OPTIONS.find { it.id == chimeId } ?: return
        var mp: MediaPlayer? = null
        try {
            previewTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            previewPlayer?.release()
            previewPlayer = null

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            mp = createPreparedPlayer(context, item.rawResId, attrs) ?: return
            mp.setOnErrorListener { player, _, _ ->
                previewTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                try { player.release() } catch (_: Exception) {}
                if (previewPlayer == player) previewPlayer = null
                true
            }
            mp.setOnCompletionListener {
                previewTimeoutRunnable?.let { r -> mainHandler.removeCallbacks(r) }
                try { it.release() } catch (_: Exception) {}
                if (previewPlayer == it) previewPlayer = null
            }
            previewPlayer = mp
            mp.start()
            val stopTask = Runnable {
                try {
                    if (previewPlayer === mp) {
                        if (mp.isPlaying) mp.stop()
                        mp.release()
                        previewPlayer = null
                    }
                } catch (_: Exception) {
                    previewPlayer = null
                }
            }
            previewTimeoutRunnable = stopTask
            mainHandler.postDelayed(stopTask, 2000L)
        } catch (e: Exception) {
            try { mp?.release() } catch (_: Exception) {}
            if (previewPlayer == mp) previewPlayer = null
            Log.e(TAG, "Failed to play chime preview", e)
        }
    }

    // =========================================================================
    // Ambient Focus Soundscapes
    // =========================================================================

    /**
     * Starts looping the selected background focus sound if enabled.
     */
    @Synchronized
    fun startAmbient(context: Context) {
        if (!isAmbientEnabled(context)) {
            stopAmbient()
            return
        }

        val soundId = getSelectedAmbient(context)
        val soundItem = AMBIENT_OPTIONS.find { it.id == soundId } ?: AMBIENT_OPTIONS[0]
        val volume = getAmbientVolume(context)

        try {
            lastAmbientContext = context.applicationContext
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            if (!requestAmbientAudioFocus(context, attrs)) return

            // If already playing the same sound, just ensure volume and playing
            if (ambientPlayer != null) {
                try {
                    if (ambientPlayer?.isPlaying == true) {
                        ambientPlayer?.setVolume(volume, volume)
                        return
                    } else {
                        ambientPlayer?.start()
                        ambientPlayer?.setVolume(volume, volume)
                        return
                    }
                } catch (_: Exception) {
                    stopAmbient()
                }
            }

            val mp = createPreparedPlayer(context, soundItem.rawResId, attrs) ?: return
            mp.setOnErrorListener { _, _, _ ->
                stopAmbient()
                true
            }
            mp.isLooping = true
            mp.setVolume(volume, volume)
            ambientPlayer = mp
            mp.start()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start ambient focus sound", e)
            stopAmbient()
        }
    }

    /**
     * Pauses ambient sound (e.g. when study timer is paused).
     */
    @Synchronized
    fun pauseAmbient() {
        try {
            if (ambientPlayer?.isPlaying == true) {
                ambientPlayer?.pause()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pause ambient sound", e)
        }
    }

    /**
     * Resumes ambient sound (e.g. when study timer resumes).
     */
    @Synchronized
    fun resumeAmbient(context: Context) {
        if (!isAmbientEnabled(context)) return
        try {
            if (ambientPlayer != null && ambientPlayer?.isPlaying == false) {
                val vol = getAmbientVolume(context)
                ambientPlayer?.setVolume(vol, vol)
                ambientPlayer?.start()
            } else if (ambientPlayer == null) {
                startAmbient(context)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resume ambient sound", e)
            startAmbient(context)
        }
    }

    /**
     * Stops and releases ambient sound playback completely.
     */
    @Synchronized
    fun stopAmbient() {
        try {
            ambientPlayer?.apply {
                if (isPlaying) {
                    stop()
                }
                release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop ambient sound", e)
        } finally {
            ambientPlayer = null
            abandonAmbientAudioFocus()
        }
    }

    /**
     * Changes the background sound and immediately plays the new loop if currently active.
     */
    @Synchronized
    fun changeAmbientSound(context: Context, soundId: String) {
        setSelectedAmbient(context, soundId)
        if (isAmbientEnabled(context)) {
            stopAmbient()
            startAmbient(context)
        }
    }

    fun isPlayingAmbient(): Boolean {
        return try {
            ambientPlayer?.isPlaying == true
        } catch (_: Exception) {
            false
        }
    }
}

